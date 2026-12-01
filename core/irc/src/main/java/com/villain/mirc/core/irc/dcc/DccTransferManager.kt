package com.villain.mirc.core.irc.dcc

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

/**
 * Optional lifecycle hook implemented by Scoped Storage [OutputStream] wrappers (e.g. MediaStore
 * `IS_PENDING`) so [DccTransferManager] only publishes completed files and cleans up partial rows.
 */
interface CommitableDccStream {
    fun commit()
    fun abort()
}

enum class DccDirection { RECEIVE, SEND }

enum class DccTransferStatus {
    OFFERED,
    BLOCKED_EXTENSION,
    TRANSFERRING,
    COMPLETED,
    FAILED,
    REJECTED,
}

data class DccTransferItem(
    val id: Long,
    val serverId: Long,
    val peerNick: String,
    val direction: DccDirection,
    val fileName: String,
    val fileSize: Long,
    val bytesTransferred: Long = 0L,
    val ipAddress: String = "",
    val port: Int = 0,
    val passiveToken: String? = null,
    val status: DccTransferStatus = DccTransferStatus.OFFERED,
    val errorMessage: String? = null,
) {
    val progress: Float
        get() = if (fileSize > 0L) (bytesTransferred.toFloat() / fileSize.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages outbound DCC GET downloads and Passive/Reverse DCC SEND uploads (CGNAT-safe),
 * enforcing [DccExtensionBlocklist] on all incoming offers.
 */
@Singleton
class DccTransferManager @Inject constructor(
    private val eventBus: IrcEventBus,
    private val connectionManager: IrcConnectionManager,
) {
    private data class PendingPassiveUpload(
        val transferId: Long,
        val serverId: Long,
        val peerNick: String,
        val inputStreamProvider: () -> InputStream?,
    )

    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val idGen = AtomicLong(1L)
    private val secureRandom = SecureRandom()
    private var listenerJob: Job? = null

    private val _transfers = MutableStateFlow<List<DccTransferItem>>(emptyList())
    val transfers: StateFlow<List<DccTransferItem>> = _transfers.asStateFlow()

    private val pendingPassiveUploads = ConcurrentHashMap<String, PendingPassiveUpload>()
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    fun start(scope: CoroutineScope) {
        if (listenerJob?.isActive == true) return
        listenerJob = scope.launch(ioDispatcher) {
            eventBus.events.collect { event ->
                if (event is IrcEvent.Ctcp && event.command.equals("DCC", ignoreCase = true)) {
                    handleIncomingDcc(scope, event)
                }
            }
        }
    }

    fun stop() {
        listenerJob?.cancel()
        listenerJob = null
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        pendingPassiveUploads.clear()
    }

    private fun handleIncomingDcc(scope: CoroutineScope, event: IrcEvent.Ctcp) {
        val offer = DccProtocol.parseDccSend(event.args) ?: return

        // Check if this is a Passive/Reverse DCC reply from the intended peer ready to receive our file
        val token = offer.passiveToken
        if (!token.isNullOrBlank() && offer.port in 1..65535) {
            val pending = pendingPassiveUploads[token]
            if (pending != null &&
                pending.serverId == event.serverId &&
                pending.peerNick.equals(event.senderNick, ignoreCase = true) &&
                pendingPassiveUploads.remove(token, pending)
            ) {
                executeOutboundUpload(
                    scope = scope,
                    transferId = pending.transferId,
                    peerIp = offer.ipAddress,
                    peerPort = offer.port,
                    inputStreamProvider = pending.inputStreamProvider,
                )
                return
            }
        }

        val blocked = DccExtensionBlocklist.isBlocked(offer.safeFileName)
        val item = DccTransferItem(
            id = idGen.getAndIncrement(),
            serverId = event.serverId,
            peerNick = event.senderNick,
            direction = DccDirection.RECEIVE,
            fileName = offer.safeFileName,
            fileSize = offer.fileSize,
            ipAddress = offer.ipAddress,
            port = offer.port,
            passiveToken = offer.passiveToken,
            status = if (blocked) DccTransferStatus.BLOCKED_EXTENSION else DccTransferStatus.OFFERED,
            errorMessage = if (blocked) "Blocked dangerous file extension (${offer.safeFileName})" else null,
        )
        _transfers.update { list -> list + item }
    }

    fun rejectTransfer(transferId: Long) {
        activeJobs.remove(transferId)?.cancel()
        pendingPassiveUploads.entries.removeIf { it.value.transferId == transferId }
        updateItem(transferId) { item ->
            if (item.status == DccTransferStatus.COMPLETED || item.status == DccTransferStatus.BLOCKED_EXTENSION) {
                item
            } else {
                item.copy(status = DccTransferStatus.REJECTED, errorMessage = null)
            }
        }
    }

    /**
     * Accepts an incoming DCC SEND offer and streams the file over an outbound Ktor TCP socket
     * into [outputStreamFactory] (backed by Android MediaStore).
     */
    fun acceptDownload(
        scope: CoroutineScope,
        transferId: Long,
        outputStreamFactory: (fileName: String) -> OutputStream?,
    ) {
        val item = _transfers.value.firstOrNull { it.id == transferId } ?: return
        if (item.status != DccTransferStatus.OFFERED) return
        if (DccExtensionBlocklist.isBlocked(item.fileName)) {
            updateItem(transferId) {
                it.copy(
                    status = DccTransferStatus.BLOCKED_EXTENSION,
                    errorMessage = "Blocked dangerous file extension (${item.fileName})",
                )
            }
            return
        }
        if (item.port !in 1..65535 || item.ipAddress.isBlank() || item.ipAddress == "0.0.0.0") {
            updateItem(transferId) {
                it.copy(status = DccTransferStatus.FAILED, errorMessage = "Passive incoming download requires reachable port")
            }
            return
        }

        val job = scope.launch(ioDispatcher) {
            updateItem(transferId) { it.copy(status = DccTransferStatus.TRANSFERRING, errorMessage = null) }
            var outStream: OutputStream? = null
            try {
                outStream = outputStreamFactory(item.fileName)
                    ?: error("Failed to open MediaStore output stream")

                SelectorManager(ioDispatcher).use { selector ->
                    val socket = withTimeout(CONNECT_TIMEOUT) {
                        aSocket(selector).tcp().connect(item.ipAddress, item.port)
                    }
                    socket.use { s ->
                        val readCh = s.openReadChannel()
                        val writeCh = s.openWriteChannel(autoFlush = true)
                        val buf = ByteArray(16_384)
                        var total = 0L

                        outStream.use { os ->
                            while (total < item.fileSize || item.fileSize == 0L) {
                                val read = readCh.readAvailable(buf, 0, buf.size)
                                if (read <= 0) break
                                os.write(buf, 0, read)
                                total += read
                                val ack = ByteBuffer.allocate(4).putInt((total and 0xFFFFFFFFL).toInt()).array()
                                writeCh.writeFully(ack, 0, 4)
                                updateItem(transferId) { it.copy(bytesTransferred = total) }
                            }
                            if (item.fileSize > 0L && total < item.fileSize) {
                                throw IOException("Transfer interrupted ($total/${item.fileSize} bytes)")
                            }
                            os.flush()
                            (os as? CommitableDccStream)?.commit()
                        }
                    }
                }
                updateItem(transferId) { it.copy(status = DccTransferStatus.COMPLETED) }
            } catch (e: CancellationException) {
                runCatching { (outStream as? CommitableDccStream)?.abort() }
                throw e
            } catch (e: Exception) {
                runCatching { (outStream as? CommitableDccStream)?.abort() }
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = e.message ?: "Download failed")
                }
            } finally {
                activeJobs.remove(transferId)
            }
        }
        activeJobs[transferId] = job
    }

    /**
     * Initiates a CGNAT-safe Passive/Reverse DCC SEND offer to [targetNick].
     */
    fun initiatePassiveSend(
        scope: CoroutineScope,
        serverId: Long,
        targetNick: String,
        fileName: String,
        fileSize: Long,
        inputStreamProvider: () -> InputStream?,
    ) {
        val safeName = DccExtensionBlocklist.sanitizeFileName(fileName)
        val token = generatePassiveToken()
        val id = idGen.getAndIncrement()
        pendingPassiveUploads[token] = PendingPassiveUpload(
            transferId = id,
            serverId = serverId,
            peerNick = targetNick,
            inputStreamProvider = inputStreamProvider,
        )

        val item = DccTransferItem(
            id = id,
            serverId = serverId,
            peerNick = targetNick,
            direction = DccDirection.SEND,
            fileName = safeName,
            fileSize = fileSize.coerceAtLeast(0L),
            passiveToken = token,
            status = DccTransferStatus.OFFERED,
        )
        _transfers.update { it + item }

        scope.launch(ioDispatcher) {
            val ctcp = DccProtocol.buildPassiveSendCtcp(safeName, fileSize.coerceAtLeast(0L), token)
            connectionManager.sendRaw(serverId, IrcCommandBuilder.privMsg(targetNick, ctcp))
        }
    }

    private fun executeOutboundUpload(
        scope: CoroutineScope,
        transferId: Long,
        peerIp: String,
        peerPort: Int,
        inputStreamProvider: () -> InputStream?,
    ) {
        if (peerIp.isBlank() || peerIp == "0.0.0.0" || peerPort !in 1..65535) {
            updateItem(transferId) {
                it.copy(status = DccTransferStatus.FAILED, errorMessage = "Peer supplied invalid DCC endpoint")
            }
            return
        }
        val job = scope.launch(ioDispatcher) {
            updateItem(transferId) {
                it.copy(status = DccTransferStatus.TRANSFERRING, ipAddress = peerIp, port = peerPort, errorMessage = null)
            }
            try {
                val inStream = inputStreamProvider() ?: error("Unable to open source file")
                SelectorManager(ioDispatcher).use { selector ->
                    val socket = withTimeout(CONNECT_TIMEOUT) {
                        aSocket(selector).tcp().connect(peerIp, peerPort)
                    }
                    socket.use { s ->
                        val writeCh = s.openWriteChannel(autoFlush = true)
                        val buf = ByteArray(16_384)
                        var total = 0L
                        inStream.use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                writeCh.writeFully(buf, 0, read)
                                total += read
                                updateItem(transferId) { it.copy(bytesTransferred = total) }
                            }
                        }
                        writeCh.flush()
                    }
                }
                updateItem(transferId) { it.copy(status = DccTransferStatus.COMPLETED) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = e.message ?: "Upload failed")
                }
            } finally {
                activeJobs.remove(transferId)
            }
        }
        activeJobs[transferId] = job
    }

    private fun generatePassiveToken(): String {
        while (true) {
            val candidate = (100_000 + secureRandom.nextInt(900_000)).toString()
            if (!pendingPassiveUploads.containsKey(candidate)) return candidate
        }
    }

    private fun updateItem(id: Long, transform: (DccTransferItem) -> DccTransferItem) {
        _transfers.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    companion object {
        private val CONNECT_TIMEOUT = 15.seconds
    }
}

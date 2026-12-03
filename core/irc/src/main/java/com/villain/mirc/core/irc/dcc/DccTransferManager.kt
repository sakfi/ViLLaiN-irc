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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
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
 * enforcing [DccExtensionBlocklist], SSRF private/loopback/link-local IP blocking,
 * unknown-size byte caps, and per-operation I/O idle timeouts.
 */
@Singleton
class DccTransferManager private constructor(
    private val eventBus: IrcEventBus,
    private val connectionManager: IrcConnectionManager,
    private val sharedSelectorManager: SelectorManager?,
    private val allowPrivateAddresses: Boolean,
    @Volatile var maxUnknownSizeBytes: Long,
    @Volatile var ioIdleTimeout: Duration,
) {
    @Inject
    constructor(
        eventBus: IrcEventBus,
        connectionManager: IrcConnectionManager,
        selectorManager: SelectorManager,
    ) : this(
        eventBus = eventBus,
        connectionManager = connectionManager,
        sharedSelectorManager = selectorManager,
        allowPrivateAddresses = false,
        maxUnknownSizeBytes = DEFAULT_MAX_UNKNOWN_SIZE_BYTES,
        ioIdleTimeout = DEFAULT_IO_IDLE_TIMEOUT,
    )

    /**
     * Convenience constructor for JVM/instrumented tests without Hilt. Defaults to strict SSRF
     * private-IP blocking unless [allowPrivateAddresses] is explicitly enabled for loopback socket tests.
     */
    constructor(
        eventBus: IrcEventBus,
        connectionManager: IrcConnectionManager,
        allowPrivateAddresses: Boolean = false,
        maxUnknownSizeBytes: Long = DEFAULT_MAX_UNKNOWN_SIZE_BYTES,
        ioIdleTimeout: Duration = DEFAULT_IO_IDLE_TIMEOUT,
    ) : this(
        eventBus = eventBus,
        connectionManager = connectionManager,
        sharedSelectorManager = null,
        allowPrivateAddresses = allowPrivateAddresses,
        maxUnknownSizeBytes = maxUnknownSizeBytes,
        ioIdleTimeout = ioIdleTimeout,
    )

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
        var claimedItem: DccTransferItem? = null
        _transfers.update { list ->
            claimedItem = null
            list.map { candidate ->
                if (candidate.id != transferId || candidate.status != DccTransferStatus.OFFERED) {
                    candidate
                } else when {
                    DccExtensionBlocklist.isBlocked(candidate.fileName) -> candidate.copy(
                        status = DccTransferStatus.BLOCKED_EXTENSION,
                        errorMessage = "Blocked dangerous file extension (${candidate.fileName})",
                    )
                    candidate.port !in 1..65535 || candidate.ipAddress.isBlank() || candidate.ipAddress == "0.0.0.0" -> candidate.copy(
                        status = DccTransferStatus.FAILED,
                        errorMessage = "Passive incoming download requires reachable port",
                    )
                    !allowPrivateAddresses && isBlockedPeerAddress(candidate.ipAddress) -> candidate.copy(
                        status = DccTransferStatus.FAILED,
                        errorMessage = "Blocked non-public DCC peer address (${candidate.ipAddress})",
                    )
                    else -> {
                        val transferring = candidate.copy(
                            status = DccTransferStatus.TRANSFERRING,
                            errorMessage = null,
                        )
                        claimedItem = transferring
                        transferring
                    }
                }
            }
        }
        val item = claimedItem ?: return

        lateinit var job: Job
        job = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            var outStream: OutputStream? = null
            try {
                if (_transfers.value.firstOrNull { it.id == transferId }?.status != DccTransferStatus.TRANSFERRING) {
                    return@launch
                }
                outStream = outputStreamFactory(item.fileName)
                    ?: error("Failed to open MediaStore output stream")

                val unknownCap = maxUnknownSizeBytes.coerceAtLeast(1L)
                val idleTimeout = ioIdleTimeout

                withSelector { selector ->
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
                                val maxToRead = if (item.fileSize > 0L) {
                                    minOf(buf.size.toLong(), item.fileSize - total).toInt()
                                } else {
                                    buf.size
                                }
                                if (maxToRead <= 0) break

                                val read = withTimeout(idleTimeout) {
                                    readCh.readAvailable(buf, 0, maxToRead)
                                }
                                if (read <= 0) break
                                if (item.fileSize == 0L && total + read > unknownCap) {
                                    throw IOException(
                                        "Transfer exceeded maximum unknown-size limit ($unknownCap bytes)"
                                    )
                                }
                                os.write(buf, 0, read)
                                total += read
                                val ack = ByteBuffer.allocate(4).putInt((total and 0xFFFFFFFFL).toInt()).array()
                                withTimeout(idleTimeout) {
                                    writeCh.writeFully(ack, 0, 4)
                                }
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
            } catch (_: TimeoutCancellationException) {
                runCatching { (outStream as? CommitableDccStream)?.abort() }
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = "DCC download timed out")
                }
            } catch (e: CancellationException) {
                runCatching { (outStream as? CommitableDccStream)?.abort() }
                throw e
            } catch (e: Exception) {
                runCatching { (outStream as? CommitableDccStream)?.abort() }
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = e.message ?: "Download failed")
                }
            } finally {
                activeJobs.remove(transferId, job)
            }
        }
        if (activeJobs.putIfAbsent(transferId, job) != null) {
            job.cancel()
            return
        }
        job.start()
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
        if (!allowPrivateAddresses && isBlockedPeerAddress(peerIp)) {
            updateItem(transferId) {
                it.copy(
                    status = DccTransferStatus.FAILED,
                    ipAddress = peerIp,
                    port = peerPort,
                    errorMessage = "Blocked non-public DCC peer address ($peerIp)",
                )
            }
            return
        }

        updateItem(transferId) {
            it.copy(status = DccTransferStatus.TRANSFERRING, ipAddress = peerIp, port = peerPort, errorMessage = null)
        }
        lateinit var job: Job
        job = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            try {
                val inStream = inputStreamProvider() ?: error("Unable to open source file")
                val idleTimeout = ioIdleTimeout

                withSelector { selector ->
                    val socket = withTimeout(CONNECT_TIMEOUT) {
                        aSocket(selector).tcp().connect(peerIp, peerPort)
                    }
                    socket.use { s ->
                        val readCh = s.openReadChannel()
                        val writeCh = s.openWriteChannel(autoFlush = true)
                        val buf = ByteArray(16_384)
                        var total = 0L
                        inStream.use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                withTimeout(idleTimeout) {
                                    writeCh.writeFully(buf, 0, read)
                                }
                                total += read
                                updateItem(transferId) { it.copy(bytesTransferred = total) }
                            }
                        }
                        withTimeout(idleTimeout) {
                            writeCh.flush()
                        }
                        if (total > 0L) {
                            val expectedAck = (total and 0xFFFFFFFFL).toInt()
                            withTimeoutOrNull(ACK_DRAIN_TIMEOUT) {
                                runCatching {
                                    val ackBuf = ByteArray(4)
                                    var ackPos = 0
                                    while (true) {
                                        val read = readCh.readAvailable(ackBuf, ackPos, 4 - ackPos)
                                        if (read <= 0) break
                                        ackPos += read
                                        if (ackPos == 4) {
                                            val acked = ByteBuffer.wrap(ackBuf).int
                                            ackPos = 0
                                            if (acked == expectedAck) break
                                        }
                                    }
                                }.onFailure { err ->
                                    if (err is CancellationException) throw err
                                }
                            }
                        }
                    }
                }
                updateItem(transferId) { it.copy(status = DccTransferStatus.COMPLETED) }
            } catch (_: TimeoutCancellationException) {
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = "DCC upload timed out")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateItem(transferId) {
                    it.copy(status = DccTransferStatus.FAILED, errorMessage = e.message ?: "Upload failed")
                }
            } finally {
                activeJobs.remove(transferId, job)
            }
        }
        if (activeJobs.putIfAbsent(transferId, job) != null) {
            job.cancel()
            return
        }
        job.start()
    }

    private inline fun withSelector(block: (SelectorManager) -> Unit) {
        val external = sharedSelectorManager
        if (external != null) {
            block(external)
        } else {
            SelectorManager(ioDispatcher).use { local -> block(local) }
        }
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
        private val ACK_DRAIN_TIMEOUT = 2.seconds
        val DEFAULT_IO_IDLE_TIMEOUT: Duration = 30.seconds
        const val DEFAULT_MAX_UNKNOWN_SIZE_BYTES: Long = 100L * 1024L * 1024L

        /**
         * Returns `true` if [host] is invalid or resolves to a loopback (`127.0.0.0/8`, `::1`),
         * RFC1918 private (`10/8`, `172.16/12`, `192.168/16`), link-local (`169.254/16`, `fe80::/10`),
         * unspecified (`0.0.0.0/8`, `::`), unique-local IPv6 (`fc00::/7`), multicast, or
         * IPv4-mapped IPv6 equivalent address (SSRF protection).
         */
        fun isBlockedPeerAddress(host: String): Boolean {
            val cleaned = host.trim()
                .removePrefix("[")
                .removeSuffix("]")
                .substringBefore('%')
            if (cleaned.isEmpty()) return true
            val addresses = runCatching { InetAddress.getAllByName(cleaned) }.getOrNull()
                ?: return true
            if (addresses.isEmpty()) return true
            return addresses.any { isDisallowedInetAddress(it) }
        }

        private fun isDisallowedInetAddress(addr: InetAddress): Boolean {
            if (addr.isLoopbackAddress ||
                addr.isSiteLocalAddress ||
                addr.isLinkLocalAddress ||
                addr.isAnyLocalAddress ||
                addr.isMulticastAddress
            ) {
                return true
            }
            val bytes = addr.address
            return when (bytes.size) {
                4 -> isDisallowedIpv4Bytes(bytes, 0)
                16 -> isDisallowedIpv6Bytes(bytes)
                else -> true
            }
        }

        private fun isDisallowedIpv4Bytes(bytes: ByteArray, offset: Int): Boolean {
            val b0 = bytes[offset].toInt() and 0xFF
            val b1 = bytes[offset + 1].toInt() and 0xFF
            return when {
                b0 == 0 -> true                                // 0.0.0.0/8 (unspecified / this network)
                b0 == 10 -> true                               // 10.0.0.0/8 (RFC1918)
                b0 == 127 -> true                              // 127.0.0.0/8 (loopback)
                b0 == 169 && b1 == 254 -> true                 // 169.254.0.0/16 (link-local)
                b0 == 172 && b1 in 16..31 -> true              // 172.16.0.0/12 (RFC1918)
                b0 == 192 && b1 == 168 -> true                 // 192.168.0.0/16 (RFC1918)
                b0 in 224..255 -> true                         // multicast / reserved
                else -> false
            }
        }

        private fun isDisallowedIpv6Bytes(bytes: ByteArray): Boolean {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF

            // Check :: (unspecified) and ::1 (loopback)
            val prefixAllZero = (0..14).all { bytes[it].toInt() == 0 }
            if (prefixAllZero && (bytes[15].toInt() == 0 || bytes[15].toInt() == 1)) return true

            // fe80::/10 link-local
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true

            // fc00::/7 unique local addresses (RFC4193)
            if ((b0 and 0xFE) == 0xFC) return true

            // ff00::/8 multicast
            if (b0 == 0xFF) return true

            // IPv4-mapped IPv6 ::ffff:a.b.c.d
            val isIpv4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isIpv4Mapped) {
                return isDisallowedIpv4Bytes(bytes, 12)
            }

            return false
        }
    }
}

package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.protocol.IrcLineReader
import com.villain.mirc.core.irc.protocol.IrcMessageParser
import com.villain.mirc.core.irc.protocol.ParsedIrcMessage
import com.villain.mirc.core.irc.protocol.TokenBucketFloodPacer
import com.villain.mirc.core.irc.state.BanEntry
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.Socket
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.isClosed
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.network.tls.tls
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

data class IrcServerConfig(
    val serverId: Long,
    val name: String,
    val network: String,
    val host: String,
    val port: Int,
    val useTls: Boolean,
    val nick: String,
    val altNick: String,
    val ident: String,
    val realName: String,
    val fallbackPorts: List<Int> = emptyList(),
    val serverPassword: String? = null,
    val autoJoinChannels: List<String> = emptyList(),
    val autoIdentifyEnabled: Boolean = false,
    val identifyMethod: IdentifyMethod = IdentifyMethod.NICKSERV,
    val identifyAccount: String = "",
    val nickServService: String = "NickServ",
    val identifyDelayMs: Long = 1_200L,
    val autoReconnect: Boolean = true,
    val reconnectInitialDelayMs: Long = 2_000L,
    val lagPingIntervalMs: Long = 30_000L,
    val autoRejoinOnKick: Boolean = false,
    val ctcpVersionReply: String = "ViLLaiN mIRC Android",
    val quitMessage: String = "ViLLaiN Irc Android",
) {
    /**
     * Ordered, deduplicated sequence of ports to attempt (primary [port] first, followed by
     * any additional valid [fallbackPorts]).
     */
    fun orderedPorts(): List<Int> {
        val ordered = LinkedHashSet<Int>()
        if (port in 1..65535) ordered.add(port)
        for (p in fallbackPorts) {
            if (p in 1..65535) ordered.add(p)
        }
        return if (ordered.isEmpty()) listOf(6667) else ordered.toList()
    }
}

/**
 * Abstraction over Android Keystore [CredentialVault] so :core:irc stays decoupled from Android Context.
 */
interface IrcCredentialsProvider {
    fun getSaslCredentials(network: String): Pair<String, String>?
    fun getNickServPassword(network: String, nick: String): String?
    fun getServerIdentifyPassword(serverId: Long): String? = null
}

/**
 * Pure-Kotlin Ktor TCP/TLS IRC client supporting:
 * - Sequential port fallback (e.g., 6667 -> 7000 -> 9000) with immediate retry and backoff after full cycle
 * - Multi-line IRCv3 CAP LS 302 negotiation (with 2s timeout for legacy IRCds) + 400-byte chunked SASL PLAIN
 * - RFC 512-byte outgoing PRIVMSG/TOPIC splitting, NUL stripping, and UTF-8 -> Windows-1252/ISO-8859-1 line decoding
 * - Non-blocking async outbound post-JOIN/KICK/CTCP tasks decoupled from the socket read loop
 * - Immediate pre-001 PING -> PONG replies and 433 nick-collision recovery
 * - Keystore-backed Auto-ID on 001 welcome & NickServ NOTICE prompts
 * - Per-server Auto-Join channels (including +k keys & post-identify wait for +R channels)
 * - 15s registration timeout & idle-gated PING/PONG lag watchdog
 * - Exponential backoff reconnect (2s -> 4s -> 8s -> 16s -> 30s) immediately interruptible by [forceReconnectNow]
 */
class IrcConnectionClient(
    private val config: IrcServerConfig,
    private val eventBus: IrcEventBus,
    private val stateTracker: IrcStateTracker,
    private val credentialsProvider: IrcCredentialsProvider,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    internal val customLineSender: (suspend (String) -> Unit)? = null,
    internal val customSessionRunner: (suspend (port: Int, sessionScope: CoroutineScope) -> SessionAttemptOutcome)? = null,
    internal val delayFn: suspend (Long) -> Unit = { delay(it) },
    internal val randomDigitsProvider: () -> Int = { Random.nextInt(10, 100) },
    private val sharedSelectorManager: SelectorManager? = null,
    internal val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    data class SessionAttemptOutcome(
        val registered: Boolean,
        val error: Throwable? = null,
    )

    companion object {
        internal const val CONNECT_TIMEOUT_MS = 15_000L
        internal const val REGISTRATION_TIMEOUT_MS = 15_000L
        internal const val CAP_TIMEOUT_MS = 2_000L
        internal const val IDLE_PING_THRESHOLD_MS = 45_000L
        internal const val PING_RESPONSE_TIMEOUT_MS = 20_000L
        internal const val KEEPALIVE_PING_TOKEN = "keepalive"
        private const val MAX_BACKOFF_MS = 30_000L
        private const val AUTO_ID_THROTTLE_MS = 5_000L

        private val DESIRED_CAPS = setOf(
            "sasl",
            "multi-prefix",
            "extended-join",
            "away-notify",
            "account-notify",
            "server-time",
            "message-tags",
        )

        private val NICKSERV_PROMPT_PATTERNS = listOf(
            "nickname is registered",
            "please choose a different nick",
            "/msg nickserv identify",
            "identify",
        )

        private val NICKSERV_CONFIRM_PATTERNS = listOf(
            "you are now identified",
            "password accepted",
            "now recognized",
            "successfully identified",
            "you are now logged in",
        )

        /**
         * Returns the lowercase channel name when [line] is a manual ban-list query
         * (`MODE #channel +b` or `MODE #channel b` with no mask argument), or `null` otherwise.
         */
        internal fun extractBanListQueryChannel(line: String): String? {
            val tokens = line.trim().split(Regex("\\s+"))
            if (tokens.size != 3) return null
            if (!tokens[0].equals("MODE", ignoreCase = true)) return null
            val target = tokens[1]
            if (!target.startsWith("#") && !target.startsWith("&")) return null
            val modeFlag = tokens[2]
            return if (modeFlag == "+b" || modeFlag == "b") target.lowercase() else null
        }
    }

    private val portSequence: List<Int> = config.orderedPorts()
    private val pacer = TokenBucketFloodPacer()
    private val writeMutex = Mutex()
    private val sessionTasks = ConcurrentHashMap.newKeySet<Job>()
    private val explicitBanListChannels = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var connectionJob: Job? = null
    @Volatile private var autoJoinJob: Job? = null
    @Volatile private var capTimeoutJob: Job? = null
    @Volatile private var registrationTimeoutJob: Job? = null
    @Volatile private var activeSocket: Socket? = null
    @Volatile private var writeChannel: ByteWriteChannel? = null
    @Volatile private var backoffWakeupSignal: CompletableDeferred<Unit>? = null
    @Volatile private var forceReconnectRequested: Boolean = false

    private var currentNick: String = config.nick
    private var nickAttempt: Int = 0
    private var portIndex: Int = 0
    private var currentSessionPort: Int = portSequence.first()
    @Volatile private var manualDisconnect: Boolean = false
    @Volatile private var registeredThisSession: Boolean = false
    @Volatile private var capResponded: Boolean = false
    private val capEnded = AtomicBoolean(false)
    private val accumulatedCaps = LinkedHashSet<String>()
    private val pendingRequestedCaps = LinkedHashSet<String>()
    private val ackedCaps = LinkedHashSet<String>()
    private var saslInProgress: Boolean = false
    @Volatile private var lastServerError: String? = null
    private var lastAutoIdNick: String? = null
    private var lastAutoIdTimestampMs: Long = 0L
    private var nickServConfirmed: CompletableDeferred<Unit>? = null
    private val lastActivityMs = AtomicLong(0L)
    private val inboundFrameSeq = AtomicLong(0L)
    private val lastPingSentMs = AtomicLong(0L)

    internal val currentPortIndexForTest: Int
        get() = portIndex

    fun isRunning(): Boolean = connectionJob?.isActive == true

    fun connect(
        scope: CoroutineScope,
        onTerminated: (() -> Unit)? = null,
    ) {
        if (connectionJob?.isActive == true) return
        manualDisconnect = false
        forceReconnectRequested = false
        portIndex = 0
        connectionJob = scope.launch(ioDispatcher) {
            val initialBackoff = config.reconnectInitialDelayMs.coerceIn(1_000L, MAX_BACKOFF_MS)
            var backoffMs = initialBackoff
            try {
                while (isActive && !manualDisconnect) {
                    val targetPort = portSequence[portIndex]
                    currentSessionPort = targetPort
                    registeredThisSession = false
                    lastServerError = null
                    try {
                        val testRunner = customSessionRunner
                        if (testRunner != null) {
                            val outcome = testRunner(targetPort, this)
                            if (outcome.registered) {
                                registeredThisSession = true
                                portIndex = 0
                                backoffMs = initialBackoff
                            }
                            if (outcome.error != null) {
                                throw outcome.error
                            }
                        } else {
                            runSingleSession(this, targetPort)
                        }

                        if (manualDisconnect) break

                        if (forceReconnectRequested) {
                            forceReconnectRequested = false
                            portIndex = 0
                            backoffMs = initialBackoff
                            continue
                        }

                        if (!registeredThisSession) {
                            throw IOException(
                                lastServerError ?: "Connection closed on port $targetPort before registration (001)"
                            )
                        }

                        // Previously registered session ended cleanly (EOF) -> reconnect from primary port
                        portIndex = 0
                        backoffMs = initialBackoff
                        val willRetry = !manualDisconnect && config.autoReconnect
                        stateTracker.updateStatus(config.serverId, ConnectionStatus.DISCONNECTED)
                        eventBus.emit(
                            IrcEvent.Disconnected(
                                serverId = config.serverId,
                                reason = lastServerError ?: "Connection closed by remote host",
                                willReconnect = willRetry,
                                userInitiated = false,
                            )
                        )
                        if (willRetry) {
                            val interruptedEarly = awaitBackoffOrForceReconnect(backoffMs)
                            if (interruptedEarly) {
                                forceReconnectRequested = false
                                portIndex = 0
                                backoffMs = initialBackoff
                            } else {
                                backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                            }
                        } else {
                            break
                        }
                    } catch (ce: CancellationException) {
                        if (!isActive || manualDisconnect) throw ce
                        // Session-local cancellation (e.g., socket abort during forceReconnectNow): keep loop alive.
                        if (forceReconnectRequested) {
                            forceReconnectRequested = false
                            portIndex = 0
                            backoffMs = initialBackoff
                            continue
                        }
                        if (!config.autoReconnect) break
                        val interruptedEarly = awaitBackoffOrForceReconnect(backoffMs)
                        if (interruptedEarly) {
                            forceReconnectRequested = false
                            portIndex = 0
                            backoffMs = initialBackoff
                        } else {
                            backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                        }
                    } catch (e: Exception) {
                        if (manualDisconnect) break

                        if (forceReconnectRequested) {
                            forceReconnectRequested = false
                            portIndex = 0
                            backoffMs = initialBackoff
                            continue
                        }

                        val hasNextFallbackPort = !registeredThisSession && (portIndex + 1 < portSequence.size)
                        if (hasNextFallbackPort) {
                            val failedPort = portSequence[portIndex]
                            val nextPort = portSequence[portIndex + 1]
                            portIndex++
                            eventBus.emit(
                                IrcEvent.SystemNotice(
                                    config.serverId,
                                    "Port $failedPort failed, falling back to port $nextPort...",
                                )
                            )
                            // Immediately retry the next fallback port with zero backoff delay
                            continue
                        }

                        val willRetry = !manualDisconnect && config.autoReconnect
                        stateTracker.updateStatus(config.serverId, ConnectionStatus.DISCONNECTED)
                        eventBus.emit(
                            IrcEvent.Disconnected(
                                serverId = config.serverId,
                                reason = lastServerError ?: e.message ?: e::class.java.simpleName,
                                willReconnect = willRetry,
                                userInitiated = false,
                            )
                        )
                        if (willRetry) {
                            // All fallback ports exhausted (or post-registration failure): backoff & cycle back to primary port
                            portIndex = 0
                            val interruptedEarly = awaitBackoffOrForceReconnect(backoffMs)
                            if (interruptedEarly) {
                                forceReconnectRequested = false
                                portIndex = 0
                                backoffMs = initialBackoff
                            } else {
                                backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
                            }
                        } else {
                            break
                        }
                    }
                }
            } finally {
                cancelSessionJobs()
                backoffWakeupSignal?.complete(Unit)
                backoffWakeupSignal = null
                closeActiveSocket()
                onTerminated?.invoke()
            }
        }
    }

    suspend fun disconnect(reason: String = config.quitMessage) {
        manualDisconnect = true
        forceReconnectRequested = false
        backoffWakeupSignal?.complete(Unit)
        val effectiveReason = reason.ifBlank { config.quitMessage }
        runCatching { sendRaw(IrcCommandBuilder.quit(effectiveReason), priority = true) }
        cancelSessionJobs()
        closeActiveSocket()
        connectionJob?.cancel()
        connectionJob = null
        stateTracker.updateStatus(config.serverId, ConnectionStatus.DISCONNECTED)
        eventBus.emit(
            IrcEvent.Disconnected(
                serverId = config.serverId,
                reason = effectiveReason,
                willReconnect = false,
                userInitiated = true,
            )
        )
    }

    /**
     * Triggered by ConnectivityManager on Wi-Fi <-> 5G handoff for immediate socket recovery.
     * Immediately interrupts any active backoff delay as well as any open socket.
     */
    fun forceReconnectNow() {
        if (manualDisconnect) return
        forceReconnectRequested = true
        backoffWakeupSignal?.complete(Unit)
        closeActiveSocket()
    }

    suspend fun sendRaw(line: String, priority: Boolean = false) {
        extractBanListQueryChannel(line)?.let { explicitBanListChannels.add(it) }
        sendRawInternal(line, priority)
    }

    private suspend fun sendRawInternal(line: String, priority: Boolean = false) {
        val frames = IrcCommandBuilder.splitOutgoingLine(line)
        for (frame in frames) {
            sendSingleFrame(frame, priority)
        }
    }

    private suspend fun sendSingleFrame(sanitized: String, priority: Boolean) {
        val maskedForLog = SaslPlainEncoder.maskSensitiveOutgoingLine(sanitized)
        val sender = customLineSender
        if (sender != null) {
            sender(sanitized)
            eventBus.emit(IrcEvent.RawLine(config.serverId, IrcEvent.RawLine.Direction.OUT, maskedForLog))
            return
        }
        pacer.acquire(priority)
        writeMutex.withLock {
            val sock = activeSocket
            val ch = writeChannel
            if (sock == null || sock.isClosed || ch == null) return
            ch.writeStringUtf8("$sanitized\r\n")
            ch.flush()
            eventBus.emit(IrcEvent.RawLine(config.serverId, IrcEvent.RawLine.Direction.OUT, maskedForLog))
        }
    }

    internal fun recordInboundActivity() {
        lastActivityMs.set(clockMs())
        inboundFrameSeq.incrementAndGet()
    }

    internal suspend fun handleIncomingLineForTest(line: String, sessionScope: CoroutineScope) {
        recordInboundActivity()
        val parsed = IrcMessageParser.parse(line) ?: return
        handleMessage(parsed, sessionScope)
    }

    /**
     * Lightweight client-side keepalive heartbeat watchdog:
     * - If no inbound data has arrived for [idleThresholdMs] (default 45s), sends `PING :keepalive`.
     * - If no `PONG` or any other inbound frame arrives within [pongTimeoutMs] (default 20s) after
     *   that probe, treats the socket as half-open/stalled, closes it cleanly, and triggers
     *   immediate auto-reconnect via [onStalled].
     */
    internal suspend fun runKeepaliveWatchdog(
        idleThresholdMs: Long = IDLE_PING_THRESHOLD_MS,
        pongTimeoutMs: Long = PING_RESPONSE_TIMEOUT_MS,
        onStalled: suspend () -> Unit = {
            if (config.autoReconnect) {
                forceReconnectNow()
            } else {
                closeActiveSocket()
            }
        },
    ) {
        while (currentCoroutineContext().isActive && !manualDisconnect) {
            val now = clockMs()
            val lastInbound = lastActivityMs.get().takeIf { it > 0L } ?: now.also { lastActivityMs.set(it) }
            val elapsedSinceInbound = (now - lastInbound).coerceAtLeast(0L)
            val waitBeforeProbe = idleThresholdMs - elapsedSinceInbound
            if (waitBeforeProbe > 0L) {
                delayFn(waitBeforeProbe)
                continue
            }

            val seqBeforeProbe = inboundFrameSeq.get()
            val probeSentAt = clockMs()
            lastPingSentMs.set(probeSentAt)
            runCatching {
                sendRawInternal(IrcCommandBuilder.ping(KEEPALIVE_PING_TOKEN), priority = true)
            }

            delayFn(pongTimeoutMs)
            if (manualDisconnect) break

            val receivedAnyFrameSinceProbe = inboundFrameSeq.get() != seqBeforeProbe
            if (!receivedAnyFrameSinceProbe) {
                lastServerError = "Keepalive PING timeout (${pongTimeoutMs / 1000}s without response)"
                eventBus.emit(
                    IrcEvent.SystemNotice(
                        config.serverId,
                        "Keepalive watchdog timeout (${pongTimeoutMs / 1000}s after PING :$KEEPALIVE_PING_TOKEN); reconnecting immediately...",
                    )
                )
                onStalled()
                break
            }
        }
    }

    internal suspend fun sendInitialRegistration(sessionScope: CoroutineScope) {
        resetCapState()
        sendRaw(IrcCommandBuilder.capLs302(), priority = true)
        val serverPass = config.serverPassword?.takeIf { it.isNotBlank() }
        if (serverPass != null) {
            sendRaw(IrcCommandBuilder.pass(serverPass), priority = true)
        }
        sendRaw(IrcCommandBuilder.nick(currentNick), priority = true)
        sendRaw(IrcCommandBuilder.user(config.ident, config.realName), priority = true)

        // 2-second CAP timeout so legacy IRCds that ignore CAP LS never stall registration
        capTimeoutJob?.cancel()
        capTimeoutJob = sessionScope.launch(ioDispatcher) {
            delayFn(CAP_TIMEOUT_MS)
            if (!capResponded && !registeredThisSession && !manualDisconnect) {
                sendCapEndOnce()
            }
        }
    }

    private fun resetCapState() {
        capResponded = false
        capEnded.set(false)
        accumulatedCaps.clear()
        pendingRequestedCaps.clear()
        ackedCaps.clear()
        saslInProgress = false
    }

    private suspend fun sendCapEndOnce() {
        if (capEnded.compareAndSet(false, true)) {
            capTimeoutJob?.cancel()
            capTimeoutJob = null
            runCatching { sendRaw(IrcCommandBuilder.capEnd(), priority = true) }
        }
    }

    /**
     * Waits for [backoffMs] via [delayFn], returning immediately with `true` if
     * [forceReconnectNow] wakes the signal early.
     */
    private suspend fun awaitBackoffOrForceReconnect(backoffMs: Long): Boolean {
        val signal = CompletableDeferred<Unit>()
        backoffWakeupSignal = signal
        var completedByTimer = false
        try {
            if (forceReconnectRequested) {
                signal.complete(Unit)
                return true
            }
            coroutineScope {
                val delayJob = launch {
                    delayFn(backoffMs)
                    completedByTimer = true
                    signal.complete(Unit)
                }
                signal.await()
                delayJob.cancel()
            }
            return !completedByTimer
        } finally {
            if (backoffWakeupSignal === signal) {
                backoffWakeupSignal = null
            }
        }
    }

    private suspend fun runSingleSession(parentScope: CoroutineScope, port: Int) {
        currentNick = config.nick
        nickAttempt = 0
        lastAutoIdNick = null
        lastAutoIdTimestampMs = 0L
        nickServConfirmed = null
        registeredThisSession = false
        lastServerError = null
        resetCapState()
        cancelSessionJobs()

        stateTracker.updateStatus(
            serverId = config.serverId,
            status = ConnectionStatus.CONNECTING,
            networkName = config.network,
            nick = currentNick,
            activePort = port,
        )
        eventBus.emit(IrcEvent.Connecting(config.serverId, config.host, port, config.useTls))

        val externalSelector = sharedSelectorManager
        if (externalSelector != null) {
            runSessionWithSelector(parentScope, port, externalSelector)
        } else {
            SelectorManager(ioDispatcher).use { localSelector ->
                runSessionWithSelector(parentScope, port, localSelector)
            }
        }
    }

    private suspend fun runSessionWithSelector(
        parentScope: CoroutineScope,
        port: Int,
        selector: SelectorManager,
    ) {
        val socket = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
            val rawSocket = aSocket(selector).tcp().connect(config.host, port) {
                keepAlive = true
                noDelay = true
            }
            if (config.useTls) {
                try {
                    rawSocket.tls(coroutineContext = ioDispatcher) {
                        serverName = config.host
                    }
                } catch (t: Throwable) {
                    runCatching { rawSocket.close() }
                    throw t
                }
            } else {
                rawSocket
            }
        } ?: throw IOException("Connection to ${config.host}:$port timed out after ${CONNECT_TIMEOUT_MS}ms")

        var watchdogJob: Job? = null
        try {
            val readChannel = socket.openReadChannel()
            val newWriteChannel = socket.openWriteChannel(autoFlush = false)
            setActiveConnection(socket, newWriteChannel)
            lastActivityMs.set(clockMs())

            stateTracker.updateStatus(
                serverId = config.serverId,
                status = ConnectionStatus.CONNECTED,
                networkName = config.network,
                nick = currentNick,
                activePort = port,
            )
            eventBus.emit(IrcEvent.Connected(config.serverId, config.name))

            // Start 15-second registration timeout watchdog for 001 (RPL_WELCOME) inside try/finally
            registrationTimeoutJob = parentScope.launch(ioDispatcher) {
                delayFn(REGISTRATION_TIMEOUT_MS)
                if (!registeredThisSession && !manualDisconnect) {
                    lastServerError = "Registration timed out on port $port after ${REGISTRATION_TIMEOUT_MS / 1000}s"
                    closeActiveSocket()
                }
            }

            // Immediately send CAP LS 302, PASS (if configured), NICK, and USER without blocking on CAP
            sendInitialRegistration(parentScope)

            // Active client-side keepalive PING watchdog (45s idle probe -> 20s response timeout)
            watchdogJob = parentScope.launch(ioDispatcher) {
                runKeepaliveWatchdog()
            }

            val lineReader = IrcLineReader(readChannel)
            while (parentScope.isActive && !manualDisconnect) {
                val line = lineReader.readLine() ?: break
                recordInboundActivity()
                eventBus.emit(IrcEvent.RawLine(config.serverId, IrcEvent.RawLine.Direction.IN, line))
                val parsed = IrcMessageParser.parse(line) ?: continue
                handleMessage(parsed, parentScope)
            }
        } finally {
            cancelSessionJobs()
            watchdogJob?.cancel()
            clearActiveConnection(socket)
        }
    }

    private fun launchSessionTask(
        sessionScope: CoroutineScope,
        block: suspend CoroutineScope.() -> Unit,
    ): Job {
        val job = sessionScope.launch(block = block)
        sessionTasks.add(job)
        job.invokeOnCompletion { sessionTasks.remove(job) }
        return job
    }

    private fun cancelSessionJobs() {
        autoJoinJob?.cancel()
        autoJoinJob = null
        capTimeoutJob?.cancel()
        capTimeoutJob = null
        registrationTimeoutJob?.cancel()
        registrationTimeoutJob = null
        val snapshot = sessionTasks.toList()
        sessionTasks.clear()
        explicitBanListChannels.clear()
        for (job in snapshot) {
            job.cancel()
        }
    }

    private suspend fun handleMessage(msg: ParsedIrcMessage, sessionScope: CoroutineScope) {
        when (msg.command) {
            "PING" -> {
                val payload = msg.trailing.ifBlank { msg.params.joinToString(" ") }
                sendRaw(IrcCommandBuilder.pong(payload), priority = true)
            }
            "PONG" -> {
                val sent = lastPingSentMs.getAndSet(0L)
                if (sent > 0L) {
                    val lag = (clockMs() - sent).coerceAtLeast(0L)
                    stateTracker.updateLag(config.serverId, lag)
                    eventBus.emit(IrcEvent.LagUpdate(config.serverId, lag))
                }
            }
            "ERROR" -> {
                val detail = msg.trailing.ifBlank { msg.params.joinToString(" ") }
                    .ifBlank { "Closing Link" }
                val errorLine = "ERROR :$detail"
                lastServerError = errorLine
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, errorLine))
                closeActiveSocket()
            }
            "CAP" -> handleCap(msg)
            "AUTHENTICATE" -> handleAuthenticate(msg)
            "PRIVMSG" -> handlePrivMsg(msg, sessionScope)
            "NOTICE" -> handleNotice(msg)
            "JOIN" -> handleJoin(msg, sessionScope)
            "PART" -> handlePart(msg)
            "QUIT" -> handleQuit(msg)
            "KICK" -> handleKick(msg, sessionScope)
            "NICK" -> handleNick(msg)
            "MODE" -> handleMode(msg)
            "TOPIC" -> handleTopic(msg)
            else -> handleNumeric(msg, sessionScope)
        }
    }

    private suspend fun handleCap(msg: ParsedIrcMessage) {
        capResponded = true
        val subCmd = msg.params.getOrNull(1)?.uppercase() ?: return
        when (subCmd) {
            "LS" -> {
                val isMultiline = msg.params.size >= 4 && msg.params.getOrNull(2) == "*"
                val capList = msg.trailing
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .map { it.substringBefore('=') }
                accumulatedCaps.addAll(capList)

                // Wait for the final CAP LS line (without `*`) before issuing CAP REQ
                if (isMultiline) return

                capTimeoutJob?.cancel()
                capTimeoutJob = null

                val wantSasl = resolveSaslCredentials() != null
                val toRequest = accumulatedCaps.filter { cap ->
                    cap in DESIRED_CAPS && (cap != "sasl" || wantSasl)
                }
                accumulatedCaps.clear()

                if (toRequest.isNotEmpty()) {
                    pendingRequestedCaps.clear()
                    ackedCaps.clear()
                    pendingRequestedCaps.addAll(toRequest)
                    sendRaw(IrcCommandBuilder.capReq(toRequest), priority = true)
                } else {
                    sendCapEndOnce()
                }
            }
            "ACK" -> {
                capTimeoutJob?.cancel()
                capTimeoutJob = null
                val isMultiline = msg.params.size >= 4 && msg.params.getOrNull(2) == "*"
                val acked = msg.trailing
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .map { it.trimStart('-', '~', '=') }
                ackedCaps.addAll(acked)
                pendingRequestedCaps.removeAll(acked.toSet())

                if (!isMultiline && pendingRequestedCaps.isEmpty()) {
                    completeCapAckOrStartSasl()
                }
            }
            "NAK" -> {
                capTimeoutJob?.cancel()
                capTimeoutJob = null
                val isMultiline = msg.params.size >= 4 && msg.params.getOrNull(2) == "*"
                val naked = msg.trailing
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .map { it.trimStart('-', '~', '=') }
                pendingRequestedCaps.removeAll(naked.toSet())

                if (!isMultiline && pendingRequestedCaps.isEmpty()) {
                    completeCapAckOrStartSasl()
                }
            }
        }
    }

    private suspend fun completeCapAckOrStartSasl() {
        val saslCreds = resolveSaslCredentials()
        if ("sasl" in ackedCaps && saslCreds != null) {
            if (!saslInProgress) {
                saslInProgress = true
                sendRaw(IrcCommandBuilder.authenticate("PLAIN"), priority = true)
            }
        } else {
            sendCapEndOnce()
        }
    }

    private suspend fun handleAuthenticate(msg: ParsedIrcMessage) {
        if (msg.params.firstOrNull() == "+") {
            val (user, pass) = resolveSaslCredentials() ?: run {
                sendCapEndOnce()
                return
            }
            val encoded = SaslPlainEncoder.encode(user, pass)
            for (chunkLine in IrcCommandBuilder.authenticateChunks(encoded)) {
                sendRaw(chunkLine, priority = true)
            }
        }
    }

    private suspend fun handleNumeric(msg: ParsedIrcMessage, sessionScope: CoroutineScope) {
        when (msg.numeric) {
            1 -> { // RPL_WELCOME
                registeredThisSession = true
                portIndex = 0
                registrationTimeoutJob?.cancel()
                registrationTimeoutJob = null
                capTimeoutJob?.cancel()
                capTimeoutJob = null
                capEnded.set(true)

                currentNick = msg.params.firstOrNull() ?: currentNick
                stateTracker.updateStatus(
                    serverId = config.serverId,
                    status = ConnectionStatus.REGISTERED,
                    networkName = config.network,
                    nick = currentNick,
                    activePort = currentSessionPort,
                )
                eventBus.emit(IrcEvent.Registered(config.serverId, currentNick, config.network))

                val identifySent = attemptAutoIdentify(force = false)
                val entries = AutoJoinParser.parseEntries(config.autoJoinChannels)
                if (entries.isNotEmpty()) {
                    val delayMs = config.identifyDelayMs.coerceIn(0L, 10_000L)
                    val confirmSignal = if (identifySent && delayMs > 0L) {
                        CompletableDeferred<Unit>().also { nickServConfirmed = it }
                    } else {
                        null
                    }
                    autoJoinJob?.cancel()
                    autoJoinJob = sessionScope.launch {
                        runCatching {
                            if (confirmSignal != null) {
                                withTimeoutOrNull(delayMs) { confirmSignal.await() }
                            }
                            if (!manualDisconnect) {
                                executeAutoJoins(entries)
                            }
                        }.onFailure { err ->
                            if (err is CancellationException) throw err
                            // Let the socket read loop handle connection errors and auto-reconnect cleanly.
                        }
                    }
                }
            }
            5 -> { // RPL_ISUPPORT
                for (token in msg.params.drop(1)) {
                    when {
                        token.startsWith("NETWORK=") -> {
                            stateTracker.updateStatus(
                                config.serverId,
                                ConnectionStatus.REGISTERED,
                                networkName = token.substringAfter("NETWORK="),
                                activePort = currentSessionPort,
                            )
                        }
                        token.startsWith("MODES=") -> {
                            token.substringAfter("MODES=").toIntOrNull()?.let {
                                stateTracker.updateModesPerLine(config.serverId, it)
                            }
                        }
                    }
                }
            }
            311 -> { // RPL_WHOISUSER -> populates IAL & displays WHOIS
                val nick = msg.params.getOrNull(1).orEmpty()
                val user = msg.params.getOrNull(2).orEmpty()
                val host = msg.params.getOrNull(3).orEmpty()
                if (nick.isNotEmpty()) {
                    stateTracker.updateIal(config.serverId, nick, user, host)
                    eventBus.emit(
                        IrcEvent.SystemNotice(
                            config.serverId,
                            "[WHOIS] $nick ($user@$host) — ${msg.trailing}",
                        )
                    )
                }
            }
            312 -> { // RPL_WHOISSERVER
                val nick = msg.params.getOrNull(1).orEmpty()
                val server = msg.params.getOrNull(2).orEmpty()
                eventBus.emit(
                    IrcEvent.SystemNotice(config.serverId, "[WHOIS] $nick on $server (${msg.trailing})")
                )
            }
            313 -> { // RPL_WHOISOPERATOR
                val nick = msg.params.getOrNull(1).orEmpty()
                if (nick.equals(currentNick, ignoreCase = true)) {
                    stateTracker.onWhoisOperator(config.serverId, nick)
                }
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[WHOIS] $nick ${msg.trailing}"))
            }
            314 -> { // RPL_WHOWASUSER
                val nick = msg.params.getOrNull(1).orEmpty()
                val user = msg.params.getOrNull(2).orEmpty()
                val host = msg.params.getOrNull(3).orEmpty()
                eventBus.emit(
                    IrcEvent.SystemNotice(config.serverId, "[WHOWAS] $nick ($user@$host) — ${msg.trailing}")
                )
            }
            317 -> { // RPL_WHOISIDLE
                val nick = msg.params.getOrNull(1).orEmpty()
                val idleSec = msg.params.getOrNull(2)?.toLongOrNull() ?: 0L
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[WHOIS] $nick idle ${idleSec}s"))
            }
            318 -> { // RPL_ENDOFWHOIS
                val nick = msg.params.getOrNull(1).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[WHOIS] End of WHOIS for $nick"))
            }
            319 -> { // RPL_WHOISCHANNELS
                val nick = msg.params.getOrNull(1).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[WHOIS] $nick channels: ${msg.trailing}"))
            }
            324 -> { // RPL_CHANNELMODEIS
                val chan = msg.params.getOrNull(1) ?: return
                val modeStr = msg.params.getOrNull(2) ?: return
                val modeArgs = if (msg.params.size > 3) msg.params.drop(3) else emptyList()
                stateTracker.onChannelMode(config.serverId, chan, modeStr, modeArgs)
            }
            330 -> { // RPL_WHOISACCOUNT
                val nick = msg.params.getOrNull(1).orEmpty()
                val account = msg.params.getOrNull(2).orEmpty()
                if (nick.isNotEmpty()) {
                    stateTracker.updateIal(config.serverId, nick, account = account.ifBlank { null })
                    eventBus.emit(
                        IrcEvent.SystemNotice(config.serverId, "[WHOIS] $nick ${msg.trailing} $account")
                    )
                }
            }
            332 -> { // RPL_TOPIC
                val chan = msg.params.getOrNull(1) ?: return
                stateTracker.onTopicChange(config.serverId, chan, msg.trailing)
                eventBus.emit(IrcEvent.TopicChange(config.serverId, chan, msg.trailing))
            }
            346 -> { // RPL_INVITELIST
                val chan = msg.params.getOrNull(1).orEmpty()
                val mask = msg.params.getOrNull(2).orEmpty()
                val setter = msg.params.getOrNull(3).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[INVITE +I] $chan: $mask${if (setter.isNotBlank()) " (by $setter)" else ""}"))
            }
            347 -> { // RPL_ENDOFINVITELIST
                val chan = msg.params.getOrNull(1).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[INVITE +I] End of invite list for $chan"))
            }
            348 -> { // RPL_EXCEPTLIST
                val chan = msg.params.getOrNull(1).orEmpty()
                val mask = msg.params.getOrNull(2).orEmpty()
                val setter = msg.params.getOrNull(3).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[EXCEPT +e] $chan: $mask${if (setter.isNotBlank()) " (by $setter)" else ""}"))
            }
            349 -> { // RPL_ENDOFEXCEPTLIST
                val chan = msg.params.getOrNull(1).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[EXCEPT +e] End of exception list for $chan"))
            }
            352 -> { // RPL_WHOREPLY -> populates IAL
                val chan = msg.params.getOrNull(1).orEmpty()
                val user = msg.params.getOrNull(2).orEmpty()
                val host = msg.params.getOrNull(3).orEmpty()
                val nick = msg.params.getOrNull(5).orEmpty()
                val flags = msg.params.getOrNull(6).orEmpty()
                if (nick.isNotEmpty()) {
                    stateTracker.updateIal(config.serverId, nick, user, host)
                    eventBus.emit(IrcEvent.WhoReply(config.serverId, chan, nick, user, host, flags))
                }
            }
            353 -> { // RPL_NAMREPLY
                val chan = msg.params.getOrNull(2) ?: return
                val nicks = msg.trailing.split(' ').filter { it.isNotBlank() }
                stateTracker.onNamesReply(config.serverId, chan, nicks)
            }
            367 -> { // RPL_BANLIST -> populates IBL silently unless explicitly requested
                val chan = msg.params.getOrNull(1) ?: return
                val mask = msg.params.getOrNull(2) ?: return
                val setBy = msg.params.getOrNull(3).orEmpty()
                val setAt = msg.params.getOrNull(4)?.toLongOrNull() ?: 0L
                stateTracker.onBanListEntry(config.serverId, chan, BanEntry(mask, setBy, setAt))
                eventBus.emit(IrcEvent.BanListEntry(config.serverId, chan, mask, setBy, setAt))
                if (chan.lowercase() in explicitBanListChannels) {
                    eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[BAN +b] $chan: $mask${if (setBy.isNotBlank()) " (by $setBy)" else ""}"))
                }
            }
            368 -> { // RPL_ENDOFBANLIST
                val chan = msg.params.getOrNull(1).orEmpty()
                if (explicitBanListChannels.remove(chan.lowercase())) {
                    eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[BAN +b] End of ban list for $chan"))
                }
            }
            369 -> { // RPL_ENDOFWHOWAS
                val nick = msg.params.getOrNull(1).orEmpty()
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[WHOWAS] End of WHOWAS for $nick"))
            }
            381 -> { // RPL_YOUREOPER
                stateTracker.setIrcOp(config.serverId, true)
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[OPER] ${msg.trailing}"))
            }
            421 -> { // ERR_UNKNOWNCOMMAND (ignore legacy IRCd rejecting CAP)
                val cmd = msg.params.getOrNull(1).orEmpty()
                if (cmd.equals("CAP", ignoreCase = true)) {
                    capEnded.set(true)
                    capTimeoutJob?.cancel()
                    capTimeoutJob = null
                } else {
                    eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[421] $cmd: ${msg.trailing}"))
                }
            }
            401, 403, 404, 406, 441, 442, 482 -> { // Common channel/nick error numerics
                val target = msg.params.drop(1).joinToString(" ")
                val detail = listOf(target, msg.trailing).filter { it.isNotBlank() }.joinToString(": ")
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[${msg.numeric}] $detail"))
            }
            730 -> { // RPL_MONONLINE
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[NOTIFY] Online: ${msg.trailing}"))
            }
            731 -> { // RPL_MONOFFLINE
                eventBus.emit(IrcEvent.SystemNotice(config.serverId, "[NOTIFY] Offline: ${msg.trailing}"))
            }
            433 -> { // ERR_NICKNAMEINUSE
                if (!registeredThisSession) {
                    nickAttempt++
                    currentNick = if (
                        nickAttempt == 1 &&
                        config.altNick.isNotBlank() &&
                        !config.altNick.equals(currentNick, ignoreCase = true)
                    ) {
                        config.altNick
                    } else {
                        var candidate = "${config.nick}${randomDigitsProvider()}"
                        if (candidate.equals(currentNick, ignoreCase = true)) {
                            candidate = "${config.nick}${randomDigitsProvider()}"
                        }
                        candidate
                    }
                    stateTracker.updateStatus(
                        serverId = config.serverId,
                        status = ConnectionStatus.CONNECTED,
                        nick = currentNick,
                        activePort = currentSessionPort,
                    )
                    sendRaw(IrcCommandBuilder.nick(currentNick), priority = true)
                } else {
                    val attempted = msg.params.getOrNull(1).orEmpty()
                    eventBus.emit(
                        IrcEvent.SystemNotice(
                            config.serverId,
                            "[433] $attempted: ${msg.trailing.ifBlank { "Nickname is already in use" }}",
                        )
                    )
                }
            }
            903 -> { // RPL_SASLSUCCESS
                saslInProgress = false
                eventBus.emit(
                    IrcEvent.SystemNotice(config.serverId, "[SASL] ${msg.trailing.ifBlank { "Authenticated successfully" }}")
                )
                sendCapEndOnce()
            }
            904, 905, 906, 907 -> { // SASL failure/abort -> complete CAP negotiation
                saslInProgress = false
                eventBus.emit(
                    IrcEvent.SystemNotice(config.serverId, "[SASL] Authentication failed (${msg.numeric}): ${msg.trailing}")
                )
                sendCapEndOnce()
            }
        }
    }

    private fun handlePrivMsg(msg: ParsedIrcMessage, sessionScope: CoroutineScope) {
        val target = msg.params.firstOrNull() ?: return
        val hm = msg.hostmask ?: return
        if (hm.host.isNotEmpty()) stateTracker.updateIal(config.serverId, hm.nick, hm.user, hm.host)

        val ctcp = IrcMessageParser.parseCtcp(msg.trailing)
        if (ctcp != null) {
            if (ctcp.command == "ACTION") {
                eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = config.serverId,
                        target = target,
                        senderNick = hm.nick,
                        senderHost = hm.full,
                        message = ctcp.args,
                        isAction = true,
                        tags = msg.tags,
                    )
                )
            } else {
                eventBus.emit(
                    IrcEvent.Ctcp(
                        serverId = config.serverId,
                        target = target,
                        senderNick = hm.nick,
                        senderHost = hm.full,
                        command = ctcp.command,
                        args = ctcp.args,
                    )
                )
                if (ctcp.command == "VERSION") {
                    val reply = config.ctcpVersionReply.ifBlank { "ViLLaiN mIRC Android" }
                    launchSessionTask(sessionScope) {
                        runCatching { sendRaw(IrcCommandBuilder.notice(hm.nick, "\u0001VERSION $reply\u0001")) }
                    }
                } else if (ctcp.command == "PING") {
                    launchSessionTask(sessionScope) {
                        runCatching { sendRaw(IrcCommandBuilder.notice(hm.nick, "\u0001PING ${ctcp.args}\u0001")) }
                    }
                }
            }
        } else {
            eventBus.emit(
                IrcEvent.PrivMsg(
                    serverId = config.serverId,
                    target = target,
                    senderNick = hm.nick,
                    senderHost = hm.full,
                    message = msg.trailing,
                    tags = msg.tags,
                )
            )
        }
    }

    private suspend fun handleNotice(msg: ParsedIrcMessage) {
        val target = msg.params.firstOrNull() ?: return
        val hm = msg.hostmask ?: return
        eventBus.emit(
            IrcEvent.Notice(
                serverId = config.serverId,
                target = target,
                senderNick = hm.nick,
                senderHost = hm.full,
                message = msg.trailing,
            )
        )
        if (isNickServSender(hm.nick)) {
            val lowerText = msg.trailing.lowercase()
            if (NICKSERV_CONFIRM_PATTERNS.any { it in lowerText }) {
                nickServConfirmed?.complete(Unit)
                return
            }
            val servicePrompt = "/msg ${effectiveNickServService().lowercase()} identify"
            if (servicePrompt in lowerText || NICKSERV_PROMPT_PATTERNS.any { it in lowerText }) {
                attemptAutoIdentify(force = true)
            }
        }
    }

    private fun handleJoin(msg: ParsedIrcMessage, sessionScope: CoroutineScope) {
        val chan = msg.params.firstOrNull() ?: return
        val hm = msg.hostmask ?: return
        val account = msg.params.getOrNull(1)?.takeIf { it != "*" }
        stateTracker.onJoin(config.serverId, chan, hm.nick, hm.user, hm.host, account)
        eventBus.emit(IrcEvent.Join(config.serverId, chan, hm.nick, hm.full, account))

        if (hm.nick.equals(currentNick, ignoreCase = true)) {
            // Sync IAL, channel modes, and IBL silently off the read loop so PING/lastActivityMs are never blocked
            launchSessionTask(sessionScope) {
                runCatching { sendRawInternal(IrcCommandBuilder.who(chan)) }
                runCatching { sendRawInternal(IrcCommandBuilder.mode(chan)) }
                runCatching { sendRawInternal(IrcCommandBuilder.mode(chan, "+b")) }
            }
        }
    }

    private fun handlePart(msg: ParsedIrcMessage) {
        val chan = msg.params.firstOrNull() ?: return
        val hm = msg.hostmask ?: return
        val reason = msg.params.getOrNull(1).orEmpty()
        stateTracker.onPartOrKick(config.serverId, chan, hm.nick, hm.nick.equals(currentNick, ignoreCase = true))
        eventBus.emit(IrcEvent.Part(config.serverId, chan, hm.nick, reason))
    }

    private fun handleQuit(msg: ParsedIrcMessage) {
        val hm = msg.hostmask ?: return
        val affectedChannels = stateTracker.onQuit(config.serverId, hm.nick)
        eventBus.emit(IrcEvent.Quit(config.serverId, hm.nick, msg.trailing, affectedChannels))
    }

    private fun handleKick(msg: ParsedIrcMessage, sessionScope: CoroutineScope) {
        val chan = msg.params.getOrNull(0) ?: return
        val target = msg.params.getOrNull(1) ?: return
        val reason = msg.params.getOrNull(2).orEmpty()
        val kicker = msg.hostmask?.nick.orEmpty()
        val isSelf = target.equals(currentNick, ignoreCase = true)
        stateTracker.onPartOrKick(config.serverId, chan, target, isSelf)
        eventBus.emit(IrcEvent.Kick(config.serverId, chan, kicker, target, reason))
        if (isSelf && config.autoRejoinOnKick) {
            // Offload auto-rejoin delay from socket read loop
            launchSessionTask(sessionScope) {
                delayFn(1_500L)
                if (!manualDisconnect) {
                    runCatching { sendRaw(IrcCommandBuilder.join(chan)) }
                }
            }
        }
    }

    private fun handleNick(msg: ParsedIrcMessage) {
        val oldNick = msg.hostmask?.nick ?: return
        val newNick = msg.params.firstOrNull() ?: return
        val isSelf = oldNick.equals(currentNick, ignoreCase = true)
        if (isSelf) {
            currentNick = newNick
            // Allow mid-session NickServ prompt to re-identify if user reclaims/switches nick
            lastAutoIdNick = null
        }
        val affectedChannels = stateTracker.onNickChange(config.serverId, oldNick, newNick, isSelf)
        eventBus.emit(IrcEvent.NickChange(config.serverId, oldNick, newNick, affectedChannels))
    }

    private fun handleMode(msg: ParsedIrcMessage) {
        val target = msg.params.getOrNull(0) ?: return
        val modes = msg.params.getOrNull(1) ?: return
        val args = if (msg.params.size > 2) msg.params.drop(2) else emptyList()
        val setter = msg.hostmask?.nick.orEmpty()
        if (target.startsWith("#") || target.startsWith("&")) {
            stateTracker.onChannelMode(config.serverId, target, modes, args, setter)
        } else if (target.equals(currentNick, ignoreCase = true)) {
            stateTracker.onUserMode(config.serverId, target, modes)
        }
        eventBus.emit(IrcEvent.ModeChange(config.serverId, target, setter, modes, args))
    }

    private fun handleTopic(msg: ParsedIrcMessage) {
        val chan = msg.params.firstOrNull() ?: return
        val setter = msg.hostmask?.nick
        stateTracker.onTopicChange(config.serverId, chan, msg.trailing)
        eventBus.emit(IrcEvent.TopicChange(config.serverId, chan, msg.trailing, setter))
    }

    private suspend fun executeAutoJoins(entries: List<AutoJoinEntry>) {
        for (entry in entries) {
            sendRaw(AutoJoinParser.toJoinCommand(entry))
        }
    }

    private fun effectiveNickServService(): String =
        config.nickServService.trim().ifBlank { "NickServ" }

    private fun isNickServSender(nick: String): Boolean {
        val configured = effectiveNickServService()
        return nick.equals(configured, ignoreCase = true) ||
            nick.equals("NickServ", ignoreCase = true) ||
            nick.equals("NS", ignoreCase = true) ||
            nick.equals("AuthServ", ignoreCase = true)
    }

    private fun resolveSaslCredentials(): Pair<String, String>? {
        if (config.autoIdentifyEnabled && config.identifyMethod == IdentifyMethod.SASL_PLAIN) {
            val password = credentialsProvider.getServerIdentifyPassword(config.serverId)
                ?.takeIf { it.isNotBlank() }
                ?: credentialsProvider.getSaslCredentials(config.network)?.second?.takeIf { it.isNotBlank() }
                ?: return null
            val account = config.identifyAccount.trim().ifBlank { currentNick }
            return account to password
        }
        if (!config.autoIdentifyEnabled) {
            return credentialsProvider.getSaslCredentials(config.network)
        }
        return null
    }

    private fun resolveNickServPassword(): String? {
        if (config.autoIdentifyEnabled) {
            if (config.identifyMethod != IdentifyMethod.NICKSERV) return null
            return credentialsProvider.getServerIdentifyPassword(config.serverId)
                ?.takeIf { it.isNotBlank() }
                ?: credentialsProvider.getNickServPassword(config.network, currentNick)
                    ?.takeIf { it.isNotBlank() }
        }
        // Backward compatibility with legacy Keystore Vault NickServ entries
        return credentialsProvider.getNickServPassword(config.network, currentNick)
            ?.takeIf { it.isNotBlank() }
    }

    private suspend fun attemptAutoIdentify(force: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!force && lastAutoIdNick.equals(currentNick, ignoreCase = true)) return false
        if (force &&
            lastAutoIdNick.equals(currentNick, ignoreCase = true) &&
            (now - lastAutoIdTimestampMs) < AUTO_ID_THROTTLE_MS
        ) {
            return false
        }

        val password = resolveNickServPassword() ?: return false
        lastAutoIdNick = currentNick
        lastAutoIdTimestampMs = now

        val service = effectiveNickServService()
        val account = config.identifyAccount.trim()
        val identifyArgs = if (account.isNotEmpty()) "IDENTIFY $account $password" else "IDENTIFY $password"
        sendRaw(IrcCommandBuilder.privMsg(service, identifyArgs), priority = true)
        return true
    }

    private suspend fun setActiveConnection(socket: Socket, channel: ByteWriteChannel) {
        writeMutex.withLock {
            activeSocket = socket
            writeChannel = channel
        }
    }

    private suspend fun clearActiveConnection(expectedSocket: Socket) {
        // Close socket outside writeMutex first so any blocked write unblocks immediately
        runCatching { expectedSocket.close() }
        writeMutex.withLock {
            if (activeSocket === expectedSocket) {
                activeSocket = null
                writeChannel = null
            }
        }
    }

    private fun closeActiveSocket() {
        val sock = activeSocket
        activeSocket = null
        writeChannel = null
        runCatching { sock?.close() }
    }
}

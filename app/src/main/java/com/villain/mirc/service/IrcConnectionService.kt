package com.villain.mirc.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.villain.mirc.MainActivity
import com.villain.mirc.R
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.AutoJoinParser
import com.villain.mirc.core.irc.client.IdentifyMethod
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.client.IrcCredentialsProvider
import com.villain.mirc.core.irc.client.IrcServerConfig
import com.villain.mirc.core.irc.dcc.DccTransferManager
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.DefenseCoordinator
import com.villain.mirc.core.storage.db.DefaultServerPresets
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.logging.BatchedMessageLogger
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.core.storage.security.CredentialVault
import com.villain.mirc.di.ApplicationScope
import com.villain.mirc.feature.chat.ChatTextHelpers
import com.villain.mirc.state.LiveBufferStore
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

@AndroidEntryPoint
class IrcConnectionService : Service() {

    @Inject lateinit var connectionManager: IrcConnectionManager
    @Inject lateinit var eventBus: IrcEventBus
    @Inject lateinit var stateTracker: IrcStateTracker
    @Inject lateinit var serverDao: ServerDao
    @Inject lateinit var credentialVault: CredentialVault
    @Inject lateinit var batchedMessageLogger: BatchedMessageLogger
    @Inject lateinit var defenseCoordinator: DefenseCoordinator
    @Inject lateinit var dccTransferManager: DccTransferManager
    @Inject lateinit var appPreferences: AppPreferences
    @Inject lateinit var liveBufferStore: LiveBufferStore
    @Inject @ApplicationScope lateinit var applicationScope: CoroutineScope

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val networkCallbackSync = Any()
    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val lastActiveNetwork = AtomicReference<Network?>(null)
    private val networkLostPending = AtomicBoolean(false)
    private val isStopping = AtomicBoolean(false)
    private val alertNotificationSeq = AtomicInteger(2000)
    internal val foregroundNotificationPosts = AtomicInteger(0)
    internal val isObservingEvents = AtomicBoolean(false)

    private val connectionLockSync = Any()
    private var connectionWakeLock: PowerManager.WakeLock? = null
    private var connectionWifiLock: WifiManager.WifiLock? = null
    private val lockedServerIds = mutableSetOf<Long>()

    @Volatile
    private var latestStartId: Int = -1

    @Volatile
    private var latestPrefs: UserPreferencesSnapshot = UserPreferencesSnapshot()

    @Volatile
    private var latestNotificationSummary: String = "Starting ViLLaiN mIRC..."

    private val credentialsProvider = object : IrcCredentialsProvider {
        override fun getSaslCredentials(network: String): Pair<String, String>? =
            credentialVault.getSaslCredentials(network)

        override fun getNickServPassword(network: String, nick: String): String? =
            credentialVault.getNickServPassword(network, nick)

        override fun getServerIdentifyPassword(serverId: Long): String? =
            credentialVault.getServerIdentifyPassword(serverId)
    }

    override fun onCreate() {
        super.onCreate()
        isStopping.set(false)
        createNotificationChannels()
        startForegroundCompat(buildNotification(latestNotificationSummary))

        serviceScope.launch {
            appPreferences.preferencesFlow.collect { latestPrefs = it }
        }

        liveBufferStore.start()
        batchedMessageLogger.start(applicationScope)
        defenseCoordinator.start(serviceScope)
        dccTransferManager.start(applicationScope)
        observeEventsForLoggingAndAlerts()
        observeStateForNotification()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        when (intent?.action) {
            null -> {
                // System restarted START_STICKY service after process death: either restore configured
                // auto-connect servers or shut down cleanly without leaving a zombie "Disconnected" notification.
                serviceScope.launch {
                    val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrDefault(latestPrefs)
                    latestPrefs = prefs
                    if (connectionManager.hasActiveClients()) return@launch

                    val restored = if (prefs.keepConnectionAlive && prefs.autoReconnectEnabled) {
                        val allServers = runCatching { serverDao.getAll() }.getOrDefault(emptyList())
                        val targets = allServers.filter { it.autoConnect }.ifEmpty {
                            if (prefs.autoConnectOnStartup) {
                                listOfNotNull(allServers.firstOrNull { it.isDefault } ?: allServers.firstOrNull())
                            } else {
                                emptyList()
                            }
                        }
                        if (targets.isNotEmpty()) {
                            isStopping.set(false)
                            for (entity in targets) {
                                connectServerEntity(entity, prefs)
                            }
                            true
                        } else {
                            false
                        }
                    } else {
                        false
                    }

                    if (!restored) {
                        Log.i(TAG, "START_STICKY restart with null intent and no auto-connect targets; stopping cleanly.")
                        stopForegroundAndSelfIfIdle(startId)
                    }
                }
            }
            ACTION_CONNECT -> {
                if (isStopping.getAndSet(false)) {
                    startForegroundCompat(buildNotification(latestNotificationSummary))
                }
                val serverId = intent.getLongExtra(EXTRA_SERVER_ID, -1L)
                if (serverId > 0L) {
                    acquireConnectionLocksForServer(serverId)
                    serviceScope.launch {
                        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrDefault(latestPrefs)
                        latestPrefs = prefs
                        val entity = serverDao.getAll().firstOrNull { it.id == serverId }
                        if (entity != null) {
                            connectServerEntity(entity, prefs)
                        } else {
                            releaseConnectionLocksForServer(serverId)
                            stopForegroundAndSelfIfIdle(startId)
                        }
                    }
                } else {
                    serviceScope.launch {
                        stopForegroundAndSelfIfIdle(startId)
                    }
                }
            }
            ACTION_DISCONNECT -> {
                val serverId = intent.getLongExtra(EXTRA_SERVER_ID, -1L)
                serviceScope.launch {
                    val quitMsg = latestPrefs.quitMessage.ifBlank { UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE }
                    if (serverId > 0L) {
                        connectionManager.disconnect(serverId, quitMsg)
                        releaseConnectionLocksForServer(serverId)
                    } else {
                        connectionManager.disconnectAll(quitMsg)
                        releaseAllConnectionLocks()
                    }
                    stopForegroundAndSelfIfIdle(startId)
                }
            }
            ACTION_RECONNECT_ALL -> {
                if (isStopping.getAndSet(false)) {
                    startForegroundCompat(buildNotification(latestNotificationSummary))
                }
                if (connectionManager.hasActiveClients()) {
                    connectionManager.onNetworkChanged()
                } else {
                    serviceScope.launch {
                        stopForegroundAndSelfIfIdle(startId)
                    }
                }
            }
            ACTION_SHUTDOWN -> {
                isStopping.set(true)
                isObservingEvents.set(false)
                serviceScope.launch {
                    val quitMsg = latestPrefs.quitMessage.ifBlank { UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE }
                    withTimeoutOrNull(DESTROY_DISCONNECT_TIMEOUT_MS.milliseconds) {
                        runCatching { connectionManager.disconnectAll(quitMsg) }
                    }
                    runCatching { batchedMessageLogger.flushNow() }
                    unregisterNetworkCallback()
                    releaseAllConnectionLocks()
                    runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                    runCatching { NotificationManagerCompat.from(this@IrcConnectionService).cancelAll() }
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
        return if (latestPrefs.keepConnectionAlive) START_STICKY else START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopping.set(true)
        isObservingEvents.set(false)
        unregisterNetworkCallback()
        releaseAllConnectionLocks()
        defenseCoordinator.stop()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { NotificationManagerCompat.from(this).cancelAll() }
        val quitMsg = latestPrefs.quitMessage.ifBlank { UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE }
        // Send QUIT / disconnectAll cleanly while sockets are still active, with a brief bounded timeout
        // before cancelling serviceScope. Do NOT stop @ApplicationScope singletons (dccTransferManager,
        // batchedMessageLogger, liveBufferStore) since they outlive service restarts; flush logs asynchronously.
        runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(DESTROY_DISCONNECT_TIMEOUT_MS.milliseconds) {
                runCatching { connectionManager.disconnectAll(quitMsg) }
            }
        }
        applicationScope.launch {
            runCatching { batchedMessageLogger.flushNow() }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private suspend fun connectServerEntity(entity: ServerEntity, prefs: UserPreferencesSnapshot) {
        val networkKeyPrefix = "${entity.network.trim().lowercase()}|"
        val configuredAutoJoin = AutoJoinParser.parseEntries(entity.autoJoinChannels)
        val bookmarkedAutoJoin = prefs.bookmarkedChannels
            .asSequence()
            .filter { it.startsWith(networkKeyPrefix) }
            .filterNot { it in prefs.blacklistedChannels }
            .map { it.substringAfter('|') }
            .filter { it.startsWith("#") || it.startsWith("&") }
            .toList()
        val mergedAutoJoin = AutoJoinParser.parseEntries(
            configuredAutoJoin.map { it.toDisplayString() } + bookmarkedAutoJoin
        )
            .filterNot { entry ->
                UserPreferencesSnapshot.channelKey(entity.network, entry.channel) in prefs.blacklistedChannels
            }
            .map { it.toDisplayString() }

        val resolvedFallbackPorts = entity.resolvedFallbackPorts().let { ports ->
            if (entity.host.equals(DefaultServerPresets.BDCHAT_HOST, ignoreCase = true) && ports.size <= 1) {
                (ports + DefaultServerPresets.BDCHAT_FALLBACK_PORTS).distinct()
            } else {
                ports
            }
        }

        val config = IrcServerConfig(
            serverId = entity.id,
            name = entity.name,
            network = entity.network,
            host = entity.host,
            port = entity.port,
            useTls = entity.useTls,
            nick = entity.nick.ifBlank { prefs.defaultNick },
            altNick = entity.altNick.ifBlank { prefs.defaultAltNick },
            ident = entity.ident.ifBlank { prefs.defaultIdent },
            realName = entity.realName.ifBlank { prefs.defaultRealName },
            fallbackPorts = resolvedFallbackPorts,
            autoJoinChannels = mergedAutoJoin,
            autoIdentifyEnabled = entity.autoIdentifyEnabled,
            identifyMethod = IdentifyMethod.fromStoredName(entity.identifyMethod),
            identifyAccount = entity.identifyAccount,
            nickServService = entity.nickServService.ifBlank { "NickServ" },
            identifyDelayMs = entity.identifyDelayMs.coerceIn(0L, 10_000L),
            autoReconnect = prefs.autoReconnectEnabled,
            reconnectInitialDelayMs = prefs.autoReconnectDelaySec * 1_000L,
            lagPingIntervalMs = prefs.lagPingIntervalSec * 1_000L,
            autoRejoinOnKick = prefs.autoRejoinOnKick,
            ctcpVersionReply = prefs.ctcpVersionReply,
            quitMessage = prefs.quitMessage,
        )
        acquireConnectionLocksForServer(entity.id)
        connectionManager.connect(serviceScope, config, credentialsProvider)
    }

    private suspend fun stopForegroundAndSelfIfIdle(startId: Int) {
        if (connectionManager.hasActiveClients() || startId != latestStartId) return
        batchedMessageLogger.flushNow()
        // Re-check after suspending flush so a concurrent ACTION_CONNECT start intent is never killed mid-flight.
        if (connectionManager.hasActiveClients() || startId != latestStartId) return
        isStopping.set(true)
        unregisterNetworkCallback()
        releaseAllConnectionLocks()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        stopSelf(startId)
    }

    private fun observeEventsForLoggingAndAlerts() {
        serviceScope.launch {
            eventBus.events
                .onSubscription { isObservingEvents.set(true) }
                .collect { event ->
                val prefs = latestPrefs
                when (event) {
                    is IrcEvent.Connecting -> {
                        Log.i(
                            TAG,
                            "Connecting server=${event.serverId} host=${event.host}:${event.port} tls=${event.useTls}",
                        )
                        acquireConnectionLocksForServer(event.serverId)
                    }
                    is IrcEvent.Connected -> {
                        Log.i(TAG, "TCP/TLS connected server=${event.serverId} (${event.serverName})")
                        acquireConnectionLocksForServer(event.serverId)
                    }
                    is IrcEvent.Registered -> {
                        Log.i(
                            TAG,
                            "IRC registered server=${event.serverId} network=${event.networkName} nick=${event.currentNick}",
                        )
                        acquireConnectionLocksForServer(event.serverId)
                    }
                    is IrcEvent.Disconnected -> {
                        Log.w(
                            TAG,
                            "Disconnected server=${event.serverId} reason=${event.reason} willReconnect=${event.willReconnect}",
                        )
                        if (!event.willReconnect) {
                            releaseConnectionLocksForServer(event.serverId)
                        }
                    }
                    is IrcEvent.SystemNotice -> Log.i(TAG, "SystemNotice server=${event.serverId}: ${event.text}")
                    is IrcEvent.PrivMsg -> maybePostAlertNotification(event, prefs)
                    else -> Unit
                }

                if (!prefs.loggingEnabled) return@collect

                val entity = when (event) {
                    is IrcEvent.PrivMsg -> {
                        val isChan = event.target.startsWith("#") || event.target.startsWith("&")
                        ChatMessageEntity(
                            serverId = event.serverId,
                            bufferName = if (isChan) event.target else event.senderNick,
                            senderNick = event.senderNick,
                            senderHost = event.senderHost,
                            content = event.message,
                            messageType = if (event.isAction) "ACTION" else "PRIVMSG",
                            timestampMillis = event.timestampMillis,
                        )
                    }
                    is IrcEvent.Notice -> ChatMessageEntity(
                        serverId = event.serverId,
                        bufferName = event.target,
                        senderNick = event.senderNick,
                        senderHost = event.senderHost,
                        content = event.message,
                        messageType = "NOTICE",
                        timestampMillis = event.timestampMillis,
                    )
                    is IrcEvent.Join -> ChatMessageEntity(
                        serverId = event.serverId,
                        bufferName = event.channel,
                        senderNick = event.nick,
                        senderHost = event.host,
                        content = "*** ${event.nick} joined ${event.channel}",
                        messageType = "JOIN",
                        timestampMillis = event.timestampMillis,
                    )
                    is IrcEvent.Part -> ChatMessageEntity(
                        serverId = event.serverId,
                        bufferName = event.channel,
                        senderNick = event.nick,
                        content = "*** ${event.nick} left ${event.channel} (${event.reason})",
                        messageType = "PART",
                        timestampMillis = event.timestampMillis,
                    )
                    is IrcEvent.Kick -> ChatMessageEntity(
                        serverId = event.serverId,
                        bufferName = event.channel,
                        senderNick = event.kickerNick,
                        content = "*** ${event.targetNick} kicked by ${event.kickerNick} (${event.reason})",
                        messageType = "KICK",
                        timestampMillis = event.timestampMillis,
                    )
                    else -> null
                }
                if (entity != null) {
                    batchedMessageLogger.enqueue(entity)
                }
            }
        }
    }

    private fun maybePostAlertNotification(event: IrcEvent.PrivMsg, prefs: UserPreferencesSnapshot) {
        if (isStopping.get()) return
        if (!prefs.notificationsEnabled || prefs.doNotDisturb) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val myNick = stateTracker.servers.value[event.serverId]?.currentNick?.ifBlank { null }
            ?: prefs.defaultNick
        if (event.senderNick.equals(myNick, ignoreCase = true)) return

        val isChannel = event.target.startsWith("#") || event.target.startsWith("&")
        val plainText = MircFormatter.stripFormatting(event.message)
        val isMention = ChatTextHelpers.isHighlighted(
            content = plainText,
            senderNick = event.senderNick,
            currentNick = myNick,
            highlightWords = prefs.highlightWords,
        )

        val shouldNotify = when {
            !isChannel -> prefs.notifyOnPrivateMessages
            isMention -> prefs.notifyOnMentions
            else -> prefs.notifyOnAllMessages
        }
        if (!shouldNotify) return

        val targetBuffer = if (isChannel) event.target else event.senderNick
        val title = if (isChannel) {
            "${event.senderNick} in ${event.target}"
        } else {
            "PM from ${event.senderNick}"
        }
        val notifId = alertNotificationSeq.incrementAndGet()
        val openBufferIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_BUFFER
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_SERVER_ID, event.serverId)
            putExtra(EXTRA_TARGET_BUFFER, targetBuffer)
        }
        val openIntent = PendingIntent.getActivity(
            this,
            notifId,
            openBufferIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val alert = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_villain)
            .setContentTitle(title)
            .setContentText(plainText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(plainText))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        val nm = getSystemService(NotificationManager::class.java)
        runCatching { nm.notify(notifId, alert) }
    }

    private data class NotificationStatusModel(
        val activeNetworkCount: Int,
        val summary: String,
    )

    private fun observeStateForNotification() {
        serviceScope.launch {
            stateTracker.servers
                .map { map ->
                    val registered = map.values.filter { it.status == ConnectionStatus.REGISTERED }
                    val connecting = map.values.filter {
                        it.status == ConnectionStatus.CONNECTING || it.status == ConnectionStatus.CONNECTED
                    }
                    val summary = when {
                        registered.isNotEmpty() -> {
                            val first = registered.first()
                            val extraCount = registered.size - 1
                            val extraSuffix = if (extraCount > 0) " (+$extraCount)" else ""
                            val lagText = first.lagMs?.let { " • ${it}ms" }.orEmpty()
                            "Connected: ${first.networkName} (${first.currentNick})$extraSuffix$lagText"
                        }
                        connecting.isNotEmpty() -> "Connecting to ${connecting.first().networkName}..."
                        else -> "Disconnected"
                    }
                    NotificationStatusModel(
                        activeNetworkCount = registered.size,
                        summary = summary,
                    )
                }
                .distinctUntilChanged()
                .collect { model ->
                    if (isStopping.get()) return@collect
                    latestNotificationSummary = model.summary
                    val nm = getSystemService(NotificationManager::class.java)
                    foregroundNotificationPosts.incrementAndGet()
                    runCatching { nm.notify(NOTIFICATION_ID, buildNotification(model.summary)) }
                }
        }
    }

    private fun ensureNetworkCallbackRegistered() {
        synchronized(networkCallbackSync) {
            if (networkCallback != null) return
            val cm = getSystemService(ConnectivityManager::class.java) ?: return
            connectivityManager = cm
            networkLostPending.set(false)
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val wasLost = networkLostPending.getAndSet(false)
                    val previous = lastActiveNetwork.getAndSet(network)
                    val networkChanged = wasLost || (previous != null && previous != network)
                    if (!networkChanged) return
                    if (!latestPrefs.reconnectOnNetworkHandoff) return
                    if (!connectionManager.hasActiveClients()) return
                    // Default network handoff or post-loss recovery (e.g., Wi-Fi <-> mobile data)
                    Log.i(
                        TAG,
                        "Network handoff/recovery ($previous -> $network, wasLost=$wasLost); forcing IRC reconnect",
                    )
                    connectionManager.forceReconnectNow()
                }

                override fun onLost(network: Network) {
                    if (!connectionManager.hasActiveClients()) return
                    networkLostPending.set(true)
                    Log.w(TAG, "Active network lost ($network); awaiting network recovery for immediate IRC reconnect")
                }
            }
            networkCallback = cb
            runCatching { cm.registerDefaultNetworkCallback(cb) }
        }
    }

    private fun unregisterNetworkCallback() {
        synchronized(networkCallbackSync) {
            val cm = connectivityManager
            val cb = networkCallback
            if (cm != null && cb != null) {
                runCatching { cm.unregisterNetworkCallback(cb) }
            }
            networkCallback = null
            lastActiveNetwork.set(null)
            networkLostPending.set(false)
        }
    }

    internal fun getNetworkCallbackForTest(): ConnectivityManager.NetworkCallback? =
        synchronized(networkCallbackSync) { networkCallback }

    /**
     * Acquires reference-counted CPU partial wake lock and high-performance/low-latency Wi-Fi lock
     * once per active server so OS Doze and background app switching never stall socket PING/PONG
     * heartbeats or auto-reconnect backoff timers.
     */
    @SuppressLint("WakelockTimeout")
    private fun acquireConnectionLocksForServer(serverId: Long) {
        if (serverId <= 0L) return
        ensureNetworkCallbackRegistered()
        synchronized(connectionLockSync) {
            if (!lockedServerIds.add(serverId)) return
            val wl = connectionWakeLock ?: run {
                val pm = getSystemService(PowerManager::class.java)
                pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ViLLaiNmIRC::BackgroundConnection")?.apply {
                    setReferenceCounted(true)
                }.also { connectionWakeLock = it }
            }
            runCatching { wl?.acquire() }

            val wifiLock = connectionWifiLock ?: run {
                val wm = applicationContext.getSystemService(WifiManager::class.java)
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wm?.createWifiLock(mode, "ViLLaiNmIRC::BackgroundWifi")?.apply {
                    setReferenceCounted(true)
                }.also { connectionWifiLock = it }
            }
            runCatching { wifiLock?.acquire() }
        }
    }

    private fun releaseConnectionLocksForServer(serverId: Long) {
        if (serverId <= 0L) return
        val noActiveLockedServers: Boolean
        synchronized(connectionLockSync) {
            if (!lockedServerIds.remove(serverId)) return
            connectionWakeLock?.let { wl ->
                if (wl.isHeld) runCatching { wl.release() }
            }
            connectionWifiLock?.let { wfl ->
                if (wfl.isHeld) runCatching { wfl.release() }
            }
            noActiveLockedServers = lockedServerIds.isEmpty()
        }
        if (noActiveLockedServers && !connectionManager.hasActiveClients()) {
            unregisterNetworkCallback()
        }
    }

    private fun releaseAllConnectionLocks() {
        synchronized(connectionLockSync) {
            val count = lockedServerIds.size
            lockedServerIds.clear()
            repeat(count) {
                connectionWakeLock?.let { wl ->
                    if (wl.isHeld) runCatching { wl.release() }
                }
                connectionWifiLock?.let { wfl ->
                    if (wfl.isHeld) runCatching { wfl.release() }
                }
            }
            while (connectionWakeLock?.isHeld == true) {
                if (runCatching { connectionWakeLock?.release() }.isFailure) break
            }
            while (connectionWifiLock?.isHeld == true) {
                if (runCatching { connectionWifiLock?.release() }.isFailure) break
            }
        }
    }

    internal fun isConnectionWakeLockHeld(): Boolean =
        synchronized(connectionLockSync) { connectionWakeLock?.isHeld == true }

    internal fun isConnectionWifiLockHeld(): Boolean =
        synchronized(connectionLockSync) { connectionWifiLock?.isHeld == true }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        val serviceChannel = NotificationChannel(
            CHANNEL_ID,
            "IRC Background Connection",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Keeps persistent IRC TCP/TLS sockets alive under Android Doze mode."
        }
        val alertChannel = NotificationChannel(
            ALERT_CHANNEL_ID,
            "IRC Mentions & Private Messages",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts for nickname mentions, custom highlight words, and private messages."
        }
        nm.createNotificationChannel(serviceChannel)
        nm.createNotificationChannel(alertChannel)
    }

    private fun buildNotification(statusText: String): Notification {
        val openActivityIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            openActivityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val reconnectIntent = PendingIntent.getForegroundService(
            this,
            1,
            Intent(this, IrcConnectionService::class.java).setAction(ACTION_RECONNECT_ALL),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, IrcConnectionService::class.java).setAction(ACTION_DISCONNECT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_villain)
            .setContentTitle("ViLLaiN mIRC")
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openIntent)
            .addAction(0, "Reconnect", reconnectIntent)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    companion object {
        private const val TAG = "IrcConnectionService"
        private const val CHANNEL_ID = "irc_connection_channel"
        private const val ALERT_CHANNEL_ID = "irc_alerts_channel"
        private const val NOTIFICATION_ID = 1001
        private const val DESTROY_DISCONNECT_TIMEOUT_MS = 1_000L
        const val ACTION_CONNECT = "com.villain.mirc.action.CONNECT"
        const val ACTION_DISCONNECT = "com.villain.mirc.action.DISCONNECT"
        const val ACTION_RECONNECT_ALL = "com.villain.mirc.action.RECONNECT_ALL"
        const val ACTION_SHUTDOWN = "com.villain.mirc.action.SHUTDOWN"
        const val ACTION_OPEN_BUFFER = "com.villain.mirc.action.OPEN_BUFFER"
        const val EXTRA_SERVER_ID = "extra_server_id"
        const val EXTRA_TARGET_BUFFER = "extra_target_buffer"

        fun startConnect(context: Context, serverId: Long) {
            val intent = Intent(context, IrcConnectionService::class.java).apply {
                action = ACTION_CONNECT
                putExtra(EXTRA_SERVER_ID, serverId)
            }
            context.startForegroundService(intent)
        }

        fun startDisconnect(context: Context, serverId: Long = -1L) {
            val intent = Intent(context, IrcConnectionService::class.java).apply {
                action = ACTION_DISCONNECT
                putExtra(EXTRA_SERVER_ID, serverId)
            }
            runCatching { context.startService(intent) }
        }

        fun stopNow(context: Context) {
            runCatching { NotificationManagerCompat.from(context).cancelAll() }
            runCatching {
                context.stopService(Intent(context, IrcConnectionService::class.java))
            }
            runCatching { NotificationManagerCompat.from(context).cancelAll() }
        }
    }
}

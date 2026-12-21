package com.villain.mirc.state

import com.villain.mirc.BufferKey
import com.villain.mirc.BufferStateCoordinator
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.dcc.DccExtensionBlocklist
import com.villain.mirc.core.irc.dcc.DccProtocol
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.msl.MslScriptEngine
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.logging.BatchedMessageLogger
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.di.ApplicationScope
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChatLineItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Application-scoped singleton repository owning live in-memory IRC buffer tabs, active buffer
 * selections, unread counters, and message feeds. Because it outlives Activity and ViewModel
 * lifecycles and collects [IrcEventBus] on [applicationScope], incoming channel and PM messages
 * continue accumulating while the app is backgrounded or when the UI recreates.
 */
@Singleton
class LiveBufferStore @Inject constructor(
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val appPreferences: AppPreferences,
    private val serverDao: ServerDao,
    internal val chatMessageDao: ChatMessageDao,
    private val batchedMessageLogger: BatchedMessageLogger,
    private val ircStateTracker: IrcStateTracker,
    private val ircEventBus: IrcEventBus,
    private val mslScriptEngine: MslScriptEngine,
) {
    internal val coordinator = BufferStateCoordinator()

    private val started = AtomicBoolean(false)
    private val startupAutoConnectClaimed = AtomicBoolean(false)

    private val latestPrefs = MutableStateFlow(UserPreferencesSnapshot())
    private val latestServers = MutableStateFlow<List<ServerEntity>>(emptyList())

    private val _selectedServerId = MutableStateFlow(-1L)
    val selectedServerId: StateFlow<Long> = _selectedServerId.asStateFlow()

    private val _isAway = MutableStateFlow(false)
    val isAway: StateFlow<Boolean> = _isAway.asStateFlow()

    val buffersByServer: StateFlow<Map<Long, List<BufferTabItem>>> get() = coordinator.buffersByServer
    val activeBufferByServer: StateFlow<Map<Long, String>> get() = coordinator.activeBufferByServer
    val messagesByServerAndBuffer: StateFlow<Map<Long, Map<String, List<ChatLineItem>>>>
        get() = coordinator.messagesByServerAndBuffer
    val unreadCounts: StateFlow<Map<BufferKey, Int>> get() = coordinator.unreadCounts

    fun start() {
        if (!started.compareAndSet(false, true)) return

        applicationScope.launch {
            appPreferences.preferencesFlow.collect { latestPrefs.value = it }
        }
        applicationScope.launch {
            serverDao.observeAll().collect { list ->
                latestServers.value = list
                if (list.isNotEmpty() && list.none { it.id == _selectedServerId.value }) {
                    _selectedServerId.value = list.firstOrNull { it.isDefault }?.id ?: list.first().id
                }
            }
        }
        applicationScope.launch {
            ircEventBus.events.collect { event ->
                handleIrcEvent(event)
            }
        }
    }

    /**
     * Ensures startup auto-connect runs at most once per process lifetime so Activity/ViewModel
     * recreation never overwrites the selected server or restarts already-managed connections.
     */
    fun claimStartupAutoConnect(): Boolean = startupAutoConnectClaimed.compareAndSet(false, true)

    fun setAway(away: Boolean) {
        _isAway.value = away
    }

    fun selectServer(serverId: Long) {
        if (serverId > 0L) {
            _selectedServerId.value = serverId
        }
    }

    fun activeServerId(): Long = _selectedServerId.value.takeIf { it > 0L }
        ?: latestServers.value.firstOrNull { it.isDefault }?.id
        ?: latestServers.value.firstOrNull()?.id
        ?: 1L

    fun activeBufferFor(serverId: Long): String = coordinator.activeBufferFor(serverId)

    fun tabsFor(serverId: Long): List<BufferTabItem> = coordinator.tabsFor(serverId)

    fun messagesFor(serverId: Long, bufferName: String): List<ChatLineItem> =
        coordinator.messagesFor(serverId, bufferName)

    fun resolveCanonicalName(serverId: Long, name: String): String =
        coordinator.resolveCanonicalName(serverId, name)

    fun ensureBuffer(serverId: Long, name: String): String =
        coordinator.ensureBuffer(serverId, name)

    /**
     * Selects [name] on [serverId] without clearing or resetting any other buffers.
     * Backfills persisted Room logs strictly for PM/query buffers so PM history survives quits
     * and restarts while channels stay fresh on quit/part/rejoin and preserve live in-memory
     * messages during an active session.
     */
    fun selectBuffer(serverId: Long, name: String, forceRoomBackfill: Boolean = true): String {
        val canonical = coordinator.selectBuffer(serverId, name)
        if (BufferKey.isPm(canonical) &&
            !coordinator.isExplicitlyCleared(serverId, canonical) &&
            (forceRoomBackfill || coordinator.shouldHydratePm(serverId, canonical))
        ) {
            hydrateBufferFromRoom(serverId, canonical)
        }
        return canonical
    }

    /**
     * Routes a notification tap (e.g. PM or channel mention from Android notification shade)
     * directly to [targetBuffer] on [serverId] while keeping all other channels/PMs intact.
     */
    fun openBufferFromNotification(serverId: Long, targetBuffer: String) {
        if (serverId > 0L) {
            _selectedServerId.value = serverId
        }
        val resolvedServerId = if (serverId > 0L) serverId else activeServerId()
        if (resolvedServerId > 0L && targetBuffer.isNotBlank()) {
            selectBuffer(resolvedServerId, targetBuffer, forceRoomBackfill = true)
        }
    }

    /**
     * Called when the app returns to the foreground so an active PM buffer catches up with any
     * persisted Room logs without overwriting live lines. Channel buffers rely strictly on live
     * in-memory state in [LiveBufferStore] and never backfill old Room logs.
     */
    fun hydrateActiveBufferIfNeeded() {
        val sid = activeServerId()
        val buf = coordinator.activeBufferFor(sid)
        if (sid > 0L && BufferKey.isPm(buf) && !coordinator.isExplicitlyCleared(sid, buf)) {
            hydrateBufferFromRoom(sid, buf)
        }
    }

    fun hydrateBufferFromRoom(serverId: Long, bufferName: String) {
        if (!BufferKey.isPm(bufferName) || coordinator.isExplicitlyCleared(serverId, bufferName)) return
        applicationScope.launch {
            hydrateBufferFromRoomSuspend(serverId, bufferName)
        }
    }

    suspend fun hydrateBufferFromRoomSuspend(serverId: Long, bufferName: String) {
        if (!BufferKey.isPm(bufferName) || coordinator.isExplicitlyCleared(serverId, bufferName)) return
        val canonical = coordinator.resolveCanonicalName(serverId, bufferName)
        if (!BufferKey.isPm(canonical)) return
        val maxLines = latestPrefs.value.maxScrollbackLines.coerceIn(100, 5000)
        runCatching { batchedMessageLogger.flushNow() }
        val persisted = withContext(Dispatchers.IO) {
            runCatching {
                chatMessageDao.getRecentForBuffer(serverId, canonical, maxLines)
            }.getOrDefault(emptyList())
        }
        coordinator.mergePersistedHistory(
            serverId = serverId,
            bufferName = canonical,
            persistedNewestFirst = persisted,
            maxLines = maxLines,
        )
    }

    fun appendLine(
        serverId: Long,
        bufferName: String,
        sender: String,
        content: String,
        type: String,
        ts: Long = System.currentTimeMillis(),
    ) {
        coordinator.appendLine(
            serverId = serverId,
            bufferName = bufferName,
            sender = sender,
            content = content,
            type = type,
            ts = ts,
            maxLines = latestPrefs.value.maxScrollbackLines,
        )
    }

    fun closePmBuffer(serverId: Long, nick: String) = coordinator.closePmBuffer(serverId, nick)

    fun removeBuffer(serverId: Long, name: String) = coordinator.removeBuffer(serverId, name)

    fun clearBufferLogs(serverId: Long, bufferName: String) =
        coordinator.clearBufferLogs(serverId, bufferName)

    fun clearAllMessages() = coordinator.clearAllMessages()

    fun closeQueryBuffers(serverId: Long) = coordinator.closeQueryBuffers(serverId)

    fun onDisconnected(serverId: Long, willReconnect: Boolean, userInitiated: Boolean) =
        coordinator.onDisconnected(serverId, willReconnect, userInitiated)

    fun resetForAppExit() {
        coordinator.clearAllBuffersOnExit()
        startupAutoConnectClaimed.set(false)
    }

    fun targetBufferFor(serverId: Long): String = coordinator.activeBufferFor(serverId)

    internal fun handleIrcEvent(event: IrcEvent) {
        applicationScope.launch(Dispatchers.Default) {
            mslScriptEngine.dispatchIrcEvent(event)
        }
        val prefs = latestPrefs.value
        val sid = event.serverId
        when (event) {
            is IrcEvent.RawLine -> {
                if (prefs.showRawCommands) {
                    val arrow = if (event.direction == IrcEvent.RawLine.Direction.IN) "<<" else ">>"
                    appendLine(
                        serverId = sid,
                        bufferName = targetBufferFor(sid),
                        sender = "RAW",
                        content = "$arrow ${event.line}",
                        type = "NOTICE",
                        ts = event.timestampMillis,
                    )
                }
            }
            is IrcEvent.PrivMsg -> {
                val isChan = BufferKey.isChannel(event.target)
                if (isChan) {
                    val chanKey = UserPreferencesSnapshot.channelKey(networkNameFor(sid), event.target)
                    if (chanKey in prefs.blacklistedChannels) return
                }
                val myNick = ircStateTracker.servers.value[sid]?.currentNick?.ifBlank { null }
                    ?: prefs.defaultNick
                coordinator.onIncomingPrivMsg(
                    serverId = sid,
                    target = event.target,
                    senderNick = event.senderNick,
                    message = event.message,
                    isAction = event.isAction,
                    timestampMillis = event.timestampMillis,
                    currentNick = myNick,
                    maxLines = prefs.maxScrollbackLines,
                )
            }
            is IrcEvent.Notice -> {
                val targetBuf = when {
                    BufferKey.isChannel(event.target) -> event.target
                    coordinator.hasOpenBuffer(sid, event.senderNick) && BufferKey.isPm(event.senderNick) ->
                        coordinator.resolveCanonicalName(sid, event.senderNick)
                    BufferKey.isPm(targetBufferFor(sid)) -> BufferKey.STATUS_BUFFER
                    else -> targetBufferFor(sid)
                }
                appendLine(
                    serverId = sid,
                    bufferName = targetBuf,
                    sender = event.senderNick,
                    content = "-${event.senderNick}- ${event.message}",
                    type = "NOTICE",
                    ts = event.timestampMillis,
                )
            }
            is IrcEvent.Connecting -> {
                appendLine(
                    serverId = sid,
                    bufferName = targetBufferFor(sid),
                    sender = "SERVER",
                    content = "*** Connecting to ${event.host}:${event.port}${if (event.useTls) " (TLS)" else ""}...",
                    type = "NOTICE",
                    ts = event.timestampMillis,
                )
            }
            is IrcEvent.SystemNotice -> {
                appendLine(
                    serverId = sid,
                    bufferName = targetBufferFor(sid),
                    sender = "SERVER",
                    content = event.text,
                    type = "NOTICE",
                    ts = event.timestampMillis,
                )
            }
            is IrcEvent.Registered -> {
                appendLine(
                    serverId = sid,
                    bufferName = targetBufferFor(sid),
                    sender = "SERVER",
                    content = "*** Connected to ${event.networkName} as ${event.currentNick}",
                    type = "NOTICE",
                    ts = event.timestampMillis,
                )
            }
            is IrcEvent.Disconnected -> {
                coordinator.onDisconnected(
                    serverId = sid,
                    willReconnect = event.willReconnect,
                    userInitiated = event.userInitiated,
                )
                appendLine(
                    serverId = sid,
                    bufferName = targetBufferFor(sid),
                    sender = "SERVER",
                    content = "*** Disconnected (${event.reason})",
                    type = "NOTICE",
                    ts = event.timestampMillis,
                )
            }
            is IrcEvent.Join -> {
                if (!BufferKey.isChannel(event.channel)) return
                val myNick = ircStateTracker.servers.value[sid]?.currentNick?.ifBlank { null }
                    ?: prefs.defaultNick
                val isSelf = event.nick.equals(myNick, ignoreCase = true)
                coordinator.ensureBuffer(sid, event.channel)
                if (isSelf) {
                    if (coordinator.activeBufferFor(sid).isBlank()) {
                        selectBuffer(sid, event.channel, forceRoomBackfill = false)
                    }
                }
                if (!prefs.hideJoinMessages) {
                    appendLine(
                        serverId = sid,
                        bufferName = event.channel,
                        sender = event.nick,
                        content = "*** ${event.nick} joined ${event.channel}",
                        type = "JOIN",
                        ts = event.timestampMillis,
                    )
                }
            }
            is IrcEvent.Part -> {
                if (!BufferKey.isChannel(event.channel)) return
                val myNick = ircStateTracker.servers.value[sid]?.currentNick?.ifBlank { null }
                    ?: prefs.defaultNick
                if (event.nick.equals(myNick, ignoreCase = true)) {
                    coordinator.removeBuffer(sid, event.channel)
                } else if (!prefs.hidePartMessages && coordinator.hasOpenBuffer(sid, event.channel)) {
                    appendLine(
                        serverId = sid,
                        bufferName = event.channel,
                        sender = event.nick,
                        content = "*** ${event.nick} left ${event.channel} (${event.reason})",
                        type = "PART",
                        ts = event.timestampMillis,
                    )
                }
            }
            is IrcEvent.Quit -> {
                if (!prefs.hideQuitMessages) {
                    val affectedChannels = event.channels.ifEmpty {
                        ircStateTracker.channelsContainingNick(sid, event.nick)
                    }
                    coordinator.onUserQuit(
                        serverId = sid,
                        nick = event.nick,
                        reason = event.reason,
                        affectedChannels = affectedChannels,
                        timestampMillis = event.timestampMillis,
                        maxLines = prefs.maxScrollbackLines,
                    )
                }
            }
            is IrcEvent.NickChange -> {
                val myNick = ircStateTracker.servers.value[sid]?.currentNick?.ifBlank { null }
                    ?: prefs.defaultNick
                val isSelf = event.newNick.equals(myNick, ignoreCase = true) ||
                    event.oldNick.equals(myNick, ignoreCase = true)
                val affectedChannels = event.channels.ifEmpty {
                    (ircStateTracker.channelsContainingNick(sid, event.oldNick) +
                        ircStateTracker.channelsContainingNick(sid, event.newNick))
                        .distinctBy { it.lowercase() }
                }
                coordinator.onNickChanged(
                    serverId = sid,
                    oldNick = event.oldNick,
                    newNick = event.newNick,
                    affectedChannels = affectedChannels,
                    timestampMillis = event.timestampMillis,
                    isSelf = isSelf,
                    maxLines = prefs.maxScrollbackLines,
                )
            }
            is IrcEvent.ModeChange -> {
                val argSuffix = if (event.args.isNotEmpty()) " ${event.args.joinToString(" ")}" else ""
                val targetBuf = if (BufferKey.isChannel(event.target)) {
                    event.target
                } else {
                    BufferKey.STATUS_BUFFER
                }
                if (targetBuf.isEmpty() || coordinator.hasOpenBuffer(sid, targetBuf)) {
                    appendLine(
                        serverId = sid,
                        bufferName = targetBuf,
                        sender = event.setterNick,
                        content = "*** ${event.setterNick} sets mode ${event.modes}$argSuffix",
                        type = "NOTICE",
                        ts = event.timestampMillis,
                    )
                }
            }
            is IrcEvent.Kick -> {
                if (!BufferKey.isChannel(event.channel)) return
                val myNick = ircStateTracker.servers.value[sid]?.currentNick?.ifBlank { null }
                    ?: prefs.defaultNick
                if (coordinator.hasOpenBuffer(sid, event.channel)) {
                    appendLine(
                        serverId = sid,
                        bufferName = event.channel,
                        sender = event.kickerNick,
                        content = "*** ${event.targetNick} kicked by ${event.kickerNick} (${event.reason})",
                        type = "KICK",
                        ts = event.timestampMillis,
                    )
                }
                if (event.targetNick.equals(myNick, ignoreCase = true) && !prefs.autoRejoinOnKick) {
                    coordinator.removeBuffer(sid, event.channel)
                }
            }
            is IrcEvent.TopicChange -> {
                if (!BufferKey.isChannel(event.channel)) return
                coordinator.updateTopic(sid, event.channel, event.topic)
            }
            is IrcEvent.Ctcp -> {
                if (event.command.equals("DCC", ignoreCase = true)) {
                    val offer = DccProtocol.parseDccSend(event.args)
                    if (offer != null) {
                        val blocked = prefs.dccBlockDangerousExts && DccExtensionBlocklist.isBlocked(offer.safeFileName)
                        val msg = if (blocked) {
                            "*** [DCC] Blocked dangerous file offer from ${event.senderNick}: ${offer.safeFileName}"
                        } else {
                            "*** [DCC] Offer from ${event.senderNick}: ${offer.safeFileName} (${offer.fileSize} bytes) — open DCC Transfers in Settings"
                        }
                        appendLine(
                            serverId = sid,
                            bufferName = targetBufferFor(sid),
                            sender = "DCC",
                            content = msg,
                            type = "NOTICE",
                            ts = event.timestampMillis,
                        )
                    }
                }
            }
            else -> Unit
        }
    }

    private fun networkNameFor(serverId: Long): String =
        ircStateTracker.servers.value[serverId]?.networkName?.ifBlank { null }
            ?: latestServers.value.firstOrNull { it.id == serverId }?.network
            ?: "BDCHAT"
}

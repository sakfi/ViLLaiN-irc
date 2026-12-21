package com.villain.mirc.state

import android.content.Context
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import com.villain.mirc.BufferKey
import com.villain.mirc.MainViewModel
import com.villain.mirc.core.formatting.VColorsEngine
import com.villain.mirc.toVColorsConfig
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.scripting.aliases.SlashAliasEngine
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.UdsConfig
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.msl.MslMenuScope
import com.villain.mirc.core.scripting.msl.MslScriptEngine
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.logging.BatchedMessageLogger
import com.villain.mirc.core.storage.logging.SafLogExporter
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelAction
import com.villain.mirc.feature.chat.ChannelActionState
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.ScriptMenuUiItem
import com.villain.mirc.service.IrcConnectionService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Focused state holder for active server selection, IRC buffer tabs, message feeds,
 * unread counters, PM Room history backfill, channel/nick actions, log search/export,
 * and connection lifecycle actions.
 */
class ChatBufferStateHolder(
    private val scope: CoroutineScope,
    private val applicationScope: CoroutineScope,
    private val appContext: Context,
    private val appPreferences: AppPreferences,
    private val liveBufferStore: LiveBufferStore,
    private val preferencesFlow: StateFlow<UserPreferencesSnapshot>,
    private val serversFlow: StateFlow<List<ServerEntity>>,
    private val ignoresFlow: StateFlow<List<IgnoreRuleEntity>>,
    private val whitelistFlow: StateFlow<List<WhitelistEntity>>,
    private val udsConfigFlow: StateFlow<UdsConfig>,
    private val chatMessageDao: ChatMessageDao,
    private val moderationConfigDao: ModerationConfigDao,
    private val safLogExporter: SafLogExporter,
    private val batchedMessageLogger: BatchedMessageLogger,
    private val ircConnectionManager: IrcConnectionManager,
    private val ircStateTracker: IrcStateTracker,
    private val slashAliasEngine: SlashAliasEngine,
    private val automationModules: AutomationModules,
    private val banManager: UltimateBanManager,
    private val mslScriptEngine: MslScriptEngine,
) {
    private var searchLogsJob: Job? = null
    private var nicklistAutoCloseJob: Job? = null

    val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>> = ircStateTracker.servers

    val selectedServerId: StateFlow<Long> = liveBufferStore.selectedServerId

    val isAway: StateFlow<Boolean> = liveBufferStore.isAway

    val unreadCounts: StateFlow<Map<BufferKey, Int>> = liveBufferStore.unreadCounts

    val activeBuffer: StateFlow<String> = combine(
        liveBufferStore.selectedServerId,
        liveBufferStore.activeBufferByServer,
    ) { srvId, activeMap ->
        activeMap[srvId].orEmpty()
    }.stateIn(
        scope,
        SharingStarted.WhileSubscribed(5_000),
        liveBufferStore.activeBufferFor(liveBufferStore.selectedServerId.value),
    )

    val buffers: StateFlow<List<BufferTabItem>> = combine(
        liveBufferStore.selectedServerId,
        liveBufferStore.buffersByServer,
        liveBufferStore.unreadCounts,
        preferencesFlow,
    ) { srvId, map, unreads, prefs ->
        val list = map[srvId].orEmpty().map { tab ->
            val unread = unreads[BufferKey.of(srvId, tab.name)] ?: tab.unreadCount
            if (tab.unreadCount == unread) tab else tab.copy(unreadCount = unread)
        }
        if (prefs.tabSortAlphabetical) list.sortedBy { it.name.lowercase() } else list
    }.stateIn(
        scope,
        SharingStarted.WhileSubscribed(5_000),
        liveBufferStore.tabsFor(liveBufferStore.selectedServerId.value),
    )

    val messagesByBuffer: StateFlow<Map<String, List<ChatLineItem>>> = combine(
        liveBufferStore.selectedServerId,
        liveBufferStore.messagesByServerAndBuffer,
    ) { srvId, map ->
        map[srvId].orEmpty()
    }.stateIn(
        scope,
        SharingStarted.WhileSubscribed(5_000),
        liveBufferStore.messagesByServerAndBuffer.value[liveBufferStore.selectedServerId.value].orEmpty(),
    )

    private val _isNicklistOpen = MutableStateFlow(false)
    val isNicklistOpen: StateFlow<Boolean> = _isNicklistOpen.asStateFlow()

    private val _searchResults = MutableStateFlow<List<ChatLineItem>>(emptyList())
    val searchResults: StateFlow<List<ChatLineItem>> = _searchResults.asStateFlow()

    private val _exportStatus = MutableStateFlow<String?>(null)
    val exportStatus: StateFlow<String?> = _exportStatus.asStateFlow()

    fun setNicklistOpen(open: Boolean) {
        _isNicklistOpen.value = open
    }

    fun toggleNicklist() {
        _isNicklistOpen.value = !_isNicklistOpen.value
    }

    fun start() {
        liveBufferStore.start()
        if (nicklistAutoCloseJob?.isActive != true) {
            nicklistAutoCloseJob = scope.launch {
                combine(
                    liveBufferStore.selectedServerId,
                    liveBufferStore.activeBufferByServer,
                ) { srvId, activeMap ->
                    activeMap[srvId].orEmpty()
                }
                    .distinctUntilChanged()
                    .drop(1)
                    .collect { nextBuffer ->
                        if (!BufferKey.isChannel(nextBuffer) && _isNicklistOpen.value) {
                            _isNicklistOpen.value = false
                        }
                    }
            }
        }
    }

    fun selectServer(serverId: Long) {
        liveBufferStore.selectServer(serverId)
        if (!BufferKey.isChannel(liveBufferStore.activeBufferFor(serverId))) {
            _isNicklistOpen.value = false
        }
    }

    fun selectBuffer(name: String, serverId: Long = activeServerId()) {
        val canonical = liveBufferStore.selectBuffer(serverId, name, forceRoomBackfill = true)
        if (!BufferKey.isChannel(canonical)) {
            _isNicklistOpen.value = false
        }
    }

    fun openBufferFromNotification(serverId: Long, targetBuffer: String) {
        liveBufferStore.openBufferFromNotification(serverId, targetBuffer)
        if (!BufferKey.isChannel(targetBuffer.trim())) {
            _isNicklistOpen.value = false
        }
    }

    fun hydrateActiveBufferIfNeeded() {
        liveBufferStore.hydrateActiveBufferIfNeeded()
    }

    fun closePmBuffer(nick: String, serverId: Long = activeServerId()) {
        liveBufferStore.closePmBuffer(serverId, nick)
    }

    fun partAndCloseChannel(channel: String, serverId: Long = activeServerId()) {
        val reason = preferencesFlow.value.partMessage
        scope.launch {
            if (runtimeStates.value[serverId]?.status == ConnectionStatus.REGISTERED) {
                ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(channel, reason))
            }
            liveBufferStore.removeBuffer(serverId, channel)
        }
    }

    fun clearBufferLogs(bufferName: String, serverId: Long = activeServerId()) {
        liveBufferStore.clearBufferLogs(serverId, bufferName)
    }

    fun onServerDeleted(serverId: Long) {
        liveBufferStore.onDisconnected(serverId, willReconnect = false, userInitiated = true)
        IrcConnectionService.startDisconnect(appContext, serverId)
    }

    fun connectServer(serverId: Long) {
        liveBufferStore.selectServer(serverId)
        IrcConnectionService.startConnect(appContext, serverId)
    }

    fun disconnectServer(serverId: Long) {
        liveBufferStore.onDisconnected(serverId, willReconnect = false, userInitiated = true)
        IrcConnectionService.startDisconnect(appContext, serverId)
    }

    fun reconnectServer(serverId: Long) {
        liveBufferStore.selectServer(serverId)
        scope.launch {
            val status = runtimeStates.value[serverId]?.status ?: ConnectionStatus.DISCONNECTED
            if (status != ConnectionStatus.DISCONNECTED) {
                ircConnectionManager.disconnect(serverId, preferencesFlow.value.quitMessage)
                delay(300L)
            }
            IrcConnectionService.startConnect(appContext, serverId)
        }
    }

    fun shutdownAndExit(onReadyToExit: () -> Unit) {
        _isNicklistOpen.value = false
        scope.launch {
            withContext(Dispatchers.IO) {
                val quitMsg = preferencesFlow.value.quitMessage.ifBlank {
                    UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE
                }
                runCatching {
                    withTimeoutOrNull(1_500L) {
                        ircConnectionManager.disconnectAll(quitMsg)
                    }
                }
                runCatching { batchedMessageLogger.flushNow() }
                runCatching { batchedMessageLogger.stop() }
                liveBufferStore.resetForAppExit()
                IrcConnectionService.stopNow(appContext)
                runCatching { NotificationManagerCompat.from(appContext).cancelAll() }
            }
            onReadyToExit()
        }
    }

    fun sendUserInput(bufferName: String, rawText: String) {
        val serverId = activeServerId()
        val prefs = preferencesFlow.value
        val myNick = runtimeStates.value[serverId]?.currentNick?.ifBlank { null } ?: prefs.defaultNick

        scope.launch {
            val inputResult = mslScriptEngine.dispatchInput(serverId, bufferName, rawText)
            if (inputResult.halted || inputResult.haltedDefault) {
                return@launch
            }
            if (rawText.startsWith("/")) {
                val aliasResult = slashAliasEngine.resolve(serverId, bufferName, rawText)
                if (aliasResult.handled) {
                    val mslAlias = aliasResult.mslAliasName
                    if (mslAlias != null) {
                        mslScriptEngine.executePublicAlias(serverId, bufferName, mslAlias, aliasResult.mslAliasArgs)
                        return@launch
                    }
                    val timedReq = aliasResult.timedBanRequest
                    if (timedReq != null) {
                        banManager.kickBanTimed(
                            scope = applicationScope,
                            serverId = serverId,
                            channel = timedReq.channel,
                            nick = timedReq.nick,
                            hostmask = timedReq.hostmask,
                            reason = timedReq.reason,
                            durationSec = udsConfigFlow.value.banDurationSec,
                        )
                    } else {
                        for (rawCmd in aliasResult.rawIrcCommands) {
                            ircConnectionManager.sendRaw(serverId, rawCmd)
                        }
                    }
                    for (msg in aliasResult.localFeedback) {
                        appendLine(serverId, bufferName, "ViLLaiN", msg, "NOTICE")
                    }
                    return@launch
                }
                val parts = rawText.substring(1).split(" ", limit = 2)
                val cmd = parts[0].lowercase()
                val rest = parts.getOrNull(1).orEmpty().trim()
                when (cmd) {
                    "me" -> if (rest.isNotEmpty() && bufferName.isNotBlank()) {
                        val canonicalBuf = liveBufferStore.resolveCanonicalName(serverId, bufferName)
                        val now = System.currentTimeMillis()
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.action(canonicalBuf, rest))
                        appendLine(serverId, canonicalBuf, myNick, rest, "ACTION", ts = now)
                        if (prefs.loggingEnabled) {
                            batchedMessageLogger.enqueue(
                                ChatMessageEntity(
                                    serverId = serverId,
                                    bufferName = canonicalBuf,
                                    senderNick = myNick,
                                    content = rest,
                                    messageType = "ACTION",
                                    timestampMillis = now,
                                )
                            )
                        }
                    }
                    "join", "j" -> if (rest.isNotEmpty()) {
                        val tokens = rest.split(" ", limit = 2)
                        val chanToken = tokens[0]
                        val chan = if (chanToken.startsWith("#") || chanToken.startsWith("&")) chanToken else "#$chanToken"
                        val key = tokens.getOrNull(1)?.trim()?.ifBlank { null }
                        liveBufferStore.ensureBuffer(serverId, chan)
                        selectBuffer(chan, serverId)
                        ircConnectionManager.joinChannel(serverId, chan, key)
                    }
                    "part", "p" -> {
                        val targetChan = if (rest.startsWith("#") || rest.startsWith("&")) {
                            rest.substringBefore(" ")
                        } else {
                            bufferName
                        }
                        val reason = if (rest.startsWith("#") || rest.startsWith("&")) {
                            rest.substringAfter(" ", "").ifBlank { prefs.partMessage }
                        } else {
                            rest.ifBlank { prefs.partMessage }
                        }
                        if (targetChan.isNotBlank()) {
                            ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(targetChan, reason))
                            if (runtimeStates.value[serverId]?.status != ConnectionStatus.REGISTERED) {
                                liveBufferStore.removeBuffer(serverId, targetChan)
                            }
                        }
                    }
                    "hop", "cycle" -> {
                        val targetChan = if (rest.startsWith("#") || rest.startsWith("&")) {
                            rest.substringBefore(" ")
                        } else {
                            bufferName
                        }
                        if (targetChan.startsWith("#") || targetChan.startsWith("&")) {
                            val key = runtimeStates.value[serverId]?.channels?.get(targetChan.lowercase())?.channelKey
                            ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(targetChan, "Cycling channel"))
                            delay(500L)
                            ircConnectionManager.joinChannel(serverId, targetChan, key)
                        }
                    }
                    "topic" -> {
                        if (bufferName.startsWith("#") || bufferName.startsWith("&")) {
                            if (rest.isBlank()) {
                                ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.topic(bufferName))
                            } else {
                                ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.topic(bufferName, rest))
                            }
                        }
                    }
                    "quit" -> {
                        val reason = rest.ifBlank { prefs.quitMessage }
                        liveBufferStore.onDisconnected(serverId, willReconnect = false, userInitiated = true)
                        ircConnectionManager.disconnect(serverId, reason)
                    }
                    "away" -> {
                        val reason = rest.ifBlank { prefs.awayDefaultReason }
                        setAwayStatus(away = true, reason = reason)
                    }
                    "back" -> {
                        setAwayStatus(away = false)
                    }
                    "nick" -> if (rest.isNotEmpty()) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.nick(rest))
                    }
                    "whois", "w" -> if (rest.isNotEmpty()) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whois(rest))
                    }
                    "whowas" -> if (rest.isNotEmpty()) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whowas(rest))
                    }
                    "ctcp" -> {
                        val ctcpTokens = rest.split(" ", limit = 3)
                        if (ctcpTokens.size >= 2) {
                            val target = ctcpTokens[0]
                            val ctcpCmd = ctcpTokens[1]
                            val ctcpArgs = ctcpTokens.getOrNull(2).orEmpty()
                            ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.ctcp(target, ctcpCmd, ctcpArgs))
                            appendLine(serverId, bufferName, "CTCP", "*** Sent CTCP ${ctcpCmd.uppercase()} to $target", "NOTICE")
                        }
                    }
                    "query", "q" -> if (rest.isNotEmpty()) {
                        val target = rest.substringBefore(" ")
                        liveBufferStore.ensureBuffer(serverId, target)
                        selectBuffer(target, serverId)
                    }
                    "kick", "k" -> {
                        val target = rest.substringBefore(" ")
                        val reason = rest.substringAfter(" ", "")
                        if (target.isNotEmpty() && bufferName.isNotBlank()) {
                            ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.kick(bufferName, target, reason))
                        }
                    }
                    "mode" -> formatModeCommand(bufferName, rest)?.let { rawModeLine ->
                        ircConnectionManager.sendRaw(serverId, rawModeLine)
                    }
                    "raw" -> if (rest.isNotEmpty()) {
                        ircConnectionManager.sendRaw(serverId, rest)
                    }
                    "testcolor" -> {
                        val canonicalBuf = liveBufferStore.resolveCanonicalName(serverId, bufferName)
                        val sample = rest.ifBlank { "ViLLaiN mIRC V-Colors" }
                        val rendered = VColorsEngine.formatPreview(
                            sampleText = sample,
                            config = prefs.toVColorsConfig(),
                            bufferName = canonicalBuf.ifBlank { "#preview" },
                            channelNicks = channelNicksFor(serverId, canonicalBuf),
                        )
                        appendLine(serverId, canonicalBuf, "V-Colors", rendered, "PRIVMSG")
                    }
                    else -> {
                        ircConnectionManager.sendRaw(serverId, rawText.substring(1))
                    }
                }
            } else {
                if (bufferName.isBlank()) {
                    appendLine(serverId, "", "ViLLaiN", "*** Join a channel first (e.g. /join #channel)", "NOTICE")
                    return@launch
                }
                if (isAway.value && prefs.autoUnawayOnSend) {
                    setAwayStatus(away = false)
                }
                val canonicalBuf = liveBufferStore.resolveCanonicalName(serverId, bufferName)
                val decorated = if (prefs.vColorsEnabled) {
                    VColorsEngine.formatOutgoing(
                        rawText = rawText,
                        bufferName = canonicalBuf,
                        config = prefs.toVColorsConfig(),
                        channelNicks = channelNicksFor(serverId, canonicalBuf),
                    )
                } else {
                    MainViewModel.applyOutgoingDecoration(rawText, prefs)
                }
                val now = System.currentTimeMillis()
                ircConnectionManager.sendMessage(serverId, canonicalBuf, decorated)
                appendLine(serverId, canonicalBuf, myNick, decorated, "PRIVMSG", ts = now)
                if (prefs.loggingEnabled) {
                    batchedMessageLogger.enqueue(
                        ChatMessageEntity(
                            serverId = serverId,
                            bufferName = canonicalBuf,
                            senderNick = myNick,
                            content = decorated,
                            messageType = "PRIVMSG",
                            timestampMillis = now,
                        )
                    )
                }
            }
        }
    }

    fun emitVColorsTestPreview(sampleText: String = "ViLLaiN mIRC V-Colors") {
        val serverId = activeServerId()
        val targetBuf = targetBufferFor(serverId)
        val canonicalBuf = liveBufferStore.resolveCanonicalName(serverId, targetBuf)
        val prefs = preferencesFlow.value
        val sample = sampleText.trim().ifBlank { "ViLLaiN mIRC V-Colors" }
        val rendered = VColorsEngine.formatPreview(
            sampleText = sample,
            config = prefs.toVColorsConfig(),
            bufferName = canonicalBuf.ifBlank { "#preview" },
            channelNicks = channelNicksFor(serverId, canonicalBuf),
        )
        appendLine(
            serverId = serverId,
            bufferName = canonicalBuf,
            sender = "V-Colors",
            content = rendered,
            type = "PRIVMSG",
        )
    }

    private fun channelNicksFor(serverId: Long, bufferName: String): Map<String, String> {
        if (!bufferName.startsWith("#") && !bufferName.startsWith("&")) return emptyMap()
        val users = runtimeStates.value[serverId]?.channels?.get(bufferName.lowercase())?.users
            ?: return emptyMap()
        return users.values.associate { user ->
            user.nick to (user.highestPrefix?.toString().orEmpty())
        }
    }

    fun toggleAway() {
        val nextAway = !isAway.value
        setAwayStatus(away = nextAway, reason = preferencesFlow.value.awayDefaultReason)
    }

    private fun setAwayStatus(away: Boolean, reason: String = "") {
        val serverId = activeServerId()
        liveBufferStore.setAway(away)
        scope.launch {
            if (away) {
                val effective = reason.ifBlank { "Away from keyboard" }
                ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.away(effective))
                appendLine(serverId, targetBufferFor(serverId), "ViLLaiN", "*** Marked as away: $effective", "NOTICE")
            } else {
                ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.away(""))
                appendLine(serverId, targetBufferFor(serverId), "ViLLaiN", "*** Returned from away", "NOTICE")
            }
        }
    }

    fun buildChannelActionState(channel: String): ChannelActionState {
        val serverId = activeServerId()
        val network = networkNameFor(serverId)
        val prefs = preferencesFlow.value
        val chanState = runtimeStates.value[serverId]?.channels?.get(channel.lowercase())
        val bufTab = liveBufferStore.tabsFor(serverId).firstOrNull { it.name.equals(channel, ignoreCase = true) }
        val key = UserPreferencesSnapshot.channelKey(network, channel)
        return ChannelActionState(
            channel = channel,
            topic = chanState?.topic?.ifBlank { null } ?: bufTab?.topic.orEmpty(),
            modesSummary = chanState?.formattedModes.orEmpty(),
            activeModes = chanState?.modes.orEmpty(),
            channelKey = chanState?.channelKey,
            userLimit = chanState?.userLimit,
            isBookmarked = key in prefs.bookmarkedChannels,
            isFavorite = key in prefs.favoriteChannels,
            note = prefs.channelNotes[key].orEmpty(),
            isBlacklisted = key in prefs.blacklistedChannels,
            banCount = chanState?.bans?.size ?: 0,
            scriptMenuItems = mslScriptEngine.getMenuItemsForScope(MslMenuScope.CHANNEL).map {
                ScriptMenuUiItem(id = it.id, label = it.label, scriptName = it.scriptName)
            },
        )
    }

    fun handleChannelAction(channel: String, action: ChannelAction) {
        val serverId = activeServerId()
        val network = networkNameFor(serverId)
        val prefs = preferencesFlow.value
        scope.launch {
            when (action) {
                ChannelAction.LeaveChannel -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(channel, prefs.partMessage))
                    if (runtimeStates.value[serverId]?.status != ConnectionStatus.REGISTERED) {
                        liveBufferStore.removeBuffer(serverId, channel)
                    }
                }
                ChannelAction.ViewTopic -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.topic(channel))
                    val cached = runtimeStates.value[serverId]?.channels?.get(channel.lowercase())?.topic.orEmpty()
                    if (cached.isNotBlank()) {
                        appendLine(serverId, channel, "TOPIC", "*** Topic for $channel: $cached", "NOTICE")
                    }
                }
                is ChannelAction.SetTopic -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.topic(channel, action.newTopic))
                }
                is ChannelAction.ApplyModes -> {
                    if (action.modeArgs.isNotBlank()) {
                        ircConnectionManager.sendRaw(serverId, "MODE $channel ${action.modeArgs}")
                    }
                }
                ChannelAction.ViewBanList -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+b"))
                }
                ChannelAction.ViewExceptionAndInviteLists -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+e"))
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+I"))
                }
                ChannelAction.CycleChannel -> {
                    val key = runtimeStates.value[serverId]?.channels?.get(channel.lowercase())?.channelKey
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(channel, "Cycling channel"))
                    delay(500L)
                    ircConnectionManager.joinChannel(serverId, channel, key)
                }
                ChannelAction.ToggleBookmark -> appPreferences.toggleBookmarkedChannel(network, channel)
                ChannelAction.ToggleFavorite -> appPreferences.toggleFavoriteChannel(network, channel)
                is ChannelAction.SaveNote -> appPreferences.setChannelNote(network, channel, action.note)
                ChannelAction.ClearBuffer -> liveBufferStore.clearBufferLogs(serverId, channel)
                ChannelAction.ToggleBlacklist -> appPreferences.toggleBlacklistedChannel(network, channel)
                is ChannelAction.ExecuteScriptMenu -> mslScriptEngine.executeMenuItem(action.menuItemId, serverId, channel)
                ChannelAction.SearchHistory,
                ChannelAction.ExportLog -> Unit
            }
        }
    }

    fun buildNickActionContext(nick: String, channel: String): NickActionContext {
        val serverId = activeServerId()
        val cleanNick = nick.trimStart('~', '&', '@', '%', '+')
        val ial = ircStateTracker.getIalEntry(serverId, cleanNick)
            ?: runtimeStates.value.keys.firstNotNullOfOrNull { sid -> ircStateTracker.getIalEntry(sid, cleanNick) }
        val userAtHost = ial?.identAtHost?.ifBlank { null }
        val ialHost = ial?.host.orEmpty()
        val banHostmask = if (ialHost.isNotBlank()) "*!*@$ialHost" else "$cleanNick!*@*"
        val isWhitelisted = whitelistFlow.value.any {
            it.entry.equals(cleanNick, ignoreCase = true) ||
                (ialHost.isNotBlank() && it.entry.contains(ialHost, ignoreCase = true))
        }
        val isIgnored = ignoresFlow.value.any {
            it.hostmask.equals(cleanNick, ignoreCase = true) ||
                it.hostmask.equals(banHostmask, ignoreCase = true) ||
                it.hostmask.equals("$cleanNick!*@*", ignoreCase = true)
        }
        val isAutoOp = automationModules.shouldAutoOp(cleanNick)
        val isNotified = preferencesFlow.value.notifyNicks.any { it.equals(cleanNick, ignoreCase = true) }
        val channelRank = ircStateTracker.getCurrentUserChannelRank(serverId, channel)
        val isIrcOp = ircStateTracker.isCurrentUserIrcOp(serverId)

        return NickActionContext(
            cleanNick = cleanNick,
            displayNick = nick,
            userAtHost = userAtHost,
            targetHost = ialHost.ifBlank { null },
            banHostmask = banHostmask,
            channel = channel,
            currentUserChannelRank = channelRank,
            isIrcOp = isIrcOp,
            isWhitelisted = isWhitelisted,
            isIgnored = isIgnored,
            isAutoOp = isAutoOp,
            isNotified = isNotified,
            scriptMenuItems = mslScriptEngine.getMenuItemsForScope(MslMenuScope.NICKLIST).map {
                ScriptMenuUiItem(id = it.id, label = it.label, scriptName = it.scriptName)
            },
        )
    }

    fun handleNickAction(nick: String, channel: String, payload: NickActionPayload) {
        val serverId = activeServerId()
        val cleanNick = nick.trimStart('~', '&', '@', '%', '+')
        val prefs = preferencesFlow.value
        val banType = prefs.defaultBanType
        val ial = ircStateTracker.getIalEntry(serverId, cleanNick)
        val feedbackBuf = channel.ifBlank { targetBufferFor(serverId) }
        val reason = payload.reason
        val param = payload.param
        val defaultUserHost = ial?.identAtHost?.ifBlank { null } ?: "*@${ial?.host?.ifBlank { cleanNick } ?: cleanNick}"

        if (payload.action == NickAction.QUERY) {
            _isNicklistOpen.value = false
        }

        scope.launch {
            when (payload.action) {
                NickAction.WHOIS -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whois(cleanNick))
                NickAction.WHOWAS -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whowas(cleanNick))
                NickAction.QUERY -> {
                    _isNicklistOpen.value = false
                    liveBufferStore.ensureBuffer(serverId, cleanNick)
                    selectBuffer(cleanNick, serverId)
                }
                NickAction.MENTION,
                NickAction.DCC_SEND -> Unit
                NickAction.TOGGLE_WHITELIST -> {
                    val existing = whitelistFlow.value.firstOrNull { it.entry.equals(cleanNick, ignoreCase = true) }
                    if (existing != null) {
                        moderationConfigDao.deleteWhitelistById(existing.id)
                        appendLine(serverId, feedbackBuf, "UDS", "*** Removed $cleanNick from UDS whitelist", "NOTICE")
                    } else {
                        moderationConfigDao.insertWhitelist(listOf(WhitelistEntity(entry = cleanNick)))
                        appendLine(serverId, feedbackBuf, "UDS", "*** Added $cleanNick to UDS whitelist", "NOTICE")
                    }
                }
                NickAction.TOGGLE_IGNORE -> {
                    val mask = if (ial != null && ial.host.isNotBlank()) "*!*@${ial.host}" else "$cleanNick!*@*"
                    val existing = ignoresFlow.value.firstOrNull {
                        it.hostmask.equals(mask, ignoreCase = true) ||
                            it.hostmask.equals(cleanNick, ignoreCase = true) ||
                            it.hostmask.equals("$cleanNick!*@*", ignoreCase = true)
                    }
                    if (existing != null) {
                        moderationConfigDao.deleteIgnoreById(existing.id)
                        appendLine(serverId, feedbackBuf, "ViLLaiN", "*** Unignored ${existing.hostmask}", "NOTICE")
                    } else {
                        moderationConfigDao.insertIgnores(
                            listOf(IgnoreRuleEntity(hostmask = mask, network = networkNameFor(serverId), flags = "ALL"))
                        )
                        appendLine(serverId, feedbackBuf, "ViLLaiN", "*** Ignored $mask", "NOTICE")
                    }
                }
                NickAction.TOGGLE_AUTO_OP -> {
                    if (automationModules.shouldAutoOp(cleanNick)) {
                        automationModules.removeAutoOpNick(cleanNick)
                        appendLine(serverId, feedbackBuf, "AutoOp", "*** Removed $cleanNick from Auto-Op list", "NOTICE")
                    } else {
                        automationModules.addAutoOpNick(cleanNick)
                        appendLine(serverId, feedbackBuf, "AutoOp", "*** Added $cleanNick to Auto-Op list", "NOTICE")
                    }
                }
                NickAction.TOGGLE_NOTIFY -> {
                    val wasNotified = prefs.notifyNicks.any { it.equals(cleanNick, ignoreCase = true) }
                    appPreferences.toggleNotifyNick(cleanNick)
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.monitor(add = !wasNotified, nick = cleanNick))
                    val verb = if (wasNotified) "Removed $cleanNick from" else "Added $cleanNick to"
                    appendLine(serverId, feedbackBuf, "Notify", "*** $verb Notify / Watch list", "NOTICE")
                }
                NickAction.OP -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+o", listOf(cleanNick)))
                NickAction.DEOP -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-o", listOf(cleanNick)))
                NickAction.HALFOP -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+h", listOf(cleanNick)))
                NickAction.DEHALFOP -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-h", listOf(cleanNick)))
                NickAction.VOICE -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+v", listOf(cleanNick)))
                NickAction.DEVOICE -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-v", listOf(cleanNick)))
                NickAction.PROTECT -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+a", listOf(cleanNick)))
                NickAction.DEPROTECT -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-a", listOf(cleanNick)))
                NickAction.OWNER -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+q", listOf(cleanNick)))
                NickAction.DEOWNER -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-q", listOf(cleanNick)))
                NickAction.KICK -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.kick(channel, cleanNick, reason.ifBlank { "Removed" }))
                NickAction.BAN -> {
                    val mask = MainViewModel.buildBanMask(cleanNick, ial?.user.orEmpty(), ial?.host.orEmpty(), banType)
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+b", listOf(mask)))
                }
                NickAction.KICK_BAN -> {
                    val fullHost = if (ial != null && ial.host.isNotBlank()) "${ial.nick}!${ial.user}@${ial.host}" else ""
                    banManager.kickBanTimed(
                        scope = applicationScope,
                        serverId = serverId,
                        channel = channel,
                        nick = cleanNick,
                        hostmask = fullHost,
                        reason = reason.ifBlank { "Banned" },
                        durationSec = udsConfigFlow.value.banDurationSec,
                    )
                }
                NickAction.TIMED_BAN_30M -> {
                    val fullHost = if (ial != null && ial.host.isNotBlank()) "${ial.nick}!${ial.user}@${ial.host}" else ""
                    banManager.kickBanTimed(
                        scope = applicationScope,
                        serverId = serverId,
                        channel = channel,
                        nick = cleanNick,
                        hostmask = fullHost,
                        reason = reason.ifBlank { "Timed ban (30m)" },
                        durationSec = 1_800L,
                    )
                }
                NickAction.CTCP_PING -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.ctcp(cleanNick, "PING", System.currentTimeMillis().toString()))
                    appendLine(serverId, feedbackBuf, "CTCP", "*** Sent CTCP PING to $cleanNick", "NOTICE")
                }
                NickAction.CTCP_VERSION -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.ctcp(cleanNick, "VERSION"))
                    appendLine(serverId, feedbackBuf, "CTCP", "*** Sent CTCP VERSION to $cleanNick", "NOTICE")
                }
                NickAction.CTCP_TIME -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.ctcp(cleanNick, "TIME"))
                    appendLine(serverId, feedbackBuf, "CTCP", "*** Sent CTCP TIME to $cleanNick", "NOTICE")
                }
                NickAction.CTCP_FINGER -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.ctcp(cleanNick, "FINGER"))
                    appendLine(serverId, feedbackBuf, "CTCP", "*** Sent CTCP FINGER to $cleanNick", "NOTICE")
                }
                NickAction.IRCOP_KILL -> {
                    val killReason = reason.ifBlank { "Disconnected by IRC Operator" }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.kill(cleanNick, killReason))
                    appendLine(serverId, feedbackBuf, "OPER", "*** KILL $cleanNick ($killReason)", "NOTICE")
                }
                NickAction.IRCOP_GLINE -> {
                    val mask = payload.targetOverride.ifBlank { defaultUserHost }
                    val dur = param.ifBlank { "1d" }
                    val banReason = reason.ifBlank { "Global network ban" }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.gline(mask, dur, banReason))
                    appendLine(serverId, feedbackBuf, "OPER", "*** GLINE $mask $dur ($banReason)", "NOTICE")
                }
                NickAction.IRCOP_KLINE -> {
                    val mask = payload.targetOverride.ifBlank { defaultUserHost }
                    val dur = param.ifBlank { "1d" }
                    val banReason = reason.ifBlank { "Local server ban" }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.kline(mask, dur, banReason))
                    appendLine(serverId, feedbackBuf, "OPER", "*** KLINE $mask $dur ($banReason)", "NOTICE")
                }
                NickAction.IRCOP_ZLINE -> {
                    val targetIp = payload.targetOverride.ifBlank { ial?.host?.ifBlank { cleanNick } ?: cleanNick }
                    val dur = param.ifBlank { "1d" }
                    val banReason = reason.ifBlank { "Global IP ban" }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.zline(targetIp, dur, banReason))
                    appendLine(serverId, feedbackBuf, "OPER", "*** ZLINE $targetIp $dur ($banReason)", "NOTICE")
                }
                NickAction.IRCOP_SHUN -> {
                    val mask = payload.targetOverride.ifBlank { defaultUserHost }
                    val dur = param.ifBlank { "1h" }
                    val shunReason = reason.ifBlank { "Shunned by IRC Operator" }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.shun(mask, dur, shunReason))
                    appendLine(serverId, feedbackBuf, "OPER", "*** SHUN $mask $dur ($shunReason)", "NOTICE")
                }
                NickAction.IRCOP_SAJOIN -> {
                    val targetChan = param.ifBlank { channel }
                    if (targetChan.startsWith("#") || targetChan.startsWith("&")) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.sajoin(cleanNick, targetChan))
                        appendLine(serverId, feedbackBuf, "OPER", "*** SAJOIN $cleanNick -> $targetChan", "NOTICE")
                    }
                }
                NickAction.IRCOP_SAPART -> {
                    val targetChan = param.ifBlank { channel }
                    if (targetChan.startsWith("#") || targetChan.startsWith("&")) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.sapart(cleanNick, targetChan, reason))
                        appendLine(serverId, feedbackBuf, "OPER", "*** SAPART $cleanNick <- $targetChan", "NOTICE")
                    }
                }
                NickAction.IRCOP_SAMODE_OP -> {
                    val targetChan = param.ifBlank { channel }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.samode(targetChan, "+o", listOf(cleanNick)))
                    appendLine(serverId, feedbackBuf, "OPER", "*** SAMODE $targetChan +o $cleanNick", "NOTICE")
                }
                NickAction.IRCOP_SAMODE_DEOP -> {
                    val targetChan = param.ifBlank { channel }
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.samode(targetChan, "-o", listOf(cleanNick)))
                    appendLine(serverId, feedbackBuf, "OPER", "*** SAMODE $targetChan -o $cleanNick", "NOTICE")
                }
                NickAction.IRCOP_CHGHOST -> {
                    if (param.isNotBlank()) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.chghost(cleanNick, param))
                        appendLine(serverId, feedbackBuf, "OPER", "*** CHGHOST $cleanNick -> $param", "NOTICE")
                    }
                }
                NickAction.IRCOP_CHGIDENT -> {
                    if (param.isNotBlank()) {
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.chgident(cleanNick, param))
                        appendLine(serverId, feedbackBuf, "OPER", "*** CHGIDENT $cleanNick -> $param", "NOTICE")
                    }
                }
                NickAction.SCRIPT_MENU_ITEM -> {
                    if (param.isNotBlank()) {
                        mslScriptEngine.executeMenuItem(param, serverId, channel, targetNick = nick)
                    }
                }
            }
        }
    }

    fun searchLogs(query: String, channelFilter: String? = null) {
        searchLogsJob?.cancel()
        val ftsQuery = MainViewModel.buildFts4Query(query)
        if (ftsQuery == null) {
            _searchResults.value = emptyList()
            return
        }
        searchLogsJob = scope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            batchedMessageLogger.flushNow()
            val hits = withContext(Dispatchers.IO) {
                runCatching { chatMessageDao.searchFullText(ftsQuery) }.getOrDefault(emptyList())
            }
            val filtered = if (channelFilter.isNullOrBlank()) {
                hits
            } else {
                hits.filter { it.bufferName.equals(channelFilter, ignoreCase = true) }
            }
            _searchResults.value = filtered.map {
                ChatLineItem(
                    id = it.id,
                    bufferName = it.bufferName,
                    senderNick = it.senderNick,
                    content = it.content,
                    messageType = it.messageType,
                    timestampMillis = it.timestampMillis,
                )
            }
        }
    }

    fun exportTodayLogs(treeUri: Uri) {
        scope.launch {
            _exportStatus.value = "Exporting..."
            batchedMessageLogger.flushNow()
            val result = safLogExporter.exportTodayToTreeUri(treeUri)
            _exportStatus.value = result.fold(
                onSuccess = { "Exported ${it.messagesExported} messages into ${it.dateFolder}/ (${it.filesWritten} files)." },
                onFailure = { "Export failed: ${it.message}" },
            )
        }
    }

    fun exportChannelLogs(treeUri: Uri, channel: String) {
        val serverId = activeServerId()
        scope.launch {
            _exportStatus.value = "Exporting $channel..."
            batchedMessageLogger.flushNow()
            val result = safLogExporter.exportChannelToTreeUri(treeUri, channel)
            val msg = result.fold(
                onSuccess = { "Exported ${it.messagesExported} messages from $channel into ${it.dateFolder}/." },
                onFailure = { "Export failed for $channel: ${it.message}" },
            )
            _exportStatus.value = msg
            appendLine(serverId, channel, "LOG", "*** $msg", "NOTICE")
        }
    }

    fun clearChatHistory() {
        scope.launch(Dispatchers.IO) {
            batchedMessageLogger.flushNow()
            runCatching { chatMessageDao.clearAll() }
            liveBufferStore.clearAllMessages()
            _searchResults.value = emptyList()
        }
    }

    fun activeServerId(): Long {
        val selected = selectedServerId.value
        if (serversFlow.value.any { it.id == selected } || runtimeStates.value.containsKey(selected)) {
            return selected
        }
        val states = runtimeStates.value
        val registered = states.values.firstOrNull { it.status == ConnectionStatus.REGISTERED }?.serverId
        if (registered != null) return registered
        val connecting = states.values.firstOrNull {
            it.status == ConnectionStatus.CONNECTING || it.status == ConnectionStatus.CONNECTED
        }?.serverId
        if (connecting != null) return connecting
        return states.keys.firstOrNull()
            ?: serversFlow.value.firstOrNull { it.isDefault }?.id
            ?: serversFlow.value.firstOrNull()?.id
            ?: 1L
    }

    fun targetBufferFor(serverId: Long): String = liveBufferStore.targetBufferFor(serverId)

    fun appendNotice(serverId: Long, targetBuffer: String, sender: String, content: String) {
        val buf = targetBuffer.ifBlank { targetBufferFor(serverId) }
        appendLine(serverId, buf, sender, content, "NOTICE")
    }

    private fun networkNameFor(serverId: Long): String =
        runtimeStates.value[serverId]?.networkName?.ifBlank { null }
            ?: serversFlow.value.firstOrNull { it.id == serverId }?.network
            ?: "BDCHAT"

    private fun appendLine(
        serverId: Long,
        bufferName: String,
        sender: String,
        content: String,
        type: String,
        ts: Long = System.currentTimeMillis(),
    ) {
        liveBufferStore.appendLine(
            serverId = serverId,
            bufferName = bufferName,
            sender = sender,
            content = content,
            type = type,
            ts = ts,
        )
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L

        /**
         * Formats a user-entered `/mode` command so both `/mode #channel +b` (or `/mode #channel b`)
         * and in-channel shorthand like `/mode +b` / `/mode b` produce valid IRC `MODE` lines.
         */
        internal fun formatModeCommand(bufferName: String, rest: String): String? {
            val trimmed = rest.trim()
            if (trimmed.isEmpty()) return null
            val tokens = trimmed.split(Regex("\\s+"))
            val first = tokens[0]
            val isModeFlag = first.startsWith("+") || first.startsWith("-")
            val hasExplicitTarget = !isModeFlag && (
                first.startsWith("#") ||
                    first.startsWith("&") ||
                    (tokens.size >= 2 && (tokens[1].startsWith("+") || tokens[1].startsWith("-") || tokens[1] == "b"))
                )
            return when {
                hasExplicitTarget -> "MODE $trimmed"
                bufferName.isNotBlank() -> "MODE $bufferName $trimmed"
                else -> null
            }
        }
    }
}

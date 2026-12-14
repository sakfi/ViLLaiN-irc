package com.villain.mirc

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.formatting.VColorsConfig
import com.villain.mirc.core.formatting.VColorsMode
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.dcc.DccTransferItem
import com.villain.mirc.core.irc.dcc.DccTransferManager
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.scripting.aliases.SlashAliasEngine
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.ActiveTimedBan
import com.villain.mirc.core.scripting.defense.ThreatRadarEntry
import com.villain.mirc.core.scripting.defense.UdsConfig
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import com.villain.mirc.core.scripting.msl.MslScriptEngine
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.importer.ImportSummary
import com.villain.mirc.core.storage.importer.SafConfigImporter
import com.villain.mirc.core.storage.logging.BatchedMessageLogger
import com.villain.mirc.core.storage.logging.SafLogExporter
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.ChatFontFamily
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.core.storage.scripts.MslScriptRepository
import com.villain.mirc.core.storage.security.CredentialVault
import com.villain.mirc.di.ApplicationScope
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelAction
import com.villain.mirc.feature.chat.ChannelActionState
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.MslConsoleUiEntry
import com.villain.mirc.feature.chat.MslScriptUiItem
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.service.MediaStoreDccStorage
import com.villain.mirc.state.ChatBufferStateHolder
import com.villain.mirc.state.DccAndUpdateStateHolder
import com.villain.mirc.state.LiveBufferStore
import com.villain.mirc.state.ScriptingAndDefenseStateHolder
import com.villain.mirc.state.ServerSettingsStateHolder
import com.villain.mirc.update.GitHubUpdateManager
import com.villain.mirc.update.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@Immutable
data class ImportUiState(
    val isImporting: Boolean = false,
    val lastSummary: ImportSummary? = null,
    val errorMessage: String? = null,
)

/**
 * Thin coordinator ViewModel composing focused domain state holders so background IRC traffic,
 * defense radar telemetry, DCC progress, and settings mutations stay isolated.
 */
@HiltViewModel
class MainViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext appContext: Context,
    appPreferences: AppPreferences,
    serverDao: ServerDao,
    chatMessageDao: ChatMessageDao,
    moderationConfigDao: ModerationConfigDao,
    credentialVault: CredentialVault,
    safConfigImporter: SafConfigImporter,
    safLogExporter: SafLogExporter,
    batchedMessageLogger: BatchedMessageLogger,
    ircConnectionManager: IrcConnectionManager,
    ircStateTracker: IrcStateTracker,
    liveBufferStore: LiveBufferStore,
    slashAliasEngine: SlashAliasEngine,
    automationModules: AutomationModules,
    defenseEngine: UltimateDefenseEngine,
    banManager: UltimateBanManager,
    dccTransferManager: DccTransferManager,
    mediaStoreDccStorage: MediaStoreDccStorage,
    mslScriptRepository: MslScriptRepository,
    mslScriptEngine: MslScriptEngine,
    gitHubUpdateManager: GitHubUpdateManager,
    @ApplicationScope applicationScope: CoroutineScope,
) : ViewModel() {

    var pendingExportChannel: String?
        get() = savedStateHandle[KEY_PENDING_EXPORT_CHANNEL]
        set(value) {
            savedStateHandle[KEY_PENDING_EXPORT_CHANNEL] = value
        }

    var pendingDccTargetNick: String?
        get() = savedStateHandle[KEY_PENDING_DCC_TARGET_NICK]
        set(value) {
            savedStateHandle[KEY_PENDING_DCC_TARGET_NICK] = value
        }

    private lateinit var _chatBuffers: ChatBufferStateHolder

    val serverSettings: ServerSettingsStateHolder = ServerSettingsStateHolder(
        scope = viewModelScope,
        appContext = appContext,
        appPreferences = appPreferences,
        serverDao = serverDao,
        moderationConfigDao = moderationConfigDao,
        credentialVault = credentialVault,
        safConfigImporter = safConfigImporter,
        onSelectDefaultServer = { defaultId ->
            if (_chatBuffers.selectedServerId.value <= 0L) {
                _chatBuffers.selectServer(defaultId)
            }
        },
        onAutoConnectServer = { serverId -> _chatBuffers.connectServer(serverId) },
        onServerDeleted = { serverId -> _chatBuffers.onServerDeleted(serverId) },
        claimStartupAutoConnect = { liveBufferStore.claimStartupAutoConnect() },
    )

    val scriptingAndDefense: ScriptingAndDefenseStateHolder = ScriptingAndDefenseStateHolder(
        scope = viewModelScope,
        applicationScope = applicationScope,
        appPreferences = appPreferences,
        ircConnectionManager = ircConnectionManager,
        automationModules = automationModules,
        defenseEngine = defenseEngine,
        banManager = banManager,
        mslScriptRepository = mslScriptRepository,
        mslScriptEngine = mslScriptEngine,
        serversProvider = { serverSettings.servers.value },
        runtimeStatesProvider = { _chatBuffers.runtimeStates.value },
        preferencesProvider = { serverSettings.preferences.value },
        activeServerIdProvider = { _chatBuffers.activeServerId() },
        activeBufferProvider = { serverId -> _chatBuffers.targetBufferFor(serverId) },
        appendEchoLine = { serverId, targetBuffer, sender, text ->
            _chatBuffers.appendNotice(serverId, targetBuffer, sender, text)
        },
    )

    val chatBuffers: ChatBufferStateHolder = ChatBufferStateHolder(
        scope = viewModelScope,
        applicationScope = applicationScope,
        appContext = appContext,
        appPreferences = appPreferences,
        liveBufferStore = liveBufferStore,
        preferencesFlow = serverSettings.preferences,
        serversFlow = serverSettings.servers,
        ignoresFlow = serverSettings.ignores,
        whitelistFlow = serverSettings.whitelist,
        udsConfigFlow = scriptingAndDefense.udsConfig,
        chatMessageDao = chatMessageDao,
        moderationConfigDao = moderationConfigDao,
        safLogExporter = safLogExporter,
        batchedMessageLogger = batchedMessageLogger,
        ircConnectionManager = ircConnectionManager,
        ircStateTracker = ircStateTracker,
        slashAliasEngine = slashAliasEngine,
        automationModules = automationModules,
        banManager = banManager,
        mslScriptEngine = mslScriptEngine,
    ).also { _chatBuffers = it }

    val dccAndUpdates: DccAndUpdateStateHolder = DccAndUpdateStateHolder(
        scope = viewModelScope,
        applicationScope = applicationScope,
        appContext = appContext,
        appPreferences = appPreferences,
        dccTransferManager = dccTransferManager,
        mediaStoreDccStorage = mediaStoreDccStorage,
        gitHubUpdateManager = gitHubUpdateManager,
        activeServerIdProvider = { chatBuffers.activeServerId() },
        appendNoticeToActiveBuffer = { serverId, sender, content ->
            chatBuffers.appendNotice(
                serverId = serverId,
                targetBuffer = chatBuffers.targetBufferFor(serverId),
                sender = sender,
                content = content,
            )
        },
    )

    // Delegated read-only state flows for convenience & backward compatibility
    val preferences: StateFlow<UserPreferencesSnapshot> get() = serverSettings.preferences
    val servers: StateFlow<List<ServerEntity>> get() = serverSettings.servers
    val ignores: StateFlow<List<IgnoreRuleEntity>> get() = serverSettings.ignores
    val whitelist: StateFlow<List<WhitelistEntity>> get() = serverSettings.whitelist
    val ignoreCount: StateFlow<Int> get() = serverSettings.ignoreCount
    val vaultEntries: StateFlow<List<String>> get() = serverSettings.vaultEntries
    val serverIdsWithPassword: StateFlow<Set<Long>> get() = serverSettings.serverIdsWithPassword
    val importState: StateFlow<ImportUiState> get() = serverSettings.importState

    val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>> get() = chatBuffers.runtimeStates
    val selectedServerId: StateFlow<Long> get() = chatBuffers.selectedServerId
    val isAway: StateFlow<Boolean> get() = chatBuffers.isAway
    val unreadCounts: StateFlow<Map<BufferKey, Int>> get() = chatBuffers.unreadCounts
    val activeBuffer: StateFlow<String> get() = chatBuffers.activeBuffer
    val buffers: StateFlow<List<BufferTabItem>> get() = chatBuffers.buffers
    val messagesByBuffer: StateFlow<Map<String, List<ChatLineItem>>> get() = chatBuffers.messagesByBuffer
    val isNicklistOpen: StateFlow<Boolean> get() = chatBuffers.isNicklistOpen
    val searchResults: StateFlow<List<ChatLineItem>> get() = chatBuffers.searchResults
    val exportStatus: StateFlow<String?> get() = chatBuffers.exportStatus

    val udsConfig: StateFlow<UdsConfig> get() = scriptingAndDefense.udsConfig
    val radarEntries: StateFlow<List<ThreatRadarEntry>> get() = scriptingAndDefense.radarEntries
    val activeBans: StateFlow<List<ActiveTimedBan>> get() = scriptingAndDefense.activeBans
    val autoOpNicks: StateFlow<Set<String>> get() = scriptingAndDefense.autoOpNicks
    val mimicTarget: StateFlow<String?> get() = scriptingAndDefense.mimicTarget
    val mslScripts: StateFlow<List<MslScriptUiItem>> get() = scriptingAndDefense.mslScripts
    val mslConsoleLogs: StateFlow<List<MslConsoleUiEntry>> get() = scriptingAndDefense.mslConsoleLogs

    val dccTransfers: StateFlow<List<DccTransferItem>> get() = dccAndUpdates.dccTransfers
    val updateState: StateFlow<UpdateState> get() = dccAndUpdates.updateState
    val showStartupUpdatePopup: StateFlow<Boolean> get() = dccAndUpdates.showStartupUpdatePopup

    init {
        batchedMessageLogger.start(applicationScope)
        serverSettings.start()
        scriptingAndDefense.start()
        chatBuffers.start()
        dccAndUpdates.start()
    }

    // --- Chat & Connection Delegations ---
    fun selectServer(serverId: Long) = chatBuffers.selectServer(serverId)
    fun selectBuffer(bufferName: String, serverId: Long = chatBuffers.activeServerId()) =
        chatBuffers.selectBuffer(bufferName, serverId)
    fun openBufferFromNotification(serverId: Long, targetBuffer: String) =
        chatBuffers.openBufferFromNotification(serverId, targetBuffer)
    fun hydrateActiveBufferIfNeeded() = chatBuffers.hydrateActiveBufferIfNeeded()
    fun setNicklistOpen(open: Boolean) = chatBuffers.setNicklistOpen(open)
    fun toggleNicklist() = chatBuffers.toggleNicklist()
    fun closePmBuffer(nick: String, serverId: Long = chatBuffers.activeServerId()) =
        chatBuffers.closePmBuffer(nick, serverId)
    fun partAndCloseChannel(channel: String, serverId: Long = chatBuffers.activeServerId()) =
        chatBuffers.partAndCloseChannel(channel, serverId)
    fun clearBufferLogs(bufferName: String, serverId: Long = chatBuffers.activeServerId()) =
        chatBuffers.clearBufferLogs(bufferName, serverId)
    fun connectServer(serverId: Long) = chatBuffers.connectServer(serverId)
    fun disconnectServer(serverId: Long) = chatBuffers.disconnectServer(serverId)
    fun reconnectServer(serverId: Long) = chatBuffers.reconnectServer(serverId)
    fun shutdownAndExit(onReadyToExit: () -> Unit) = chatBuffers.shutdownAndExit(onReadyToExit)
    fun sendUserInput(bufferName: String, rawText: String) = chatBuffers.sendUserInput(bufferName, rawText)
    fun emitVColorsTestPreview(sampleText: String = "ViLLaiN mIRC V-Colors") =
        chatBuffers.emitVColorsTestPreview(sampleText)
    fun toggleAway() = chatBuffers.toggleAway()
    fun buildChannelActionState(channel: String): ChannelActionState = chatBuffers.buildChannelActionState(channel)
    fun handleChannelAction(channel: String, action: ChannelAction) = chatBuffers.handleChannelAction(channel, action)
    fun buildNickActionContext(nick: String, channel: String): NickActionContext =
        chatBuffers.buildNickActionContext(nick, channel)
    fun handleNickAction(nick: String, channel: String, payload: NickActionPayload) =
        chatBuffers.handleNickAction(nick, channel, payload)
    fun searchLogs(query: String, channelFilter: String? = null) = chatBuffers.searchLogs(query, channelFilter)
    fun exportTodayLogs(treeUri: Uri) = chatBuffers.exportTodayLogs(treeUri)
    fun exportChannelLogs(treeUri: Uri, channel: String) = chatBuffers.exportChannelLogs(treeUri, channel)
    fun clearChatHistory() = chatBuffers.clearChatHistory()

    // --- Scripting & Defense Delegations ---
    fun importMslScript(uri: Uri) = scriptingAndDefense.importMslScript(uri)
    fun toggleMslScript(scriptId: String, enabled: Boolean) = scriptingAndDefense.toggleMslScript(scriptId, enabled)
    fun reloadMslScript(scriptId: String) = scriptingAndDefense.reloadMslScript(scriptId)
    fun saveMslScriptSource(scriptId: String, newSource: String) =
        scriptingAndDefense.saveMslScriptSource(scriptId, newSource)
    fun deleteMslScript(scriptId: String) = scriptingAndDefense.deleteMslScript(scriptId)
    fun clearMslConsole() = scriptingAndDefense.clearMslConsole()
    fun updateUdsConfig(transform: (UdsConfig) -> UdsConfig) = scriptingAndDefense.updateUdsConfig(transform)
    fun clearRadarEntry(key: String) = scriptingAndDefense.clearRadarEntry(key)
    fun clearAllRadar() = scriptingAndDefense.clearAllRadar()
    fun unbanNow(ban: ActiveTimedBan) = scriptingAndDefense.unbanNow(ban)

    // --- DCC & Updates Delegations ---
    fun acceptDccDownload(transferId: Long) = dccAndUpdates.acceptDccDownload(transferId)
    fun rejectDccTransfer(transferId: Long) = dccAndUpdates.rejectDccTransfer(transferId)
    fun sendPassiveDccFile(targetNick: String, fileUri: Uri) = dccAndUpdates.sendPassiveDccFile(targetNick, fileUri)
    fun checkForUpdatesManual() = dccAndUpdates.checkForUpdatesManual()
    fun downloadUpdate(update: UpdateState.UpdateAvailable) = dccAndUpdates.downloadUpdate(update)
    fun dismissStartupUpdatePopup(dismissTag: String?) = dccAndUpdates.dismissStartupUpdatePopup(dismissTag)
    fun canRequestPackageInstalls(): Boolean = dccAndUpdates.canRequestPackageInstalls()
    fun createUnknownSourcesSettingsIntent(): Intent = dccAndUpdates.createUnknownSourcesSettingsIntent()
    fun createInstallApkIntent(apkUri: Uri): Intent = dccAndUpdates.createInstallApkIntent(apkUri)

    // --- Settings, Server & Vault Delegations ---
    fun setThemeMode(mode: AppThemeMode) = serverSettings.setThemeMode(mode)
    fun setWallpaperOverlay(enabled: Boolean) = serverSettings.setWallpaperOverlay(enabled)
    fun setWallpaperAlpha(alpha: Float) = serverSettings.setWallpaperAlpha(alpha)
    fun setMessageFontFamily(family: ChatFontFamily) = serverSettings.setMessageFontFamily(family)
    fun setMessageFontSizeSp(sizeSp: Int) = serverSettings.setMessageFontSizeSp(sizeSp)
    fun setMessageSpacingDp(spacingDp: Int) = serverSettings.setMessageSpacingDp(spacingDp)
    fun setShowTimestamps(enabled: Boolean) = serverSettings.setShowTimestamps(enabled)
    fun setTimestampFormat(format: String) = serverSettings.setTimestampFormat(format)
    fun setShowUnreadMarker(enabled: Boolean) = serverSettings.setShowUnreadMarker(enabled)
    fun setRenderMircColors(enabled: Boolean) = serverSettings.setRenderMircColors(enabled)
    fun setColorizeNicks(enabled: Boolean) = serverSettings.setColorizeNicks(enabled)
    fun setShowSendButton(enabled: Boolean) = serverSettings.setShowSendButton(enabled)
    fun setShowRawCommands(enabled: Boolean) = serverSettings.setShowRawCommands(enabled)
    fun setTabSortAlphabetical(enabled: Boolean) = serverSettings.setTabSortAlphabetical(enabled)
    fun setKeepScreenAwake(enabled: Boolean) = serverSettings.setKeepScreenAwake(enabled)
    fun setPartMessage(msg: String) = serverSettings.setPartMessage(msg)
    fun setQuitMessage(msg: String) = serverSettings.setQuitMessage(msg)
    fun setCtcpVersionReply(reply: String) = serverSettings.setCtcpVersionReply(reply)
    fun setHideJoinMessages(hide: Boolean) = serverSettings.setHideJoinMessages(hide)
    fun setHidePartMessages(hide: Boolean) = serverSettings.setHidePartMessages(hide)
    fun setHideQuitMessages(hide: Boolean) = serverSettings.setHideQuitMessages(hide)
    fun setLoggingEnabled(enabled: Boolean) = serverSettings.setLoggingEnabled(enabled)
    fun setMaxScrollbackLines(lines: Int) = serverSettings.setMaxScrollbackLines(lines)
    fun setDefaultIdentity(nick: String, altNick: String, ident: String, realName: String) =
        serverSettings.setDefaultIdentity(nick, altNick, ident, realName)
    fun setAutoReconnect(enabled: Boolean, delaySec: Int? = null) = serverSettings.setAutoReconnect(enabled, delaySec)
    fun setAutoRejoinOnKick(enabled: Boolean) = serverSettings.setAutoRejoinOnKick(enabled)
    fun setAutoConnectOnStartup(enabled: Boolean) = serverSettings.setAutoConnectOnStartup(enabled)
    fun setLagPingIntervalSec(seconds: Int) = serverSettings.setLagPingIntervalSec(seconds)
    fun setReconnectOnNetworkHandoff(enabled: Boolean) = serverSettings.setReconnectOnNetworkHandoff(enabled)
    fun setDccPassiveDefault(enabled: Boolean) = serverSettings.setDccPassiveDefault(enabled)
    fun setDccBlockDangerousExts(enabled: Boolean) = serverSettings.setDccBlockDangerousExts(enabled)
    fun setAwayDefaultReason(reason: String) = serverSettings.setAwayDefaultReason(reason)
    fun setAwayNickPattern(pattern: String) = serverSettings.setAwayNickPattern(pattern)
    fun setAutoAway(enabled: Boolean, minutes: Int? = null) = serverSettings.setAutoAway(enabled, minutes)
    fun setAutoUnawayOnSend(enabled: Boolean) = serverSettings.setAutoUnawayOnSend(enabled)
    fun setAwayDisableNotifications(enabled: Boolean) = serverSettings.setAwayDisableNotifications(enabled)
    fun setNotificationsEnabled(enabled: Boolean) = serverSettings.setNotificationsEnabled(enabled)
    fun setNotifyOnMentions(enabled: Boolean) = serverSettings.setNotifyOnMentions(enabled)
    fun setNotifyOnPrivateMessages(enabled: Boolean) = serverSettings.setNotifyOnPrivateMessages(enabled)
    fun setNotifyOnAllMessages(enabled: Boolean) = serverSettings.setNotifyOnAllMessages(enabled)
    fun setDoNotDisturb(enabled: Boolean) = serverSettings.setDoNotDisturb(enabled)
    fun addHighlightWord(word: String) = serverSettings.addHighlightWord(word)
    fun removeHighlightWord(word: String) = serverSettings.removeHighlightWord(word)
    fun setEnterKeySends(enabled: Boolean) = serverSettings.setEnterKeySends(enabled)
    fun setNickCompleteEnabled(enabled: Boolean) = serverSettings.setNickCompleteEnabled(enabled)
    fun setNickCompleteSuffix(suffix: String) = serverSettings.setNickCompleteSuffix(suffix)
    fun setDecorEnabled(enabled: Boolean) = serverSettings.setDecorEnabled(enabled)
    fun setDecorBold(enabled: Boolean) = serverSettings.setDecorBold(enabled)
    fun setDecorUnderline(enabled: Boolean) = serverSettings.setDecorUnderline(enabled)
    fun setVColorsEnabled(enabled: Boolean) = serverSettings.setVColorsEnabled(enabled)
    fun updateVColors(
        enabled: Boolean? = null,
        mode: String? = null,
        selectedPresetId: String? = null,
        fg: Int? = null,
        bg: Int? = null,
        clearBg: Boolean = false,
        bold: Boolean? = null,
        underline: Boolean? = null,
        italic: Boolean? = null,
        textPrefix: String? = null,
        textSuffix: String? = null,
        nickWrapEnabled: Boolean? = null,
        nickIncludeRank: Boolean? = null,
        nickPrefix: String? = null,
        nickSuffix: String? = null,
        emotionsClassicEnabled: Boolean? = null,
        emotionsBdchatEnabled: Boolean? = null,
        matrixOled: Boolean? = null,
    ) = serverSettings.updateVColors(
        enabled = enabled,
        mode = mode,
        selectedPresetId = selectedPresetId,
        fg = fg,
        bg = bg,
        clearBg = clearBg,
        bold = bold,
        underline = underline,
        italic = italic,
        textPrefix = textPrefix,
        textSuffix = textSuffix,
        nickWrapEnabled = nickWrapEnabled,
        nickIncludeRank = nickIncludeRank,
        nickPrefix = nickPrefix,
        nickSuffix = nickSuffix,
        emotionsClassicEnabled = emotionsClassicEnabled,
        emotionsBdchatEnabled = emotionsBdchatEnabled,
        matrixOled = matrixOled,
    )
    fun setDefenseFlags(
        udsEnabled: Boolean? = null,
        floodEnabled: Boolean? = null,
        inviteEnabled: Boolean? = null,
        profanityEnabled: Boolean? = null,
        banManagerEnabled: Boolean? = null,
        badNickEnabled: Boolean? = null,
        pmBanEnabled: Boolean? = null,
        autoOpEnabled: Boolean? = null,
        banDurationSec: Long? = null,
        banType: Int? = null,
        confirmBeforeKickBan: Boolean? = null,
    ) = serverSettings.setDefenseFlags(
        udsEnabled = udsEnabled,
        floodEnabled = floodEnabled,
        inviteEnabled = inviteEnabled,
        profanityEnabled = profanityEnabled,
        banManagerEnabled = banManagerEnabled,
        badNickEnabled = badNickEnabled,
        pmBanEnabled = pmBanEnabled,
        autoOpEnabled = autoOpEnabled,
        banDurationSec = banDurationSec,
        banType = banType,
        confirmBeforeKickBan = confirmBeforeKickBan,
    )
    fun setAllowScreenshots(allowed: Boolean) = serverSettings.setAllowScreenshots(allowed)
    fun setKeepConnectionAlive(enabled: Boolean) = serverSettings.setKeepConnectionAlive(enabled)
    fun addServiceNick(nick: String) = serverSettings.addServiceNick(nick)
    fun removeServiceNick(nick: String) = serverSettings.removeServiceNick(nick)
    fun resetAllSettings() = serverSettings.resetAllSettings()
    fun saveServer(server: ServerEntity, identifyPassword: String? = null) =
        serverSettings.saveServer(server, identifyPassword)
    suspend fun getServerIdentifyPassword(serverId: Long): String =
        serverSettings.getServerIdentifyPassword(serverId)
    fun deleteServer(serverId: Long) = serverSettings.deleteServer(serverId)
    fun addIgnoreRule(hostmask: String, network: String = "*") = serverSettings.addIgnoreRule(hostmask, network)
    fun deleteIgnoreRule(id: Long) = serverSettings.deleteIgnoreRule(id)
    fun addWhitelistEntry(entry: String) = serverSettings.addWhitelistEntry(entry)
    fun deleteWhitelistEntry(id: Long) = serverSettings.deleteWhitelistEntry(id)
    fun saveNickServCredential(network: String, nick: String, password: String) =
        serverSettings.saveNickServCredential(network, nick, password)
    fun saveSaslCredential(network: String, username: String, password: String) =
        serverSettings.saveSaslCredential(network, username, password)
    fun clearCredentialVault() = serverSettings.clearCredentialVault()
    fun isBatteryOptimizationIgnored(): Boolean = serverSettings.isBatteryOptimizationIgnored()
    fun dismissBatteryPrompt() = serverSettings.dismissBatteryPrompt()
    fun importMircFolder(treeUri: Uri) = serverSettings.importMircFolder(treeUri)

    internal companion object {
        private const val KEY_PENDING_EXPORT_CHANNEL = "pending_export_channel"
        private const val KEY_PENDING_DCC_TARGET_NICK = "pending_dcc_target_nick"
        private val FTS_TOKEN_REGEX = Regex("[\\p{L}\\p{N}_]+")

        fun buildFts4Query(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.length < 2) return null
            val tokens = FTS_TOKEN_REGEX.findAll(trimmed)
                .map { it.value.lowercase() }
                .filter { it.isNotEmpty() }
                .toList()
            if (tokens.isEmpty()) return null
            return tokens.joinToString(" ") { "$it*" }
        }

        fun applyOutgoingDecoration(text: String, prefs: UserPreferencesSnapshot): String {
            if (!prefs.decorEnabled || text.isBlank()) return text
            val prefix = buildString {
                if (prefs.decorBold) append(MircFormatter.CTRL_BOLD)
                if (prefs.decorUnderline) append(MircFormatter.CTRL_UNDERLINE)
            }
            if (prefix.isEmpty()) return text
            return "$prefix$text${MircFormatter.CTRL_RESET}"
        }

        fun buildBanMask(nick: String, user: String, host: String, banType: Int): String {
            val cleanUser = user.trimStart('~').ifBlank { "*" }
            if (host.isBlank()) return "$nick!*@*"
            val domain = if (host.count { it == '.' } >= 2) {
                "*.${host.substringAfter('.')}"
            } else {
                host
            }
            return when (banType) {
                0 -> "*!$user@$host"
                1 -> "*!*$cleanUser@$host"
                2 -> "*!*@$host"
                3 -> "*!*$cleanUser@$domain"
                else -> "$nick!*@*"
            }
        }
    }
}

fun UserPreferencesSnapshot.toVColorsConfig(): VColorsConfig = VColorsConfig(
    enabled = vColorsEnabled,
    mode = runCatching { VColorsMode.valueOf(vColorsMode) }.getOrDefault(VColorsMode.NORMAL),
    selectedPresetId = vColorsSelectedPresetId,
    fg = vColorsFg,
    bg = vColorsBg,
    bold = vColorsBold,
    underline = vColorsUnderline,
    italic = vColorsItalic,
    textPrefix = vColorsTextPrefix,
    textSuffix = vColorsTextSuffix,
    nickWrapEnabled = vColorsNickWrapEnabled,
    nickIncludeRank = vColorsNickIncludeRank,
    nickPrefix = vColorsNickPrefix,
    nickSuffix = vColorsNickSuffix,
    emotionsClassicEnabled = vColorsEmotionsClassicEnabled,
    emotionsBdchatEnabled = vColorsEmotionsBdchatEnabled,
    matrixOledVariant = vColorsMatrixOled,
)

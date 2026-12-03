package com.villain.mirc

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.provider.OpenableColumns
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.dcc.DccExtensionBlocklist
import com.villain.mirc.core.irc.dcc.DccProtocol
import com.villain.mirc.core.irc.dcc.DccTransferItem
import com.villain.mirc.core.irc.dcc.DccTransferManager
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.scripting.aliases.SlashAliasEngine
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.ActiveTimedBan
import com.villain.mirc.core.scripting.defense.ThreatRadarEntry
import com.villain.mirc.core.scripting.defense.UdsConfig
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import com.villain.mirc.core.scripting.msl.MslHostBridge
import com.villain.mirc.core.scripting.msl.MslMenuScope
import com.villain.mirc.core.scripting.msl.MslScriptEngine
import com.villain.mirc.core.scripting.msl.MslServerInfo
import com.villain.mirc.core.scripting.msl.MslVariableStore
import com.villain.mirc.core.storage.db.DefaultServerPresets
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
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
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelAction
import com.villain.mirc.feature.chat.ChannelActionState
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.MslConsoleUiEntry
import com.villain.mirc.feature.chat.MslScriptUiItem
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.ScriptMenuUiItem
import com.villain.mirc.di.ApplicationScope
import com.villain.mirc.service.IrcConnectionService
import com.villain.mirc.service.MediaStoreDccStorage
import com.villain.mirc.update.GitHubUpdateManager
import com.villain.mirc.update.UpdateState
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject

data class ImportUiState(
    val isImporting: Boolean = false,
    val lastSummary: ImportSummary? = null,
    val errorMessage: String? = null,
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context,
    private val appPreferences: AppPreferences,
    private val serverDao: ServerDao,
    private val chatMessageDao: ChatMessageDao,
    private val moderationConfigDao: ModerationConfigDao,
    private val credentialVault: CredentialVault,
    private val safConfigImporter: SafConfigImporter,
    private val safLogExporter: SafLogExporter,
    private val batchedMessageLogger: BatchedMessageLogger,
    private val ircConnectionManager: IrcConnectionManager,
    private val ircStateTracker: IrcStateTracker,
    private val ircEventBus: IrcEventBus,
    private val slashAliasEngine: SlashAliasEngine,
    private val automationModules: AutomationModules,
    private val defenseEngine: UltimateDefenseEngine,
    private val banManager: UltimateBanManager,
    private val dccTransferManager: DccTransferManager,
    private val mediaStoreDccStorage: MediaStoreDccStorage,
    private val mslScriptRepository: MslScriptRepository,
    private val mslScriptEngine: MslScriptEngine,
    private val gitHubUpdateManager: GitHubUpdateManager,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : ViewModel() {

    private val localMsgId = AtomicLong(System.currentTimeMillis() * 1000L)
    private val autoConnectChecked = AtomicBoolean(false)
    private var searchLogsJob: Job? = null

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

    val preferences: StateFlow<UserPreferencesSnapshot> = appPreferences.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferencesSnapshot())

    val servers: StateFlow<List<ServerEntity>> = serverDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ignores: StateFlow<List<IgnoreRuleEntity>> = moderationConfigDao.observeIgnores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val whitelist: StateFlow<List<WhitelistEntity>> = moderationConfigDao.observeWhitelist()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>> = ircStateTracker.servers
    val udsConfig: StateFlow<UdsConfig> = defenseEngine.config
    val radarEntries: StateFlow<List<ThreatRadarEntry>> = defenseEngine.radar
    val activeBans: StateFlow<List<ActiveTimedBan>> = banManager.activeBans
    val dccTransfers: StateFlow<List<DccTransferItem>> = dccTransferManager.transfers
    val autoOpNicks: StateFlow<Set<String>> = automationModules.autoOpNicks
    val mimicTarget: StateFlow<String?> = automationModules.mimicTarget

    val ignoreCount: StateFlow<Int> = ignores
        .combine(whitelist) { ignoreList, _ -> ignoreList.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _vaultEntries = MutableStateFlow<List<String>>(emptyList())
    val vaultEntries: StateFlow<List<String>> = _vaultEntries.asStateFlow()

    private val _serverIdsWithPassword = MutableStateFlow<Set<Long>>(emptySet())
    val serverIdsWithPassword: StateFlow<Set<Long>> = _serverIdsWithPassword.asStateFlow()

    private val _isAway = MutableStateFlow(false)
    val isAway: StateFlow<Boolean> = _isAway.asStateFlow()

    private val _selectedServerId = MutableStateFlow(-1L)
    val selectedServerId: StateFlow<Long> = _selectedServerId.asStateFlow()

    private val _buffersByServer = MutableStateFlow<Map<Long, List<BufferTabItem>>>(emptyMap())
    private val _activeBufferByServer = MutableStateFlow<Map<Long, String>>(emptyMap())
    private val _messagesByServerAndBuffer = MutableStateFlow<Map<Long, Map<String, List<ChatLineItem>>>>(emptyMap())

    val activeBuffer: StateFlow<String> = combine(_selectedServerId, _activeBufferByServer) { srvId, activeMap ->
        activeMap[srvId].orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val buffers: StateFlow<List<BufferTabItem>> = combine(
        _selectedServerId,
        _buffersByServer,
        preferences,
    ) { srvId, map, prefs ->
        val list = map[srvId].orEmpty()
        if (prefs.tabSortAlphabetical) list.sortedBy { it.name.lowercase() } else list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val messagesByBuffer: StateFlow<Map<String, List<ChatLineItem>>> = combine(
        _selectedServerId,
        _messagesByServerAndBuffer,
    ) { srvId, map ->
        map[srvId].orEmpty()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _searchResults = MutableStateFlow<List<ChatLineItem>>(emptyList())
    val searchResults: StateFlow<List<ChatLineItem>> = _searchResults.asStateFlow()

    private val _exportStatus = MutableStateFlow<String?>(null)
    val exportStatus: StateFlow<String?> = _exportStatus.asStateFlow()

    val mslScripts: StateFlow<List<MslScriptUiItem>> = mslScriptEngine.loadedScripts
        .map { list ->
            list.map { s ->
                MslScriptUiItem(
                    id = s.id,
                    fileName = s.fileName,
                    sourceCode = s.sourceCode,
                    enabled = s.enabled,
                    aliasCount = s.aliasCount,
                    eventCount = s.eventCount,
                    menuCount = s.menuCount,
                    warningCount = s.warningCount,
                    warnings = s.warnings,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mslConsoleLogs: StateFlow<List<MslConsoleUiEntry>> = mslScriptEngine.consoleLogs
        .map { list ->
            list.map { e ->
                MslConsoleUiEntry(
                    id = e.id,
                    timestampMillis = e.timestampMillis,
                    scriptName = e.scriptName,
                    level = e.level.name,
                    message = e.message,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val updateState: StateFlow<UpdateState> = gitHubUpdateManager.state

    private val _showStartupUpdatePopup = MutableStateFlow(false)
    val showStartupUpdatePopup: StateFlow<Boolean> = _showStartupUpdatePopup.asStateFlow()

    init {
        batchedMessageLogger.start(applicationScope)
        initializeMslEngine()
        observeServerSelection()
        initializeDefaultServersAndAutoConnect()
        observeLiveIrcEvents()
        syncPreferencesToDefenseEngine()
        refreshVaultEntries()
        checkForUpdatesOnStartup()
    }

    private fun initializeMslEngine() {
        mslScriptEngine.configure(
            hostBridge = object : MslHostBridge {
                override suspend fun sendRawIrc(serverId: Long, rawLine: String) {
                    ircConnectionManager.sendRaw(serverId, rawLine)
                }

                override fun appendEcho(serverId: Long, targetBuffer: String, text: String) {
                    val buf = targetBuffer.ifBlank { targetBufferFor(serverId) }
                    appendLine(serverId, buf, "mSL", text, "NOTICE")
                }

                override fun getActiveBuffer(serverId: Long): String {
                    return _activeBufferByServer.value[serverId].orEmpty()
                }

                override fun getServerInfo(serverId: Long): MslServerInfo {
                    val srv = servers.value.firstOrNull { it.id == serverId }
                    val rt = runtimeStates.value[serverId]
                    val p = preferences.value
                    return MslServerInfo(
                        host = srv?.host.orEmpty(),
                        port = srv?.port ?: 6667,
                        network = rt?.networkName?.ifBlank { null } ?: srv?.network.orEmpty(),
                        nick = rt?.currentNick?.ifBlank { null } ?: srv?.nick ?: p.defaultNick,
                        altNick = srv?.altNick ?: p.defaultAltNick,
                    )
                }

                override fun getScriptDir(): File = mslScriptRepository.scriptDir
            },
            variableStore = object : MslVariableStore {
                override fun loadAll(): Map<String, String> = mslScriptRepository.loadGlobalVariables()
                override fun saveAll(vars: Map<String, String>) = mslScriptRepository.saveGlobalVariables(vars)
            },
            timerScope = applicationScope,
            onGroupStatesChanged = { scriptId, disabledGroups ->
                applicationScope.launch(Dispatchers.IO) {
                    mslScriptRepository.updateDisabledGroups(scriptId, disabledGroups)
                }
            },
        )
        viewModelScope.launch(Dispatchers.IO) {
            for (record in mslScriptRepository.listScripts()) {
                mslScriptEngine.loadScript(
                    id = record.meta.id,
                    fileName = record.meta.fileName,
                    sourceCode = record.sourceCode,
                    enabled = record.meta.enabled,
                    disabledGroups = record.meta.disabledGroups,
                    triggerOnLoad = false,
                    serverId = activeServerId(),
                )
            }
        }
    }

    fun importMslScript(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            mslScriptRepository.importFromUri(uri)
                .onSuccess { record ->
                    mslScriptEngine.loadScript(
                        id = record.meta.id,
                        fileName = record.meta.fileName,
                        sourceCode = record.sourceCode,
                        enabled = true,
                        disabledGroups = record.meta.disabledGroups,
                        triggerOnLoad = true,
                        serverId = activeServerId(),
                    )
                }
                .onFailure { err ->
                    val sid = activeServerId()
                    appendLine(sid, targetBufferFor(sid), "mSL", "*** Script import failed: ${err.message}", "NOTICE")
                }
        }
    }

    fun toggleMslScript(scriptId: String, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            mslScriptRepository.setScriptEnabled(scriptId, enabled)
            mslScriptEngine.setScriptEnabled(scriptId, enabled)
        }
    }

    fun reloadMslScript(scriptId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val record = mslScriptRepository.listScripts().firstOrNull { it.meta.id == scriptId } ?: return@launch
            mslScriptEngine.reloadScript(scriptId, record.sourceCode, serverId = activeServerId())
        }
    }

    fun saveMslScriptSource(scriptId: String, newSource: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = mslScriptRepository.saveScriptSource(scriptId, newSource) ?: return@launch
            mslScriptEngine.reloadScript(scriptId, updated.sourceCode, serverId = activeServerId())
        }
    }

    fun deleteMslScript(scriptId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            mslScriptEngine.unloadScript(scriptId, serverId = activeServerId())
            mslScriptRepository.deleteScript(scriptId)
        }
    }

    fun clearMslConsole() {
        mslScriptEngine.clearConsoleLogs()
    }

    private fun initializeDefaultServersAndAutoConnect() {
        viewModelScope.launch(Dispatchers.IO) {
            cleanupLegacyLiberaSeedSuspend()
            migrateLegacyDefaultIdentitySuspend()
            ensureDefaultBdchatPresetSuspend()
            maybeAutoConnectOnStartupSuspend()
        }
    }

    private suspend fun cleanupLegacyLiberaSeedSuspend() {
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrNull() ?: return
        if (prefs.defaultLiberaCleaned) return
        val all = serverDao.getAll()
        all.filter {
            it.name.equals("Libera.Chat TLS", ignoreCase = true) &&
                it.host.equals("irc.libera.chat", ignoreCase = true) &&
                !it.isDefault
        }.forEach { serverDao.deleteById(it.id) }
        appPreferences.markDefaultLiberaCleaned()
    }

    private suspend fun migrateLegacyDefaultIdentitySuspend() {
        val migrated = appPreferences.migrateLegacyDefaultIdentityIfNeeded()
        if (!migrated) return
        val updatedServers = serverDao.getAll().mapNotNull { srv ->
            DefaultServerPresets.migrateLegacyIdentity(srv)
        }
        if (updatedServers.isNotEmpty()) {
            serverDao.insertAll(updatedServers)
        }
    }

    private suspend fun ensureDefaultBdchatPresetSuspend() {
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrElse { UserPreferencesSnapshot() }
        val all = serverDao.getAll()
        if (all.isEmpty()) {
            val insertedId = serverDao.insert(
                DefaultServerPresets.bdchatPrimary(
                    nick = prefs.defaultNick,
                    altNick = prefs.defaultAltNick,
                    ident = prefs.defaultIdent,
                    realName = prefs.defaultRealName,
                )
            )
            _selectedServerId.value = insertedId
            if (!prefs.defaultBdchatAutoJoinSeeded) {
                appPreferences.markDefaultBdchatAutoJoinSeeded()
            }
            return
        }
        val fillEmptyAutoJoin = !prefs.defaultBdchatAutoJoinSeeded
        val normalized = all.mapNotNull {
            DefaultServerPresets.normalizeLegacyBdchatPreset(it, fillEmptyAutoJoin = fillEmptyAutoJoin)
        }
        if (normalized.isNotEmpty()) {
            serverDao.insertAll(normalized)
        }
        if (fillEmptyAutoJoin) {
            appPreferences.markDefaultBdchatAutoJoinSeeded()
        }
        val effective = all.map { existing ->
            normalized.firstOrNull { it.id == existing.id } ?: existing
        }
        if (effective.none { it.isDefault }) {
            val bdchat = effective.firstOrNull {
                it.host.equals(DefaultServerPresets.BDCHAT_HOST, ignoreCase = true)
            }
            if (bdchat != null) {
                serverDao.insert(bdchat.copy(isDefault = true))
            }
        }
    }

    private fun observeServerSelection() {
        viewModelScope.launch {
            servers.collect { list ->
                if (list.isNotEmpty() && list.none { it.id == _selectedServerId.value }) {
                    _selectedServerId.value = list.firstOrNull { it.isDefault }?.id ?: list.first().id
                }
            }
        }
    }

    private fun syncPreferencesToDefenseEngine() {
        viewModelScope.launch {
            appPreferences.preferencesFlow.collect { p ->
                defenseEngine.updateConfig { current ->
                    current.copy(
                        masterEnabled = p.udsEnabled,
                        floodEnabled = p.floodProtectionEnabled,
                        inviteEnabled = p.inviteProtectionEnabled,
                        profanityEnabled = p.profanityProtectionEnabled,
                        badNickEnabled = p.badNickKickerEnabled,
                        pmBanEnabled = p.pmBanEnabled,
                        autoOpEnabled = p.autoOpEnabled,
                        banDurationSec = p.defaultBanDurationSec,
                    )
                }
            }
        }
    }

    private suspend fun maybeAutoConnectOnStartupSuspend() {
        if (!autoConnectChecked.compareAndSet(false, true)) return
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrNull() ?: return
        if (!prefs.autoConnectOnStartup) return
        val savedServers = serverDao.getAll()
        val toConnect = savedServers.filter { it.autoConnect }.ifEmpty {
            listOfNotNull(savedServers.firstOrNull { it.isDefault } ?: savedServers.firstOrNull())
        }
        for (srv in toConnect) {
            connectServer(srv.id)
        }
    }

    private fun observeLiveIrcEvents() {
        viewModelScope.launch {
            ircEventBus.events.collect { event ->
                viewModelScope.launch(Dispatchers.Default) {
                    mslScriptEngine.dispatchIrcEvent(event)
                }
                val prefs = preferences.value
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
                        val isChan = event.target.startsWith("#") || event.target.startsWith("&")
                        if (isChan) {
                            val chanKey = UserPreferencesSnapshot.channelKey(networkNameFor(sid), event.target)
                            if (chanKey in prefs.blacklistedChannels) return@collect
                        }
                        val buf = if (isChan) event.target else event.senderNick
                        appendLine(
                            serverId = sid,
                            bufferName = buf,
                            sender = event.senderNick,
                            content = event.message,
                            type = if (event.isAction) "ACTION" else "PRIVMSG",
                            ts = event.timestampMillis,
                        )
                    }
                    is IrcEvent.Notice -> {
                        appendLine(
                            serverId = sid,
                            bufferName = targetBufferFor(sid),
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
                        if (!event.willReconnect) {
                            clearChannelBuffers(sid)
                        }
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
                        val myNick = runtimeStates.value[sid]?.currentNick?.ifBlank { null } ?: prefs.defaultNick
                        val isSelf = event.nick.equals(myNick, ignoreCase = true)
                        ensureBuffer(sid, event.channel)
                        if (isSelf && _activeBufferByServer.value[sid].isNullOrBlank()) {
                            selectBuffer(event.channel, sid)
                        }
                        if (!prefs.hideJoinMessages) {
                            appendLine(sid, event.channel, event.nick, "*** ${event.nick} joined ${event.channel}", "JOIN", event.timestampMillis)
                        }
                    }
                    is IrcEvent.Part -> {
                        val myNick = runtimeStates.value[sid]?.currentNick?.ifBlank { null } ?: prefs.defaultNick
                        if (event.nick.equals(myNick, ignoreCase = true)) {
                            removeBuffer(sid, event.channel)
                        } else if (!prefs.hidePartMessages) {
                            appendLine(sid, event.channel, event.nick, "*** ${event.nick} left ${event.channel} (${event.reason})", "PART", event.timestampMillis)
                        }
                    }
                    is IrcEvent.Quit -> {
                        if (!prefs.hideQuitMessages) {
                            appendLine(sid, targetBufferFor(sid), event.nick, "*** ${event.nick} quit (${event.reason})", "QUIT", event.timestampMillis)
                        }
                    }
                    is IrcEvent.NickChange -> {
                        appendLine(sid, targetBufferFor(sid), event.oldNick, "*** ${event.oldNick} is now known as ${event.newNick}", "NOTICE", event.timestampMillis)
                    }
                    is IrcEvent.ModeChange -> {
                        val targetBuf = if (event.target.startsWith("#") || event.target.startsWith("&")) {
                            event.target
                        } else {
                            targetBufferFor(sid)
                        }
                        val argSuffix = if (event.args.isNotEmpty()) " ${event.args.joinToString(" ")}" else ""
                        appendLine(
                            serverId = sid,
                            bufferName = targetBuf,
                            sender = event.setterNick,
                            content = "*** ${event.setterNick} sets mode ${event.modes}$argSuffix",
                            type = "NOTICE",
                            ts = event.timestampMillis,
                        )
                    }
                    is IrcEvent.Kick -> {
                        val myNick = runtimeStates.value[sid]?.currentNick?.ifBlank { null } ?: prefs.defaultNick
                        appendLine(sid, event.channel, event.kickerNick, "*** ${event.targetNick} kicked by ${event.kickerNick} (${event.reason})", "KICK", event.timestampMillis)
                        if (event.targetNick.equals(myNick, ignoreCase = true) && !prefs.autoRejoinOnKick) {
                            removeBuffer(sid, event.channel)
                        }
                    }
                    is IrcEvent.TopicChange -> {
                        _buffersByServer.update { map ->
                            val list = map[sid].orEmpty()
                            val updated = list.map {
                                if (it.name.equals(event.channel, ignoreCase = true)) it.copy(topic = event.topic) else it
                            }
                            map + (sid to updated)
                        }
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
        }
    }

    fun selectServer(serverId: Long) {
        _selectedServerId.value = serverId
    }

    fun selectBuffer(name: String, serverId: Long = activeServerId()) {
        if (name.isBlank()) return
        ensureBuffer(serverId, name)
        val previous = _activeBufferByServer.value[serverId].orEmpty()
        if (!previous.equals(name, ignoreCase = true)) {
            val prevLastId = _messagesByServerAndBuffer.value[serverId]?.get(previous.lowercase())?.lastOrNull()?.id ?: 0L
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                val updated = list.map { tab ->
                    when {
                        previous.isNotBlank() && tab.name.equals(previous, ignoreCase = true) ->
                            tab.copy(lastReadMessageId = prevLastId)
                        tab.name.equals(name, ignoreCase = true) ->
                            tab.copy(unreadCount = 0)
                        else -> tab
                    }
                }
                map + (serverId to updated)
            }
        }
        _activeBufferByServer.update { it + (serverId to name) }
    }

    fun sendUserInput(bufferName: String, rawText: String) {
        val serverId = activeServerId()
        val prefs = preferences.value
        val myNick = runtimeStates.value[serverId]?.currentNick?.ifBlank { null } ?: prefs.defaultNick

        viewModelScope.launch {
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
                            durationSec = udsConfig.value.banDurationSec,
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
                        ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.action(bufferName, rest))
                        appendLine(serverId, bufferName, myNick, rest, "ACTION")
                        if (prefs.loggingEnabled) {
                            batchedMessageLogger.enqueue(
                                ChatMessageEntity(
                                    serverId = serverId,
                                    bufferName = bufferName,
                                    senderNick = myNick,
                                    content = rest,
                                    messageType = "ACTION",
                                    timestampMillis = System.currentTimeMillis(),
                                )
                            )
                        }
                    }
                    "join", "j" -> if (rest.isNotEmpty()) {
                        val tokens = rest.split(" ", limit = 2)
                        val chanToken = tokens[0]
                        val chan = if (chanToken.startsWith("#") || chanToken.startsWith("&")) chanToken else "#$chanToken"
                        val key = tokens.getOrNull(1)?.trim()?.ifBlank { null }
                        ensureBuffer(serverId, chan)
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
                                removeBuffer(serverId, targetChan)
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
                        ensureBuffer(serverId, target)
                        selectBuffer(target, serverId)
                    }
                    "kick", "k" -> {
                        val target = rest.substringBefore(" ")
                        val reason = rest.substringAfter(" ", "")
                        if (target.isNotEmpty() && bufferName.isNotBlank()) {
                            ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.kick(bufferName, target, reason))
                        }
                    }
                    "mode" -> if (rest.isNotEmpty() && bufferName.isNotBlank()) {
                        ircConnectionManager.sendRaw(serverId, "MODE $bufferName $rest")
                    }
                    "raw" -> if (rest.isNotEmpty()) {
                        ircConnectionManager.sendRaw(serverId, rest)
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
                if (_isAway.value && prefs.autoUnawayOnSend) {
                    setAwayStatus(away = false)
                }
                val decorated = applyOutgoingDecoration(rawText, prefs)
                ircConnectionManager.sendMessage(serverId, bufferName, decorated)
                appendLine(serverId, bufferName, myNick, decorated, "PRIVMSG")
                if (prefs.loggingEnabled) {
                    batchedMessageLogger.enqueue(
                        ChatMessageEntity(
                            serverId = serverId,
                            bufferName = bufferName,
                            senderNick = myNick,
                            content = decorated,
                            messageType = "PRIVMSG",
                            timestampMillis = System.currentTimeMillis(),
                        )
                    )
                }
            }
        }
    }

    fun toggleAway() {
        val nextAway = !_isAway.value
        setAwayStatus(away = nextAway, reason = preferences.value.awayDefaultReason)
    }

    private fun setAwayStatus(away: Boolean, reason: String = "") {
        val serverId = activeServerId()
        _isAway.value = away
        viewModelScope.launch {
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
        val prefs = preferences.value
        val chanState = runtimeStates.value[serverId]?.channels?.get(channel.lowercase())
        val bufTab = _buffersByServer.value[serverId]?.firstOrNull { it.name.equals(channel, ignoreCase = true) }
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
        val prefs = preferences.value
        viewModelScope.launch {
            when (action) {
                ChannelAction.LeaveChannel -> {
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.part(channel, prefs.partMessage))
                    if (runtimeStates.value[serverId]?.status != ConnectionStatus.REGISTERED) {
                        removeBuffer(serverId, channel)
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
                ChannelAction.ToggleBookmark -> {
                    appPreferences.toggleBookmarkedChannel(network, channel)
                }
                ChannelAction.ToggleFavorite -> {
                    appPreferences.toggleFavoriteChannel(network, channel)
                }
                is ChannelAction.SaveNote -> {
                    appPreferences.setChannelNote(network, channel, action.note)
                }
                ChannelAction.ClearBuffer -> {
                    val key = channel.lowercase()
                    _messagesByServerAndBuffer.update { map ->
                        val serverMap = map[serverId].orEmpty()
                        map + (serverId to (serverMap - key))
                    }
                    _buffersByServer.update { map ->
                        val list = map[serverId].orEmpty()
                        map + (serverId to list.map {
                            if (it.name.equals(channel, ignoreCase = true)) it.copy(unreadCount = 0) else it
                        })
                    }
                }
                ChannelAction.ToggleBlacklist -> {
                    appPreferences.toggleBlacklistedChannel(network, channel)
                }
                is ChannelAction.ExecuteScriptMenu -> {
                    mslScriptEngine.executeMenuItem(action.menuItemId, serverId, channel)
                }
                ChannelAction.SearchHistory,
                ChannelAction.ExportLog -> Unit // Handled by UI sheet/SAF picker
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
        val banHostmask = if (ialHost.isNotBlank()) {
            "*!*@$ialHost"
        } else {
            "$cleanNick!*@*"
        }
        val isWhitelisted = whitelist.value.any {
            it.entry.equals(cleanNick, ignoreCase = true) ||
                (ialHost.isNotBlank() && it.entry.contains(ialHost, ignoreCase = true))
        }
        val isIgnored = ignores.value.any {
            it.hostmask.equals(cleanNick, ignoreCase = true) ||
                it.hostmask.equals(banHostmask, ignoreCase = true) ||
                it.hostmask.equals("$cleanNick!*@*", ignoreCase = true)
        }
        val isAutoOp = automationModules.shouldAutoOp(cleanNick)
        val isNotified = preferences.value.notifyNicks.any { it.equals(cleanNick, ignoreCase = true) }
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
        val prefs = preferences.value
        val banType = prefs.defaultBanType
        val ial = ircStateTracker.getIalEntry(serverId, cleanNick)
        val feedbackBuf = channel.ifBlank { targetBufferFor(serverId) }
        val reason = payload.reason
        val param = payload.param
        val defaultUserHost = ial?.identAtHost?.ifBlank { null } ?: "*@${ial?.host?.ifBlank { cleanNick } ?: cleanNick}"

        viewModelScope.launch {
            when (payload.action) {
                NickAction.WHOIS -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whois(cleanNick))
                NickAction.WHOWAS -> ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.whowas(cleanNick))
                NickAction.QUERY -> {
                    ensureBuffer(serverId, cleanNick)
                    selectBuffer(cleanNick, serverId)
                }
                NickAction.MENTION,
                NickAction.DCC_SEND -> Unit // Handled by UI composer / SAF picker
                NickAction.TOGGLE_WHITELIST -> {
                    val existing = whitelist.value.firstOrNull { it.entry.equals(cleanNick, ignoreCase = true) }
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
                    val existing = ignores.value.firstOrNull {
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
                    val mask = buildBanMask(cleanNick, ial?.user.orEmpty(), ial?.host.orEmpty(), banType)
                    ircConnectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+b", listOf(mask)))
                }
                NickAction.KICK_BAN -> {
                    val fullHost = if (ial != null && ial.host.isNotBlank()) {
                        "${ial.nick}!${ial.user}@${ial.host}"
                    } else {
                        ""
                    }
                    banManager.kickBanTimed(
                        scope = applicationScope,
                        serverId = serverId,
                        channel = channel,
                        nick = cleanNick,
                        hostmask = fullHost,
                        reason = reason.ifBlank { "Banned" },
                        durationSec = udsConfig.value.banDurationSec,
                    )
                }
                NickAction.TIMED_BAN_30M -> {
                    val fullHost = if (ial != null && ial.host.isNotBlank()) {
                        "${ial.nick}!${ial.user}@${ial.host}"
                    } else {
                        ""
                    }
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
        val ftsQuery = buildFts4Query(query)
        if (ftsQuery == null) {
            _searchResults.value = emptyList()
            return
        }
        searchLogsJob = viewModelScope.launch {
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
        viewModelScope.launch {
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
        viewModelScope.launch {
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
        viewModelScope.launch(Dispatchers.IO) {
            batchedMessageLogger.flushNow()
            runCatching { chatMessageDao.clearAll() }
            _messagesByServerAndBuffer.value = emptyMap()
            _searchResults.value = emptyList()
        }
    }

    fun updateUdsConfig(transform: (UdsConfig) -> UdsConfig) {
        defenseEngine.updateConfig(transform)
        val updated = defenseEngine.config.value
        viewModelScope.launch {
            appPreferences.setDefenseFlags(
                udsEnabled = updated.masterEnabled,
                floodEnabled = updated.floodEnabled,
                inviteEnabled = updated.inviteEnabled,
                profanityEnabled = updated.profanityEnabled,
                badNickEnabled = updated.badNickEnabled,
                pmBanEnabled = updated.pmBanEnabled,
                autoOpEnabled = updated.autoOpEnabled,
                banDurationSec = updated.banDurationSec,
            )
        }
    }

    fun clearRadarEntry(key: String) = defenseEngine.clearRadarEntry(key)
    fun clearAllRadar() = defenseEngine.clearAllRadar()
    fun unbanNow(ban: ActiveTimedBan) {
        viewModelScope.launch { banManager.unbanNow(ban.serverId, ban.channel, ban.mask) }
    }

    fun acceptDccDownload(transferId: Long) {
        dccTransferManager.acceptDownload(applicationScope, transferId) { fileName ->
            mediaStoreDccStorage.openDownloadStream(fileName)
        }
    }

    fun rejectDccTransfer(transferId: Long) {
        dccTransferManager.rejectTransfer(transferId)
    }

    fun sendPassiveDccFile(targetNick: String, fileUri: Uri) {
        val serverId = activeServerId()
        applicationScope.launch(Dispatchers.IO) {
            var displayName = "file.bin"
            var fileSize = 0L
            runCatching {
                appContext.contentResolver.query(
                    fileUri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) displayName = c.getString(0) ?: displayName
                        if (!c.isNull(1)) fileSize = c.getLong(1)
                    }
                }
            }
            if (fileSize <= 0L) {
                fileSize = runCatching {
                    appContext.contentResolver.openAssetFileDescriptor(fileUri, "r")?.use {
                        it.length.coerceAtLeast(0L)
                    } ?: 0L
                }.getOrDefault(0L)
            }
            dccTransferManager.initiatePassiveSend(
                scope = applicationScope,
                serverId = serverId,
                targetNick = targetNick,
                fileName = displayName,
                fileSize = fileSize,
                inputStreamProvider = {
                    runCatching { appContext.contentResolver.openInputStream(fileUri) }.getOrNull()
                },
            )
            appendLine(
                serverId = serverId,
                bufferName = targetBufferFor(serverId),
                sender = "DCC",
                content = "*** [DCC] Sent passive offer to $targetNick: ${DccExtensionBlocklist.sanitizeFileName(displayName)} ($fileSize bytes)",
                type = "NOTICE",
            )
        }
    }

    // --- Settings Persistence APIs ---
    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { appPreferences.setThemeMode(mode) }
    }

    fun setWallpaperOverlay(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setWallpaperOverlay(enabled) }
    }

    fun setWallpaperAlpha(alpha: Float) {
        viewModelScope.launch { appPreferences.setWallpaperAlpha(alpha) }
    }

    fun setMessageFontFamily(family: ChatFontFamily) {
        viewModelScope.launch { appPreferences.setMessageFontFamily(family) }
    }

    fun setMessageFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { appPreferences.setMessageFontSizeSp(sizeSp) }
    }

    fun setMessageSpacingDp(spacingDp: Int) {
        viewModelScope.launch { appPreferences.setMessageSpacingDp(spacingDp) }
    }

    fun setShowTimestamps(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setShowTimestamps(enabled) }
    }

    fun setTimestampFormat(format: String) {
        viewModelScope.launch { appPreferences.setTimestampFormat(format) }
    }

    fun setShowUnreadMarker(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setShowUnreadMarker(enabled) }
    }

    fun setRenderMircColors(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setRenderMircColors(enabled) }
    }

    fun setColorizeNicks(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setColorizeNicks(enabled) }
    }

    fun setShowSendButton(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setShowSendButton(enabled) }
    }

    fun setShowRawCommands(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setShowRawCommands(enabled) }
    }

    fun setTabSortAlphabetical(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setTabSortAlphabetical(enabled) }
    }

    fun setKeepScreenAwake(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setKeepScreenAwake(enabled) }
    }

    fun setPartMessage(msg: String) {
        viewModelScope.launch { appPreferences.setPartMessage(msg) }
    }

    fun setQuitMessage(msg: String) {
        viewModelScope.launch { appPreferences.setQuitMessage(msg) }
    }

    fun setCtcpVersionReply(reply: String) {
        viewModelScope.launch { appPreferences.setCtcpVersionReply(reply) }
    }

    fun setHideJoinMessages(hide: Boolean) {
        viewModelScope.launch { appPreferences.setHideJoinMessages(hide) }
    }

    fun setHidePartMessages(hide: Boolean) {
        viewModelScope.launch { appPreferences.setHidePartMessages(hide) }
    }

    fun setHideQuitMessages(hide: Boolean) {
        viewModelScope.launch { appPreferences.setHideQuitMessages(hide) }
    }

    fun setLoggingEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setLoggingEnabled(enabled) }
    }

    fun setMaxScrollbackLines(lines: Int) {
        viewModelScope.launch { appPreferences.setMaxScrollbackLines(lines) }
    }

    fun setDefaultIdentity(nick: String, altNick: String, ident: String, realName: String) {
        viewModelScope.launch { appPreferences.setDefaultIdentity(nick, altNick, ident, realName) }
    }

    fun setAutoReconnect(enabled: Boolean, delaySec: Int? = null) {
        viewModelScope.launch { appPreferences.setAutoReconnect(enabled, delaySec) }
    }

    fun setAutoRejoinOnKick(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoRejoinOnKick(enabled) }
    }

    fun setAutoConnectOnStartup(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoConnectOnStartup(enabled) }
    }

    fun setLagPingIntervalSec(seconds: Int) {
        viewModelScope.launch { appPreferences.setLagPingIntervalSec(seconds) }
    }

    fun setReconnectOnNetworkHandoff(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setReconnectOnNetworkHandoff(enabled) }
    }

    fun setDccPassiveDefault(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDccPassiveDefault(enabled) }
    }

    fun setDccBlockDangerousExts(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDccBlockDangerousExts(enabled) }
    }

    fun setAwayDefaultReason(reason: String) {
        viewModelScope.launch { appPreferences.setAwayDefaultReason(reason) }
    }

    fun setAwayNickPattern(pattern: String) {
        viewModelScope.launch { appPreferences.setAwayNickPattern(pattern) }
    }

    fun setAutoAway(enabled: Boolean, minutes: Int? = null) {
        viewModelScope.launch { appPreferences.setAutoAway(enabled, minutes) }
    }

    fun setAutoUnawayOnSend(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoUnawayOnSend(enabled) }
    }

    fun setAwayDisableNotifications(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAwayDisableNotifications(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setNotificationsEnabled(enabled) }
    }

    fun setNotifyOnMentions(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setNotifyOnMentions(enabled) }
    }

    fun setNotifyOnPrivateMessages(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setNotifyOnPrivateMessages(enabled) }
    }

    fun setNotifyOnAllMessages(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setNotifyOnAllMessages(enabled) }
    }

    fun setDoNotDisturb(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDoNotDisturb(enabled) }
    }

    fun addHighlightWord(word: String) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return
        val updated = (preferences.value.highlightWords + cleaned).distinctBy { it.lowercase() }
        viewModelScope.launch { appPreferences.setHighlightWords(updated) }
    }

    fun removeHighlightWord(word: String) {
        val updated = preferences.value.highlightWords.filterNot { it.equals(word, ignoreCase = true) }
        viewModelScope.launch { appPreferences.setHighlightWords(updated) }
    }

    fun setEnterKeySends(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setEnterKeySends(enabled) }
    }

    fun setNickCompleteEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setNickCompleteEnabled(enabled) }
    }

    fun setNickCompleteSuffix(suffix: String) {
        viewModelScope.launch { appPreferences.setNickCompleteSuffix(suffix) }
    }

    fun setDecorEnabled(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDecorEnabled(enabled) }
    }

    fun setDecorBold(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDecorBold(enabled) }
    }

    fun setDecorUnderline(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setDecorUnderline(enabled) }
    }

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
    ) {
        viewModelScope.launch {
            appPreferences.setDefenseFlags(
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
        }
    }

    fun setAllowScreenshots(allowed: Boolean) {
        viewModelScope.launch { appPreferences.setAllowScreenshots(allowed) }
    }

    fun setKeepConnectionAlive(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setKeepConnectionAlive(enabled) }
    }

    fun addServiceNick(nick: String) {
        val cleaned = nick.trim()
        if (cleaned.isEmpty()) return
        val updated = (preferences.value.serviceNicks + cleaned).distinctBy { it.lowercase() }
        viewModelScope.launch { appPreferences.setServiceNicks(updated) }
    }

    fun removeServiceNick(nick: String) {
        val updated = preferences.value.serviceNicks.filterNot { it.equals(nick, ignoreCase = true) }
        viewModelScope.launch { appPreferences.setServiceNicks(updated) }
    }

    fun resetAllSettings() {
        viewModelScope.launch { appPreferences.resetAllToDefaults() }
    }

    // --- Server / Ignore / Whitelist / Vault Management ---
    fun saveServer(server: ServerEntity, identifyPassword: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val insertedId = serverDao.insert(server)
            val effectiveId = if (server.id > 0L) server.id else insertedId
            if (identifyPassword != null && effectiveId > 0L) {
                credentialVault.setServerIdentifyPassword(effectiveId, identifyPassword)
                refreshVaultEntries()
            }
        }
    }

    suspend fun getServerIdentifyPassword(serverId: Long): String {
        if (serverId <= 0L) return ""
        return withContext(Dispatchers.IO) {
            runCatching { credentialVault.getServerIdentifyPassword(serverId).orEmpty() }.getOrDefault("")
        }
    }

    fun deleteServer(serverId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            serverDao.deleteById(serverId)
            credentialVault.removeServerIdentifyPassword(serverId)
            if (serverDao.getAll().isEmpty()) {
                ensureDefaultBdchatPresetSuspend()
            }
            refreshVaultEntries()
        }
    }

    fun addIgnoreRule(hostmask: String, network: String = "*") {
        val mask = hostmask.trim()
        if (mask.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            moderationConfigDao.insertIgnores(
                listOf(IgnoreRuleEntity(hostmask = mask, network = network.ifBlank { "*" }, flags = "ALL"))
            )
        }
    }

    fun deleteIgnoreRule(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            moderationConfigDao.deleteIgnoreById(id)
        }
    }

    fun addWhitelistEntry(entry: String) {
        val cleaned = entry.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            moderationConfigDao.insertWhitelist(listOf(WhitelistEntity(entry = cleaned)))
        }
    }

    fun deleteWhitelistEntry(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            moderationConfigDao.deleteWhitelistById(id)
        }
    }

    fun saveNickServCredential(network: String, nick: String, password: String) {
        if (network.isBlank() || nick.isBlank() || password.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            credentialVault.setNickServPassword(network.trim(), nick.trim(), password)
            refreshVaultEntries()
        }
    }

    fun saveSaslCredential(network: String, username: String, password: String) {
        if (network.isBlank() || username.isBlank() || password.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            credentialVault.setSaslCredentials(network.trim(), username.trim(), password)
            refreshVaultEntries()
        }
    }

    fun clearCredentialVault() {
        viewModelScope.launch(Dispatchers.IO) {
            credentialVault.clearAll()
            refreshVaultEntries()
        }
    }

    private fun refreshVaultEntries() {
        viewModelScope.launch(Dispatchers.IO) {
            _vaultEntries.value = runCatching { credentialVault.listEntrySummaries() }.getOrDefault(emptyList())
            _serverIdsWithPassword.value = runCatching { credentialVault.listServerIdsWithPassword() }.getOrDefault(emptySet())
        }
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = appContext.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    fun dismissBatteryPrompt() {
        viewModelScope.launch { appPreferences.setBatteryPromptDismissed(true) }
    }

    // --- GitHub Releases Auto-Updater ---
    private fun checkForUpdatesOnStartup() {
        viewModelScope.launch {
            delay(2_500L)
            val currentState = updateState.value
            if (currentState is UpdateState.Checking || currentState is UpdateState.Downloading) {
                return@launch
            }
            val result = gitHubUpdateManager.checkForUpdate(silent = true)
            if (result is UpdateState.UpdateAvailable) {
                val dismissedTag = appPreferences.preferencesFlow.first().dismissedUpdateTag
                if (!result.tagName.equals(dismissedTag, ignoreCase = true)) {
                    _showStartupUpdatePopup.value = true
                }
            }
        }
    }

    fun checkForUpdatesManual() {
        val currentState = updateState.value
        if (currentState is UpdateState.Checking || currentState is UpdateState.Downloading) return
        viewModelScope.launch {
            gitHubUpdateManager.checkForUpdate(silent = false)
        }
    }

    fun downloadUpdate(update: UpdateState.UpdateAvailable) {
        if (updateState.value is UpdateState.Downloading) return
        viewModelScope.launch {
            gitHubUpdateManager.downloadUpdate(update)
        }
    }

    fun dismissStartupUpdatePopup(dismissTag: String?) {
        _showStartupUpdatePopup.value = false
        if (!dismissTag.isNullOrBlank()) {
            viewModelScope.launch {
                appPreferences.setDismissedUpdateTag(dismissTag)
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean = gitHubUpdateManager.canRequestPackageInstalls()

    fun createUnknownSourcesSettingsIntent() = gitHubUpdateManager.createUnknownSourcesSettingsIntent()

    fun createInstallApkIntent(apkUri: Uri) = gitHubUpdateManager.createInstallApkIntent(apkUri)

    fun connectServer(serverId: Long) {
        _selectedServerId.value = serverId
        IrcConnectionService.startConnect(appContext, serverId)
    }

    fun disconnectServer(serverId: Long) = IrcConnectionService.startDisconnect(appContext, serverId)

    /**
     * Cleanly quits all active IRC connections, closes Ktor sockets, stops and flushes the
     * batched message logger, stops the foreground service and persistent notification,
     * and invokes [onReadyToExit].
     */
    fun shutdownAndExit(onReadyToExit: () -> Unit) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val quitMsg = preferences.value.quitMessage.ifBlank {
                    UserPreferencesSnapshot.DEFAULT_QUIT_MESSAGE
                }
                runCatching {
                    withTimeoutOrNull(1_500L) {
                        ircConnectionManager.disconnectAll(quitMsg)
                    }
                }
                runCatching { batchedMessageLogger.stop() }
                IrcConnectionService.stopNow(appContext)
            }
            onReadyToExit()
        }
    }

    fun importMircFolder(treeUri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true)
            val result = safConfigImporter.importFromTreeUri(treeUri)
            _importState.value = result.fold(
                onSuccess = { ImportUiState(isImporting = false, lastSummary = it) },
                onFailure = { ImportUiState(isImporting = false, errorMessage = it.message ?: "Import failed") },
            )
        }
    }

    private fun activeServerId(): Long {
        val selected = _selectedServerId.value
        if (servers.value.any { it.id == selected } || runtimeStates.value.containsKey(selected)) {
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
            ?: servers.value.firstOrNull { it.isDefault }?.id
            ?: servers.value.firstOrNull()?.id
            ?: 1L
    }

    private fun networkNameFor(serverId: Long): String =
        runtimeStates.value[serverId]?.networkName?.ifBlank { null }
            ?: servers.value.firstOrNull { it.id == serverId }?.network
            ?: "BDCHAT"

    private fun targetBufferFor(serverId: Long): String =
        _activeBufferByServer.value[serverId].orEmpty()

    internal companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L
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

    private fun ensureBuffer(serverId: Long, name: String) {
        if (name.isBlank() || name == "@UDS_Radar") return
        _buffersByServer.update { map ->
            val list = map[serverId].orEmpty()
            if (list.any { it.name.equals(name, ignoreCase = true) }) {
                map
            } else {
                map + (serverId to (list + BufferTabItem(name)))
            }
        }
    }

    private fun removeBuffer(serverId: Long, name: String) {
        val remaining = _buffersByServer.value[serverId].orEmpty()
            .filterNot { it.name.equals(name, ignoreCase = true) }
        _buffersByServer.update { it + (serverId to remaining) }
        if (_activeBufferByServer.value[serverId].equals(name, ignoreCase = true)) {
            val next = remaining.firstOrNull()?.name.orEmpty()
            _activeBufferByServer.update { it + (serverId to next) }
        }
    }

    private fun clearChannelBuffers(serverId: Long) {
        val remaining = _buffersByServer.value[serverId].orEmpty()
            .filterNot { it.name.startsWith("#") || it.name.startsWith("&") }
        _buffersByServer.update { it + (serverId to remaining) }
        val active = _activeBufferByServer.value[serverId].orEmpty()
        if (active.startsWith("#") || active.startsWith("&")) {
            _activeBufferByServer.update { it + (serverId to remaining.firstOrNull()?.name.orEmpty()) }
        }
    }

    private fun appendLine(
        serverId: Long,
        bufferName: String,
        sender: String,
        content: String,
        type: String,
        ts: Long = System.currentTimeMillis(),
    ) {
        if (bufferName.isNotBlank()) {
            ensureBuffer(serverId, bufferName)
        }
        val key = bufferName.lowercase()
        val maxLines = preferences.value.maxScrollbackLines.coerceIn(100, 5000)
        val item = ChatLineItem(
            id = localMsgId.incrementAndGet(),
            bufferName = bufferName,
            senderNick = sender,
            content = content,
            messageType = type,
            timestampMillis = ts,
        )
        _messagesByServerAndBuffer.update { outer ->
            val serverMap = outer[serverId].orEmpty()
            val current = serverMap[key].orEmpty()
            val updated = if (current.size >= maxLines) {
                current.drop(current.size - (maxLines - 1)) + item
            } else {
                current + item
            }
            outer + (serverId to (serverMap + (key to updated)))
        }
        val currentActive = _activeBufferByServer.value[serverId].orEmpty()
        if (bufferName.isNotBlank() && !currentActive.equals(bufferName, ignoreCase = true)) {
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                val updated = list.map {
                    if (it.name.equals(bufferName, ignoreCase = true)) it.copy(unreadCount = it.unreadCount + 1) else it
                }
                map + (serverId to updated)
            }
        }
    }
}

package com.villain.mirc.state

import android.net.Uri
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.ActiveTimedBan
import com.villain.mirc.core.scripting.defense.ThreatRadarEntry
import com.villain.mirc.core.scripting.defense.UdsConfig
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import com.villain.mirc.core.scripting.msl.MslHostBridge
import com.villain.mirc.core.scripting.msl.MslScriptEngine
import com.villain.mirc.core.scripting.msl.MslServerInfo
import com.villain.mirc.core.scripting.msl.MslVariableStore
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.core.storage.scripts.MslScriptRepository
import com.villain.mirc.feature.chat.MslConsoleUiEntry
import com.villain.mirc.feature.chat.MslScriptUiItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

/**
 * Focused state holder for Ultimate Defense Suite (UDS), timed bans, automation modules,
 * and mSL script lifecycle/console logs.
 */
class ScriptingAndDefenseStateHolder(
    private val scope: CoroutineScope,
    private val applicationScope: CoroutineScope,
    private val appPreferences: AppPreferences,
    private val ircConnectionManager: IrcConnectionManager,
    private val automationModules: AutomationModules,
    private val defenseEngine: UltimateDefenseEngine,
    private val banManager: UltimateBanManager,
    private val mslScriptRepository: MslScriptRepository,
    private val mslScriptEngine: MslScriptEngine,
    private val serversProvider: () -> List<ServerEntity>,
    private val runtimeStatesProvider: () -> Map<Long, ServerRuntimeState>,
    private val preferencesProvider: () -> UserPreferencesSnapshot,
    private val activeServerIdProvider: () -> Long,
    private val activeBufferProvider: (Long) -> String,
    private val appendEchoLine: (serverId: Long, targetBuffer: String, sender: String, text: String) -> Unit,
) {
    val udsConfig: StateFlow<UdsConfig> = defenseEngine.config
    val radarEntries: StateFlow<List<ThreatRadarEntry>> = defenseEngine.radar
    val activeBans: StateFlow<List<ActiveTimedBan>> = banManager.activeBans
    val autoOpNicks: StateFlow<Set<String>> = automationModules.autoOpNicks
    val mimicTarget: StateFlow<String?> = automationModules.mimicTarget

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
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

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
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun start() {
        initializeMslEngine()
        syncPreferencesToDefenseEngine()
    }

    private fun initializeMslEngine() {
        mslScriptEngine.configure(
            hostBridge = object : MslHostBridge {
                override suspend fun sendRawIrc(serverId: Long, rawLine: String) {
                    ircConnectionManager.sendRaw(serverId, rawLine)
                }

                override fun appendEcho(serverId: Long, targetBuffer: String, text: String) {
                    appendEchoLine(serverId, targetBuffer, "mSL", text)
                }

                override fun getActiveBuffer(serverId: Long): String = activeBufferProvider(serverId)

                override fun getServerInfo(serverId: Long): MslServerInfo {
                    val srv = serversProvider().firstOrNull { it.id == serverId }
                    val rt = runtimeStatesProvider()[serverId]
                    val p = preferencesProvider()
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
        scope.launch(Dispatchers.IO) {
            for (record in mslScriptRepository.listScripts()) {
                mslScriptEngine.loadScript(
                    id = record.meta.id,
                    fileName = record.meta.fileName,
                    sourceCode = record.sourceCode,
                    enabled = record.meta.enabled,
                    disabledGroups = record.meta.disabledGroups,
                    triggerOnLoad = false,
                    serverId = activeServerIdProvider(),
                )
            }
        }
    }

    private fun syncPreferencesToDefenseEngine() {
        scope.launch {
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

    fun importMslScript(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            mslScriptRepository.importFromUri(uri)
                .onSuccess { record ->
                    mslScriptEngine.loadScript(
                        id = record.meta.id,
                        fileName = record.meta.fileName,
                        sourceCode = record.sourceCode,
                        enabled = true,
                        disabledGroups = record.meta.disabledGroups,
                        triggerOnLoad = true,
                        serverId = activeServerIdProvider(),
                    )
                }
                .onFailure { err ->
                    val sid = activeServerIdProvider()
                    appendEchoLine(sid, "", "mSL", "*** Script import failed: ${err.message}")
                }
        }
    }

    fun toggleMslScript(scriptId: String, enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            mslScriptRepository.setScriptEnabled(scriptId, enabled)
            mslScriptEngine.setScriptEnabled(scriptId, enabled)
        }
    }

    fun reloadMslScript(scriptId: String) {
        scope.launch(Dispatchers.IO) {
            val record = mslScriptRepository.listScripts().firstOrNull { it.meta.id == scriptId } ?: return@launch
            mslScriptEngine.reloadScript(scriptId, record.sourceCode, serverId = activeServerIdProvider())
        }
    }

    fun saveMslScriptSource(scriptId: String, newSource: String) {
        scope.launch(Dispatchers.IO) {
            val updated = mslScriptRepository.saveScriptSource(scriptId, newSource) ?: return@launch
            mslScriptEngine.reloadScript(scriptId, updated.sourceCode, serverId = activeServerIdProvider())
        }
    }

    fun deleteMslScript(scriptId: String) {
        scope.launch(Dispatchers.IO) {
            mslScriptEngine.unloadScript(scriptId, serverId = activeServerIdProvider())
            mslScriptRepository.deleteScript(scriptId)
        }
    }

    fun clearMslConsole() {
        mslScriptEngine.clearConsoleLogs()
    }

    fun updateUdsConfig(transform: (UdsConfig) -> UdsConfig) {
        defenseEngine.updateConfig(transform)
        val updated = defenseEngine.config.value
        scope.launch {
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
        scope.launch { banManager.unbanNow(ban.serverId, ban.channel, ban.mask) }
    }
}

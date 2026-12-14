package com.villain.mirc.ui

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import com.villain.mirc.ImportUiState
import com.villain.mirc.core.irc.dcc.DccTransferItem
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.scripting.defense.ActiveTimedBan
import com.villain.mirc.core.scripting.defense.ThreatRadarEntry
import com.villain.mirc.core.scripting.defense.UdsConfig
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelAction
import com.villain.mirc.feature.chat.ChannelActionState
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.MslConsoleUiEntry
import com.villain.mirc.feature.chat.MslScriptUiItem
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.state.ChatBufferStateHolder
import com.villain.mirc.state.DccAndUpdateStateHolder
import com.villain.mirc.state.ScriptingAndDefenseStateHolder
import com.villain.mirc.state.ServerSettingsStateHolder
import com.villain.mirc.update.UpdateState
import kotlinx.coroutines.flow.StateFlow

/**
 * Immutable snapshot of top-level shell metadata derived per pane.
 */
@Immutable
data class ShellUiState(
    val selectedServerId: Long = -1L,
    val selectedNetworkName: String = "",
    val selectedStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val activeBuffer: String = "",
    val activePort: Int? = null,
    val endpointLabel: String = "IRC",
    val batteryOptimizationIgnored: Boolean = true,
    val isNicklistOpen: Boolean = false,
) {
    val isSelectedConnected: Boolean
        get() = selectedStatus == ConnectionStatus.REGISTERED || selectedStatus == ConnectionStatus.CONNECTED
}

/**
 * Immutable bundle of all callbacks exposed from [MainActivity] / [MainViewModel] to [VillainShellScreen].
 */
@Immutable
data class ShellActions(
    val settingsCallbacks: SettingsCallbacks,
    val onRequestBatteryExemption: () -> Unit,
    val onDismissBatteryPrompt: () -> Unit,
    val onSelectServer: (Long) -> Unit,
    val onConnectServer: (Long) -> Unit,
    val onDisconnectServer: (Long) -> Unit,
    val onReconnectServer: (Long) -> Unit,
    val onSelectBuffer: (String) -> Unit,
    val onSetNicklistOpen: (Boolean) -> Unit = {},
    val onClosePmBuffer: (String) -> Unit,
    val onPartAndCloseChannel: (String) -> Unit,
    val onClearBufferLogs: (String) -> Unit,
    val onSendInput: (String, String) -> Unit,
    val onBuildNickActionContext: (nick: String, channel: String) -> NickActionContext,
    val onNickAction: (nick: String, channel: String, payload: NickActionPayload) -> Unit,
    val onBuildChannelActionState: (channel: String) -> ChannelActionState,
    val onChannelAction: (channel: String, action: ChannelAction) -> Unit,
    val onSearchLogs: (query: String, channelFilter: String?) -> Unit,
    val onExportTodayLogs: () -> Unit,
    val onExportChannelLogs: (channel: String) -> Unit,
    val onUpdateUdsConfig: ((UdsConfig) -> UdsConfig) -> Unit,
    val onClearRadarEntry: (String) -> Unit,
    val onClearAllRadar: () -> Unit,
    val onUnbanNow: (ActiveTimedBan) -> Unit,
    val onAcceptDccDownload: (Long) -> Unit,
    val onRejectDccTransfer: (Long) -> Unit,
    val onSendPassiveDcc: (String) -> Unit,
    val onImportMslScript: () -> Unit,
    val onToggleMslScript: (scriptId: String, enabled: Boolean) -> Unit,
    val onReloadMslScript: (scriptId: String) -> Unit,
    val onSaveMslScriptSource: (scriptId: String, newSource: String) -> Unit,
    val onDeleteMslScript: (scriptId: String) -> Unit,
    val onClearMslConsole: () -> Unit,
    val onDownloadUpdate: (UpdateState.UpdateAvailable) -> Unit,
    val onInstallUpdate: (Uri) -> Unit,
    val onDismissUpdatePopup: (dismissTag: String?) -> Unit,
    val onSetVColorsEnabled: (Boolean) -> Unit = {},
    val onUpdateVColors: (VColorsUpdatePayload) -> Unit = {},
    val onTestVColorsInChat: (String) -> Unit = {},
    val onExitApp: () -> Unit,
)

/**
 * Stable container of narrow [StateFlow] streams passed down to [VillainShellScreen] so each
 * child pane or modal sheet collects only the exact state it renders, preventing root recomposition fan-out.
 */
@Stable
class ShellStateSources(
    val preferences: StateFlow<UserPreferencesSnapshot>,
    val servers: StateFlow<List<ServerEntity>>,
    val ignores: StateFlow<List<IgnoreRuleEntity>>,
    val whitelist: StateFlow<List<WhitelistEntity>>,
    val ignoreCount: StateFlow<Int>,
    val vaultEntries: StateFlow<List<String>>,
    val serverIdsWithPassword: StateFlow<Set<Long>>,
    val importState: StateFlow<ImportUiState>,
    val runtimeStates: StateFlow<Map<Long, ServerRuntimeState>>,
    val selectedServerId: StateFlow<Long>,
    val isAway: StateFlow<Boolean>,
    val activeBuffer: StateFlow<String>,
    val buffers: StateFlow<List<BufferTabItem>>,
    val messagesByBuffer: StateFlow<Map<String, List<ChatLineItem>>>,
    val isNicklistOpen: StateFlow<Boolean>,
    val searchResults: StateFlow<List<ChatLineItem>>,
    val exportStatus: StateFlow<String?>,
    val udsConfig: StateFlow<UdsConfig>,
    val radarEntries: StateFlow<List<ThreatRadarEntry>>,
    val activeBans: StateFlow<List<ActiveTimedBan>>,
    val autoOpNicks: StateFlow<Set<String>>,
    val mimicTarget: StateFlow<String?>,
    val mslScripts: StateFlow<List<MslScriptUiItem>>,
    val mslConsoleLogs: StateFlow<List<MslConsoleUiEntry>>,
    val dccTransfers: StateFlow<List<DccTransferItem>>,
    val updateState: StateFlow<UpdateState>,
    val showStartupUpdatePopup: StateFlow<Boolean>,
) {
    constructor(
        serverSettings: ServerSettingsStateHolder,
        chatBuffers: ChatBufferStateHolder,
        scriptingAndDefense: ScriptingAndDefenseStateHolder,
        dccAndUpdates: DccAndUpdateStateHolder,
    ) : this(
        preferences = serverSettings.preferences,
        servers = serverSettings.servers,
        ignores = serverSettings.ignores,
        whitelist = serverSettings.whitelist,
        ignoreCount = serverSettings.ignoreCount,
        vaultEntries = serverSettings.vaultEntries,
        serverIdsWithPassword = serverSettings.serverIdsWithPassword,
        importState = serverSettings.importState,
        runtimeStates = chatBuffers.runtimeStates,
        selectedServerId = chatBuffers.selectedServerId,
        isAway = chatBuffers.isAway,
        activeBuffer = chatBuffers.activeBuffer,
        buffers = chatBuffers.buffers,
        messagesByBuffer = chatBuffers.messagesByBuffer,
        isNicklistOpen = chatBuffers.isNicklistOpen,
        searchResults = chatBuffers.searchResults,
        exportStatus = chatBuffers.exportStatus,
        udsConfig = scriptingAndDefense.udsConfig,
        radarEntries = scriptingAndDefense.radarEntries,
        activeBans = scriptingAndDefense.activeBans,
        autoOpNicks = scriptingAndDefense.autoOpNicks,
        mimicTarget = scriptingAndDefense.mimicTarget,
        mslScripts = scriptingAndDefense.mslScripts,
        mslConsoleLogs = scriptingAndDefense.mslConsoleLogs,
        dccTransfers = dccAndUpdates.dccTransfers,
        updateState = dccAndUpdates.updateState,
        showStartupUpdatePopup = dccAndUpdates.showStartupUpdatePopup,
    )
}

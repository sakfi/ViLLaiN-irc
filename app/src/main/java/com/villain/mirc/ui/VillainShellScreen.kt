package com.villain.mirc.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowWidthSizeClass
import com.villain.mirc.BuildConfig
import com.villain.mirc.ImportUiState
import com.villain.mirc.R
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
import com.villain.mirc.feature.chat.ChannelActionSheet
import com.villain.mirc.feature.chat.ChannelActionState
import com.villain.mirc.feature.chat.ChatDisplaySettings
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.ChatWorkspace
import com.villain.mirc.feature.chat.LogSearchSheet
import com.villain.mirc.feature.chat.MslConsoleUiEntry
import com.villain.mirc.feature.chat.MslScriptUiItem
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.NickActionSheet
import com.villain.mirc.feature.chat.ScriptManagerSheet
import com.villain.mirc.feature.defense.DefenseRadarScreen
import com.villain.mirc.update.GitHubReleaseParser
import com.villain.mirc.update.UpdateState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VillainShellScreen(
    prefs: UserPreferencesSnapshot,
    servers: List<ServerEntity>,
    selectedServerId: Long,
    ignores: List<IgnoreRuleEntity>,
    whitelist: List<WhitelistEntity>,
    autoOpNicks: Set<String>,
    mimicTarget: String?,
    vaultEntries: List<String>,
    serverIdsWithPassword: Set<Long>,
    isAway: Boolean,
    batteryOptimizationIgnored: Boolean,
    runtimeStates: Map<Long, ServerRuntimeState>,
    udsConfig: UdsConfig,
    radarEntries: List<ThreatRadarEntry>,
    activeBans: List<ActiveTimedBan>,
    dccTransfers: List<DccTransferItem>,
    buffers: List<BufferTabItem>,
    activeBuffer: String,
    messagesByBuffer: Map<String, List<ChatLineItem>>,
    ignoreCount: Int,
    importState: ImportUiState,
    searchResults: List<ChatLineItem>,
    exportStatus: String?,
    showBatteryPrompt: Boolean,
    settingsCallbacks: SettingsCallbacks,
    onRequestBatteryExemption: () -> Unit,
    onDismissBatteryPrompt: () -> Unit,
    onSelectServer: (Long) -> Unit,
    onConnectServer: (Long) -> Unit,
    onDisconnectServer: (Long) -> Unit,
    onSelectBuffer: (String) -> Unit,
    onSendInput: (String, String) -> Unit,
    onBuildNickActionContext: (nick: String, channel: String) -> NickActionContext,
    onNickAction: (nick: String, channel: String, payload: NickActionPayload) -> Unit,
    onBuildChannelActionState: (channel: String) -> ChannelActionState,
    onChannelAction: (channel: String, action: ChannelAction) -> Unit,
    onSearchLogs: (query: String, channelFilter: String?) -> Unit,
    onExportTodayLogs: () -> Unit,
    onExportChannelLogs: (channel: String) -> Unit,
    onUpdateUdsConfig: ((UdsConfig) -> UdsConfig) -> Unit,
    onClearRadarEntry: (String) -> Unit,
    onClearAllRadar: () -> Unit,
    onUnbanNow: (ActiveTimedBan) -> Unit,
    onAcceptDccDownload: (Long) -> Unit,
    onRejectDccTransfer: (Long) -> Unit,
    onSendPassiveDcc: (String) -> Unit,
    mslScripts: List<MslScriptUiItem>,
    mslConsoleLogs: List<MslConsoleUiEntry>,
    onImportMslScript: () -> Unit,
    onToggleMslScript: (scriptId: String, enabled: Boolean) -> Unit,
    onReloadMslScript: (scriptId: String) -> Unit,
    onSaveMslScriptSource: (scriptId: String, newSource: String) -> Unit,
    onDeleteMslScript: (scriptId: String) -> Unit,
    onClearMslConsole: () -> Unit,
    updateState: UpdateState,
    showStartupUpdatePopup: Boolean,
    onDownloadUpdate: (UpdateState.UpdateAvailable) -> Unit,
    onInstallUpdate: (Uri) -> Unit,
    onDismissUpdatePopup: (dismissTag: String?) -> Unit,
    onExitApp: () -> Unit,
) {
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val isCompact = windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showNickSheet by remember { mutableStateOf(false) }
    var showLogSearch by remember { mutableStateOf(false) }
    var logSearchChannelFilter by remember { mutableStateOf<String?>(null) }
    var showDccSheet by remember { mutableStateOf(false) }
    var showScriptManager by remember { mutableStateOf(false) }
    var showRadar by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var selectedNickForAction by remember { mutableStateOf<String?>(null) }
    var selectedChannelForAction by remember { mutableStateOf<String?>(null) }
    var pendingInsertText by remember { mutableStateOf<String?>(null) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = showSettings) {
        showSettings = false
    }

    BackHandler(enabled = !showSettings && showRadar) {
        showRadar = false
    }

    val selectedServer = remember(servers, selectedServerId) {
        servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
    }
    val selectedRuntime = runtimeStates[selectedServerId]
    val selectedStatus = selectedRuntime?.status ?: ConnectionStatus.DISCONNECTED
    val isSelectedConnected = selectedStatus == ConnectionStatus.REGISTERED || selectedStatus == ConnectionStatus.CONNECTED
    val selectedNetworkName = selectedRuntime?.networkName?.ifBlank { null }
        ?: selectedServer?.network
        ?: ""

    val activeNicks = remember(runtimeStates, selectedServerId, activeBuffer) {
        if (activeBuffer.isBlank()) {
            emptyList()
        } else {
            runtimeStates[selectedServerId]
                ?.channels
                ?.get(activeBuffer.lowercase())
                ?.users
                ?.values
                ?.asSequence()
                ?.map { it.displayName }
                ?.sortedWith(
                    compareBy<String>(
                        { nickPrefixRank(it) },
                        { it.trimStart('~', '&', '@', '%', '+').lowercase() },
                    )
                )
                ?.toList()
                .orEmpty()
        }
    }

    val activeNick = remember(runtimeStates, selectedServerId, prefs.defaultNick) {
        runtimeStates[selectedServerId]
            ?.currentNick
            ?.ifBlank { null }
            ?: prefs.defaultNick
    }

    val activePort = selectedRuntime?.activePort ?: selectedServer?.port
    val endpointLabel = selectedServer?.let { srv ->
        val portNum = activePort ?: srv.port
        "${selectedNetworkName.ifBlank { srv.network }} (${srv.host}:$portNum)"
    } ?: selectedNetworkName.ifBlank { "IRC" }

    val topBarSubtitle = when {
        showRadar -> "@UDS_Radar"
        activeBuffer.isNotBlank() -> {
            val portSuffix = activePort?.let { " • :$it" }.orEmpty()
            "$activeBuffer$portSuffix"
        }
        selectedStatus == ConnectionStatus.REGISTERED -> "Connected • $endpointLabel"
        selectedStatus == ConnectionStatus.CONNECTING || selectedStatus == ConnectionStatus.CONNECTED ->
            "Connecting • $endpointLabel"
        else -> "Disconnected • $endpointLabel"
    }
    val canOpenChannelActions = !showRadar && (activeBuffer.startsWith("#") || activeBuffer.startsWith("&"))

    if (showSettings) {
        val wiredCallbacks = remember(settingsCallbacks) {
            settingsCallbacks.copy(
                onOpenLogSearch = {
                    logSearchChannelFilter = null
                    showLogSearch = true
                },
                onOpenDefenseRadar = {
                    showSettings = false
                    showRadar = true
                },
                onOpenDccTransfers = {
                    showDccSheet = true
                },
                onOpenScriptManager = {
                    showScriptManager = true
                },
            )
        }
        SettingsScreen(
            prefs = prefs,
            servers = servers,
            ignores = ignores,
            whitelist = whitelist,
            vaultEntries = vaultEntries,
            serverIdsWithPassword = serverIdsWithPassword,
            isAway = isAway,
            batteryOptimizationIgnored = batteryOptimizationIgnored,
            dccTransferCount = dccTransfers.size,
            radarEntryCount = radarEntries.size,
            activeBanCount = activeBans.size,
            mslScriptCount = mslScripts.size,
            mslActiveScriptCount = mslScripts.count { it.enabled },
            importState = importState,
            updateState = updateState,
            callbacks = wiredCallbacks,
            onClose = { showSettings = false },
        )
    } else {
        val displaySettings = remember(prefs, activeNick, activeNicks) {
            ChatDisplaySettings(
                showUnreadMarker = prefs.showUnreadMarker,
                showTimestamps = prefs.showTimestamps,
                timestampFormat = prefs.timestampFormat,
                fontSizeSp = prefs.messageFontSizeSp,
                fontFamilyName = prefs.messageFontFamily.name,
                messageSpacingDp = prefs.messageSpacingDp,
                renderMircColors = prefs.renderMircColors,
                colorizeNicks = prefs.colorizeNicks,
                showSendButton = prefs.showSendButton,
                enterKeySends = prefs.enterKeySends,
                highlightWords = prefs.highlightWords,
                currentNick = activeNick,
                nickCompleteEnabled = prefs.nickCompleteEnabled,
                nickCompleteSuffix = prefs.nickCompleteSuffix,
                activeNicks = activeNicks,
                hasDarkWallpaperScrim = prefs.wallpaperOverlayEnabled,
            )
        }

        val contentBody: @Composable () -> Unit = {
            val wallpaperOpacity = if (prefs.wallpaperOverlayEnabled) {
                prefs.wallpaperAlpha.coerceIn(0f, 1f)
            } else {
                0f
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (prefs.wallpaperOverlayEnabled) Color.Black else Color.Transparent),
            ) {
                if (prefs.wallpaperOverlayEnabled) {
                    if (wallpaperOpacity > 0f) {
                        Image(
                            painter = painterResource(id = R.drawable.bg_villain_wallpaper),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 1f - wallpaperOpacity)),
                    )
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    if (showBatteryPrompt) {
                        Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                            BatteryOptimizationCard(
                                onAllow = onRequestBatteryExemption,
                                onDismiss = onDismissBatteryPrompt,
                            )
                        }
                    }

                    if (showRadar) {
                        DefenseRadarScreen(
                            config = udsConfig,
                            radarEntries = radarEntries,
                            activeBans = activeBans,
                            onUpdateConfig = onUpdateUdsConfig,
                            onClearEntry = onClearRadarEntry,
                            onClearAll = onClearAllRadar,
                            onUnbanNow = onUnbanNow,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        ChatWorkspace(
                            buffers = buffers,
                            activeBufferName = activeBuffer,
                            messagesByBuffer = messagesByBuffer,
                            showUnreadMarker = prefs.showUnreadMarker,
                            onSendInput = onSendInput,
                            onNickClicked = { selectedNickForAction = it },
                            displaySettings = displaySettings,
                            isConnected = isSelectedConnected,
                            selectedNetworkName = selectedNetworkName,
                            pendingInsertText = pendingInsertText,
                            onPendingInsertConsumed = { pendingInsertText = null },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        val topBarTitle: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (canOpenChannelActions) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedChannelForAction = activeBuffer }
                        .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
                } else {
                    Modifier
                },
            ) {
                Image(
                    painter = painterResource(id = R.drawable.bg_villain_icon),
                    contentDescription = "ViLLaiN Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(verticalArrangement = Arrangement.Center) {
                    Text(
                        text = "ViLLaiN mIRC",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = topBarSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (canOpenChannelActions) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val topBarActions: @Composable () -> Unit = {
            IconButton(
                onClick = {
                    logSearchChannelFilter = null
                    showLogSearch = true
                },
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search & Export Logs")
            }
            if (isCompact) {
                IconButton(onClick = { showNickSheet = true }) {
                    Icon(Icons.Default.Group, contentDescription = "Nicklist")
                }
            }
        }

        val sidebar: @Composable () -> Unit = {
            ServerChannelSidebar(
                servers = servers,
                selectedServerId = selectedServerId,
                selectedNetworkName = selectedNetworkName,
                isSelectedConnected = isSelectedConnected,
                runtimeStates = runtimeStates,
                buffers = buffers,
                activeBuffer = activeBuffer,
                favoriteChannels = prefs.favoriteChannels,
                ignoreCount = ignoreCount,
                vaultCount = vaultEntries.size,
                onSelectServer = onSelectServer,
                onConnectServer = onConnectServer,
                onDisconnectServer = onDisconnectServer,
                onOpenSettings = {
                    if (isCompact) scope.launch { drawerState.close() }
                    showSettings = true
                },
                onExitApp = {
                    if (isCompact) scope.launch { drawerState.close() }
                    showExitConfirmDialog = true
                },
                onSelectBuffer = { buf ->
                    showRadar = false
                    onSelectBuffer(buf)
                    if (isCompact) scope.launch { drawerState.close() }
                },
                onLongPressChannel = { chan ->
                    if (isCompact) scope.launch { drawerState.close() }
                    selectedChannelForAction = chan
                },
            )
        }

        if (isCompact) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(modifier = Modifier.width(300.dp)) { sidebar() }
                },
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { topBarTitle() },
                            navigationIcon = {
                                if (showRadar) {
                                    IconButton(onClick = { showRadar = false }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Chat")
                                    }
                                } else {
                                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                        Icon(Icons.Default.Menu, contentDescription = "Channels")
                                    }
                                }
                            },
                            actions = { topBarActions() },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                            .imePadding()
                            .fillMaxSize(),
                    ) { contentBody() }
                }
            }

            if (showNickSheet) {
                ModalBottomSheet(onDismissRequest = { showNickSheet = false }) {
                    NicklistPanel(
                        nicks = activeNicks,
                        onNickClick = { nick ->
                            showNickSheet = false
                            selectedNickForAction = nick
                        },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                    )
                }
            }
        } else {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { topBarTitle() },
                        navigationIcon = {
                            if (showRadar) {
                                IconButton(onClick = { showRadar = false }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Chat")
                                }
                            }
                        },
                        actions = { topBarActions() },
                    )
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding()
                        .fillMaxSize(),
                ) {
                    Surface(modifier = Modifier.width(270.dp).fillMaxHeight()) { sidebar() }
                    VerticalDivider()
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) { contentBody() }
                    VerticalDivider()
                    Surface(modifier = Modifier.width(210.dp).fillMaxHeight()) {
                        NicklistPanel(
                            nicks = activeNicks,
                            onNickClick = { selectedNickForAction = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    // Modal Action & Tool Sheets (rendered outside Settings/Chat branch so they work from both)
    selectedNickForAction?.let { nick ->
        val nickContext = remember(
            nick,
            activeBuffer,
            runtimeStates,
            ignores,
            whitelist,
            autoOpNicks,
            mimicTarget,
            prefs.notifyNicks,
            mslScripts,
        ) {
            onBuildNickActionContext(nick, activeBuffer)
        }
        NickActionSheet(
            contextInfo = nickContext,
            confirmBeforeKickBan = prefs.confirmBeforeKickBan,
            onAction = { payload ->
                when (payload.action) {
                    NickAction.MENTION -> {
                        pendingInsertText = "${nickContext.cleanNick}${prefs.nickCompleteSuffix}"
                    }
                    NickAction.DCC_SEND -> {
                        onSendPassiveDcc(nickContext.cleanNick)
                    }
                    else -> {
                        onNickAction(nick, activeBuffer, payload)
                    }
                }
            },
            onDismiss = { selectedNickForAction = null },
        )
    }

    selectedChannelForAction?.let { chan ->
        val channelState = remember(
            chan,
            runtimeStates,
            buffers,
            prefs.bookmarkedChannels,
            prefs.favoriteChannels,
            prefs.channelNotes,
            prefs.blacklistedChannels,
            mslScripts,
        ) {
            onBuildChannelActionState(chan)
        }
        ChannelActionSheet(
            state = channelState,
            onAction = { action ->
                when (action) {
                    ChannelAction.SearchHistory -> {
                        logSearchChannelFilter = chan
                        showLogSearch = true
                    }
                    ChannelAction.ExportLog -> {
                        onExportChannelLogs(chan)
                    }
                    else -> {
                        onChannelAction(chan, action)
                    }
                }
            },
            onDismiss = { selectedChannelForAction = null },
        )
    }

    if (showLogSearch) {
        LogSearchSheet(
            results = searchResults,
            exportStatus = exportStatus,
            onSearch = onSearchLogs,
            onExportTodayLogs = onExportTodayLogs,
            onExportChannelLogs = onExportChannelLogs,
            onDismiss = {
                showLogSearch = false
                logSearchChannelFilter = null
            },
            initialChannelFilter = logSearchChannelFilter,
        )
    }

    if (showDccSheet) {
        DccTransfersSheet(
            transfers = dccTransfers,
            onAcceptDownload = onAcceptDccDownload,
            onRejectTransfer = onRejectDccTransfer,
            onSendPassiveFile = onSendPassiveDcc,
            onDismiss = { showDccSheet = false },
        )
    }

    if (showScriptManager) {
        ScriptManagerSheet(
            scripts = mslScripts,
            consoleLogs = mslConsoleLogs,
            onImportScript = onImportMslScript,
            onToggleScript = onToggleMslScript,
            onReloadScript = onReloadMslScript,
            onSaveScriptSource = onSaveMslScriptSource,
            onDeleteScript = onDeleteMslScript,
            onClearConsole = onClearMslConsole,
            onDismiss = { showScriptManager = false },
        )
    }

    if (showStartupUpdatePopup) {
        StartupUpdateAvailableDialog(
            updateState = updateState,
            onDownload = onDownloadUpdate,
            onInstall = onInstallUpdate,
            onLater = { tag -> onDismissUpdatePopup(tag) },
        )
    }

    if (showExitConfirmDialog) {
        ExitConfirmationDialog(
            onDismiss = { showExitConfirmDialog = false },
            onConfirmExit = {
                showExitConfirmDialog = false
                onExitApp()
            },
        )
    }
}

@Composable
private fun ExitConfirmationDialog(
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = {
            Text(
                text = "Exit ViLLaiN Irc?",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = "Are you sure you want to close the app? All active IRC connections and background sessions will be disconnected.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmExit,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("Exit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun StartupUpdateAvailableDialog(
    updateState: UpdateState,
    onDownload: (UpdateState.UpdateAvailable) -> Unit,
    onInstall: (Uri) -> Unit,
    onLater: (dismissTag: String?) -> Unit,
) {
    val activeTag = (updateState as? UpdateState.UpdateAvailable)?.tagName
    val isDownloading = updateState is UpdateState.Downloading

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) onLater(null)
        },
        icon = {
            Icon(
                imageVector = Icons.Default.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            val titleText = when (updateState) {
                is UpdateState.UpdateAvailable -> "Update Available"
                is UpdateState.Downloading -> "Downloading Update..."
                is UpdateState.ReadyToInstall -> "Ready to Install"
                is UpdateState.Error -> "Update Failed"
                else -> "ViLLaiN Irc Update"
            }
            Text(titleText, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (updateState) {
                    is UpdateState.UpdateAvailable -> {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} → v${updateState.latestVersion}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        val sizeText = GitHubReleaseParser.formatByteSize(updateState.apkSizeBytes)
                        val assetText = if (updateState.apkFileName.isNotBlank()) {
                            "${updateState.apkFileName} • $sizeText"
                        } else {
                            "APK size: $sizeText"
                        }
                        Text(
                            text = assetText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        val notes = updateState.releaseNotes.ifBlank {
                            "New improvements and bug fixes for ViLLaiN Irc Android."
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 200.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                            ) {
                                Text(
                                    text = notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    is UpdateState.Downloading -> {
                        Text(
                            text = "Downloading ViLLaiN Irc v${updateState.latestVersion}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        if (updateState.totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (updateState.progressPercent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val downloadedLabel = GitHubReleaseParser.formatByteSize(updateState.downloadedBytes)
                        val totalLabel = if (updateState.totalBytes > 0L) {
                            " / ${GitHubReleaseParser.formatByteSize(updateState.totalBytes)}"
                        } else {
                            ""
                        }
                        Text(
                            text = "${updateState.progressPercent}% ($downloadedLabel$totalLabel)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    is UpdateState.ReadyToInstall -> {
                        Text(
                            text = "ViLLaiN Irc v${updateState.latestVersion} is ready to install.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Tap Install Now to launch the Android Package Installer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    is UpdateState.Error -> {
                        Text(
                            text = updateState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (updateState) {
                is UpdateState.UpdateAvailable -> {
                    Button(onClick = { onDownload(updateState) }) {
                        Text("Update Now")
                    }
                }
                is UpdateState.Downloading -> {
                    Button(onClick = {}, enabled = false) {
                        Text("${updateState.progressPercent}%")
                    }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstall(updateState.apkUri) }) {
                        Text("Install Now")
                    }
                }
                else -> {
                    Button(onClick = { onLater(null) }) {
                        Text("Close")
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                TextButton(onClick = { onLater(activeTag) }) {
                    Text(if (updateState is UpdateState.UpdateAvailable) "Later" else "Dismiss")
                }
            }
        },
    )
}

@Composable
private fun BatteryOptimizationCard(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Keep IRC Alive in Background", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
            Text(
                "Exclude ViLLaiN mIRC from Android battery optimization so TCP/TLS sockets survive Doze mode.",
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAllow) { Text("Allow Unrestricted") }
                TextButton(onClick = onDismiss) { Text("Later") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ServerChannelSidebar(
    servers: List<ServerEntity>,
    selectedServerId: Long,
    selectedNetworkName: String,
    isSelectedConnected: Boolean,
    runtimeStates: Map<Long, ServerRuntimeState>,
    buffers: List<BufferTabItem>,
    activeBuffer: String,
    favoriteChannels: Set<String>,
    ignoreCount: Int,
    vaultCount: Int,
    onSelectServer: (Long) -> Unit,
    onConnectServer: (Long) -> Unit,
    onDisconnectServer: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onExitApp: () -> Unit,
    onSelectBuffer: (String) -> Unit,
    onLongPressChannel: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
        Text("NETWORKS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(6.dp))
        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(servers, key = { it.id }) { srv ->
                val runtime = runtimeStates[srv.id]
                val status = runtime?.status ?: ConnectionStatus.DISCONNECTED
                val isConnected = status != ConnectionStatus.DISCONNECTED
                val isSelected = srv.id == selectedServerId
                val displayedPort = runtime?.activePort ?: srv.port
                Surface(
                    onClick = { onSelectServer(srv.id) },
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                text = "${srv.network} (${srv.host}:$displayedPort${if (srv.useTls) " TLS" else ""})",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val lagText = runtime?.lagMs?.let { " • ${it}ms" }.orEmpty()
                            Text(
                                text = "${status.name}$lagText",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (status == ConnectionStatus.REGISTERED) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        OutlinedButton(
                            onClick = { if (isConnected) onDisconnectServer(srv.id) else onConnectServer(srv.id) },
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isConnected) "Drop" else "Join", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp)) }

            item {
                val sectionTitle = if (selectedNetworkName.isNotBlank()) {
                    "CHANNELS • $selectedNetworkName"
                } else {
                    "CHANNELS"
                }
                Text(sectionTitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }

            if (buffers.isEmpty()) {
                item(key = "channels_empty") {
                    Text(
                        text = if (isSelectedConnected) {
                            "No channels joined yet. Use /join #channel to enter a room."
                        } else {
                            "No active channels. Connect to a network above to join channels."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    )
                }
            } else {
                items(buffers, key = { it.name }) { tab ->
                    val isChannel = tab.name.startsWith("#") || tab.name.startsWith("&")
                    val isFav = isChannel &&
                        UserPreferencesSnapshot.channelKey(selectedNetworkName, tab.name) in favoriteChannels
                    Surface(
                        color = if (tab.name.equals(activeBuffer, ignoreCase = true)) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .combinedClickable(
                                onClick = { onSelectBuffer(tab.name) },
                                onLongClick = if (isChannel) {
                                    { onLongPressChannel(tab.name) }
                                } else {
                                    null
                                },
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (isFav) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = "Favorite",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = tab.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (tab.unreadCount > 0) {
                                Text(
                                    text = tab.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        Text(
            text = "Ignores: $ignoreCount • Vault: ${if (vaultCount == 0) "Empty" else "$vaultCount key(s)"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Settings")
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = onExitApp,
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.16f),
                contentColor = MaterialTheme.colorScheme.error,
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Exit")
        }
    }
}

@Composable
private fun NicklistPanel(
    nicks: List<String>,
    onNickClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(12.dp)) {
        Text("NICKLIST (${nicks.size})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        if (nicks.isEmpty()) {
            Text(
                text = "No users in active buffer",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(nicks, key = { it }) { nick ->
                    Text(
                        text = nick,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onNickClick(nick) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

private fun nickPrefixRank(displayName: String): Int = when (displayName.firstOrNull()) {
    '~' -> 0
    '&' -> 1
    '@' -> 2
    '%' -> 3
    '+' -> 4
    else -> 5
}

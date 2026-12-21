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
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowWidthSizeClass
import com.villain.mirc.BufferKey
import com.villain.mirc.BuildConfig
import com.villain.mirc.R
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.ServerRuntimeState
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelAction
import com.villain.mirc.feature.chat.ChannelActionSheet
import com.villain.mirc.feature.chat.ChannelNicklistPanel
import com.villain.mirc.feature.chat.ChatDisplaySettings
import com.villain.mirc.feature.chat.ChatWorkspace
import com.villain.mirc.feature.chat.LogSearchSheet
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.NickActionSheet
import com.villain.mirc.feature.chat.RightSideNicklistDragState
import com.villain.mirc.feature.chat.RightSideNicklistDrawer
import com.villain.mirc.feature.chat.ScriptManagerSheet
import com.villain.mirc.feature.chat.rememberRightSideNicklistDragState
import com.villain.mirc.feature.chat.rightEdgeNicklistSwipe
import com.villain.mirc.feature.defense.DefenseRadarScreen
import com.villain.mirc.update.GitHubReleaseParser
import com.villain.mirc.update.UpdateState
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VillainShellScreen(
    stateSources: ShellStateSources,
    batteryOptimizationIgnored: Boolean,
    actions: ShellActions,
    notificationOpenSignal: Int = 0,
) {
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val isCompact = windowSizeClass.windowWidthSizeClass == WindowWidthSizeClass.COMPACT
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    var showLogSearch by remember { mutableStateOf(false) }
    var logSearchChannelFilter by remember { mutableStateOf<String?>(null) }
    var showDccSheet by remember { mutableStateOf(false) }
    var showScriptManager by remember { mutableStateOf(false) }
    var showVColorsStudio by remember { mutableStateOf(false) }
    var showRadar by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var openServersOnSettingsStart by remember { mutableStateOf(false) }
    var selectedNickForAction by remember { mutableStateOf<String?>(null) }
    var selectedChannelForAction by remember { mutableStateOf<String?>(null) }
    var drawerContextTarget by remember { mutableStateOf<DrawerContextTarget?>(null) }
    var serverPendingDelete by remember { mutableStateOf<ServerEntity?>(null) }
    var pendingInsertText by remember { mutableStateOf<String?>(null) }
    var showExitConfirmDialog by remember { mutableStateOf(false) }

    LaunchedEffect(notificationOpenSignal) {
        if (notificationOpenSignal > 0) {
            showSettings = false
            openServersOnSettingsStart = false
            showRadar = false
        }
    }

    BackHandler(enabled = showSettings) {
        showSettings = false
        openServersOnSettingsStart = false
    }

    BackHandler(enabled = !showSettings && showRadar) {
        showRadar = false
    }

    if (showSettings) {
        SettingsPaneHost(
            stateSources = stateSources,
            batteryOptimizationIgnored = batteryOptimizationIgnored,
            actions = actions,
            openServersOnStart = openServersOnSettingsStart,
            onOpenLogSearch = {
                logSearchChannelFilter = null
                showLogSearch = true
            },
            onOpenDefenseRadar = {
                showSettings = false
                showRadar = true
            },
            onOpenDccTransfers = { showDccSheet = true },
            onOpenScriptManager = { showScriptManager = true },
            onOpenVColorsStudio = { showVColorsStudio = true },
            onClose = {
                showSettings = false
                openServersOnSettingsStart = false
            },
        )
    } else {
        val contentBody: @Composable () -> Unit = {
            WallpaperBackgroundHost(stateSources = stateSources) {
                Column(modifier = Modifier.fillMaxSize()) {
                    BatteryPromptHost(
                        stateSources = stateSources,
                        batteryOptimizationIgnored = batteryOptimizationIgnored,
                        onAllow = actions.onRequestBatteryExemption,
                        onDismiss = actions.onDismissBatteryPrompt,
                    )

                    if (showRadar) {
                        DefenseRadarPaneHost(
                            stateSources = stateSources,
                            actions = actions,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        ChatPaneHost(
                            stateSources = stateSources,
                            actions = actions,
                            pendingInsertText = pendingInsertText,
                            onPendingInsertConsumed = { pendingInsertText = null },
                            onNickClicked = { selectedNickForAction = it },
                            onOpenBuffer = { targetBuf ->
                                showRadar = false
                                actions.onSelectBuffer(targetBuf)
                            },
                            onOpenVColorsStudio = { showVColorsStudio = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        val topBarTitle: @Composable () -> Unit = {
            TopBarStatusTitleHost(
                stateSources = stateSources,
                showRadar = showRadar,
                onOpenChannelActions = { chan -> selectedChannelForAction = chan },
            )
        }

        val topBarActions: @Composable () -> Unit = {
            IconButton(
                onClick = {
                    logSearchChannelFilter = null
                    showLogSearch = true
                },
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(Icons.Default.Search, contentDescription = "Search & Export Logs")
            }
            if (isCompact) {
                NicklistToggleIconButtonHost(
                    stateSources = stateSources,
                    onSetNicklistOpen = actions.onSetNicklistOpen,
                )
            }
        }

        val sidebar: @Composable () -> Unit = {
            DrawerSidebarHost(
                stateSources = stateSources,
                actions = actions,
                onOpenSettings = {
                    if (isCompact) scope.launch { drawerState.close() }
                    openServersOnSettingsStart = false
                    showSettings = true
                },
                onExitApp = {
                    if (isCompact) scope.launch { drawerState.close() }
                    showExitConfirmDialog = true
                },
                onSelectBuffer = { buf ->
                    showRadar = false
                    actions.onSelectBuffer(buf)
                    if (isCompact) scope.launch { drawerState.close() }
                },
                onLongPressChannel = { chan ->
                    if (isCompact) scope.launch { drawerState.close() }
                    drawerContextTarget = DrawerContextTarget.ChannelBuffer(chan)
                },
                onLongPressPm = { nick ->
                    if (isCompact) scope.launch { drawerState.close() }
                    drawerContextTarget = DrawerContextTarget.PmBuffer(nick)
                },
                onLongPressServerStatus = { server ->
                    if (isCompact) scope.launch { drawerState.close() }
                    drawerContextTarget = DrawerContextTarget.ServerStatus(server)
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
                CompactShellContentHost(
                    stateSources = stateSources,
                    showRadar = showRadar,
                    topBarTitle = topBarTitle,
                    topBarActions = topBarActions,
                    contentBody = contentBody,
                    onCloseRadar = { showRadar = false },
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onSetNicklistOpen = actions.onSetNicklistOpen,
                    onNickClick = { nick -> selectedNickForAction = nick },
                )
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
                        NicklistPaneHost(
                            stateSources = stateSources,
                            onNickClick = { selectedNickForAction = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    // Modal Action & Tool Sheets (localized collectors: only active when visible)
    selectedNickForAction?.let { nick ->
        NickActionSheetHost(
            nick = nick,
            stateSources = stateSources,
            actions = actions,
            onMentionInsert = { text -> pendingInsertText = text },
            onDismiss = { selectedNickForAction = null },
        )
    }

    selectedChannelForAction?.let { chan ->
        ChannelActionSheetHost(
            channel = chan,
            stateSources = stateSources,
            actions = actions,
            onOpenSearchHistory = {
                logSearchChannelFilter = chan
                showLogSearch = true
            },
            onDismiss = { selectedChannelForAction = null },
        )
    }

    if (showLogSearch) {
        LogSearchSheetHost(
            stateSources = stateSources,
            actions = actions,
            initialChannelFilter = logSearchChannelFilter,
            onDismiss = {
                showLogSearch = false
                logSearchChannelFilter = null
            },
        )
    }

    if (showDccSheet) {
        DccTransfersSheetHost(
            stateSources = stateSources,
            actions = actions,
            onDismiss = { showDccSheet = false },
        )
    }

    if (showScriptManager) {
        ScriptManagerSheetHost(
            stateSources = stateSources,
            actions = actions,
            onDismiss = { showScriptManager = false },
        )
    }

    if (showVColorsStudio) {
        VColorsStudioSheetHost(
            stateSources = stateSources,
            actions = actions,
            onDismiss = { showVColorsStudio = false },
        )
    }

    StartupUpdateDialogHost(
        stateSources = stateSources,
        actions = actions,
    )

    drawerContextTarget?.let { target ->
        DrawerContextSheetHost(
            target = target,
            stateSources = stateSources,
            actions = actions,
            onDismiss = { drawerContextTarget = null },
            onOpenNickDefense = { nick ->
                drawerContextTarget = null
                selectedNickForAction = nick
            },
            onOpenChannelModes = { channel ->
                drawerContextTarget = null
                selectedChannelForAction = channel
            },
            onOpenServerSettings = { serverId ->
                drawerContextTarget = null
                actions.onSelectServer(serverId)
                openServersOnSettingsStart = true
                showSettings = true
            },
            onRequestRemoveServer = { server ->
                drawerContextTarget = null
                if (server.id > 0L) {
                    serverPendingDelete = server
                } else {
                    actions.onDisconnectServer(server.id)
                }
            },
        )
    }

    serverPendingDelete?.let { server ->
        RemoveServerConfirmationDialog(
            server = server,
            onDismiss = { serverPendingDelete = null },
            onConfirmRemove = {
                serverPendingDelete = null
                actions.settingsCallbacks.onDeleteServer(server.id)
            },
        )
    }

    if (showExitConfirmDialog) {
        ExitConfirmationDialog(
            onDismiss = { showExitConfirmDialog = false },
            onConfirmExit = {
                showExitConfirmDialog = false
                actions.onExitApp()
            },
        )
    }
}

// =========================================================================
// Localized State-Collector Hosts (prevent root recomposition fan-out)
// =========================================================================

@Composable
private fun WallpaperBackgroundHost(
    stateSources: ShellStateSources,
    content: @Composable () -> Unit,
) {
    val wallpaperFlow = remember(stateSources) {
        stateSources.preferences
            .map { it.wallpaperOverlayEnabled to it.wallpaperAlpha }
            .distinctUntilChanged()
    }
    val wallpaperState by wallpaperFlow.collectAsStateWithLifecycle(initialValue = false to 0.25f)
    val (enabled, alpha) = wallpaperState
    val wallpaperOpacity = if (enabled) alpha.coerceIn(0f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (enabled) Color.Black else Color.Transparent),
    ) {
        if (enabled) {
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
        content()
    }
}

@Composable
private fun BatteryPromptHost(
    stateSources: ShellStateSources,
    batteryOptimizationIgnored: Boolean,
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val dismissedFlow = remember(stateSources) {
        stateSources.preferences.map { it.batteryPromptDismissed }.distinctUntilChanged()
    }
    val hasConnectedServerFlow = remember(stateSources) {
        stateSources.runtimeStates
            .map { states ->
                states.values.any {
                    it.status == ConnectionStatus.REGISTERED || it.status == ConnectionStatus.CONNECTED
                }
            }
            .distinctUntilChanged()
    }
    val dismissed by dismissedFlow.collectAsStateWithLifecycle(initialValue = true)
    val hasConnectedServer by hasConnectedServerFlow.collectAsStateWithLifecycle(initialValue = false)

    if (hasConnectedServer && !batteryOptimizationIgnored && !dismissed) {
        BatteryOptimizationBanner(
            onAllow = onAllow,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun TopBarStatusTitleHost(
    stateSources: ShellStateSources,
    showRadar: Boolean,
    onOpenChannelActions: (String) -> Unit,
) {
    val servers by stateSources.servers.collectAsStateWithLifecycle()
    val selectedServerId by stateSources.selectedServerId.collectAsStateWithLifecycle()
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()

    val shellState = remember(servers, selectedServerId, runtimeStates, activeBuffer) {
        buildShellUiState(servers, selectedServerId, runtimeStates, activeBuffer)
    }

    val topBarSubtitle = when {
        showRadar -> "@UDS_Radar"
        shellState.activeBuffer.isNotBlank() -> {
            val portSuffix = shellState.activePort?.let { " • :$it" }.orEmpty()
            "${shellState.activeBuffer}$portSuffix"
        }
        shellState.selectedStatus == ConnectionStatus.REGISTERED -> "Connected • ${shellState.endpointLabel}"
        shellState.selectedStatus == ConnectionStatus.CONNECTING || shellState.selectedStatus == ConnectionStatus.CONNECTED ->
            "Connecting • ${shellState.endpointLabel}"
        else -> "Disconnected • ${shellState.endpointLabel}"
    }
    val canOpenChannelActions = !showRadar &&
        (shellState.activeBuffer.startsWith("#") || shellState.activeBuffer.startsWith("&"))

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (canOpenChannelActions) {
            Modifier
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenChannelActions(shellState.activeBuffer) }
                .padding(end = 8.dp, top = 2.dp, bottom = 2.dp)
        } else {
            Modifier.defaultMinSize(minHeight = 48.dp)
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
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun ChatPaneHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    pendingInsertText: String?,
    onPendingInsertConsumed: () -> Unit,
    onNickClicked: (String) -> Unit,
    onOpenBuffer: (String) -> Unit,
    onOpenVColorsStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prefs by stateSources.preferences.collectAsStateWithLifecycle()
    val servers by stateSources.servers.collectAsStateWithLifecycle()
    val selectedServerId by stateSources.selectedServerId.collectAsStateWithLifecycle()
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val buffers by stateSources.buffers.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()
    val messagesByBuffer by stateSources.messagesByBuffer.collectAsStateWithLifecycle()

    val shellState = remember(servers, selectedServerId, runtimeStates, activeBuffer) {
        buildShellUiState(servers, selectedServerId, runtimeStates, activeBuffer)
    }
    val activeNicks = remember(runtimeStates, selectedServerId, activeBuffer) {
        sortedActiveNicks(runtimeStates, selectedServerId, activeBuffer)
    }
    val activeNick = remember(runtimeStates, selectedServerId, prefs.defaultNick) {
        runtimeStates[selectedServerId]?.currentNick?.ifBlank { null } ?: prefs.defaultNick
    }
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

    ChatWorkspace(
        buffers = buffers,
        activeBufferName = activeBuffer,
        messagesByBuffer = messagesByBuffer,
        showUnreadMarker = prefs.showUnreadMarker,
        onSendInput = actions.onSendInput,
        onNickClicked = onNickClicked,
        onOpenBuffer = onOpenBuffer,
        displaySettings = displaySettings,
        isConnected = shellState.isSelectedConnected,
        selectedNetworkName = shellState.selectedNetworkName,
        pendingInsertText = pendingInsertText,
        onPendingInsertConsumed = onPendingInsertConsumed,
        vColorsEnabled = prefs.vColorsEnabled,
        onToggleVColors = { actions.onSetVColorsEnabled(!prefs.vColorsEnabled) },
        onOpenVColorsStudio = onOpenVColorsStudio,
        modifier = modifier,
    )
}

@Composable
private fun DefenseRadarPaneHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    modifier: Modifier = Modifier,
) {
    val udsConfig by stateSources.udsConfig.collectAsStateWithLifecycle()
    val radarEntries by stateSources.radarEntries.collectAsStateWithLifecycle()
    val activeBans by stateSources.activeBans.collectAsStateWithLifecycle()

    DefenseRadarScreen(
        config = udsConfig,
        radarEntries = radarEntries,
        activeBans = activeBans,
        onUpdateConfig = actions.onUpdateUdsConfig,
        onClearEntry = actions.onClearRadarEntry,
        onClearAll = actions.onClearAllRadar,
        onUnbanNow = actions.onUnbanNow,
        modifier = modifier,
    )
}

@Composable
private fun NicklistToggleIconButtonHost(
    stateSources: ShellStateSources,
    onSetNicklistOpen: (Boolean) -> Unit,
) {
    val isNicklistOpen by stateSources.isNicklistOpen.collectAsStateWithLifecycle()
    IconButton(
        onClick = { onSetNicklistOpen(!isNicklistOpen) },
        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Group,
            contentDescription = "Nicklist",
            tint = if (isNicklistOpen) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactShellContentHost(
    stateSources: ShellStateSources,
    showRadar: Boolean,
    topBarTitle: @Composable () -> Unit,
    topBarActions: @Composable () -> Unit,
    contentBody: @Composable () -> Unit,
    onCloseRadar: () -> Unit,
    onOpenDrawer: () -> Unit,
    onSetNicklistOpen: (Boolean) -> Unit,
    onNickClick: (String) -> Unit,
) {
    val dragState = rememberRightSideNicklistDragState()
    val isNicklistOpen by stateSources.isNicklistOpen.collectAsStateWithLifecycle()
    val isChannelActiveFlow = remember(stateSources) {
        stateSources.activeBuffer.map { BufferKey.isChannel(it) }.distinctUntilChanged()
    }
    val isChannelActive by isChannelActiveFlow.collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(isChannelActive) {
        if (!isChannelActive && isNicklistOpen) {
            onSetNicklistOpen(false)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { topBarTitle() },
                    navigationIcon = {
                        if (showRadar) {
                            IconButton(onClick = onCloseRadar) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Chat")
                            }
                        } else {
                            IconButton(onClick = onOpenDrawer) {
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
                    .fillMaxSize()
                    .rightEdgeNicklistSwipe(
                        enabled = !showRadar && isChannelActive,
                        isOpen = isNicklistOpen,
                        dragState = dragState,
                        onOpen = { onSetNicklistOpen(true) },
                    ),
            ) { contentBody() }
        }

        RightSideNicklistOverlayHost(
            stateSources = stateSources,
            dragState = dragState,
            onDismiss = { onSetNicklistOpen(false) },
            onNickClick = onNickClick,
        )
    }
}

@Composable
private fun RightSideNicklistOverlayHost(
    stateSources: ShellStateSources,
    dragState: RightSideNicklistDragState,
    onDismiss: () -> Unit,
    onNickClick: (String) -> Unit,
) {
    val isNicklistOpen by stateSources.isNicklistOpen.collectAsStateWithLifecycle()

    BackHandler(enabled = isNicklistOpen) {
        onDismiss()
    }

    RightSideNicklistDrawer(
        visible = isNicklistOpen,
        onDismiss = onDismiss,
        dragState = dragState,
    ) {
        NicklistPaneHost(
            stateSources = stateSources,
            onNickClick = onNickClick,
            onClose = onDismiss,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun NicklistPaneHost(
    stateSources: ShellStateSources,
    onNickClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val selectedServerId by stateSources.selectedServerId.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()

    val activeNicks = remember(runtimeStates, selectedServerId, activeBuffer) {
        sortedActiveNicks(runtimeStates, selectedServerId, activeBuffer)
    }

    ChannelNicklistPanel(
        nicks = activeNicks,
        onNickClick = onNickClick,
        channelName = activeBuffer,
        onClose = onClose,
        modifier = modifier,
    )
}

@Composable
private fun DrawerSidebarHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    onOpenSettings: () -> Unit,
    onExitApp: () -> Unit,
    onSelectBuffer: (String) -> Unit,
    onLongPressChannel: (String) -> Unit,
    onLongPressPm: (String) -> Unit,
    onLongPressServerStatus: (ServerEntity) -> Unit,
) {
    val servers by stateSources.servers.collectAsStateWithLifecycle()
    val selectedServerId by stateSources.selectedServerId.collectAsStateWithLifecycle()
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val buffers by stateSources.buffers.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()
    val favoriteChannelsFlow = remember(stateSources) {
        stateSources.preferences.map { it.favoriteChannels }.distinctUntilChanged()
    }
    val favoriteChannels by favoriteChannelsFlow.collectAsStateWithLifecycle(initialValue = emptySet())
    val ignoreCount by stateSources.ignoreCount.collectAsStateWithLifecycle()
    val vaultEntries by stateSources.vaultEntries.collectAsStateWithLifecycle()

    val shellState = remember(servers, selectedServerId, runtimeStates, activeBuffer) {
        buildShellUiState(servers, selectedServerId, runtimeStates, activeBuffer)
    }

    ServerChannelSidebar(
        servers = servers,
        selectedServerId = selectedServerId,
        selectedNetworkName = shellState.selectedNetworkName,
        isSelectedConnected = shellState.isSelectedConnected,
        runtimeStates = runtimeStates,
        buffers = buffers,
        activeBuffer = activeBuffer,
        favoriteChannels = favoriteChannels,
        ignoreCount = ignoreCount,
        vaultCount = vaultEntries.size,
        onSelectServer = actions.onSelectServer,
        onConnectServer = actions.onConnectServer,
        onDisconnectServer = actions.onDisconnectServer,
        onOpenSettings = onOpenSettings,
        onExitApp = onExitApp,
        onSelectBuffer = onSelectBuffer,
        onLongPressChannel = onLongPressChannel,
        onLongPressPm = onLongPressPm,
        onLongPressServerStatus = onLongPressServerStatus,
    )
}

@Composable
private fun SettingsPaneHost(
    stateSources: ShellStateSources,
    batteryOptimizationIgnored: Boolean,
    actions: ShellActions,
    openServersOnStart: Boolean,
    onOpenLogSearch: () -> Unit,
    onOpenDefenseRadar: () -> Unit,
    onOpenDccTransfers: () -> Unit,
    onOpenScriptManager: () -> Unit,
    onOpenVColorsStudio: () -> Unit,
    onClose: () -> Unit,
) {
    val prefs by stateSources.preferences.collectAsStateWithLifecycle()
    val servers by stateSources.servers.collectAsStateWithLifecycle()
    val ignores by stateSources.ignores.collectAsStateWithLifecycle()
    val whitelist by stateSources.whitelist.collectAsStateWithLifecycle()
    val vaultEntries by stateSources.vaultEntries.collectAsStateWithLifecycle()
    val serverIdsWithPassword by stateSources.serverIdsWithPassword.collectAsStateWithLifecycle()
    val isAway by stateSources.isAway.collectAsStateWithLifecycle()
    val dccTransfers by stateSources.dccTransfers.collectAsStateWithLifecycle()
    val radarEntries by stateSources.radarEntries.collectAsStateWithLifecycle()
    val activeBans by stateSources.activeBans.collectAsStateWithLifecycle()
    val mslScripts by stateSources.mslScripts.collectAsStateWithLifecycle()
    val importState by stateSources.importState.collectAsStateWithLifecycle()
    val updateState by stateSources.updateState.collectAsStateWithLifecycle()

    val wiredCallbacks = remember(actions.settingsCallbacks) {
        actions.settingsCallbacks.copy(
            onOpenLogSearch = onOpenLogSearch,
            onOpenDefenseRadar = onOpenDefenseRadar,
            onOpenDccTransfers = onOpenDccTransfers,
            onOpenScriptManager = onOpenScriptManager,
            onOpenVColorsStudio = onOpenVColorsStudio,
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
        onClose = onClose,
        openServersOnStart = openServersOnStart,
    )
}

@Composable
private fun NickActionSheetHost(
    nick: String,
    stateSources: ShellStateSources,
    actions: ShellActions,
    onMentionInsert: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val prefs by stateSources.preferences.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val ignores by stateSources.ignores.collectAsStateWithLifecycle()
    val whitelist by stateSources.whitelist.collectAsStateWithLifecycle()
    val autoOpNicks by stateSources.autoOpNicks.collectAsStateWithLifecycle()
    val mimicTarget by stateSources.mimicTarget.collectAsStateWithLifecycle()
    val mslScripts by stateSources.mslScripts.collectAsStateWithLifecycle()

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
        actions.onBuildNickActionContext(nick, activeBuffer)
    }

    NickActionSheet(
        contextInfo = nickContext,
        confirmBeforeKickBan = prefs.confirmBeforeKickBan,
        onAction = { payload ->
            when (payload.action) {
                NickAction.MENTION -> onMentionInsert("${nickContext.cleanNick}${prefs.nickCompleteSuffix}")
                NickAction.DCC_SEND -> actions.onSendPassiveDcc(nickContext.cleanNick)
                NickAction.QUERY -> {
                    actions.onSetNicklistOpen(false)
                    actions.onNickAction(nick, activeBuffer, payload)
                }
                else -> actions.onNickAction(nick, activeBuffer, payload)
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ChannelActionSheetHost(
    channel: String,
    stateSources: ShellStateSources,
    actions: ShellActions,
    onOpenSearchHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val prefs by stateSources.preferences.collectAsStateWithLifecycle()
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val buffers by stateSources.buffers.collectAsStateWithLifecycle()
    val mslScripts by stateSources.mslScripts.collectAsStateWithLifecycle()

    val channelState = remember(
        channel,
        runtimeStates,
        buffers,
        prefs.bookmarkedChannels,
        prefs.favoriteChannels,
        prefs.channelNotes,
        prefs.blacklistedChannels,
        mslScripts,
    ) {
        actions.onBuildChannelActionState(channel)
    }

    ChannelActionSheet(
        state = channelState,
        onAction = { action ->
            when (action) {
                ChannelAction.SearchHistory -> onOpenSearchHistory()
                ChannelAction.ExportLog -> actions.onExportChannelLogs(channel)
                else -> actions.onChannelAction(channel, action)
            }
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun LogSearchSheetHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    initialChannelFilter: String?,
    onDismiss: () -> Unit,
) {
    val searchResults by stateSources.searchResults.collectAsStateWithLifecycle()
    val exportStatus by stateSources.exportStatus.collectAsStateWithLifecycle()

    LogSearchSheet(
        results = searchResults,
        exportStatus = exportStatus,
        onSearch = actions.onSearchLogs,
        onExportTodayLogs = actions.onExportTodayLogs,
        onExportChannelLogs = actions.onExportChannelLogs,
        onDismiss = onDismiss,
        initialChannelFilter = initialChannelFilter,
    )
}

@Composable
private fun DccTransfersSheetHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    onDismiss: () -> Unit,
) {
    val dccTransfers by stateSources.dccTransfers.collectAsStateWithLifecycle()

    DccTransfersSheet(
        transfers = dccTransfers,
        onAcceptDownload = actions.onAcceptDccDownload,
        onRejectTransfer = actions.onRejectDccTransfer,
        onSendPassiveFile = actions.onSendPassiveDcc,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ScriptManagerSheetHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    onDismiss: () -> Unit,
) {
    val mslScripts by stateSources.mslScripts.collectAsStateWithLifecycle()
    val mslConsoleLogs by stateSources.mslConsoleLogs.collectAsStateWithLifecycle()

    ScriptManagerSheet(
        scripts = mslScripts,
        consoleLogs = mslConsoleLogs,
        onImportScript = actions.onImportMslScript,
        onToggleScript = actions.onToggleMslScript,
        onReloadScript = actions.onReloadMslScript,
        onSaveScriptSource = actions.onSaveMslScriptSource,
        onDeleteScript = actions.onDeleteMslScript,
        onClearConsole = actions.onClearMslConsole,
        onDismiss = onDismiss,
    )
}

@Composable
private fun VColorsStudioSheetHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
    onDismiss: () -> Unit,
) {
    val prefs by stateSources.preferences.collectAsStateWithLifecycle()

    VColorsStudioSheet(
        prefs = prefs,
        onUpdateVColors = actions.onUpdateVColors,
        onTestInActiveChat = actions.onTestVColorsInChat,
        onDismiss = onDismiss,
    )
}

@Composable
private fun StartupUpdateDialogHost(
    stateSources: ShellStateSources,
    actions: ShellActions,
) {
    val showPopup by stateSources.showStartupUpdatePopup.collectAsStateWithLifecycle()
    if (!showPopup) return
    val updateState by stateSources.updateState.collectAsStateWithLifecycle()
    StartupUpdateAvailableDialog(
        updateState = updateState,
        onDownload = actions.onDownloadUpdate,
        onInstall = actions.onInstallUpdate,
        onLater = { tag -> actions.onDismissUpdatePopup(tag) },
    )
}

@Composable
private fun DrawerContextSheetHost(
    target: DrawerContextTarget,
    stateSources: ShellStateSources,
    actions: ShellActions,
    onDismiss: () -> Unit,
    onOpenNickDefense: (String) -> Unit,
    onOpenChannelModes: (String) -> Unit,
    onOpenServerSettings: (Long) -> Unit,
    onRequestRemoveServer: (ServerEntity) -> Unit,
) {
    val runtimeStates by stateSources.runtimeStates.collectAsStateWithLifecycle()
    val activeBuffer by stateSources.activeBuffer.collectAsStateWithLifecycle()

    DrawerBufferContextSheet(
        target = target,
        runtimeStates = runtimeStates,
        onDismiss = onDismiss,
        onWhoisNick = { nick ->
            onDismiss()
            actions.onNickAction(nick, activeBuffer, NickActionPayload(NickAction.WHOIS))
        },
        onOpenNickDefense = onOpenNickDefense,
        onClosePm = { nick ->
            onDismiss()
            actions.onClosePmBuffer(nick)
        },
        onOpenChannelModes = onOpenChannelModes,
        onViewBanList = { channel ->
            onDismiss()
            actions.onChannelAction(channel, ChannelAction.ViewBanList)
        },
        onPartAndCloseChannel = { channel ->
            onDismiss()
            actions.onPartAndCloseChannel(channel)
        },
        onClearBufferLogs = { bufferName ->
            onDismiss()
            actions.onClearBufferLogs(bufferName)
        },
        onConnectServer = { serverId ->
            onDismiss()
            actions.onConnectServer(serverId)
        },
        onReconnectServer = { serverId ->
            onDismiss()
            actions.onReconnectServer(serverId)
        },
        onDisconnectServer = { serverId ->
            onDismiss()
            actions.onDisconnectServer(serverId)
        },
        onOpenServerSettings = onOpenServerSettings,
        onRequestRemoveServer = onRequestRemoveServer,
    )
}

// =========================================================================
// Pure Helper Functions & UI Components
// =========================================================================

private fun buildShellUiState(
    servers: List<ServerEntity>,
    selectedServerId: Long,
    runtimeStates: Map<Long, ServerRuntimeState>,
    activeBuffer: String,
    isNicklistOpen: Boolean = false,
): ShellUiState {
    val selectedServer = servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
    val selectedRuntime = runtimeStates[selectedServerId]
    val selectedStatus = selectedRuntime?.status ?: ConnectionStatus.DISCONNECTED
    val selectedNetworkName = selectedRuntime?.networkName?.ifBlank { null }
        ?: selectedServer?.network
        ?: ""
    val activePort = selectedRuntime?.activePort ?: selectedServer?.port
    val endpointLabel = selectedServer?.let { srv ->
        val portNum = activePort ?: srv.port
        "${selectedNetworkName.ifBlank { srv.network }} (${srv.host}:$portNum)"
    } ?: selectedNetworkName.ifBlank { "IRC" }

    return ShellUiState(
        selectedServerId = selectedServerId,
        selectedNetworkName = selectedNetworkName,
        selectedStatus = selectedStatus,
        activeBuffer = activeBuffer,
        activePort = activePort,
        endpointLabel = endpointLabel,
        isNicklistOpen = isNicklistOpen,
    )
}

private fun sortedActiveNicks(
    runtimeStates: Map<Long, ServerRuntimeState>,
    selectedServerId: Long,
    activeBuffer: String,
): List<String> {
    if (activeBuffer.isBlank()) return emptyList()
    return runtimeStates[selectedServerId]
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

private sealed interface DrawerContextTarget {
    data class PmBuffer(val nick: String) : DrawerContextTarget
    data class ChannelBuffer(val channel: String) : DrawerContextTarget
    data class ServerStatus(val server: ServerEntity) : DrawerContextTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DrawerBufferContextSheet(
    target: DrawerContextTarget,
    runtimeStates: Map<Long, ServerRuntimeState>,
    onDismiss: () -> Unit,
    onWhoisNick: (String) -> Unit,
    onOpenNickDefense: (String) -> Unit,
    onClosePm: (String) -> Unit,
    onOpenChannelModes: (String) -> Unit,
    onViewBanList: (String) -> Unit,
    onPartAndCloseChannel: (String) -> Unit,
    onClearBufferLogs: (String) -> Unit,
    onConnectServer: (Long) -> Unit,
    onReconnectServer: (Long) -> Unit,
    onDisconnectServer: (Long) -> Unit,
    onOpenServerSettings: (Long) -> Unit,
    onRequestRemoveServer: (ServerEntity) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (target) {
                is DrawerContextTarget.PmBuffer -> {
                    Text(
                        text = "Private Message • ${target.nick}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextSheetActionRow(
                        icon = Icons.Default.Info,
                        label = "Whois ${target.nick}",
                        onClick = { onWhoisNick(target.nick) },
                    )
                    ContextSheetActionRow(
                        icon = Icons.Default.Shield,
                        label = "Ignore / Defense",
                        onClick = { onOpenNickDefense(target.nick) },
                    )
                    ContextSheetActionRow(
                        icon = Icons.Default.DeleteSweep,
                        label = "Clear Buffer Logs",
                        onClick = { onClearBufferLogs(target.nick) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextSheetActionRow(
                        icon = Icons.Default.Close,
                        label = "Close PM",
                        isDestructive = true,
                        onClick = { onClosePm(target.nick) },
                    )
                }

                is DrawerContextTarget.ChannelBuffer -> {
                    Text(
                        text = "Channel • ${target.channel}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextSheetActionRow(
                        icon = Icons.Default.Tune,
                        label = "Channel Modes & Info",
                        onClick = { onOpenChannelModes(target.channel) },
                    )
                    ContextSheetActionRow(
                        icon = Icons.Default.Gavel,
                        label = "Ban List (+b)",
                        onClick = { onViewBanList(target.channel) },
                    )
                    ContextSheetActionRow(
                        icon = Icons.Default.DeleteSweep,
                        label = "Clear Buffer Logs",
                        onClick = { onClearBufferLogs(target.channel) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextSheetActionRow(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        label = "Part & Close Channel",
                        isDestructive = true,
                        onClick = { onPartAndCloseChannel(target.channel) },
                    )
                }

                is DrawerContextTarget.ServerStatus -> {
                    val status = runtimeStates[target.server.id]?.status ?: ConnectionStatus.DISCONNECTED
                    val isConnected = status != ConnectionStatus.DISCONNECTED
                    Text(
                        text = "${target.server.network} (${target.server.host}:${target.server.port})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    if (isConnected) {
                        ContextSheetActionRow(
                            icon = Icons.Default.Refresh,
                            label = "Reconnect",
                            onClick = { onReconnectServer(target.server.id) },
                        )
                        ContextSheetActionRow(
                            icon = Icons.Default.PowerSettingsNew,
                            label = "Disconnect",
                            onClick = { onDisconnectServer(target.server.id) },
                        )
                    } else {
                        ContextSheetActionRow(
                            icon = Icons.Default.Refresh,
                            label = "Reconnect",
                            onClick = { onConnectServer(target.server.id) },
                        )
                    }
                    ContextSheetActionRow(
                        icon = Icons.Default.Settings,
                        label = "Server Settings",
                        onClick = { onOpenServerSettings(target.server.id) },
                    )
                    ContextSheetActionRow(
                        icon = Icons.Default.DeleteSweep,
                        label = "Clear Status Logs",
                        onClick = { onClearBufferLogs(BufferKey.STATUS_BUFFER) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    ContextSheetActionRow(
                        icon = Icons.Default.Delete,
                        label = "Close / Remove Server",
                        isDestructive = true,
                        onClick = { onRequestRemoveServer(target.server) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextSheetActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isDestructive) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun RemoveServerConfirmationDialog(
    server: ServerEntity,
    onDismiss: () -> Unit,
    onConfirmRemove: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Block,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text(text = "Remove Server?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = "Disconnect and remove \"${server.name}\" (${server.host}:${server.port}) from saved servers? All open buffers for this server will be closed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmRemove,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text("Remove") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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
        title = { Text(text = "Exit ViLLaiN Irc?", fontWeight = FontWeight.Bold) },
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
            ) { Text("Exit") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
        onDismissRequest = { if (!isDownloading) onLater(null) },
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
                    Button(onClick = { onDownload(updateState) }) { Text("Update Now") }
                }
                is UpdateState.Downloading -> {
                    Button(onClick = {}, enabled = false) { Text("${updateState.progressPercent}%") }
                }
                is UpdateState.ReadyToInstall -> {
                    Button(onClick = { onInstall(updateState.apkUri) }) { Text("Install Now") }
                }
                else -> {
                    Button(onClick = { onLater(null) }) { Text("Close") }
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
internal fun BatteryOptimizationBanner(
    onAllow: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onAllow),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        ) {
            Icon(
                imageVector = Icons.Default.BatteryChargingFull,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "Background battery restriction is active — tap to keep IRC connected when screen is off",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss battery restriction banner",
                )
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
    onLongPressPm: (String) -> Unit,
    onLongPressServerStatus: (ServerEntity) -> Unit,
) {
    val selectedServer = remember(servers, selectedServerId) {
        servers.firstOrNull { it.id == selectedServerId } ?: servers.firstOrNull()
    }
    val channelBuffers = remember(buffers) { buffers.filter { BufferKey.isChannel(it.name) } }
    val pmBuffers = remember(buffers) { buffers.filter { BufferKey.isPm(it.name) } }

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
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    } else {
                        Color.Transparent
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .combinedClickable(
                            onClick = { onSelectServer(srv.id) },
                            onLongClick = { onLongPressServerStatus(srv) },
                        ),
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
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isConnected) "Drop" else "Join", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp)) }

            item(key = "status_tab") {
                val statusActive = activeBuffer.isBlank()
                Surface(
                    color = if (statusActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .combinedClickable(
                            onClick = { onSelectBuffer(BufferKey.STATUS_BUFFER) },
                            onLongClick = { selectedServer?.let(onLongPressServerStatus) },
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            tint = if (statusActive) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (selectedNetworkName.isNotBlank()) {
                                "Status • $selectedNetworkName"
                            } else {
                                "Server Status"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (statusActive) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            item {
                val sectionTitle = if (selectedNetworkName.isNotBlank()) {
                    "CHANNELS • $selectedNetworkName"
                } else {
                    "CHANNELS"
                }
                Text(
                    text = sectionTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (channelBuffers.isEmpty()) {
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
                items(channelBuffers, key = { "chan_${it.name.lowercase()}" }) { tab ->
                    val isFav = UserPreferencesSnapshot.channelKey(selectedNetworkName, tab.name) in favoriteChannels
                    DrawerBufferTabRow(
                        tab = tab,
                        isActive = tab.name.equals(activeBuffer, ignoreCase = true),
                        isFavorite = isFav,
                        isPm = false,
                        onClick = { onSelectBuffer(tab.name) },
                        onLongClick = { onLongPressChannel(tab.name) },
                    )
                }
            }

            if (pmBuffers.isNotEmpty()) {
                item(key = "pm_header") {
                    Text(
                        text = "PRIVATE MESSAGES",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                items(pmBuffers, key = { "pm_${it.name.lowercase()}" }) { tab ->
                    DrawerBufferTabRow(
                        tab = tab,
                        isActive = tab.name.equals(activeBuffer, ignoreCase = true),
                        isFavorite = false,
                        isPm = true,
                        onClick = { onSelectBuffer(tab.name) },
                        onLongClick = { onLongPressPm(tab.name) },
                    )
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
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Exit")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DrawerBufferTabRow(
    tab: BufferTabItem,
    isActive: Boolean,
    isFavorite: Boolean,
    isPm: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val badgeText = BufferKey.formatUnreadBadge(tab.unreadCount)
    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(MaterialTheme.shapes.small)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                if (isPm) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Private message",
                        tint = if (badgeText != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                } else if (isFavorite) {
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
                    fontWeight = if (isActive || badgeText != null) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badgeText != null) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = if (isPm) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    },
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPm) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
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

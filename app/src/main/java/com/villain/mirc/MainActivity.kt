package com.villain.mirc

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.service.IrcConnectionService
import com.villain.mirc.ui.SettingsCallbacks
import com.villain.mirc.ui.ShellActions
import com.villain.mirc.ui.ShellStateSources
import com.villain.mirc.ui.VillainShellScreen
import com.villain.mirc.ui.theme.VillainMircTheme
import com.villain.mirc.update.UpdateState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    internal val mainViewModel: MainViewModel by viewModels()
    private val notificationOpenSignal = mutableIntStateOf(0)

    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleNavigationIntent(intent)
        }
        setContent {
            val viewModel = mainViewModel

            // Collect ONLY window-level preferences at the Activity root so routine IRC events,
            // lag pings, IAL updates, radar ticks, and DCC progress never recompose the root tree.
            val themeModeFlow = remember(viewModel) {
                viewModel.serverSettings.preferences.map { it.themeMode }.distinctUntilChanged()
            }
            val allowScreenshotsFlow = remember(viewModel) {
                viewModel.serverSettings.preferences.map { it.allowScreenshots }.distinctUntilChanged()
            }
            val keepScreenAwakeFlow = remember(viewModel) {
                viewModel.serverSettings.preferences.map { it.keepScreenAwake }.distinctUntilChanged()
            }
            val readyApkUriFlow = remember(viewModel) {
                viewModel.dccAndUpdates.updateState
                    .map { (it as? UpdateState.ReadyToInstall)?.apkUri }
                    .distinctUntilChanged()
            }

            val themeMode by themeModeFlow.collectAsStateWithLifecycle(initialValue = AppThemeMode.MONOCHROME_STATE)
            val allowScreenshots by allowScreenshotsFlow.collectAsStateWithLifecycle(initialValue = true)
            val keepScreenAwake by keepScreenAwakeFlow.collectAsStateWithLifecycle(initialValue = false)
            val readyApkUri by readyApkUriFlow.collectAsStateWithLifecycle(initialValue = null)

            LaunchedEffect(themeMode) {
                val isLight = themeMode == AppThemeMode.MIRC_CLASSIC
                val barStyle = if (isLight) {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            LaunchedEffect(allowScreenshots) {
                if (allowScreenshots) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(keepScreenAwake) {
                if (keepScreenAwake) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            val notificationPermissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { /* Permission state is reflected by Android NotificationManager */ }

            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
            }

            var batteryOptimizationIgnored by remember {
                mutableStateOf(viewModel.isBatteryOptimizationIgnored())
            }
            var pendingInstallApkUri by remember { mutableStateOf<Uri?>(null) }
            var lastAutoInstalledApkUri by remember { mutableStateOf<Uri?>(null) }

            val launchApkInstaller: (Uri) -> Unit = remember(viewModel) {
                { apkUri ->
                    if (viewModel.canRequestPackageInstalls()) {
                        pendingInstallApkUri = null
                        runCatching { startActivity(viewModel.createInstallApkIntent(apkUri)) }
                    } else {
                        pendingInstallApkUri = apkUri
                        runCatching { startActivity(viewModel.createUnknownSourcesSettingsIntent()) }
                    }
                }
            }

            LaunchedEffect(readyApkUri) {
                val uri = readyApkUri
                if (uri != null && uri != lastAutoInstalledApkUri) {
                    lastAutoInstalledApkUri = uri
                    launchApkInstaller(uri)
                }
            }

            LifecycleResumeEffect(Unit) {
                batteryOptimizationIgnored = viewModel.isBatteryOptimizationIgnored()
                viewModel.hydrateActiveBufferIfNeeded()
                val pendingUri = pendingInstallApkUri
                if (pendingUri != null && viewModel.canRequestPackageInstalls()) {
                    pendingInstallApkUri = null
                    runCatching { startActivity(viewModel.createInstallApkIntent(pendingUri)) }
                }
                onPauseOrDispose { }
            }

            val importFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                if (uri != null) viewModel.importMircFolder(uri)
            }

            val exportFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                val targetChannel = viewModel.pendingExportChannel
                if (uri != null) {
                    if (!targetChannel.isNullOrBlank()) {
                        viewModel.exportChannelLogs(uri, targetChannel)
                    } else {
                        viewModel.exportTodayLogs(uri)
                    }
                }
                viewModel.pendingExportChannel = null
            }

            val dccFilePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                val target = viewModel.pendingDccTargetNick
                if (uri != null && !target.isNullOrBlank()) {
                    viewModel.sendPassiveDccFile(target, uri)
                }
                viewModel.pendingDccTargetNick = null
            }

            val mslScriptPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    viewModel.importMslScript(uri)
                }
            }

            val requestBatteryExemption: () -> Unit = remember {
                {
                    val directIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = "package:$packageName".toUri()
                    }
                    val launched = runCatching { startActivity(directIntent) }.isSuccess
                    if (!launched) {
                        runCatching {
                            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                }
            }

            val settingsCallbacks = remember(viewModel, launchApkInstaller) {
                SettingsCallbacks(
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetWallpaperOverlay = viewModel::setWallpaperOverlay,
                    onSetWallpaperAlpha = viewModel::setWallpaperAlpha,
                    onSetMessageFontFamily = viewModel::setMessageFontFamily,
                    onSetMessageFontSizeSp = viewModel::setMessageFontSizeSp,
                    onSetMessageSpacingDp = viewModel::setMessageSpacingDp,
                    onSetShowTimestamps = viewModel::setShowTimestamps,
                    onSetTimestampFormat = viewModel::setTimestampFormat,
                    onSetShowUnreadMarker = viewModel::setShowUnreadMarker,
                    onSetRenderMircColors = viewModel::setRenderMircColors,
                    onSetColorizeNicks = viewModel::setColorizeNicks,
                    onSetShowSendButton = viewModel::setShowSendButton,
                    onSetShowRawCommands = viewModel::setShowRawCommands,
                    onSetTabSortAlphabetical = viewModel::setTabSortAlphabetical,
                    onSetKeepScreenAwake = viewModel::setKeepScreenAwake,
                    onSetPartMessage = viewModel::setPartMessage,
                    onSetQuitMessage = viewModel::setQuitMessage,
                    onSetCtcpVersionReply = viewModel::setCtcpVersionReply,
                    onSetHideJoinMessages = viewModel::setHideJoinMessages,
                    onSetHidePartMessages = viewModel::setHidePartMessages,
                    onSetHideQuitMessages = viewModel::setHideQuitMessages,
                    onSetLoggingEnabled = viewModel::setLoggingEnabled,
                    onSetMaxScrollbackLines = viewModel::setMaxScrollbackLines,
                    onSetDefaultIdentity = viewModel::setDefaultIdentity,
                    onSetAutoReconnect = viewModel::setAutoReconnect,
                    onSetAutoRejoinOnKick = viewModel::setAutoRejoinOnKick,
                    onSetAutoConnectOnStartup = viewModel::setAutoConnectOnStartup,
                    onSetLagPingIntervalSec = viewModel::setLagPingIntervalSec,
                    onSetReconnectOnNetworkHandoff = viewModel::setReconnectOnNetworkHandoff,
                    onSetDccPassiveDefault = viewModel::setDccPassiveDefault,
                    onSetDccBlockDangerousExts = viewModel::setDccBlockDangerousExts,
                    onSetAwayDefaultReason = viewModel::setAwayDefaultReason,
                    onSetAwayNickPattern = viewModel::setAwayNickPattern,
                    onSetAutoAway = viewModel::setAutoAway,
                    onSetAutoUnawayOnSend = viewModel::setAutoUnawayOnSend,
                    onSetAwayDisableNotifications = viewModel::setAwayDisableNotifications,
                    onToggleAwayNow = viewModel::toggleAway,
                    onSetNotificationsEnabled = viewModel::setNotificationsEnabled,
                    onSetNotifyOnMentions = viewModel::setNotifyOnMentions,
                    onSetNotifyOnPrivateMessages = viewModel::setNotifyOnPrivateMessages,
                    onSetNotifyOnAllMessages = viewModel::setNotifyOnAllMessages,
                    onSetDoNotDisturb = viewModel::setDoNotDisturb,
                    onAddHighlightWord = viewModel::addHighlightWord,
                    onRemoveHighlightWord = viewModel::removeHighlightWord,
                    onSetEnterKeySends = viewModel::setEnterKeySends,
                    onSetNickCompleteEnabled = viewModel::setNickCompleteEnabled,
                    onSetNickCompleteSuffix = viewModel::setNickCompleteSuffix,
                    onSetDecorEnabled = viewModel::setDecorEnabled,
                    onSetDecorBold = viewModel::setDecorBold,
                    onSetDecorUnderline = viewModel::setDecorUnderline,
                    onSetUdsEnabled = { viewModel.setDefenseFlags(udsEnabled = it) },
                    onSetFloodEnabled = { viewModel.setDefenseFlags(floodEnabled = it) },
                    onSetInviteEnabled = { viewModel.setDefenseFlags(inviteEnabled = it) },
                    onSetProfanityEnabled = { viewModel.setDefenseFlags(profanityEnabled = it) },
                    onSetBanManagerEnabled = { viewModel.setDefenseFlags(banManagerEnabled = it) },
                    onSetBadNickEnabled = { viewModel.setDefenseFlags(badNickEnabled = it) },
                    onSetPmBanEnabled = { viewModel.setDefenseFlags(pmBanEnabled = it) },
                    onSetAutoOpEnabled = { viewModel.setDefenseFlags(autoOpEnabled = it) },
                    onSetBanDurationSec = { viewModel.setDefenseFlags(banDurationSec = it) },
                    onSetDefaultBanType = { viewModel.setDefenseFlags(banType = it) },
                    onSetConfirmBeforeKickBan = { viewModel.setDefenseFlags(confirmBeforeKickBan = it) },
                    onSetAllowScreenshots = viewModel::setAllowScreenshots,
                    onSetKeepConnectionAlive = viewModel::setKeepConnectionAlive,
                    onRequestBatteryExemption = requestBatteryExemption,
                    onAddServiceNick = viewModel::addServiceNick,
                    onRemoveServiceNick = viewModel::removeServiceNick,
                    onSaveServer = viewModel::saveServer,
                    onGetServerIdentifyPassword = viewModel::getServerIdentifyPassword,
                    onDeleteServer = viewModel::deleteServer,
                    onAddIgnoreRule = viewModel::addIgnoreRule,
                    onDeleteIgnoreRule = viewModel::deleteIgnoreRule,
                    onAddWhitelistEntry = viewModel::addWhitelistEntry,
                    onDeleteWhitelistEntry = viewModel::deleteWhitelistEntry,
                    onSaveNickServCredential = viewModel::saveNickServCredential,
                    onSaveSaslCredential = viewModel::saveSaslCredential,
                    onClearVault = viewModel::clearCredentialVault,
                    onClearChatHistory = viewModel::clearChatHistory,
                    onResetAllSettings = viewModel::resetAllSettings,
                    onOpenLogSearch = {},
                    onExportTodayLogs = {
                        viewModel.pendingExportChannel = null
                        exportFolderPicker.launch(null)
                    },
                    onPickImportFolder = { importFolderPicker.launch(null) },
                    onOpenScriptManager = {},
                    onOpenDefenseRadar = {},
                    onOpenDccTransfers = {},
                    onCheckForUpdates = viewModel::checkForUpdatesManual,
                    onDownloadUpdate = viewModel::downloadUpdate,
                    onInstallUpdate = launchApkInstaller,
                )
            }

            val stateSources = remember(viewModel) {
                ShellStateSources(
                    serverSettings = viewModel.serverSettings,
                    chatBuffers = viewModel.chatBuffers,
                    scriptingAndDefense = viewModel.scriptingAndDefense,
                    dccAndUpdates = viewModel.dccAndUpdates,
                )
            }

            val shellActions = remember(viewModel, settingsCallbacks, launchApkInstaller) {
                ShellActions(
                    settingsCallbacks = settingsCallbacks,
                    onRequestBatteryExemption = requestBatteryExemption,
                    onDismissBatteryPrompt = viewModel::dismissBatteryPrompt,
                    onSelectServer = viewModel::selectServer,
                    onConnectServer = viewModel::connectServer,
                    onDisconnectServer = viewModel::disconnectServer,
                    onReconnectServer = viewModel::reconnectServer,
                    onSelectBuffer = { buf -> viewModel.selectBuffer(buf) },
                    onSetNicklistOpen = viewModel::setNicklistOpen,
                    onClosePmBuffer = { nick -> viewModel.closePmBuffer(nick) },
                    onPartAndCloseChannel = { chan -> viewModel.partAndCloseChannel(chan) },
                    onClearBufferLogs = { buf -> viewModel.clearBufferLogs(buf) },
                    onSendInput = viewModel::sendUserInput,
                    onBuildNickActionContext = viewModel::buildNickActionContext,
                    onNickAction = viewModel::handleNickAction,
                    onBuildChannelActionState = viewModel::buildChannelActionState,
                    onChannelAction = viewModel::handleChannelAction,
                    onSearchLogs = viewModel::searchLogs,
                    onExportTodayLogs = {
                        viewModel.pendingExportChannel = null
                        exportFolderPicker.launch(null)
                    },
                    onExportChannelLogs = { chan ->
                        viewModel.pendingExportChannel = chan
                        exportFolderPicker.launch(null)
                    },
                    onUpdateUdsConfig = viewModel::updateUdsConfig,
                    onClearRadarEntry = viewModel::clearRadarEntry,
                    onClearAllRadar = viewModel::clearAllRadar,
                    onUnbanNow = viewModel::unbanNow,
                    onAcceptDccDownload = viewModel::acceptDccDownload,
                    onRejectDccTransfer = viewModel::rejectDccTransfer,
                    onSendPassiveDcc = { nick ->
                        viewModel.pendingDccTargetNick = nick
                        dccFilePicker.launch(arrayOf("*/*"))
                    },
                    onImportMslScript = { mslScriptPicker.launch(arrayOf("*/*")) },
                    onToggleMslScript = viewModel::toggleMslScript,
                    onReloadMslScript = viewModel::reloadMslScript,
                    onSaveMslScriptSource = viewModel::saveMslScriptSource,
                    onDeleteMslScript = viewModel::deleteMslScript,
                    onClearMslConsole = viewModel::clearMslConsole,
                    onDownloadUpdate = viewModel::downloadUpdate,
                    onInstallUpdate = launchApkInstaller,
                    onDismissUpdatePopup = viewModel::dismissStartupUpdatePopup,
                    onSetVColorsEnabled = viewModel::setVColorsEnabled,
                    onUpdateVColors = { payload ->
                        viewModel.updateVColors(
                            enabled = payload.enabled,
                            mode = payload.mode,
                            selectedPresetId = payload.selectedPresetId,
                            fg = payload.fg,
                            bg = payload.bg,
                            clearBg = payload.clearBg,
                            bold = payload.bold,
                            underline = payload.underline,
                            italic = payload.italic,
                            textPrefix = payload.textPrefix,
                            textSuffix = payload.textSuffix,
                            nickWrapEnabled = payload.nickWrapEnabled,
                            nickIncludeRank = payload.nickIncludeRank,
                            nickPrefix = payload.nickPrefix,
                            nickSuffix = payload.nickSuffix,
                            emotionsClassicEnabled = payload.emotionsClassicEnabled,
                            emotionsBdchatEnabled = payload.emotionsBdchatEnabled,
                            matrixOled = payload.matrixOled,
                        )
                    },
                    onTestVColorsInChat = viewModel::emitVColorsTestPreview,
                    onExitApp = {
                        viewModel.shutdownAndExit {
                            runCatching { NotificationManagerCompat.from(this@MainActivity).cancelAll() }
                            finishAffinity()
                        }
                    },
                )
            }

            VillainMircTheme(themeMode = themeMode) {
                VillainShellScreen(
                    stateSources = stateSources,
                    batteryOptimizationIgnored = batteryOptimizationIgnored,
                    actions = shellActions,
                    notificationOpenSignal = notificationOpenSignal.intValue,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    internal fun handleNavigationIntent(intent: Intent?) {
        if (intent == null) return
        val targetBuffer = intent.getStringExtra(IrcConnectionService.EXTRA_TARGET_BUFFER)?.trim().orEmpty()
        val isOpenBufferAction = intent.action == IrcConnectionService.ACTION_OPEN_BUFFER
        if (!isOpenBufferAction && targetBuffer.isEmpty()) return
        val serverId = intent.getLongExtra(IrcConnectionService.EXTRA_SERVER_ID, -1L)
        if (targetBuffer.isNotEmpty()) {
            mainViewModel.openBufferFromNotification(serverId, targetBuffer)
            notificationOpenSignal.intValue += 1
        } else if (serverId > 0L) {
            mainViewModel.selectServer(serverId)
            notificationOpenSignal.intValue += 1
        }
    }
}

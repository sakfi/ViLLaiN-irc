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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.ui.SettingsCallbacks
import com.villain.mirc.ui.VillainShellScreen
import com.villain.mirc.ui.theme.VillainMircTheme
import com.villain.mirc.update.UpdateState
import dagger.hilt.android.AndroidEntryPoint
import kotlin.system.exitProcess

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @SuppressLint("BatteryLife")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: MainViewModel = hiltViewModel()
            val prefs by viewModel.preferences.collectAsStateWithLifecycle()
            val servers by viewModel.servers.collectAsStateWithLifecycle()
            val selectedServerId by viewModel.selectedServerId.collectAsStateWithLifecycle()
            val ignores by viewModel.ignores.collectAsStateWithLifecycle()
            val whitelist by viewModel.whitelist.collectAsStateWithLifecycle()
            val autoOpNicks by viewModel.autoOpNicks.collectAsStateWithLifecycle()
            val mimicTarget by viewModel.mimicTarget.collectAsStateWithLifecycle()
            val vaultEntries by viewModel.vaultEntries.collectAsStateWithLifecycle()
            val serverIdsWithPassword by viewModel.serverIdsWithPassword.collectAsStateWithLifecycle()
            val isAway by viewModel.isAway.collectAsStateWithLifecycle()
            val runtimeStates by viewModel.runtimeStates.collectAsStateWithLifecycle()
            val udsConfig by viewModel.udsConfig.collectAsStateWithLifecycle()
            val radarEntries by viewModel.radarEntries.collectAsStateWithLifecycle()
            val activeBans by viewModel.activeBans.collectAsStateWithLifecycle()
            val dccTransfers by viewModel.dccTransfers.collectAsStateWithLifecycle()
            val buffers by viewModel.buffers.collectAsStateWithLifecycle()
            val activeBuffer by viewModel.activeBuffer.collectAsStateWithLifecycle()
            val messagesByBuffer by viewModel.messagesByBuffer.collectAsStateWithLifecycle()
            val ignoreCount by viewModel.ignoreCount.collectAsStateWithLifecycle()
            val importState by viewModel.importState.collectAsStateWithLifecycle()
            val searchResults by viewModel.searchResults.collectAsStateWithLifecycle()
            val exportStatus by viewModel.exportStatus.collectAsStateWithLifecycle()
            val mslScripts by viewModel.mslScripts.collectAsStateWithLifecycle()
            val mslConsoleLogs by viewModel.mslConsoleLogs.collectAsStateWithLifecycle()
            val updateState by viewModel.updateState.collectAsStateWithLifecycle()
            val showStartupUpdatePopup by viewModel.showStartupUpdatePopup.collectAsStateWithLifecycle()

            LaunchedEffect(prefs.themeMode) {
                val isLight = prefs.themeMode == AppThemeMode.MIRC_CLASSIC
                val barStyle = if (isLight) {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                } else {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }

            LaunchedEffect(prefs.allowScreenshots) {
                if (prefs.allowScreenshots) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(prefs.keepScreenAwake) {
                if (prefs.keepScreenAwake) {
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

            LaunchedEffect(updateState) {
                val ready = updateState as? UpdateState.ReadyToInstall
                if (ready != null && ready.apkUri != lastAutoInstalledApkUri) {
                    lastAutoInstalledApkUri = ready.apkUri
                    launchApkInstaller(ready.apkUri)
                }
            }

            LifecycleResumeEffect(Unit) {
                batteryOptimizationIgnored = viewModel.isBatteryOptimizationIgnored()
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

            var pendingExportChannel by remember { mutableStateOf<String?>(null) }
            val exportFolderPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree(),
            ) { uri ->
                val targetChannel = pendingExportChannel
                if (uri != null) {
                    if (!targetChannel.isNullOrBlank()) {
                        viewModel.exportChannelLogs(uri, targetChannel)
                    } else {
                        viewModel.exportTodayLogs(uri)
                    }
                }
                pendingExportChannel = null
            }

            var pendingDccTargetNick by remember { mutableStateOf<String?>(null) }
            val dccFilePicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                val target = pendingDccTargetNick
                if (uri != null && !target.isNullOrBlank()) {
                    viewModel.sendPassiveDccFile(target, uri)
                }
                pendingDccTargetNick = null
            }

            val mslScriptPicker = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument(),
            ) { uri ->
                if (uri != null) {
                    viewModel.importMslScript(uri)
                }
            }

            val requestBatteryExemption: () -> Unit = {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = "package:$packageName".toUri()
                }
                runCatching { startActivity(intent) }
            }

            val settingsCallbacks = remember(viewModel) {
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
                        pendingExportChannel = null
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

            VillainMircTheme(themeMode = prefs.themeMode) {
                VillainShellScreen(
                    prefs = prefs,
                    servers = servers,
                    selectedServerId = selectedServerId,
                    ignores = ignores,
                    whitelist = whitelist,
                    autoOpNicks = autoOpNicks,
                    mimicTarget = mimicTarget,
                    vaultEntries = vaultEntries,
                    serverIdsWithPassword = serverIdsWithPassword,
                    isAway = isAway,
                    batteryOptimizationIgnored = batteryOptimizationIgnored,
                    runtimeStates = runtimeStates,
                    udsConfig = udsConfig,
                    radarEntries = radarEntries,
                    activeBans = activeBans,
                    dccTransfers = dccTransfers,
                    buffers = buffers,
                    activeBuffer = activeBuffer,
                    messagesByBuffer = messagesByBuffer,
                    ignoreCount = ignoreCount,
                    importState = importState,
                    searchResults = searchResults,
                    exportStatus = exportStatus,
                    showBatteryPrompt = !prefs.batteryPromptDismissed && !batteryOptimizationIgnored,
                    settingsCallbacks = settingsCallbacks,
                    onRequestBatteryExemption = requestBatteryExemption,
                    onDismissBatteryPrompt = viewModel::dismissBatteryPrompt,
                    onSelectServer = viewModel::selectServer,
                    onConnectServer = viewModel::connectServer,
                    onDisconnectServer = viewModel::disconnectServer,
                    onSelectBuffer = { buf -> viewModel.selectBuffer(buf) },
                    onSendInput = viewModel::sendUserInput,
                    onBuildNickActionContext = viewModel::buildNickActionContext,
                    onNickAction = viewModel::handleNickAction,
                    onBuildChannelActionState = viewModel::buildChannelActionState,
                    onChannelAction = viewModel::handleChannelAction,
                    onSearchLogs = viewModel::searchLogs,
                    onExportTodayLogs = {
                        pendingExportChannel = null
                        exportFolderPicker.launch(null)
                    },
                    onExportChannelLogs = { chan ->
                        pendingExportChannel = chan
                        exportFolderPicker.launch(null)
                    },
                    onUpdateUdsConfig = viewModel::updateUdsConfig,
                    onClearRadarEntry = viewModel::clearRadarEntry,
                    onClearAllRadar = viewModel::clearAllRadar,
                    onUnbanNow = viewModel::unbanNow,
                    onAcceptDccDownload = viewModel::acceptDccDownload,
                    onRejectDccTransfer = viewModel::rejectDccTransfer,
                    onSendPassiveDcc = { nick ->
                        pendingDccTargetNick = nick
                        dccFilePicker.launch(arrayOf("*/*"))
                    },
                    mslScripts = mslScripts,
                    mslConsoleLogs = mslConsoleLogs,
                    onImportMslScript = { mslScriptPicker.launch(arrayOf("*/*")) },
                    onToggleMslScript = viewModel::toggleMslScript,
                    onReloadMslScript = viewModel::reloadMslScript,
                    onSaveMslScriptSource = viewModel::saveMslScriptSource,
                    onDeleteMslScript = viewModel::deleteMslScript,
                    onClearMslConsole = viewModel::clearMslConsole,
                    updateState = updateState,
                    showStartupUpdatePopup = showStartupUpdatePopup,
                    onDownloadUpdate = viewModel::downloadUpdate,
                    onInstallUpdate = launchApkInstaller,
                    onDismissUpdatePopup = viewModel::dismissStartupUpdatePopup,
                    onExitApp = {
                        viewModel.shutdownAndExit {
                            finishAffinity()
                            exitProcess(0)
                        }
                    },
                )
            }
        }
    }
}

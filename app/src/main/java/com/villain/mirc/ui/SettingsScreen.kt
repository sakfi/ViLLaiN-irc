package com.villain.mirc.ui

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.villain.mirc.BuildConfig
import com.villain.mirc.ImportUiState
import com.villain.mirc.R
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.irc.client.AutoJoinParser
import com.villain.mirc.core.irc.client.IdentifyMethod
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.ChatFontFamily
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.feature.chat.ChatTextHelpers
import com.villain.mirc.update.GitHubReleaseParser
import com.villain.mirc.update.UpdateState
import kotlin.math.roundToInt

data class SettingsCallbacks(
    val onSetThemeMode: (AppThemeMode) -> Unit,
    val onSetWallpaperOverlay: (Boolean) -> Unit,
    val onSetWallpaperAlpha: (Float) -> Unit,
    val onSetMessageFontFamily: (ChatFontFamily) -> Unit,
    val onSetMessageFontSizeSp: (Int) -> Unit,
    val onSetMessageSpacingDp: (Int) -> Unit,
    val onSetShowTimestamps: (Boolean) -> Unit,
    val onSetTimestampFormat: (String) -> Unit,
    val onSetShowUnreadMarker: (Boolean) -> Unit,
    val onSetRenderMircColors: (Boolean) -> Unit,
    val onSetColorizeNicks: (Boolean) -> Unit,
    val onSetShowSendButton: (Boolean) -> Unit,
    val onSetShowRawCommands: (Boolean) -> Unit,
    val onSetTabSortAlphabetical: (Boolean) -> Unit,
    val onSetKeepScreenAwake: (Boolean) -> Unit,
    val onSetPartMessage: (String) -> Unit,
    val onSetQuitMessage: (String) -> Unit,
    val onSetCtcpVersionReply: (String) -> Unit,
    val onSetHideJoinMessages: (Boolean) -> Unit,
    val onSetHidePartMessages: (Boolean) -> Unit,
    val onSetHideQuitMessages: (Boolean) -> Unit,
    val onSetLoggingEnabled: (Boolean) -> Unit,
    val onSetMaxScrollbackLines: (Int) -> Unit,
    val onSetDefaultIdentity: (nick: String, altNick: String, ident: String, realName: String) -> Unit,
    val onSetAutoReconnect: (enabled: Boolean, delaySec: Int?) -> Unit,
    val onSetAutoRejoinOnKick: (Boolean) -> Unit,
    val onSetAutoConnectOnStartup: (Boolean) -> Unit,
    val onSetLagPingIntervalSec: (Int) -> Unit,
    val onSetReconnectOnNetworkHandoff: (Boolean) -> Unit,
    val onSetDccPassiveDefault: (Boolean) -> Unit,
    val onSetDccBlockDangerousExts: (Boolean) -> Unit,
    val onSetAwayDefaultReason: (String) -> Unit,
    val onSetAwayNickPattern: (String) -> Unit,
    val onSetAutoAway: (enabled: Boolean, minutes: Int?) -> Unit,
    val onSetAutoUnawayOnSend: (Boolean) -> Unit,
    val onSetAwayDisableNotifications: (Boolean) -> Unit,
    val onToggleAwayNow: () -> Unit,
    val onSetNotificationsEnabled: (Boolean) -> Unit,
    val onSetNotifyOnMentions: (Boolean) -> Unit,
    val onSetNotifyOnPrivateMessages: (Boolean) -> Unit,
    val onSetNotifyOnAllMessages: (Boolean) -> Unit,
    val onSetDoNotDisturb: (Boolean) -> Unit,
    val onAddHighlightWord: (String) -> Unit,
    val onRemoveHighlightWord: (String) -> Unit,
    val onSetEnterKeySends: (Boolean) -> Unit,
    val onSetNickCompleteEnabled: (Boolean) -> Unit,
    val onSetNickCompleteSuffix: (String) -> Unit,
    val onSetDecorEnabled: (Boolean) -> Unit,
    val onSetDecorBold: (Boolean) -> Unit,
    val onSetDecorUnderline: (Boolean) -> Unit,
    val onSetUdsEnabled: (Boolean) -> Unit,
    val onSetFloodEnabled: (Boolean) -> Unit,
    val onSetInviteEnabled: (Boolean) -> Unit,
    val onSetProfanityEnabled: (Boolean) -> Unit,
    val onSetBanManagerEnabled: (Boolean) -> Unit,
    val onSetBadNickEnabled: (Boolean) -> Unit,
    val onSetPmBanEnabled: (Boolean) -> Unit,
    val onSetAutoOpEnabled: (Boolean) -> Unit,
    val onSetBanDurationSec: (Long) -> Unit,
    val onSetDefaultBanType: (Int) -> Unit,
    val onSetConfirmBeforeKickBan: (Boolean) -> Unit,
    val onSetAllowScreenshots: (Boolean) -> Unit,
    val onSetKeepConnectionAlive: (Boolean) -> Unit,
    val onRequestBatteryExemption: () -> Unit,
    val onAddServiceNick: (String) -> Unit,
    val onRemoveServiceNick: (String) -> Unit,
    val onSaveServer: (ServerEntity, String?) -> Unit,
    val onGetServerIdentifyPassword: suspend (Long) -> String,
    val onDeleteServer: (Long) -> Unit,
    val onAddIgnoreRule: (hostmask: String, network: String) -> Unit,
    val onDeleteIgnoreRule: (Long) -> Unit,
    val onAddWhitelistEntry: (String) -> Unit,
    val onDeleteWhitelistEntry: (Long) -> Unit,
    val onSaveNickServCredential: (network: String, nick: String, password: String) -> Unit,
    val onSaveSaslCredential: (network: String, username: String, password: String) -> Unit,
    val onClearVault: () -> Unit,
    val onClearChatHistory: () -> Unit,
    val onResetAllSettings: () -> Unit,
    val onOpenLogSearch: () -> Unit,
    val onExportTodayLogs: () -> Unit,
    val onPickImportFolder: () -> Unit,
    val onOpenScriptManager: () -> Unit,
    val onOpenDefenseRadar: () -> Unit,
    val onOpenDccTransfers: () -> Unit,
    val onCheckForUpdates: () -> Unit,
    val onDownloadUpdate: (UpdateState.UpdateAvailable) -> Unit,
    val onInstallUpdate: (Uri) -> Unit,
)

private val TIMESTAMP_FORMATS = listOf("[HH:mm]", "[HH:mm:ss]", "[hh:mm a]", "HH:mm")
private val SCROLLBACK_OPTIONS = listOf(200, 500, 1000, 2000)
private val PING_INTERVAL_OPTIONS = listOf(15, 30, 60, 120)
private val AUTO_AWAY_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 60)
private val BAN_DURATION_OPTIONS = listOf(
    300L to "5 minutes",
    900L to "15 minutes",
    1_800L to "30 minutes",
    3_600L to "1 hour",
    86_400L to "24 hours",
)
private val BAN_TYPE_OPTIONS = listOf(
    0 to "0: *!user@host",
    1 to "1: *!*user@host",
    2 to "2: *!*@host (Default)",
    3 to "3: *!*user@*.domain",
    4 to "4: nick!*@*",
)
private val NICK_SUFFIX_OPTIONS = listOf(": ", ", ", " ")
private val BUILT_IN_ALIASES = listOf(
    "/op <nick>" to "Grant channel operator (+o)",
    "/deop <nick>" to "Remove channel operator (-o)",
    "/kb <nick> [reason]" to "Timed kick + ban using IAL hostmask",
    "/lockchan" to "Lock channel (+mRi)",
    "/unlockchan" to "Unlock channel (-mRi)",
    "/unbanall" to "Remove all active channel bans",
    "/clonescan" to "Scan channel IAL for duplicate hosts",
    "/clonekill" to "Kick/ban detected clone hosts",
    "/mimic <nick|off>" to "Toggle mimic automation",
    "/autoop <add|del|list>" to "Manage trusted Auto-Op nicks",
    "/uds <on|off|status>" to "Control Ultimate Defense Suite",
    "/away [reason]" to "Mark yourself away on IRC",
    "/back" to "Clear away status",
    "/me <action>" to "Send CTCP ACTION",
    "/join <#channel> [key]" to "Join a channel",
    "/part [reason]" to "Leave active channel",
    "/hop [#channel]" to "Cycle / rejoin channel",
    "/topic [new topic]" to "View or set channel topic",
    "/whois <nick>" to "Inspect user hostmask & channels",
    "/whowas <nick>" to "Query recent history for disconnected nick",
    "/ctcp <nick> <cmd> [args]" to "Send CTCP request (PING, VERSION, TIME, FINGER)",
    "/query <nick>" to "Open private message buffer",
    "/raw <line>" to "Send raw IRC protocol line",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferencesSnapshot,
    servers: List<ServerEntity>,
    ignores: List<IgnoreRuleEntity>,
    whitelist: List<WhitelistEntity>,
    vaultEntries: List<String>,
    serverIdsWithPassword: Set<Long>,
    isAway: Boolean,
    batteryOptimizationIgnored: Boolean,
    dccTransferCount: Int,
    radarEntryCount: Int,
    activeBanCount: Int,
    mslScriptCount: Int,
    mslActiveScriptCount: Int,
    importState: ImportUiState,
    updateState: UpdateState,
    callbacks: SettingsCallbacks,
    onClose: () -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim().lowercase()

    val expandedSections = remember {
        mutableStateMapOf(
            "appearance" to false,
            "display" to false,
            "connection" to false,
            "messages" to false,
            "notifications" to false,
            "away" to false,
            "writing" to false,
            "protection" to false,
            "security" to false,
            "background" to false,
            "commands" to false,
            "about" to false,
        )
    }

    // Active sub-dialogs
    var showServersDialog by remember { mutableStateOf(false) }
    var showIdentityDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var showIgnoreDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showAliasesDialog by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    var textEditDialog by remember { mutableStateOf<TextEditSpec?>(null) }
    var choiceDialog by remember { mutableStateOf<ChoiceDialogSpec?>(null) }

    fun matches(vararg keywords: String): Boolean =
        query.isEmpty() || keywords.any { it.lowercase().contains(query) }

    fun isSectionVisible(vararg sectionKeywords: String): Boolean =
        query.isEmpty() || sectionKeywords.any { it.lowercase().contains(query) }

    fun isSectionExpanded(key: String): Boolean =
        query.isNotEmpty() || (expandedSections[key] == true)

    fun toggleSection(key: String) {
        expandedSections[key] = expandedSections[key] != true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Chat")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search settings (theme, font, away, dcc, vault, uds...)") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )

            val uriHandler = LocalUriHandler.current
            val deviceDisplayName = remember { formatDeviceDisplayName() }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 1. CONNECTION & NETWORK
                if (isSectionVisible("connection", "network", "server", "identity", "nick", "reconnect", "rejoin", "kick", "startup", "lag", "ping", "handoff", "dcc", "autojoin", "auto-join", "channel", "identify", "nickserv", "sasl")) {
                    item(key = "sec_connection") {
                        val totalAutoJoinCount = remember(servers) {
                            servers.sumOf { AutoJoinParser.parseEntries(it.autoJoinChannels).size }
                        }
                        val autoIdentifyServerCount = remember(servers) {
                            servers.count { it.autoIdentifyEnabled }
                        }
                        SettingsCategoryCard(
                            title = "Connection & Network",
                            subtitle = "${servers.size} ${if (servers.size == 1) "server" else "servers"} • Nick: ${prefs.defaultNick} • Lag ping ${prefs.lagPingIntervalSec}s",
                            icon = Icons.Default.Wifi,
                            expanded = isSectionExpanded("connection"),
                            onToggle = { toggleSection("connection") },
                        ) {
                            if (matches("server", "network", "host", "port", "tls", "ssl", "autojoin", "auto-join", "identify", "nickserv", "sasl")) {
                                SettingClickableRow(
                                    title = "Manage Servers & Networks",
                                    description = "${servers.size} configured (add, edit, TLS, auto-join, auto-identify)",
                                    onClick = { showServersDialog = true },
                                )
                                SettingClickableRow(
                                    title = "Per-Server Auto-Join & Auto-Identify",
                                    description = "$totalAutoJoinCount auto-join ${if (totalAutoJoinCount == 1) "channel" else "channels"} • $autoIdentifyServerCount ${if (autoIdentifyServerCount == 1) "server" else "servers"} with Auto-ID",
                                    onClick = { showServersDialog = true },
                                )
                            }
                            if (matches("identity", "nick", "altnick", "ident", "realname")) {
                                SettingClickableRow(
                                    title = "Default Identity",
                                    description = "${prefs.defaultNick} / ${prefs.defaultAltNick} (${prefs.defaultIdent})",
                                    onClick = { showIdentityDialog = true },
                                )
                            }
                            if (matches("reconnect", "retry", "backoff")) {
                                SettingSwitchRow(
                                    title = "Auto-Reconnect",
                                    description = "Automatically reconnect with exponential backoff on drop",
                                    checked = prefs.autoReconnectEnabled,
                                    onCheckedChange = { callbacks.onSetAutoReconnect(it, null) },
                                )
                                if (prefs.autoReconnectEnabled) {
                                    SettingClickableRow(
                                        title = "Initial Reconnect Delay",
                                        description = "${prefs.autoReconnectDelaySec} seconds",
                                        onClick = {
                                            textEditDialog = TextEditSpec(
                                                title = "Initial Reconnect Delay (seconds)",
                                                initialValue = prefs.autoReconnectDelaySec.toString(),
                                                numeric = true,
                                                onSave = { raw ->
                                                    raw.toIntOrNull()?.let { callbacks.onSetAutoReconnect(true, it) }
                                                },
                                            )
                                        },
                                    )
                                }
                            }
                            if (matches("rejoin", "kick")) {
                                SettingSwitchRow(
                                    title = "Auto-Rejoin on Kick",
                                    description = "Automatically rejoin a channel 1.5s after being kicked",
                                    checked = prefs.autoRejoinOnKick,
                                    onCheckedChange = callbacks.onSetAutoRejoinOnKick,
                                )
                            }
                            if (matches("startup", "autoconnect", "connect")) {
                                SettingSwitchRow(
                                    title = "Auto-Connect on Startup",
                                    description = "Connect servers marked Auto-Connect when launching app",
                                    checked = prefs.autoConnectOnStartup,
                                    onCheckedChange = callbacks.onSetAutoConnectOnStartup,
                                )
                            }
                            if (matches("lag", "ping", "watchdog")) {
                                SettingClickableRow(
                                    title = "Lag Watchdog PING Interval",
                                    description = "Every ${prefs.lagPingIntervalSec} seconds",
                                    onClick = {
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Lag PING Interval",
                                            options = PING_INTERVAL_OPTIONS.map { "$it seconds" },
                                            selectedIndex = PING_INTERVAL_OPTIONS.indexOf(prefs.lagPingIntervalSec).coerceAtLeast(0),
                                            onSelected = { idx -> callbacks.onSetLagPingIntervalSec(PING_INTERVAL_OPTIONS[idx]) },
                                        )
                                    },
                                )
                            }
                            if (matches("handoff", "wifi", "5g", "network")) {
                                SettingSwitchRow(
                                    title = "Reconnect on Network Handoff",
                                    description = "Immediately recover TCP/TLS sockets on Wi-Fi ↔ 5G switch",
                                    checked = prefs.reconnectOnNetworkHandoff,
                                    onCheckedChange = callbacks.onSetReconnectOnNetworkHandoff,
                                )
                            }
                            if (matches("dcc", "passive", "transfer", "block", "extension")) {
                                SettingSwitchRow(
                                    title = "Passive / Reverse DCC by Default",
                                    description = "Use port 0 + token for mobile CGNAT traversal",
                                    checked = prefs.dccPassiveDefault,
                                    onCheckedChange = callbacks.onSetDccPassiveDefault,
                                )
                                SettingSwitchRow(
                                    title = "Block Dangerous DCC Extensions",
                                    description = "Reject .exe, .apk, .bat, .ps1, .sh and script offers",
                                    checked = prefs.dccBlockDangerousExts,
                                    onCheckedChange = callbacks.onSetDccBlockDangerousExts,
                                )
                            }
                        }
                    }
                }

                // 2. MESSAGE & HISTORY
                if (isSectionVisible("message", "history", "part", "quit", "ctcp", "version", "join", "hide", "log", "scrollback", "clear", "export")) {
                    item(key = "sec_messages") {
                        SettingsCategoryCard(
                            title = "Message & History",
                            subtitle = "Part/Quit/CTCP text, event filters, Room logging & scrollback",
                            icon = Icons.Default.Forum,
                            expanded = isSectionExpanded("messages"),
                            onToggle = { toggleSection("messages") },
                        ) {
                            if (matches("part", "leave", "message")) {
                                SettingClickableRow(
                                    title = "Part Message",
                                    description = prefs.partMessage.ifBlank { "(none)" },
                                    onClick = {
                                        textEditDialog = TextEditSpec(
                                            title = "Default Part Message",
                                            initialValue = prefs.partMessage,
                                            onSave = callbacks.onSetPartMessage,
                                        )
                                    },
                                )
                            }
                            if (matches("quit", "disconnect", "message")) {
                                SettingClickableRow(
                                    title = "Quit Message",
                                    description = prefs.quitMessage.ifBlank { "(none)" },
                                    onClick = {
                                        textEditDialog = TextEditSpec(
                                            title = "Default Quit Message",
                                            initialValue = prefs.quitMessage,
                                            onSave = callbacks.onSetQuitMessage,
                                        )
                                    },
                                )
                            }
                            if (matches("ctcp", "version", "reply")) {
                                SettingClickableRow(
                                    title = "CTCP VERSION Reply",
                                    description = prefs.ctcpVersionReply.ifBlank { "ViLLaiN Irc Android" },
                                    onClick = {
                                        textEditDialog = TextEditSpec(
                                            title = "CTCP VERSION Reply",
                                            initialValue = prefs.ctcpVersionReply,
                                            onSave = callbacks.onSetCtcpVersionReply,
                                        )
                                    },
                                )
                            }
                            if (matches("hide", "join", "part", "quit", "events")) {
                                SettingSwitchRow(
                                    title = "Hide Join Messages",
                                    description = "Do not display user join lines in channels",
                                    checked = prefs.hideJoinMessages,
                                    onCheckedChange = callbacks.onSetHideJoinMessages,
                                )
                                SettingSwitchRow(
                                    title = "Hide Part Messages",
                                    description = "Do not display user part/leave lines in channels",
                                    checked = prefs.hidePartMessages,
                                    onCheckedChange = callbacks.onSetHidePartMessages,
                                )
                                SettingSwitchRow(
                                    title = "Hide Quit Messages",
                                    description = "Do not display user quit lines in chat",
                                    checked = prefs.hideQuitMessages,
                                    onCheckedChange = callbacks.onSetHideQuitMessages,
                                )
                            }
                            if (matches("log", "history", "room", "fts", "scrollback", "clear", "export")) {
                                SettingSwitchRow(
                                    title = "Enable Chat Logging",
                                    description = "Save messages to local Room FTS database for search & export",
                                    checked = prefs.loggingEnabled,
                                    onCheckedChange = callbacks.onSetLoggingEnabled,
                                )
                                SettingClickableRow(
                                    title = "Max In-Memory Scrollback",
                                    description = "${prefs.maxScrollbackLines} lines per buffer",
                                    onClick = {
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Max Scrollback Lines",
                                            options = SCROLLBACK_OPTIONS.map { "$it lines" },
                                            selectedIndex = SCROLLBACK_OPTIONS.indexOf(prefs.maxScrollbackLines).coerceAtLeast(0),
                                            onSelected = { idx -> callbacks.onSetMaxScrollbackLines(SCROLLBACK_OPTIONS[idx]) },
                                        )
                                    },
                                )
                                SettingClickableRow(
                                    title = "Search & Export Logs",
                                    description = "Open full-text log search or export daily .log files via SAF",
                                    onClick = {
                                        onClose()
                                        callbacks.onOpenLogSearch()
                                    },
                                )
                                SettingClickableRow(
                                    title = "Clear All Chat History",
                                    description = "Delete stored chat logs and clear open buffer feeds",
                                    isDestructive = true,
                                    onClick = { showClearHistoryConfirm = true },
                                )
                            }
                        }
                    }
                }

                // 3. AWAY
                if (isSectionVisible("away", "afk", "idle", "back", "unaway", "reason")) {
                    item(key = "sec_away") {
                        SettingsCategoryCard(
                            title = "Away",
                            subtitle = if (isAway) "Currently AWAY" else "Online • Reason: ${prefs.awayDefaultReason}",
                            icon = Icons.Default.Bedtime,
                            expanded = isSectionExpanded("away"),
                            onToggle = { toggleSection("away") },
                        ) {
                            OutlinedButton(
                                onClick = callbacks.onToggleAwayNow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (isAway) "Return From Away (/back)" else "Set Away Now (/away)")
                            }
                            Spacer(Modifier.height(4.dp))
                            SettingClickableRow(
                                title = "Default Away Reason",
                                description = prefs.awayDefaultReason,
                                onClick = {
                                    textEditDialog = TextEditSpec(
                                        title = "Default Away Reason",
                                        initialValue = prefs.awayDefaultReason,
                                        onSave = callbacks.onSetAwayDefaultReason,
                                    )
                                },
                            )
                            SettingClickableRow(
                                title = "Away Nick Pattern",
                                description = prefs.awayNickPattern,
                                onClick = {
                                    textEditDialog = TextEditSpec(
                                        title = "Away Nick Pattern (<me> = current nick)",
                                        initialValue = prefs.awayNickPattern,
                                        onSave = callbacks.onSetAwayNickPattern,
                                    )
                                },
                            )
                            SettingSwitchRow(
                                title = "Auto-Away on Idle",
                                description = "Mark away after inactivity (${prefs.autoAwayMinutes} min)",
                                checked = prefs.autoAwayEnabled,
                                onCheckedChange = { callbacks.onSetAutoAway(it, null) },
                            )
                            if (prefs.autoAwayEnabled) {
                                SettingClickableRow(
                                    title = "Auto-Away Delay",
                                    description = "${prefs.autoAwayMinutes} minutes",
                                    onClick = {
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Auto-Away Idle Delay",
                                            options = AUTO_AWAY_MINUTE_OPTIONS.map { "$it minutes" },
                                            selectedIndex = AUTO_AWAY_MINUTE_OPTIONS.indexOf(prefs.autoAwayMinutes).coerceAtLeast(0),
                                            onSelected = { idx -> callbacks.onSetAutoAway(true, AUTO_AWAY_MINUTE_OPTIONS[idx]) },
                                        )
                                    },
                                )
                            }
                            SettingSwitchRow(
                                title = "Auto-Unaway on Message Send",
                                description = "Automatically send /back when you send a chat message",
                                checked = prefs.autoUnawayOnSend,
                                onCheckedChange = callbacks.onSetAutoUnawayOnSend,
                            )
                            SettingSwitchRow(
                                title = "Mute Alerts While Away",
                                description = "Silence mention/PM notifications while marked away",
                                checked = prefs.awayDisableNotifications,
                                onCheckedChange = callbacks.onSetAwayDisableNotifications,
                            )
                        }
                    }
                }

                // 4. WRITING & INPUT
                if (isSectionVisible("writing", "input", "enter", "nick", "complete", "tab", "decor", "bold", "underline", "color", "style", "villain")) {
                    item(key = "sec_writing") {
                        SettingsCategoryCard(
                            title = "Writing & Input",
                            subtitle = "Enter behavior, nick completion, Auto Color & Text Styles (ViLLaiN Color)",
                            icon = Icons.Default.Edit,
                            expanded = isSectionExpanded("writing"),
                            onToggle = { toggleSection("writing") },
                        ) {
                            SettingSwitchRow(
                                title = "Enter Key Sends Message",
                                description = "Pressing IME Send submits immediately; turn off for multi-line input",
                                checked = prefs.enterKeySends,
                                onCheckedChange = callbacks.onSetEnterKeySends,
                            )
                            SettingSwitchRow(
                                title = "Nick Tab-Completion Chips",
                                description = "Suggest matching channel nicks above the input bar while typing",
                                checked = prefs.nickCompleteEnabled,
                                onCheckedChange = callbacks.onSetNickCompleteEnabled,
                            )
                            if (prefs.nickCompleteEnabled) {
                                SettingClickableRow(
                                    title = "Nick Completion Suffix",
                                    description = "\"${prefs.nickCompleteSuffix}\" (e.g. ${prefs.defaultNick}${prefs.nickCompleteSuffix}hi)",
                                    onClick = {
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Nick Completion Suffix",
                                            options = listOf("Colon + space (\": \")", "Comma + space (\", \")", "Space only (\" \")"),
                                            selectedIndex = NICK_SUFFIX_OPTIONS.indexOf(prefs.nickCompleteSuffix).coerceAtLeast(0),
                                            onSelected = { idx -> callbacks.onSetNickCompleteSuffix(NICK_SUFFIX_OPTIONS[idx]) },
                                        )
                                    },
                                )
                            }
                            SettingSwitchRow(
                                title = "Auto Color & Text Styles (ViLLaiN Color)",
                                description = "Wrap outgoing chat messages with mIRC formatting & style codes",
                                checked = prefs.decorEnabled,
                                onCheckedChange = callbacks.onSetDecorEnabled,
                            )
                            if (prefs.decorEnabled) {
                                SettingSwitchRow(
                                    title = "Bold Outgoing Text (Ctrl+B)",
                                    description = "Prefix outgoing messages with 0x02 Bold",
                                    checked = prefs.decorBold,
                                    onCheckedChange = callbacks.onSetDecorBold,
                                )
                                SettingSwitchRow(
                                    title = "Underline Outgoing Text (Ctrl+U)",
                                    description = "Prefix outgoing messages with 0x1F Underline",
                                    checked = prefs.decorUnderline,
                                    onCheckedChange = callbacks.onSetDecorUnderline,
                                )
                            }
                        }
                    }
                }

                // 5. NOTIFICATION & HIGHLIGHTING
                if (isSectionVisible("notification", "alert", "mention", "pm", "private", "dnd", "disturb", "highlight", "keyword", "word")) {
                    item(key = "sec_notifications") {
                        SettingsCategoryCard(
                            title = "Notification & Highlighting",
                            subtitle = "${if (prefs.notificationsEnabled && !prefs.doNotDisturb) "Active" else "Muted"} • ${prefs.highlightWords.size} highlight words",
                            icon = Icons.Default.Notifications,
                            expanded = isSectionExpanded("notifications"),
                            onToggle = { toggleSection("notifications") },
                        ) {
                            if (matches("notification", "alert", "enable", "mention", "pm", "all", "dnd", "disturb")) {
                                SettingSwitchRow(
                                    title = "Enable Notifications",
                                    description = "Post Android alerts for incoming IRC events",
                                    checked = prefs.notificationsEnabled,
                                    onCheckedChange = callbacks.onSetNotificationsEnabled,
                                )
                                SettingSwitchRow(
                                    title = "Notify on Mentions & Highlights",
                                    description = "Alert when your nick or a highlight word is mentioned",
                                    checked = prefs.notifyOnMentions,
                                    enabled = prefs.notificationsEnabled && !prefs.doNotDisturb,
                                    onCheckedChange = callbacks.onSetNotifyOnMentions,
                                )
                                SettingSwitchRow(
                                    title = "Notify on Private Messages",
                                    description = "Alert on direct queries / PMs",
                                    checked = prefs.notifyOnPrivateMessages,
                                    enabled = prefs.notificationsEnabled && !prefs.doNotDisturb,
                                    onCheckedChange = callbacks.onSetNotifyOnPrivateMessages,
                                )
                                SettingSwitchRow(
                                    title = "Notify on All Channel Messages",
                                    description = "Alert on every channel message (noisy on active channels)",
                                    checked = prefs.notifyOnAllMessages,
                                    enabled = prefs.notificationsEnabled && !prefs.doNotDisturb,
                                    onCheckedChange = callbacks.onSetNotifyOnAllMessages,
                                )
                                SettingSwitchRow(
                                    title = "Do Not Disturb",
                                    description = "Temporarily silence all IRC message alerts",
                                    checked = prefs.doNotDisturb,
                                    onCheckedChange = callbacks.onSetDoNotDisturb,
                                )
                            }
                            if (matches("highlight", "word", "keyword", "mention")) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                Text(
                                    text = "Custom Highlight Words",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Your active nickname is highlighted automatically. Add extra trigger words below:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(6.dp))
                                var newWord by remember { mutableStateOf("") }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedTextField(
                                        value = newWord,
                                        onValueChange = { newWord = it },
                                        placeholder = { Text("Add highlight word...") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Button(
                                        onClick = {
                                            if (newWord.isNotBlank()) {
                                                callbacks.onAddHighlightWord(newWord)
                                                newWord = ""
                                            }
                                        },
                                        enabled = newWord.isNotBlank(),
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = "Add")
                                    }
                                }
                                if (prefs.highlightWords.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        prefs.highlightWords.forEach { word ->
                                            InputChip(
                                                selected = true,
                                                onClick = { callbacks.onRemoveHighlightWord(word) },
                                                label = { Text(word) },
                                                trailingIcon = {
                                                    Icon(
                                                        Icons.Default.Close,
                                                        contentDescription = "Remove $word",
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 6. PROTECTION & DEFENSE (UDS)
                if (isSectionVisible("protection", "defense", "uds", "flood", "spam", "invite", "profanity", "badnick", "ban", "kick", "autoop", "radar")) {
                    item(key = "sec_protection") {
                        SettingsCategoryCard(
                            title = "Protection & Defense (UDS)",
                            subtitle = "UDS ${if (prefs.udsEnabled) "ARMED" else "OFF"} • Ban mask type ${prefs.defaultBanType}",
                            icon = Icons.Default.Security,
                            expanded = isSectionExpanded("protection"),
                            onToggle = { toggleSection("protection") },
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onClose()
                                    callbacks.onOpenDefenseRadar()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open @UDS_Radar Threat Monitor")
                            }
                            Spacer(Modifier.height(4.dp))
                            SettingSwitchRow(
                                title = "Master Defense Switch (UDS)",
                                description = "Enable deterministic sliding-window flood/spam/abuse defense",
                                checked = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetUdsEnabled,
                            )
                            SettingSwitchRow(
                                title = "Flood, Repeat & Cycle Protection",
                                description = "Detect line floods, repeated messages, and join/part cycles",
                                checked = prefs.floodProtectionEnabled,
                                enabled = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetFloodEnabled,
                            )
                            SettingSwitchRow(
                                title = "Anti-Invite / Ad Protection",
                                description = "Block unauthorized Discord, Telegram, and channel invite links",
                                checked = prefs.inviteProtectionEnabled,
                                enabled = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetInviteEnabled,
                            )
                            SettingSwitchRow(
                                title = "Profanity & Leetspeak Filter",
                                description = "Detect Bangla & English abusive text with Unicode normalization",
                                checked = prefs.profanityProtectionEnabled,
                                enabled = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetProfanityEnabled,
                            )
                            SettingSwitchRow(
                                title = "Bad Nick Join Kicker",
                                description = "Auto kick-ban matching bad nick patterns on channel join",
                                checked = prefs.badNickKickerEnabled,
                                enabled = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetBadNickEnabled,
                            )
                            SettingSwitchRow(
                                title = "PM Spam / Abuse Blocker",
                                description = "Flag and warn abusive private message senders",
                                checked = prefs.pmBanEnabled,
                                enabled = prefs.udsEnabled,
                                onCheckedChange = callbacks.onSetPmBanEnabled,
                            )
                            SettingSwitchRow(
                                title = "Ultimate Ban Pattern Engine",
                                description = "Match 8-hex and custom regex ban masks automatically",
                                checked = prefs.banManagerEnabled,
                                onCheckedChange = callbacks.onSetBanManagerEnabled,
                            )
                            SettingSwitchRow(
                                title = "Auto-Op Trusted Users",
                                description = "Automatically +o users in your Auto-Op list on join",
                                checked = prefs.autoOpEnabled,
                                onCheckedChange = callbacks.onSetAutoOpEnabled,
                            )
                            SettingClickableRow(
                                title = "Default Timed Ban Duration",
                                description = BAN_DURATION_OPTIONS.firstOrNull { it.first == prefs.defaultBanDurationSec }?.second
                                    ?: "${prefs.defaultBanDurationSec / 60} minutes",
                                onClick = {
                                    choiceDialog = ChoiceDialogSpec(
                                        title = "Default Timed Ban Duration",
                                        options = BAN_DURATION_OPTIONS.map { it.second },
                                        selectedIndex = BAN_DURATION_OPTIONS.indexOfFirst { it.first == prefs.defaultBanDurationSec }.coerceAtLeast(0),
                                        onSelected = { idx -> callbacks.onSetBanDurationSec(BAN_DURATION_OPTIONS[idx].first) },
                                    )
                                },
                            )
                            SettingClickableRow(
                                title = "Default Ban Mask Type",
                                description = BAN_TYPE_OPTIONS.firstOrNull { it.first == prefs.defaultBanType }?.second ?: "2: *!*@host",
                                onClick = {
                                    choiceDialog = ChoiceDialogSpec(
                                        title = "Default Ban Mask Type",
                                        options = BAN_TYPE_OPTIONS.map { it.second },
                                        selectedIndex = BAN_TYPE_OPTIONS.indexOfFirst { it.first == prefs.defaultBanType }.coerceAtLeast(0),
                                        onSelected = { idx -> callbacks.onSetDefaultBanType(BAN_TYPE_OPTIONS[idx].first) },
                                    )
                                },
                            )
                            SettingSwitchRow(
                                title = "Confirm Before Kick/Ban",
                                description = "Show reason & mask confirmation in Nick Action sheet",
                                checked = prefs.confirmBeforeKickBan,
                                onCheckedChange = callbacks.onSetConfirmBeforeKickBan,
                            )
                        }
                    }
                }

                // 7. @UDS_Radar
                if (isSectionVisible("uds", "radar", "defense", "threat", "monitor", "ban", "protection")) {
                    item(key = "tool_uds_radar") {
                        val statusText = if (prefs.udsEnabled) {
                            "Active • $radarEntryCount alert(s) • $activeBanCount active timed ban(s)"
                        } else {
                            "Disabled • Tap to manage threat radar & timed bans"
                        }
                        SettingsActionCard(
                            title = "@UDS_Radar",
                            subtitle = statusText,
                            icon = Icons.Default.Security,
                            onClick = callbacks.onOpenDefenseRadar,
                        )
                    }
                }

                // 8. APPEARANCE
                if (isSectionVisible("appearance", "theme", "dark", "light", "wallpaper", "opacity", "brightness", "scrim", "oled", "alpha", "font", "size", "spacing")) {
                    item(key = "sec_appearance") {
                        SettingsCategoryCard(
                            title = "Appearance",
                            subtitle = "${if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) "Monochrome OLED" else "mIRC Classic"} • ${prefs.messageFontSizeSp}sp • ${prefs.messageFontFamily.label}",
                            icon = Icons.Default.Palette,
                            expanded = isSectionExpanded("appearance"),
                            onToggle = { toggleSection("appearance") },
                        ) {
                            if (matches("theme", "appearance", "dark", "light", "oled", "classic")) {
                                SettingClickableRow(
                                    title = "Theme",
                                    description = if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) {
                                        "Monochrome State (OLED Dark)"
                                    } else {
                                        "mIRC Classic (Light)"
                                    },
                                    onClick = {
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Select Theme",
                                            options = listOf("Monochrome State (OLED Dark)", "mIRC Classic (Light)"),
                                            selectedIndex = if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) 0 else 1,
                                            onSelected = { idx ->
                                                callbacks.onSetThemeMode(
                                                    if (idx == 0) AppThemeMode.MONOCHROME_STATE else AppThemeMode.MIRC_CLASSIC
                                                )
                                            },
                                        )
                                    },
                                )
                            }
                            var previewWallpaperAlpha by remember(prefs.wallpaperAlpha) {
                                mutableFloatStateOf(prefs.wallpaperAlpha)
                            }
                            var previewFontSizeSp by remember(prefs.messageFontSizeSp) {
                                mutableIntStateOf(prefs.messageFontSizeSp)
                            }
                            var previewSpacingDp by remember(prefs.messageSpacingDp) {
                                mutableIntStateOf(prefs.messageSpacingDp)
                            }
                            if (matches("wallpaper", "background", "overlay", "opacity", "brightness", "scrim", "oled")) {
                                SettingSwitchRow(
                                    title = "Wallpaper Overlay",
                                    description = "Center-crop ViLLaiN wallpaper with dark OLED scrim behind chat",
                                    checked = prefs.wallpaperOverlayEnabled,
                                    onCheckedChange = callbacks.onSetWallpaperOverlay,
                                )
                                if (prefs.wallpaperOverlayEnabled) {
                                    val opacityPct = (previewWallpaperAlpha * 100).roundToInt()
                                    SettingSliderRow(
                                        title = "Wallpaper Opacity / Brightness",
                                        valueLabel = if (opacityPct == 0) "0% (OLED Black)" else "$opacityPct%",
                                        value = previewWallpaperAlpha,
                                        valueRange = 0f..1f,
                                        steps = 19,
                                        onValueChange = { previewWallpaperAlpha = it },
                                        onValueChangeFinished = { callbacks.onSetWallpaperAlpha(previewWallpaperAlpha) },
                                    )
                                }
                            }
                            if (matches("font", "family", "monospace", "serif", "sans")) {
                                SettingClickableRow(
                                    title = "Message Font Family",
                                    description = prefs.messageFontFamily.label,
                                    onClick = {
                                        val all = ChatFontFamily.entries
                                        choiceDialog = ChoiceDialogSpec(
                                            title = "Message Font Family",
                                            options = all.map { it.label },
                                            selectedIndex = all.indexOf(prefs.messageFontFamily).coerceAtLeast(0),
                                            onSelected = { idx -> callbacks.onSetMessageFontFamily(all[idx]) },
                                        )
                                    },
                                )
                            }
                            if (matches("font", "size", "text")) {
                                SettingSliderRow(
                                    title = "Message Font Size",
                                    valueLabel = "$previewFontSizeSp sp",
                                    value = previewFontSizeSp.toFloat(),
                                    valueRange = 10f..22f,
                                    steps = 11,
                                    onValueChange = { previewFontSizeSp = it.roundToInt() },
                                    onValueChangeFinished = { callbacks.onSetMessageFontSizeSp(previewFontSizeSp) },
                                )
                            }
                            if (matches("spacing", "compact", "padding", "line")) {
                                SettingSliderRow(
                                    title = "Message Line Spacing",
                                    valueLabel = "$previewSpacingDp dp",
                                    value = previewSpacingDp.toFloat(),
                                    valueRange = 0f..10f,
                                    steps = 9,
                                    onValueChange = { previewSpacingDp = it.roundToInt() },
                                    onValueChangeFinished = { callbacks.onSetMessageSpacingDp(previewSpacingDp) },
                                )
                            }
                            // Live chat line + wallpaper/scrim preview
                            val previewRaw = "\u000304[Preview]\u000F \u0002ViLLaiN Irc\u0002 live font & color sample"
                            val previewOnDark = prefs.wallpaperOverlayEnabled
                            val defaultFg = if (previewOnDark) Color(0xFFEAEAEA) else MaterialTheme.colorScheme.onBackground
                            val defaultBg = if (previewOnDark) Color.Black else MaterialTheme.colorScheme.background
                            val previewTsColor = if (previewOnDark) Color(0xFFB4BAC4) else MaterialTheme.colorScheme.onSurfaceVariant
                            val previewNickColor = if (previewOnDark) Color(0xFF00E5FF) else MaterialTheme.colorScheme.primary
                            val previewOpacity = previewWallpaperAlpha.coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(
                                        if (previewOnDark) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    ),
                            ) {
                                if (previewOnDark) {
                                    if (previewOpacity > 0f) {
                                        Image(
                                            painter = painterResource(id = R.drawable.bg_villain_wallpaper),
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            alignment = Alignment.Center,
                                            modifier = Modifier.matchParentSize(),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .matchParentSize()
                                            .background(Color.Black.copy(alpha = 1f - previewOpacity)),
                                    )
                                }
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    if (prefs.showTimestamps) {
                                        Text(
                                            text = ChatTextHelpers.formatTimestamp(System.currentTimeMillis(), prefs.timestampFormat),
                                            fontSize = (previewFontSizeSp - 2).coerceIn(9, 18).sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = previewTsColor,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    val ff = when (prefs.messageFontFamily) {
                                        ChatFontFamily.SANS_SERIF -> FontFamily.SansSerif
                                        ChatFontFamily.SERIF -> FontFamily.Serif
                                        ChatFontFamily.MONOSPACE -> FontFamily.Monospace
                                        ChatFontFamily.SYSTEM -> FontFamily.Default
                                    }
                                    Text(
                                        text = "<${prefs.defaultNick}> ",
                                        fontSize = previewFontSizeSp.sp,
                                        fontFamily = ff,
                                        fontWeight = FontWeight.Bold,
                                        color = previewNickColor,
                                    )
                                    Text(
                                        text = if (prefs.renderMircColors) {
                                            MircFormatter.format(previewRaw, defaultFg, defaultBg)
                                        } else {
                                            androidx.compose.ui.text.AnnotatedString(MircFormatter.stripFormatting(previewRaw))
                                        },
                                        fontSize = previewFontSizeSp.sp,
                                        fontFamily = ff,
                                        color = defaultFg,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                // 9. DISPLAY & UI
                if (isSectionVisible("display", "ui", "timestamp", "unread", "color", "nick", "send", "raw", "tab", "sort", "awake", "screen")) {
                    item(key = "sec_display") {
                        SettingsCategoryCard(
                            title = "Display & UI",
                            subtitle = "Timestamps, colors, unread divider, tabs, raw view",
                            icon = Icons.Default.Tune,
                            expanded = isSectionExpanded("display"),
                            onToggle = { toggleSection("display") },
                        ) {
                            if (matches("timestamp", "time", "clock")) {
                                SettingSwitchRow(
                                    title = "Show Timestamps",
                                    description = "Display message arrival time before each line",
                                    checked = prefs.showTimestamps,
                                    onCheckedChange = callbacks.onSetShowTimestamps,
                                )
                                if (prefs.showTimestamps) {
                                    SettingClickableRow(
                                        title = "Timestamp Format",
                                        description = prefs.timestampFormat,
                                        onClick = {
                                            choiceDialog = ChoiceDialogSpec(
                                                title = "Timestamp Format",
                                                options = TIMESTAMP_FORMATS,
                                                selectedIndex = TIMESTAMP_FORMATS.indexOf(prefs.timestampFormat).coerceAtLeast(0),
                                                onSelected = { idx -> callbacks.onSetTimestampFormat(TIMESTAMP_FORMATS[idx]) },
                                            )
                                        },
                                    )
                                }
                            }
                            if (matches("unread", "marker", "divider")) {
                                SettingSwitchRow(
                                    title = "Show Unread Marker",
                                    description = "Show divider line between read and new messages",
                                    checked = prefs.showUnreadMarker,
                                    onCheckedChange = callbacks.onSetShowUnreadMarker,
                                )
                            }
                            if (matches("color", "mirc", "format", "strip", "ctrl")) {
                                SettingSwitchRow(
                                    title = "Render mIRC Colors & Formatting",
                                    description = "Parse Ctrl+K/B/I/U/R/Hex codes; turn off to strip codes",
                                    checked = prefs.renderMircColors,
                                    onCheckedChange = callbacks.onSetRenderMircColors,
                                )
                            }
                            if (matches("nick", "color", "colorize")) {
                                SettingSwitchRow(
                                    title = "Colorize Nicknames",
                                    description = "Assign consistent distinct colors per sender nick",
                                    checked = prefs.colorizeNicks,
                                    onCheckedChange = callbacks.onSetColorizeNicks,
                                )
                            }
                            if (matches("send", "button", "input")) {
                                SettingSwitchRow(
                                    title = "Show Send Button",
                                    description = "Show dedicated send button next to input bar",
                                    checked = prefs.showSendButton,
                                    onCheckedChange = callbacks.onSetShowSendButton,
                                )
                            }
                            if (matches("tab", "sort", "alphabetical", "channel")) {
                                SettingSwitchRow(
                                    title = "Sort Tabs Alphabetically",
                                    description = "Order open channel & query tabs A–Z",
                                    checked = prefs.tabSortAlphabetical,
                                    onCheckedChange = callbacks.onSetTabSortAlphabetical,
                                )
                            }
                            if (matches("raw", "protocol", "debug", "command")) {
                                SettingSwitchRow(
                                    title = "Show Raw IRC Commands",
                                    description = "Echo incoming/outgoing raw protocol lines into active buffer",
                                    checked = prefs.showRawCommands,
                                    onCheckedChange = callbacks.onSetShowRawCommands,
                                )
                            }
                            if (matches("screen", "awake", "sleep", "display")) {
                                SettingSwitchRow(
                                    title = "Keep Screen Awake",
                                    description = "Prevent screen sleep while ViLLaiN Irc is open",
                                    checked = prefs.keepScreenAwake,
                                    onCheckedChange = callbacks.onSetKeepScreenAwake,
                                )
                            }
                        }
                    }
                }

                // 10. mIRC Scripts
                if (isSectionVisible("script", "mrc", "ini", "spo", "msl", "alias", "timer", "remote", "popup", "manager")) {
                    item(key = "tool_msl_scripts") {
                        val scriptSubtitle = if (mslScriptCount == 0) {
                            "Import & run .mrc / .ini / .spo scripts (aliases, events, timers, popups)"
                        } else {
                            "$mslActiveScriptCount of $mslScriptCount script(s) enabled • .mrc / .ini / .spo"
                        }
                        SettingsActionCard(
                            title = "mIRC Scripts",
                            subtitle = scriptSubtitle,
                            icon = Icons.Default.Code,
                            onClick = callbacks.onOpenScriptManager,
                        )
                    }
                }

                // 11. SECURITY, VAULT & PRIVACY
                if (isSectionVisible("security", "privacy", "screenshot", "secure", "vault", "keystore", "sasl", "nickserv", "password", "ignore", "whitelist")) {
                    item(key = "sec_security") {
                        SettingsCategoryCard(
                            title = "Security, Vault & Privacy",
                            subtitle = "Vault: ${vaultEntries.size} keys • ${ignores.size} ignores • ${whitelist.size} whitelisted",
                            icon = Icons.Default.Lock,
                            expanded = isSectionExpanded("security"),
                            onToggle = { toggleSection("security") },
                        ) {
                            SettingSwitchRow(
                                title = "Allow Screenshots",
                                description = "Turn OFF to block screenshots & app-switcher previews (FLAG_SECURE)",
                                checked = prefs.allowScreenshots,
                                onCheckedChange = callbacks.onSetAllowScreenshots,
                            )
                            SettingClickableRow(
                                title = "Hardware Keystore Credential Vault",
                                description = if (vaultEntries.isEmpty()) {
                                    "Empty — add NickServ or SASL credentials encrypted with AES-256-GCM"
                                } else {
                                    "${vaultEntries.size} encrypted credential(s) stored"
                                },
                                onClick = { showVaultDialog = true },
                            )
                            SettingClickableRow(
                                title = "Ignore List",
                                description = "${ignores.size} ignored hostmask(s)",
                                onClick = { showIgnoreDialog = true },
                            )
                            SettingClickableRow(
                                title = "Defense Whitelist",
                                description = "${whitelist.size} protected nick/hostmask(s)",
                                onClick = { showWhitelistDialog = true },
                            )
                        }
                    }
                }

                // 12. BACKGROUND & BATTERY
                if (isSectionVisible("background", "battery", "doze", "service", "alive", "power", "optimization")) {
                    item(key = "sec_background") {
                        SettingsCategoryCard(
                            title = "Background & Battery",
                            subtitle = if (batteryOptimizationIgnored) "Unrestricted battery (Optimal)" else "Battery optimization enabled",
                            icon = Icons.Default.BatteryChargingFull,
                            expanded = isSectionExpanded("background"),
                            onToggle = { toggleSection("background") },
                        ) {
                            SettingSwitchRow(
                                title = "Keep Connection Alive in Background",
                                description = "Use sticky remoteMessaging ForegroundService to survive Doze",
                                checked = prefs.keepConnectionAlive,
                                onCheckedChange = callbacks.onSetKeepConnectionAlive,
                            )
                            SettingClickableRow(
                                title = "Battery Optimization Status",
                                description = if (batteryOptimizationIgnored) {
                                    "Unrestricted — recommended for persistent IRC sockets"
                                } else {
                                    "Optimized — OS may suspend background TCP/TLS sockets"
                                },
                                onClick = callbacks.onRequestBatteryExemption,
                            )
                            OutlinedButton(
                                onClick = callbacks.onRequestBatteryExemption,
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            ) {
                                Text("Configure Android Battery Optimization")
                            }
                        }
                    }
                }

                // 13. COMMANDS, SERVICES & ALIASES
                if (isSectionVisible("command", "alias", "slash", "service", "nickserv", "chanserv", "bot")) {
                    item(key = "sec_commands") {
                        SettingsCategoryCard(
                            title = "Commands, Services & Aliases",
                            subtitle = "${BUILT_IN_ALIASES.size} slash aliases • ${prefs.serviceNicks.size} IRC services",
                            icon = Icons.Default.Terminal,
                            expanded = isSectionExpanded("commands"),
                            onToggle = { toggleSection("commands") },
                        ) {
                            SettingClickableRow(
                                title = "Built-in Slash Commands & Aliases",
                                description = "View all ${BUILT_IN_ALIASES.size} supported /commands",
                                onClick = { showAliasesDialog = true },
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            Text(
                                text = "IRC Service Nicknames",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Exempted from UDS punishment and automated query notices:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(6.dp))
                            var newSvc by remember { mutableStateOf("") }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = newSvc,
                                    onValueChange = { newSvc = it },
                                    placeholder = { Text("Add service nick (e.g. Q, X)") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = {
                                        if (newSvc.isNotBlank()) {
                                            callbacks.onAddServiceNick(newSvc)
                                            newSvc = ""
                                        }
                                    },
                                    enabled = newSvc.isNotBlank(),
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add service")
                                }
                            }
                            if (prefs.serviceNicks.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    prefs.serviceNicks.forEach { svc ->
                                        InputChip(
                                            selected = false,
                                            onClick = { callbacks.onRemoveServiceNick(svc) },
                                            label = { Text(svc) },
                                            trailingIcon = {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove $svc",
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 14. DCC Transfers
                if (isSectionVisible("dcc", "transfer", "file", "send", "download", "passive")) {
                    item(key = "tool_dcc_transfers") {
                        val dccSubtitle = if (dccTransferCount == 0) {
                            "No active transfers • Passive/Reverse DCC SEND & Downloads"
                        } else {
                            "$dccTransferCount transfer(s) • Tap to inspect or accept"
                        }
                        SettingsActionCard(
                            title = "DCC Transfers",
                            subtitle = dccSubtitle,
                            icon = Icons.Default.SwapVert,
                            onClick = callbacks.onOpenDccTransfers,
                        )
                    }
                }

                // 15. Import mIRC Folder (SAF)
                if (isSectionVisible("import", "mirc", "folder", "saf", "legacy", "servers", "ignores", "kick")) {
                    item(key = "tool_import_saf") {
                        val importSubtitle = when {
                            importState.isImporting -> "Importing legacy mIRC configuration..."
                            importState.errorMessage != null -> "Last import failed: ${importState.errorMessage}"
                            importState.lastSummary != null -> {
                                val s = importState.lastSummary
                                "Imported ${s.serversImported} servers, ${s.ignoresImported} ignores, ${s.kickMessagesImported} kick msgs"
                            }
                            else -> "Import legacy mIRC servers, ignores, bad nicks & kick messages"
                        }
                        SettingsActionCard(
                            title = "Import mIRC Folder (SAF)",
                            subtitle = importSubtitle,
                            icon = Icons.Default.FolderOpen,
                            enabled = !importState.isImporting,
                            onClick = callbacks.onPickImportFolder,
                        )
                    }
                }

                // 16. ABOUT & UPDATE
                if (isSectionVisible("about", "update", "advanced", "export", "saf", "reset", "default", "version", "android", "sdk", "villain", "device", "developer", "sakfi", "github", "repo")) {
                    item(key = "sec_about") {
                        SettingsCategoryCard(
                            title = "About & Update",
                            subtitle = "ViLLaiN Irc v${BuildConfig.VERSION_NAME} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                            icon = Icons.Default.Info,
                            expanded = isSectionExpanded("about"),
                            onToggle = { toggleSection("about") },
                        ) {
                            // In-App GitHub Releases Auto-Updater controls
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SystemUpdate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "GitHub Releases Auto-Updater",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }

                                val statusText = when (val st = updateState) {
                                    UpdateState.Idle -> "Installed: v${BuildConfig.VERSION_NAME} • Check GitHub for new releases"
                                    UpdateState.Checking -> "Checking GitHub..."
                                    is UpdateState.UpToDate -> "You're on the latest version (v${st.currentVersion})"
                                    is UpdateState.UpdateAvailable -> {
                                        val sizeLabel = GitHubReleaseParser.formatByteSize(st.apkSizeBytes)
                                        "Update available: v${st.latestVersion} ($sizeLabel)"
                                    }
                                    is UpdateState.Downloading -> {
                                        val downloadedLabel = GitHubReleaseParser.formatByteSize(st.downloadedBytes)
                                        val totalLabel = if (st.totalBytes > 0L) {
                                            " / ${GitHubReleaseParser.formatByteSize(st.totalBytes)}"
                                        } else {
                                            ""
                                        }
                                        "Downloading v${st.latestVersion}... ${st.progressPercent}% ($downloadedLabel$totalLabel)"
                                    }
                                    is UpdateState.ReadyToInstall -> "v${st.latestVersion} downloaded and ready to install"
                                    is UpdateState.Error -> "Update check failed: ${st.message}"
                                }

                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = when (updateState) {
                                        is UpdateState.UpdateAvailable, is UpdateState.ReadyToInstall -> MaterialTheme.colorScheme.primary
                                        is UpdateState.Error -> MaterialTheme.colorScheme.error
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )

                                when (val st = updateState) {
                                    UpdateState.Checking -> {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                    is UpdateState.Downloading -> {
                                        if (st.totalBytes > 0L) {
                                            LinearProgressIndicator(
                                                progress = { (st.progressPercent / 100f).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        } else {
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                    is UpdateState.UpdateAvailable -> {
                                        if (st.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = st.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 4,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    else -> Unit
                                }

                                when (val st = updateState) {
                                    is UpdateState.UpdateAvailable -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Button(
                                                onClick = { callbacks.onDownloadUpdate(st) },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text("Update to v${st.latestVersion}")
                                            }
                                            OutlinedButton(onClick = callbacks.onCheckForUpdates) {
                                                Text("Recheck")
                                            }
                                        }
                                    }
                                    is UpdateState.ReadyToInstall -> {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Button(
                                                onClick = { callbacks.onInstallUpdate(st.apkUri) },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text("Install v${st.latestVersion}")
                                            }
                                            OutlinedButton(onClick = callbacks.onCheckForUpdates) {
                                                Text("Recheck")
                                            }
                                        }
                                    }
                                    UpdateState.Checking -> {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text("Checking GitHub...")
                                        }
                                    }
                                    is UpdateState.Downloading -> {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text("Downloading... ${st.progressPercent}%")
                                        }
                                    }
                                    else -> {
                                        Button(
                                            onClick = callbacks.onCheckForUpdates,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text("Check for Updates")
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            SettingClickableRow(
                                title = "Export Today's Logs (SAF)",
                                description = "Write daily UTF-8 .log files to a chosen folder",
                                onClick = callbacks.onExportTodayLogs,
                            )
                            SettingClickableRow(
                                title = "Reset All Settings to Defaults",
                                description = "Restore default preferences (keeps saved servers & Keystore vault)",
                                isDestructive = true,
                                onClick = { showResetConfirm = true },
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Text(
                                text = "ViLLaiN Irc Android v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Native Kotlin • Jetpack Compose • Ktor TCP/TLS • IRCv3",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "SASL • Room FTS • Pure-Kotlin UDS",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Device: $deviceDisplayName • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                            Text(
                                text = "Developer",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(4.dp))
                            DeveloperDetailRow(label = "Name", value = "SakFi")
                            DeveloperDetailRow(label = "irc Nick", value = "ViLLaiN")
                            DeveloperDetailRow(
                                label = "github",
                                value = "https://github.com/sakfi",
                                onClick = { uriHandler.openUri("https://github.com/sakfi") },
                            )
                            DeveloperDetailRow(
                                label = "Repo",
                                value = "https://github.com/sakfi/ViLLaiN-irc",
                                onClick = { uriHandler.openUri("https://github.com/sakfi/ViLLaiN-irc") },
                            )
                            DeveloperDetailRow(
                                label = "Website",
                                value = "https://vircbd.vercel.app/",
                                onClick = { uriHandler.openUri("https://vircbd.vercel.app/") },
                            )
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // --- Reusable Dialogs ---
    textEditDialog?.let { spec ->
        var value by remember(spec) { mutableStateOf(spec.initialValue) }
        AlertDialog(
            onDismissRequest = { textEditDialog = null },
            title = { Text(spec.title) },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    keyboardOptions = if (spec.numeric) {
                        KeyboardOptions(keyboardType = KeyboardType.Number)
                    } else {
                        KeyboardOptions.Default
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    spec.onSave(value)
                    textEditDialog = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { textEditDialog = null }) { Text("Cancel") }
            },
        )
    }

    choiceDialog?.let { spec ->
        AlertDialog(
            onDismissRequest = { choiceDialog = null },
            title = { Text(spec.title) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    spec.options.forEachIndexed { idx, label ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    spec.onSelected(idx)
                                    choiceDialog = null
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = idx == spec.selectedIndex,
                                onClick = {
                                    spec.onSelected(idx)
                                    choiceDialog = null
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choiceDialog = null }) { Text("Close") }
            },
        )
    }

    if (showIdentityDialog) {
        DefaultIdentityDialog(
            prefs = prefs,
            onSave = { nick, alt, ident, real ->
                callbacks.onSetDefaultIdentity(nick, alt, ident, real)
                showIdentityDialog = false
            },
            onDismiss = { showIdentityDialog = false },
        )
    }

    if (showServersDialog) {
        ServersManagerDialog(
            servers = servers,
            serverIdsWithPassword = serverIdsWithPassword,
            defaultPrefs = prefs,
            onLoadIdentifyPassword = callbacks.onGetServerIdentifyPassword,
            onSave = callbacks.onSaveServer,
            onDelete = callbacks.onDeleteServer,
            onDismiss = { showServersDialog = false },
        )
    }

    if (showVaultDialog) {
        CredentialVaultDialog(
            entries = vaultEntries,
            defaultNetwork = servers.firstOrNull()?.network ?: "BDCHAT",
            defaultNick = prefs.defaultNick,
            onSaveNickServ = callbacks.onSaveNickServCredential,
            onSaveSasl = callbacks.onSaveSaslCredential,
            onClearAll = callbacks.onClearVault,
            onDismiss = { showVaultDialog = false },
        )
    }

    if (showIgnoreDialog) {
        IgnoreListDialog(
            ignores = ignores,
            onAdd = callbacks.onAddIgnoreRule,
            onDelete = callbacks.onDeleteIgnoreRule,
            onDismiss = { showIgnoreDialog = false },
        )
    }

    if (showWhitelistDialog) {
        WhitelistDialog(
            entries = whitelist,
            onAdd = callbacks.onAddWhitelistEntry,
            onDelete = callbacks.onDeleteWhitelistEntry,
            onDismiss = { showWhitelistDialog = false },
        )
    }

    if (showAliasesDialog) {
        AlertDialog(
            onDismissRequest = { showAliasesDialog = false },
            title = { Text("Slash Commands & Aliases") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BUILT_IN_ALIASES.forEach { (cmd, desc) ->
                        Column {
                            Text(
                                text = cmd,
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAliasesDialog = false }) { Text("Close") }
            },
        )
    }

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("Clear All Chat History?") },
            text = { Text("This permanently deletes all saved messages in the local Room database and clears open chat feeds.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        callbacks.onClearChatHistory()
                        showClearHistoryConfirm = false
                    },
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset Settings to Defaults?") },
            text = { Text("All appearance, display, away, notification, and defense preferences will return to defaults. Your servers and Keystore vault remain untouched.") },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        callbacks.onResetAllSettings()
                        showResetConfirm = false
                    },
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

private data class TextEditSpec(
    val title: String,
    val initialValue: String,
    val numeric: Boolean = false,
    val onSave: (String) -> Unit,
)

private data class ChoiceDialogSpec(
    val title: String,
    val options: List<String>,
    val selectedIndex: Int,
    val onSelected: (Int) -> Unit,
)

@Composable
private fun SettingsActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 6.dp))
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun SettingClickableRow(
    title: String,
    description: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingSliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

@Composable
private fun DefaultIdentityDialog(
    prefs: UserPreferencesSnapshot,
    onSave: (nick: String, altNick: String, ident: String, realName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var nick by remember { mutableStateOf(prefs.defaultNick) }
    var altNick by remember { mutableStateOf(prefs.defaultAltNick) }
    var ident by remember { mutableStateOf(prefs.defaultIdent) }
    var realName by remember { mutableStateOf(prefs.defaultRealName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Default IRC Identity") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = nick, onValueChange = { nick = it }, label = { Text("Nickname") }, singleLine = true)
                OutlinedTextField(value = altNick, onValueChange = { altNick = it }, label = { Text("Alt Nickname") }, singleLine = true)
                OutlinedTextField(
                    value = ident,
                    onValueChange = { ident = it },
                    label = { Text("Ident / Username") },
                    supportingText = { Text("Spaces are automatically replaced with _ on IRC registration") },
                    singleLine = true,
                )
                OutlinedTextField(value = realName, onValueChange = { realName = it }, label = { Text("Real Name") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(nick, altNick, ident, realName) },
                enabled = nick.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ServersManagerDialog(
    servers: List<ServerEntity>,
    serverIdsWithPassword: Set<Long>,
    defaultPrefs: UserPreferencesSnapshot,
    onLoadIdentifyPassword: suspend (Long) -> String,
    onSave: (ServerEntity, String?) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<ServerEntity?>(null) }
    var serverPendingDelete by remember { mutableStateOf<ServerEntity?>(null) }

    if (editing != null) {
        val current = editing!!
        var name by remember(current) { mutableStateOf(current.name) }
        var network by remember(current) { mutableStateOf(current.network) }
        var host by remember(current) { mutableStateOf(current.host) }
        var port by remember(current) { mutableStateOf(current.port.toString()) }
        var useTls by remember(current) { mutableStateOf(current.useTls) }
        var autoConnect by remember(current) { mutableStateOf(current.autoConnect) }
        var nick by remember(current) { mutableStateOf(current.nick) }

        // Per-server Auto-Join Channels state
        var autoJoinText by remember(current) { mutableStateOf(current.autoJoinChannels) }
        var quickAddChannel by remember(current) { mutableStateOf("") }
        val parsedAutoJoin = remember(autoJoinText) { AutoJoinParser.parseEntries(autoJoinText) }

        // Per-server Auto-Identify state (password stored exclusively in Keystore)
        var autoIdentifyEnabled by remember(current) { mutableStateOf(current.autoIdentifyEnabled) }
        var identifyMethod by remember(current) {
            mutableStateOf(IdentifyMethod.fromStoredName(current.identifyMethod))
        }
        var nickServService by remember(current) {
            mutableStateOf(current.nickServService.ifBlank { "NickServ" })
        }
        var identifyAccount by remember(current) { mutableStateOf(current.identifyAccount) }
        var identifyPassword by remember(current) { mutableStateOf("") }
        var passwordLoaded by remember(current) { mutableStateOf(current.id <= 0L) }
        var passwordDirty by remember(current) { mutableStateOf(false) }
        var passwordVisible by remember(current) { mutableStateOf(false) }

        LaunchedEffect(current.id) {
            if (current.id > 0L) {
                val loaded = onLoadIdentifyPassword(current.id)
                if (!passwordDirty) {
                    identifyPassword = loaded
                }
                passwordLoaded = true
            }
        }

        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (current.id == 0L) "Add IRC Server" else "Edit IRC Server") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = network,
                        onValueChange = { network = it },
                        label = { Text("Network (e.g. BDCHAT)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host (e.g. irc.bdchat.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it },
                        label = { Text("Port (6667 / 7000 / 9000 TCP • 6697 TLS)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = nick,
                        onValueChange = { nick = it },
                        label = { Text("Nickname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Use TLS/SSL")
                        Switch(checked = useTls, onCheckedChange = { useTls = it })
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Auto-Connect on Startup")
                        Switch(checked = autoConnect, onCheckedChange = { autoConnect = it })
                    }

                    // --- Auto-Join Channels ---
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Auto-Join Channels",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = autoJoinText,
                        onValueChange = { autoJoinText = it },
                        label = { Text("Auto-Join Channels") },
                        placeholder = { Text("#bangladesh, #friends, #vip secretkey") },
                        supportingText = {
                            Text("Comma-separated, e.g. #bangladesh, #friends, #vip secretkey")
                        },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = quickAddChannel,
                            onValueChange = { quickAddChannel = it },
                            placeholder = { Text("Quick add #channel [key]") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            enabled = quickAddChannel.isNotBlank(),
                            onClick = {
                                val combined = AutoJoinParser.parseEntries(
                                    listOf(autoJoinText, quickAddChannel)
                                )
                                autoJoinText = AutoJoinParser.formatEntries(combined)
                                quickAddChannel = ""
                            },
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add channel", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (parsedAutoJoin.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            parsedAutoJoin.forEach { entry ->
                                InputChip(
                                    selected = false,
                                    onClick = {
                                        val remaining = parsedAutoJoin.filterNot {
                                            it.channel.equals(entry.channel, ignoreCase = true)
                                        }
                                        autoJoinText = AutoJoinParser.formatEntries(remaining)
                                    },
                                    label = {
                                        Text(
                                            text = if (entry.key.isNullOrBlank()) entry.channel else "${entry.channel} (+k)",
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove ${entry.channel}",
                                            modifier = Modifier.size(14.dp),
                                        )
                                    },
                                )
                            }
                        }
                    }

                    // --- Auto-Identify on Connect ---
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Auto-Identify on Connect",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Authenticate via NickServ or SASL PLAIN (Keystore encrypted)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = autoIdentifyEnabled,
                            onCheckedChange = { autoIdentifyEnabled = it },
                        )
                    }

                    AnimatedVisibility(visible = autoIdentifyEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = identifyMethod == IdentifyMethod.NICKSERV,
                                    onClick = { identifyMethod = IdentifyMethod.NICKSERV },
                                    label = { Text("NickServ Identify", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.weight(1f),
                                )
                                FilterChip(
                                    selected = identifyMethod == IdentifyMethod.SASL_PLAIN,
                                    onClick = { identifyMethod = IdentifyMethod.SASL_PLAIN },
                                    label = { Text("IRCv3 SASL", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (identifyMethod == IdentifyMethod.NICKSERV) {
                                OutlinedTextField(
                                    value = nickServService,
                                    onValueChange = { nickServService = it },
                                    label = { Text("Service Nick") },
                                    placeholder = { Text("NickServ") },
                                    supportingText = { Text("Default: NickServ (or NS / AuthServ)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            OutlinedTextField(
                                value = identifyAccount,
                                onValueChange = { identifyAccount = it },
                                label = { Text("Account / Nick (Optional)") },
                                placeholder = { Text("Leave blank to use active nick") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = identifyPassword,
                                onValueChange = {
                                    identifyPassword = it
                                    passwordDirty = true
                                },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = if (passwordVisible) {
                                    VisualTransformation.None
                                } else {
                                    PasswordVisualTransformation()
                                },
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                        )
                                    }
                                },
                                supportingText = { Text("Stored in Android Keystore • Masked in raw logs") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = host.isNotBlank() && (port.toIntOrNull() in 1..65535),
                    onClick = {
                        val normalizedAutoJoin = AutoJoinParser.formatEntries(
                            AutoJoinParser.parseEntries(
                                if (quickAddChannel.isNotBlank()) {
                                    listOf(autoJoinText, quickAddChannel)
                                } else {
                                    listOf(autoJoinText)
                                }
                            )
                        )
                        onSave(
                            current.copy(
                                name = name.ifBlank { host.trim() },
                                network = network.ifBlank { host.trim() },
                                host = host.trim(),
                                port = port.toIntOrNull() ?: if (useTls) 6697 else 6667,
                                useTls = useTls,
                                autoConnect = autoConnect,
                                nick = nick.ifBlank { defaultPrefs.defaultNick },
                                autoJoinChannels = normalizedAutoJoin,
                                autoIdentifyEnabled = autoIdentifyEnabled,
                                identifyMethod = identifyMethod.name,
                                identifyAccount = identifyAccount.trim(),
                                nickServService = nickServService.trim().ifBlank { "NickServ" },
                            ),
                            if (passwordLoaded || passwordDirty) identifyPassword else null,
                        )
                        editing = null
                    },
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage IRC Servers") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Button(
                    onClick = {
                        editing = ServerEntity(
                            name = "",
                            network = "",
                            host = "",
                            port = 6697,
                            useTls = true,
                            nick = defaultPrefs.defaultNick,
                            altNick = defaultPrefs.defaultAltNick,
                            ident = defaultPrefs.defaultIdent,
                            realName = defaultPrefs.defaultRealName,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add New Server")
                }
                servers.forEach { srv ->
                    val autoJoinCount = remember(srv.autoJoinChannels) {
                        AutoJoinParser.parseEntries(srv.autoJoinChannels).size
                    }
                    val method = remember(srv.identifyMethod) {
                        IdentifyMethod.fromStoredName(srv.identifyMethod)
                    }
                    val hasSavedPass = srv.id in serverIdsWithPassword
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editing = srv }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(srv.network, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "${srv.host}:${srv.port}${if (srv.useTls) " TLS" else ""}${if (srv.autoConnect) " • Auto" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (srv.isDefault || autoJoinCount > 0 || srv.autoIdentifyEnabled) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (srv.isDefault) {
                                        ServerFeatureBadge(text = "Default")
                                    }
                                    if (autoJoinCount > 0) {
                                        ServerFeatureBadge(
                                            text = "Auto-Join ($autoJoinCount ${if (autoJoinCount == 1) "ch" else "chs"})",
                                        )
                                    }
                                    if (srv.autoIdentifyEnabled) {
                                        val methodTag = if (method == IdentifyMethod.SASL_PLAIN) "SASL" else "NickServ"
                                        val suffix = if (hasSavedPass) "" else " • No Pass"
                                        ServerFeatureBadge(text = "Auto-ID ($methodTag$suffix)")
                                    }
                                }
                            }
                        }
                        IconButton(onClick = { serverPendingDelete = srv }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete ${srv.network}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    serverPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { serverPendingDelete = null },
            title = { Text("Delete Server?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Delete \"${target.network}\" (${target.host}:${target.port})? Saved channels and chat logs associated with this server will also be permanently removed.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        val idToDelete = target.id
                        serverPendingDelete = null
                        onDelete(idToDelete)
                    },
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { serverPendingDelete = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun ServerFeatureBadge(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        shape = MaterialTheme.shapes.extraSmall,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CredentialVaultDialog(
    entries: List<String>,
    defaultNetwork: String,
    defaultNick: String,
    onSaveNickServ: (network: String, nick: String, password: String) -> Unit,
    onSaveSasl: (network: String, username: String, password: String) -> Unit,
    onClearAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    var modeSasl by remember { mutableStateOf(false) }
    var network by remember { mutableStateOf(defaultNetwork) }
    var accountOrNick by remember { mutableStateOf(defaultNick) }
    var password by remember { mutableStateOf("") }
    var showWipeConfirm by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hardware Keystore Vault") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Credentials are encrypted with Android Keystore AES-256-GCM and never stored in plaintext.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { modeSasl = false },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (!modeSasl) "• NickServ" else "NickServ") }
                    OutlinedButton(
                        onClick = { modeSasl = true },
                        modifier = Modifier.weight(1f),
                    ) { Text(if (modeSasl) "• SASL" else "SASL") }
                }
                OutlinedTextField(value = network, onValueChange = { network = it }, label = { Text("Network") }, singleLine = true)
                OutlinedTextField(
                    value = accountOrNick,
                    onValueChange = { accountOrNick = it },
                    label = { Text(if (modeSasl) "SASL Username" else "Nickname") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                )
                Button(
                    enabled = network.isNotBlank() && accountOrNick.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        if (modeSasl) {
                            onSaveSasl(network, accountOrNick, password)
                        } else {
                            onSaveNickServ(network, accountOrNick, password)
                        }
                        password = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (modeSasl) "Save SASL Credential" else "Save NickServ Password")
                }

                if (entries.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Stored Keys", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    entries.forEach { label ->
                        Text("• $label", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { showWipeConfirm = true }) {
                        Text("Wipe Entire Vault", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )

    if (showWipeConfirm) {
        AlertDialog(
            onDismissRequest = { showWipeConfirm = false },
            title = { Text("Wipe Entire Vault?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Permanently erase all saved NickServ, SASL, and server passwords from the Android Keystore vault? This action cannot be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    onClick = {
                        showWipeConfirm = false
                        onClearAll()
                    },
                ) { Text("Wipe Vault") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun IgnoreListDialog(
    ignores: List<IgnoreRuleEntity>,
    onAdd: (hostmask: String, network: String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var mask by remember { mutableStateOf("") }
    var network by remember { mutableStateOf("*") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ignore List") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = mask, onValueChange = { mask = it }, label = { Text("Hostmask (e.g. spammer!*@*)") }, singleLine = true)
                OutlinedTextField(value = network, onValueChange = { network = it }, label = { Text("Network (* = all)") }, singleLine = true)
                Button(
                    enabled = mask.isNotBlank(),
                    onClick = {
                        onAdd(mask, network)
                        mask = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add Ignore Rule") }
                ignores.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rule.hostmask, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                            Text("${rule.network} • ${rule.flags}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDelete(rule.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete ignore", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun WhitelistDialog(
    entries: List<WhitelistEntity>,
    onAdd: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var entry by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Defense Whitelist") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = entry, onValueChange = { entry = it }, label = { Text("Nick or Hostmask") }, singleLine = true)
                Button(
                    enabled = entry.isNotBlank(),
                    onClick = {
                        onAdd(entry)
                        entry = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add to Whitelist") }
                entries.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(item.entry, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDelete(item.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove whitelist", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

internal fun formatDeviceDisplayName(
    manufacturer: String = Build.MANUFACTURER.orEmpty(),
    model: String = Build.MODEL.orEmpty(),
): String {
    val mfr = manufacturer.trim()
    val mdl = model.trim()
    if (mfr.isBlank()) return mdl.ifBlank { "Android Device" }
    val prettyMfr = if (mfr.any { it.isUpperCase() }) {
        mfr
    } else {
        mfr.replaceFirstChar { it.titlecase() }
    }
    if (mdl.isBlank()) return prettyMfr
    return if (mdl.startsWith(mfr, ignoreCase = true)) {
        if (mdl.any { it.isUpperCase() }) mdl else mdl.replaceFirstChar { it.titlecase() }
    } else {
        "$prettyMfr $mdl"
    }
}

@Composable
private fun DeveloperDetailRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textDecoration = if (onClick != null) TextDecoration.Underline else TextDecoration.None,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

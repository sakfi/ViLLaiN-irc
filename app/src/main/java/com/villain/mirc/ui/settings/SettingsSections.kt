package com.villain.mirc.ui.settings

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.villain.mirc.BuildConfig
import com.villain.mirc.ImportUiState
import com.villain.mirc.R
import com.villain.mirc.core.formatting.MircFormatter
import com.villain.mirc.core.formatting.VColorsMode
import com.villain.mirc.core.formatting.VColorsPresets
import com.villain.mirc.core.irc.client.AutoJoinParser
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.ChatFontFamily
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.feature.chat.ChatTextHelpers
import com.villain.mirc.ui.SettingsCallbacks
import com.villain.mirc.ui.formatDeviceDisplayName
import com.villain.mirc.update.GitHubReleaseParser
import com.villain.mirc.update.UpdateState
import kotlin.math.roundToInt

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

internal fun matchesSearch(query: String, vararg keywords: String): Boolean =
    query.isEmpty() || keywords.any { it.lowercase().contains(query) }

/**
 * Independent settings section for Servers, Connection & Network, and Background & Battery.
 */
@Composable
internal fun ServersSettingsSection(
    query: String,
    prefs: UserPreferencesSnapshot,
    servers: List<ServerEntity>,
    batteryOptimizationIgnored: Boolean,
    connectionExpanded: Boolean,
    backgroundExpanded: Boolean,
    onToggleConnection: () -> Unit,
    onToggleBackground: () -> Unit,
    onOpenServersDialog: () -> Unit,
    onOpenIdentityDialog: () -> Unit,
    onOpenTextEdit: (TextEditSpec) -> Unit,
    onOpenChoice: (ChoiceDialogSpec) -> Unit,
    callbacks: SettingsCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (matchesSearch(
                query,
                "connection", "network", "server", "identity", "nick", "reconnect", "rejoin",
                "kick", "startup", "lag", "ping", "handoff", "dcc", "autojoin", "auto-join",
                "channel", "identify", "nickserv", "sasl",
            )
        ) {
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
                expanded = query.isNotEmpty() || connectionExpanded,
                onToggle = onToggleConnection,
            ) {
                if (matchesSearch(query, "server", "network", "host", "port", "tls", "ssl", "autojoin", "auto-join", "identify", "nickserv", "sasl")) {
                    SettingClickableRow(
                        title = "Manage Servers & Networks",
                        description = "${servers.size} configured (add, edit, TLS, auto-join, auto-identify)",
                        onClick = onOpenServersDialog,
                    )
                    SettingClickableRow(
                        title = "Per-Server Auto-Join & Auto-Identify",
                        description = "$totalAutoJoinCount auto-join ${if (totalAutoJoinCount == 1) "channel" else "channels"} • $autoIdentifyServerCount ${if (autoIdentifyServerCount == 1) "server" else "servers"} with Auto-ID",
                        onClick = onOpenServersDialog,
                    )
                }
                if (matchesSearch(query, "identity", "nick", "altnick", "ident", "realname")) {
                    SettingClickableRow(
                        title = "Default Identity",
                        description = "${prefs.defaultNick} / ${prefs.defaultAltNick} (${prefs.defaultIdent})",
                        onClick = onOpenIdentityDialog,
                    )
                }
                if (matchesSearch(query, "reconnect", "retry", "backoff")) {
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
                                onOpenTextEdit(
                                    TextEditSpec(
                                        title = "Initial Reconnect Delay (seconds)",
                                        initialValue = prefs.autoReconnectDelaySec.toString(),
                                        numeric = true,
                                        onSave = { raw ->
                                            raw.toIntOrNull()?.let { callbacks.onSetAutoReconnect(true, it) }
                                        },
                                    )
                                )
                            },
                        )
                    }
                }
                if (matchesSearch(query, "rejoin", "kick")) {
                    SettingSwitchRow(
                        title = "Auto-Rejoin on Kick",
                        description = "Automatically rejoin a channel 1.5s after being kicked",
                        checked = prefs.autoRejoinOnKick,
                        onCheckedChange = callbacks.onSetAutoRejoinOnKick,
                    )
                }
                if (matchesSearch(query, "startup", "autoconnect", "connect")) {
                    SettingSwitchRow(
                        title = "Auto-Connect on Startup",
                        description = "Connect servers marked Auto-Connect when launching app",
                        checked = prefs.autoConnectOnStartup,
                        onCheckedChange = callbacks.onSetAutoConnectOnStartup,
                    )
                }
                if (matchesSearch(query, "lag", "ping", "watchdog")) {
                    SettingClickableRow(
                        title = "Lag Watchdog PING Interval",
                        description = "Every ${prefs.lagPingIntervalSec} seconds",
                        onClick = {
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Lag PING Interval",
                                    options = PING_INTERVAL_OPTIONS.map { "$it seconds" },
                                    selectedIndex = PING_INTERVAL_OPTIONS.indexOf(prefs.lagPingIntervalSec).coerceAtLeast(0),
                                    onSelected = { idx -> callbacks.onSetLagPingIntervalSec(PING_INTERVAL_OPTIONS[idx]) },
                                )
                            )
                        },
                    )
                }
                if (matchesSearch(query, "handoff", "wifi", "5g", "network")) {
                    SettingSwitchRow(
                        title = "Reconnect on Network Handoff",
                        description = "Immediately recover TCP/TLS sockets on Wi-Fi ↔ 5G switch",
                        checked = prefs.reconnectOnNetworkHandoff,
                        onCheckedChange = callbacks.onSetReconnectOnNetworkHandoff,
                    )
                }
                if (matchesSearch(query, "dcc", "passive", "transfer", "block", "extension")) {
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

        if (matchesSearch(query, "background", "battery", "doze", "service", "alive", "power", "optimization")) {
            SettingsCategoryCard(
                title = "Background & Battery",
                subtitle = if (batteryOptimizationIgnored) "Unrestricted battery (Optimal)" else "Battery optimization enabled",
                icon = Icons.Default.BatteryChargingFull,
                expanded = query.isNotEmpty() || backgroundExpanded,
                onToggle = onToggleBackground,
            ) {
                SettingSwitchRow(
                    title = "Keep Connection Alive in Background",
                    description = "Use sticky remoteMessaging|dataSync ForegroundService with WakeLock & Wi-Fi lock to survive Doze",
                    checked = prefs.keepConnectionAlive,
                    onCheckedChange = callbacks.onSetKeepConnectionAlive,
                )
                SettingClickableRow(
                    title = "Battery Optimization Status",
                    description = if (batteryOptimizationIgnored) {
                        "Unrestricted — recommended for persistent IRC sockets"
                    } else {
                        "Optimized — OS may suspend background TCP/TLS sockets when switching apps"
                    },
                    onClick = callbacks.onRequestBatteryExemption,
                )
                if (!batteryOptimizationIgnored) {
                    Button(
                        onClick = callbacks.onRequestBatteryExemption,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Text("Disable Battery Optimization (Keep Connected in Background)")
                    }
                } else {
                    OutlinedButton(
                        onClick = callbacks.onRequestBatteryExemption,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    ) {
                        Text("Review Battery Optimization Settings")
                    }
                }
            }
        }
    }
}

/**
 * Independent settings section for Away, Writing & Input, and Notification & Highlighting.
 */
@Composable
internal fun IdentitySettingsSection(
    query: String,
    prefs: UserPreferencesSnapshot,
    isAway: Boolean,
    awayExpanded: Boolean,
    writingExpanded: Boolean,
    notificationsExpanded: Boolean,
    onToggleAway: () -> Unit,
    onToggleWriting: () -> Unit,
    onToggleNotifications: () -> Unit,
    onOpenTextEdit: (TextEditSpec) -> Unit,
    onOpenChoice: (ChoiceDialogSpec) -> Unit,
    callbacks: SettingsCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (matchesSearch(query, "away", "afk", "idle", "back", "unaway", "reason")) {
            SettingsCategoryCard(
                title = "Away",
                subtitle = if (isAway) "Currently AWAY" else "Online • Reason: ${prefs.awayDefaultReason}",
                icon = Icons.Default.Bedtime,
                expanded = query.isNotEmpty() || awayExpanded,
                onToggle = onToggleAway,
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
                        onOpenTextEdit(
                            TextEditSpec(
                                title = "Default Away Reason",
                                initialValue = prefs.awayDefaultReason,
                                onSave = callbacks.onSetAwayDefaultReason,
                            )
                        )
                    },
                )
                SettingClickableRow(
                    title = "Away Nick Pattern",
                    description = prefs.awayNickPattern,
                    onClick = {
                        onOpenTextEdit(
                            TextEditSpec(
                                title = "Away Nick Pattern (<me> = current nick)",
                                initialValue = prefs.awayNickPattern,
                                onSave = callbacks.onSetAwayNickPattern,
                            )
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
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Auto-Away Idle Delay",
                                    options = AUTO_AWAY_MINUTE_OPTIONS.map { "$it minutes" },
                                    selectedIndex = AUTO_AWAY_MINUTE_OPTIONS.indexOf(prefs.autoAwayMinutes).coerceAtLeast(0),
                                    onSelected = { idx -> callbacks.onSetAutoAway(true, AUTO_AWAY_MINUTE_OPTIONS[idx]) },
                                )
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

        if (matchesSearch(query, "writing", "input", "enter", "nick", "complete", "tab", "decor", "bold", "underline", "color", "style", "villain")) {
            SettingsCategoryCard(
                title = "Writing & Input",
                subtitle = "Enter behavior, nick completion, Auto Color & Text Styles (ViLLaiN Color)",
                icon = Icons.Default.Edit,
                expanded = query.isNotEmpty() || writingExpanded,
                onToggle = onToggleWriting,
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
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Nick Completion Suffix",
                                    options = listOf("Colon + space (\": \")", "Comma + space (\", \")", "Space only (\" \")"),
                                    selectedIndex = NICK_SUFFIX_OPTIONS.indexOf(prefs.nickCompleteSuffix).coerceAtLeast(0),
                                    onSelected = { idx -> callbacks.onSetNickCompleteSuffix(NICK_SUFFIX_OPTIONS[idx]) },
                                )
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

        if (matchesSearch(query, "notification", "alert", "mention", "pm", "private", "dnd", "disturb", "highlight", "keyword", "word")) {
            SettingsCategoryCard(
                title = "Notification & Highlighting",
                subtitle = "${if (prefs.notificationsEnabled && !prefs.doNotDisturb) "Active" else "Muted"} • ${prefs.highlightWords.size} highlight words",
                icon = Icons.Default.Notifications,
                expanded = query.isNotEmpty() || notificationsExpanded,
                onToggle = onToggleNotifications,
            ) {
                if (matchesSearch(query, "notification", "alert", "enable", "mention", "pm", "all", "dnd", "disturb")) {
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
                if (matchesSearch(query, "highlight", "word", "keyword", "mention")) {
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
                            Icon(Icons.Default.Add, contentDescription = "Add highlight word")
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
}

/**
 * Independent settings section for Appearance (theme, wallpaper, typography + live preview) and Display & UI.
 */
@Composable
internal fun AppearanceSettingsSection(
    query: String,
    prefs: UserPreferencesSnapshot,
    appearanceExpanded: Boolean,
    displayExpanded: Boolean,
    onToggleAppearance: () -> Unit,
    onToggleDisplay: () -> Unit,
    onOpenChoice: (ChoiceDialogSpec) -> Unit,
    callbacks: SettingsCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (matchesSearch(
                query,
                "vcolors", "v-colors", "studio", "color", "design", "effect", "transformer",
                "matrix", "kool", "emotion", "bdchat", "nick", "wrapper", "appearance",
            )
        ) {
            val activePresetName = remember(prefs.vColorsSelectedPresetId) {
                VColorsPresets.byId(prefs.vColorsSelectedPresetId)?.displayName ?: prefs.vColorsSelectedPresetId
            }
            val modeLabel = if (prefs.vColorsMode == VColorsMode.DESIGN.name) {
                "Design: $activePresetName"
            } else {
                "Normal Color"
            }
            val statusSummary = if (prefs.vColorsEnabled) {
                "Active • $modeLabel • 91 presets & 80 emotions"
            } else {
                "Off • $modeLabel • Tap to open V-Colors Studio"
            }
            SettingsActionCard(
                title = "V-Colors Studio",
                subtitle = statusSummary,
                icon = Icons.Default.Palette,
                onClick = callbacks.onOpenVColorsStudio,
            )
        }

        if (matchesSearch(query, "appearance", "theme", "dark", "light", "wallpaper", "opacity", "brightness", "scrim", "oled", "alpha", "font", "size", "spacing")) {
            SettingsCategoryCard(
                title = "Appearance",
                subtitle = "${if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) "Monochrome OLED" else "mIRC Classic"} • ${prefs.messageFontSizeSp}sp • ${prefs.messageFontFamily.label}",
                icon = Icons.Default.Palette,
                expanded = query.isNotEmpty() || appearanceExpanded,
                onToggle = onToggleAppearance,
            ) {
                if (matchesSearch(query, "theme", "appearance", "dark", "light", "oled", "classic")) {
                    SettingClickableRow(
                        title = "Theme",
                        description = if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) {
                            "Monochrome State (OLED Dark)"
                        } else {
                            "mIRC Classic (Light)"
                        },
                        onClick = {
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Select Theme",
                                    options = listOf("Monochrome State (OLED Dark)", "mIRC Classic (Light)"),
                                    selectedIndex = if (prefs.themeMode == AppThemeMode.MONOCHROME_STATE) 0 else 1,
                                    onSelected = { idx ->
                                        callbacks.onSetThemeMode(
                                            if (idx == 0) AppThemeMode.MONOCHROME_STATE else AppThemeMode.MIRC_CLASSIC
                                        )
                                    },
                                )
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
                if (matchesSearch(query, "wallpaper", "background", "overlay", "opacity", "brightness", "scrim", "oled")) {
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
                if (matchesSearch(query, "font", "family", "monospace", "serif", "sans")) {
                    SettingClickableRow(
                        title = "Message Font Family",
                        description = prefs.messageFontFamily.label,
                        onClick = {
                            val all = ChatFontFamily.entries
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Message Font Family",
                                    options = all.map { it.label },
                                    selectedIndex = all.indexOf(prefs.messageFontFamily).coerceAtLeast(0),
                                    onSelected = { idx -> callbacks.onSetMessageFontFamily(all[idx]) },
                                )
                            )
                        },
                    )
                }
                if (matchesSearch(query, "font", "size", "text")) {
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
                if (matchesSearch(query, "spacing", "compact", "padding", "line")) {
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
                                AnnotatedString(MircFormatter.stripFormatting(previewRaw))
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

        if (matchesSearch(query, "display", "ui", "timestamp", "unread", "color", "nick", "send", "raw", "tab", "sort", "awake", "screen")) {
            SettingsCategoryCard(
                title = "Display & UI",
                subtitle = "Timestamps, colors, unread divider, tabs, raw view",
                icon = Icons.Default.Tune,
                expanded = query.isNotEmpty() || displayExpanded,
                onToggle = onToggleDisplay,
            ) {
                if (matchesSearch(query, "timestamp", "time", "clock")) {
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
                                onOpenChoice(
                                    ChoiceDialogSpec(
                                        title = "Timestamp Format",
                                        options = TIMESTAMP_FORMATS,
                                        selectedIndex = TIMESTAMP_FORMATS.indexOf(prefs.timestampFormat).coerceAtLeast(0),
                                        onSelected = { idx -> callbacks.onSetTimestampFormat(TIMESTAMP_FORMATS[idx]) },
                                    )
                                )
                            },
                        )
                    }
                }
                if (matchesSearch(query, "unread", "marker", "divider")) {
                    SettingSwitchRow(
                        title = "Show Unread Marker",
                        description = "Show divider line between read and new messages",
                        checked = prefs.showUnreadMarker,
                        onCheckedChange = callbacks.onSetShowUnreadMarker,
                    )
                }
                if (matchesSearch(query, "color", "mirc", "format", "strip", "ctrl")) {
                    SettingSwitchRow(
                        title = "Render mIRC Colors & Formatting",
                        description = "Parse Ctrl+K/B/I/U/R/Hex codes; turn off to strip codes",
                        checked = prefs.renderMircColors,
                        onCheckedChange = callbacks.onSetRenderMircColors,
                    )
                }
                if (matchesSearch(query, "nick", "color", "colorize")) {
                    SettingSwitchRow(
                        title = "Colorize Nicknames",
                        description = "Assign consistent distinct colors per sender nick",
                        checked = prefs.colorizeNicks,
                        onCheckedChange = callbacks.onSetColorizeNicks,
                    )
                }
                if (matchesSearch(query, "send", "button", "input")) {
                    SettingSwitchRow(
                        title = "Show Send Button",
                        description = "Show dedicated send button next to input bar",
                        checked = prefs.showSendButton,
                        onCheckedChange = callbacks.onSetShowSendButton,
                    )
                }
                if (matchesSearch(query, "tab", "sort", "alphabetical", "channel")) {
                    SettingSwitchRow(
                        title = "Sort Tabs Alphabetically",
                        description = "Order open channel & query tabs A–Z",
                        checked = prefs.tabSortAlphabetical,
                        onCheckedChange = callbacks.onSetTabSortAlphabetical,
                    )
                }
                if (matchesSearch(query, "raw", "protocol", "debug", "command")) {
                    SettingSwitchRow(
                        title = "Show Raw IRC Commands",
                        description = "Echo incoming/outgoing raw protocol lines into active buffer",
                        checked = prefs.showRawCommands,
                        onCheckedChange = callbacks.onSetShowRawCommands,
                    )
                }
                if (matchesSearch(query, "screen", "awake", "sleep", "display")) {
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
}

/**
 * Independent settings section for Protection & Defense (UDS), @UDS_Radar, mIRC Scripts, and Slash Aliases.
 */
@Composable
internal fun DefenseAndScriptsSection(
    query: String,
    prefs: UserPreferencesSnapshot,
    radarEntryCount: Int,
    activeBanCount: Int,
    mslScriptCount: Int,
    mslActiveScriptCount: Int,
    builtInAliasCount: Int,
    protectionExpanded: Boolean,
    commandsExpanded: Boolean,
    onToggleProtection: () -> Unit,
    onToggleCommands: () -> Unit,
    onOpenAliasesDialog: () -> Unit,
    onOpenChoice: (ChoiceDialogSpec) -> Unit,
    onCloseSettings: () -> Unit,
    callbacks: SettingsCallbacks,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (matchesSearch(query, "protection", "defense", "uds", "flood", "spam", "invite", "profanity", "badnick", "ban", "kick", "autoop", "radar")) {
            SettingsCategoryCard(
                title = "Protection & Defense (UDS)",
                subtitle = "UDS ${if (prefs.udsEnabled) "ARMED" else "OFF"} • Ban mask type ${prefs.defaultBanType}",
                icon = Icons.Default.Security,
                expanded = query.isNotEmpty() || protectionExpanded,
                onToggle = onToggleProtection,
            ) {
                OutlinedButton(
                    onClick = {
                        onCloseSettings()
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
                    enabled = prefs.udsEnabled,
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
                        onOpenChoice(
                            ChoiceDialogSpec(
                                title = "Default Timed Ban Duration",
                                options = BAN_DURATION_OPTIONS.map { it.second },
                                selectedIndex = BAN_DURATION_OPTIONS.indexOfFirst { it.first == prefs.defaultBanDurationSec }.coerceAtLeast(0),
                                onSelected = { idx -> callbacks.onSetBanDurationSec(BAN_DURATION_OPTIONS[idx].first) },
                            )
                        )
                    },
                )
                SettingClickableRow(
                    title = "Default Ban Mask Type",
                    description = BAN_TYPE_OPTIONS.firstOrNull { it.first == prefs.defaultBanType }?.second ?: "2: *!*@host",
                    onClick = {
                        onOpenChoice(
                            ChoiceDialogSpec(
                                title = "Default Ban Mask Type",
                                options = BAN_TYPE_OPTIONS.map { it.second },
                                selectedIndex = BAN_TYPE_OPTIONS.indexOfFirst { it.first == prefs.defaultBanType }.coerceAtLeast(0),
                                onSelected = { idx -> callbacks.onSetDefaultBanType(BAN_TYPE_OPTIONS[idx].first) },
                            )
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

        if (matchesSearch(query, "uds", "radar", "defense", "threat", "monitor", "ban", "protection")) {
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

        if (matchesSearch(query, "script", "mrc", "ini", "spo", "msl", "alias", "timer", "remote", "popup", "manager")) {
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

        if (matchesSearch(query, "command", "alias", "slash", "service", "nickserv", "chanserv", "bot")) {
            SettingsCategoryCard(
                title = "Commands, Services & Aliases",
                subtitle = "$builtInAliasCount slash aliases • ${prefs.serviceNicks.size} IRC services",
                icon = Icons.Default.Terminal,
                expanded = query.isNotEmpty() || commandsExpanded,
                onToggle = onToggleCommands,
            ) {
                SettingClickableRow(
                    title = "Built-in Slash Commands & Aliases",
                    description = "View all $builtInAliasCount supported /commands",
                    onClick = onOpenAliasesDialog,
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
}

/**
 * Independent settings section for Message & History, Security/Vault/Privacy, DCC, SAF Import, and About & Update.
 */
@Composable
internal fun StorageAndVaultSection(
    query: String,
    prefs: UserPreferencesSnapshot,
    ignoreCount: Int,
    whitelistCount: Int,
    vaultEntryCount: Int,
    dccTransferCount: Int,
    importState: ImportUiState,
    updateState: UpdateState,
    messagesExpanded: Boolean,
    securityExpanded: Boolean,
    aboutExpanded: Boolean,
    onToggleMessages: () -> Unit,
    onToggleSecurity: () -> Unit,
    onToggleAbout: () -> Unit,
    onOpenVaultDialog: () -> Unit,
    onOpenIgnoreDialog: () -> Unit,
    onOpenWhitelistDialog: () -> Unit,
    onOpenClearHistoryConfirm: () -> Unit,
    onOpenResetConfirm: () -> Unit,
    onOpenTextEdit: (TextEditSpec) -> Unit,
    onOpenChoice: (ChoiceDialogSpec) -> Unit,
    onCloseSettings: () -> Unit,
    callbacks: SettingsCallbacks,
) {
    val uriHandler = LocalUriHandler.current
    val deviceDisplayName = remember { formatDeviceDisplayName() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (matchesSearch(query, "message", "history", "part", "quit", "ctcp", "version", "join", "hide", "log", "scrollback", "clear", "export")) {
            SettingsCategoryCard(
                title = "Message & History",
                subtitle = "Part/Quit/CTCP text, event filters, Room logging & scrollback",
                icon = Icons.Default.Forum,
                expanded = query.isNotEmpty() || messagesExpanded,
                onToggle = onToggleMessages,
            ) {
                if (matchesSearch(query, "part", "leave", "message")) {
                    SettingClickableRow(
                        title = "Part Message",
                        description = prefs.partMessage.ifBlank { "(none)" },
                        onClick = {
                            onOpenTextEdit(
                                TextEditSpec(
                                    title = "Default Part Message",
                                    initialValue = prefs.partMessage,
                                    onSave = callbacks.onSetPartMessage,
                                )
                            )
                        },
                    )
                }
                if (matchesSearch(query, "quit", "disconnect", "message")) {
                    SettingClickableRow(
                        title = "Quit Message",
                        description = prefs.quitMessage.ifBlank { "(none)" },
                        onClick = {
                            onOpenTextEdit(
                                TextEditSpec(
                                    title = "Default Quit Message",
                                    initialValue = prefs.quitMessage,
                                    onSave = callbacks.onSetQuitMessage,
                                )
                            )
                        },
                    )
                }
                if (matchesSearch(query, "ctcp", "version", "reply")) {
                    SettingClickableRow(
                        title = "CTCP VERSION Reply",
                        description = prefs.ctcpVersionReply.ifBlank { "ViLLaiN Irc Android" },
                        onClick = {
                            onOpenTextEdit(
                                TextEditSpec(
                                    title = "CTCP VERSION Reply",
                                    initialValue = prefs.ctcpVersionReply,
                                    onSave = callbacks.onSetCtcpVersionReply,
                                )
                            )
                        },
                    )
                }
                if (matchesSearch(query, "hide", "join", "part", "quit", "events")) {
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
                if (matchesSearch(query, "log", "history", "room", "fts", "scrollback", "clear", "export")) {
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
                            onOpenChoice(
                                ChoiceDialogSpec(
                                    title = "Max Scrollback Lines",
                                    options = SCROLLBACK_OPTIONS.map { "$it lines" },
                                    selectedIndex = SCROLLBACK_OPTIONS.indexOf(prefs.maxScrollbackLines).coerceAtLeast(0),
                                    onSelected = { idx -> callbacks.onSetMaxScrollbackLines(SCROLLBACK_OPTIONS[idx]) },
                                )
                            )
                        },
                    )
                    SettingClickableRow(
                        title = "Search & Export Logs",
                        description = "Open full-text log search or export daily .log files via SAF",
                        onClick = {
                            onCloseSettings()
                            callbacks.onOpenLogSearch()
                        },
                    )
                    SettingClickableRow(
                        title = "Clear All Chat History",
                        description = "Delete stored chat logs and clear open buffer feeds",
                        isDestructive = true,
                        onClick = onOpenClearHistoryConfirm,
                    )
                }
            }
        }

        if (matchesSearch(query, "security", "privacy", "screenshot", "secure", "vault", "keystore", "sasl", "nickserv", "password", "ignore", "whitelist")) {
            SettingsCategoryCard(
                title = "Security, Vault & Privacy",
                subtitle = "Vault: $vaultEntryCount keys • $ignoreCount ignores • $whitelistCount whitelisted",
                icon = Icons.Default.Lock,
                expanded = query.isNotEmpty() || securityExpanded,
                onToggle = onToggleSecurity,
            ) {
                SettingSwitchRow(
                    title = "Allow Screenshots",
                    description = "Turn OFF to block screenshots & app-switcher previews (FLAG_SECURE)",
                    checked = prefs.allowScreenshots,
                    onCheckedChange = callbacks.onSetAllowScreenshots,
                )
                SettingClickableRow(
                    title = "Hardware Keystore Credential Vault",
                    description = if (vaultEntryCount == 0) {
                        "Empty — add NickServ or SASL credentials encrypted with AES-256-GCM"
                    } else {
                        "$vaultEntryCount encrypted credential(s) stored"
                    },
                    onClick = onOpenVaultDialog,
                )
                SettingClickableRow(
                    title = "Ignore List",
                    description = "$ignoreCount ignored hostmask(s)",
                    onClick = onOpenIgnoreDialog,
                )
                SettingClickableRow(
                    title = "Defense Whitelist",
                    description = "$whitelistCount protected nick/hostmask(s)",
                    onClick = onOpenWhitelistDialog,
                )
            }
        }

        if (matchesSearch(query, "dcc", "transfer", "file", "send", "download", "passive")) {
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

        if (matchesSearch(query, "import", "mirc", "folder", "saf", "legacy", "servers", "ignores", "kick")) {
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

        if (matchesSearch(query, "about", "update", "advanced", "export", "saf", "reset", "default", "version", "android", "sdk", "villain", "device", "developer", "sakfi", "github", "repo")) {
            SettingsCategoryCard(
                title = "About & Update",
                subtitle = "ViLLaiN Irc v${BuildConfig.VERSION_NAME} • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                icon = Icons.Default.Info,
                expanded = query.isNotEmpty() || aboutExpanded,
                onToggle = onToggleAbout,
            ) {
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
                        UpdateState.Checking -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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
                            Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                                Text("Checking GitHub...")
                            }
                        }
                        is UpdateState.Downloading -> {
                            Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                                Text("Downloading... ${st.progressPercent}%")
                            }
                        }
                        else -> {
                            Button(onClick = callbacks.onCheckForUpdates, modifier = Modifier.fillMaxWidth()) {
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
                    onClick = onOpenResetConfirm,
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
}

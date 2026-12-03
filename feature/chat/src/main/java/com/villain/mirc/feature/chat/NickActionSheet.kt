package com.villain.mirc.feature.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dangerous
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PublicOff
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val NickCrimson = Color(0xFFD32F2F)

private enum class IrcOpDialogKind {
    KILL,
    GLINE,
    KLINE,
    ZLINE,
    SHUN,
    SAJOIN,
    SAPART,
    CHGHOST,
    CHGIDENT,
}

/**
 * Role-adaptive Nick Action Sheet.
 *
 * Strictly renders controls according to the active user's live privilege tier:
 * - Tier 1 (Regular User): Quick Actions, User List & Access, CTCP + DCC.
 * - Tier 2 (Channel OP: %, @, &, ~ or IRCop, in a channel): Channel Operator & Moderation.
 * - Tier 3 (IRCop / Network Admin): IRCop & Network Admin commands with confirmation dialogs.
 *
 * Unauthorized operator/IRCop controls are never rendered (no greyed-out clutter for regular users).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NickActionSheet(
    contextInfo: NickActionContext,
    confirmBeforeKickBan: Boolean = true,
    onAction: (NickActionPayload) -> Unit,
    onDismiss: () -> Unit,
) {
    val androidContext = LocalContext.current
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    var expandAccess by remember { mutableStateOf(false) }
    var expandCtcpDcc by remember { mutableStateOf(false) }
    var expandModeration by remember { mutableStateOf(false) }
    var expandIrcOp by remember { mutableStateOf(false) }
    var expandScriptMenu by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf("") }
    var activeIrcOpDialog by remember { mutableStateOf<IrcOpDialogKind?>(null) }
    var pendingModerationAction by remember { mutableStateOf<NickActionPayload?>(null) }

    fun requestModerationAction(payload: NickActionPayload) {
        if (confirmBeforeKickBan) {
            pendingModerationAction = payload
        } else {
            onAction(payload)
            onDismiss()
        }
    }

    fun copyToClipboard(label: String, value: String) {
        val cm = androidContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        copiedLabel = label
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header: Nickname, IAL user@host subtitle, optional privilege badge, and Copy nickname pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = contextInfo.displayNick,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        contextInfo.privilegeTierLabel?.let { tierLabel ->
                            val badgeColor = if (contextInfo.isIrcOp) NickCrimson else MaterialTheme.colorScheme.primary
                            Surface(
                                color = badgeColor.copy(alpha = 0.16f),
                                shape = MaterialTheme.shapes.small,
                            ) {
                                Text(
                                    text = tierLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = contextInfo.userAtHost ?: "Hostmask unknown — run WHOIS",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = { copyToClipboard("nickname", contextInfo.cleanNick) },
                ) {
                    Icon(
                        imageVector = if (copiedLabel == "nickname") Icons.Default.Check else Icons.Default.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (copiedLabel == "nickname") "Copied" else "Copy nickname")
                }
            }

            // =========================================================================
            // TIER 1 — REGULAR USER (ALWAYS SHOWN)
            // =========================================================================
            Text(
                text = "QUICK ACTIONS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                AssistChip(
                    onClick = { onAction(NickActionPayload(NickAction.WHOIS)); onDismiss() },
                    label = { Text("WHOIS") },
                    leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { onAction(NickActionPayload(NickAction.WHOWAS)); onDismiss() },
                    label = { Text("WHOWAS") },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { onAction(NickActionPayload(NickAction.QUERY)); onDismiss() },
                    label = { Text("Open Query") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { onAction(NickActionPayload(NickAction.MENTION)); onDismiss() },
                    label = { Text("Mention in Chat") },
                    leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = {
                        contextInfo.userAtHost?.let { copyToClipboard("user@host", it) }
                    },
                    enabled = !contextInfo.userAtHost.isNullOrBlank(),
                    label = { Text(if (copiedLabel == "user@host") "Copied user@host" else "Copy user@host") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                AssistChip(
                    onClick = { copyToClipboard("hostmask", contextInfo.banHostmask) },
                    label = { Text(if (copiedLabel == "hostmask") "Copied hostmask" else "Copy hostmask") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
            }

            // Tier 1 Group: User List & Access
            ExpandableSubMenuCard(
                icon = Icons.Default.ManageAccounts,
                title = "User List & Access",
                subtitle = "UDS whitelist, ignore & notify / watch list",
                expanded = expandAccess,
                onToggle = { expandAccess = !expandAccess },
            ) {
                SubMenuRow(
                    icon = Icons.Default.VerifiedUser,
                    title = if (contextInfo.isWhitelisted) "Remove from UDS Whitelist" else "Add to UDS Whitelist",
                    subtitle = if (contextInfo.isWhitelisted) "Protected from UDS auto-punishment" else "Exempt ${contextInfo.cleanNick} from UDS defense",
                    highlighted = contextInfo.isWhitelisted,
                    onClick = { onAction(NickActionPayload(NickAction.TOGGLE_WHITELIST)) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.Block,
                    title = if (contextInfo.isIgnored) "Unignore User" else "Ignore User",
                    subtitle = if (contextInfo.isIgnored) "Currently ignored — tap to unignore" else "Ignore messages from ${contextInfo.banHostmask}",
                    highlighted = contextInfo.isIgnored,
                    onClick = { onAction(NickActionPayload(NickAction.TOGGLE_IGNORE)) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.NotificationsActive,
                    title = if (contextInfo.isNotified) "Remove from Notify / Watch List" else "Add to Notify / Watch List",
                    subtitle = if (contextInfo.isNotified) "Monitoring online status" else "Track when ${contextInfo.cleanNick} connects",
                    highlighted = contextInfo.isNotified,
                    onClick = { onAction(NickActionPayload(NickAction.TOGGLE_NOTIFY)) },
                )
            }

            // Tier 1 Group: CTCP + DCC
            ExpandableSubMenuCard(
                icon = Icons.Default.Terminal,
                title = "CTCP + DCC",
                subtitle = "PING, VERSION, TIME, FINGER & Passive DCC Send",
                expanded = expandCtcpDcc,
                onToggle = { expandCtcpDcc = !expandCtcpDcc },
            ) {
                SubMenuRow(
                    icon = Icons.Default.Terminal,
                    title = "CTCP PING",
                    subtitle = "Measure client round-trip latency",
                    onClick = { onAction(NickActionPayload(NickAction.CTCP_PING)); onDismiss() },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.Info,
                    title = "CTCP VERSION",
                    subtitle = "Request ${contextInfo.cleanNick}'s IRC client version",
                    onClick = { onAction(NickActionPayload(NickAction.CTCP_VERSION)); onDismiss() },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.Timer,
                    title = "CTCP TIME",
                    subtitle = "Query remote local time",
                    onClick = { onAction(NickActionPayload(NickAction.CTCP_TIME)); onDismiss() },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.Info,
                    title = "CTCP FINGER",
                    subtitle = "Query idle / user info",
                    onClick = { onAction(NickActionPayload(NickAction.CTCP_FINGER)); onDismiss() },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                SubMenuRow(
                    icon = Icons.Default.UploadFile,
                    title = "DCC Send File",
                    subtitle = "Pick a file for Passive/Reverse DCC SEND to ${contextInfo.cleanNick}",
                    onClick = {
                        onDismiss()
                        onAction(NickActionPayload(NickAction.DCC_SEND))
                    },
                )
            }

            // =========================================================================
            // TIER 2 — CHANNEL OP (ONLY WHEN USER IS HALFOP / OP / ADMIN / OWNER OR IRCOP)
            // =========================================================================
            if (contextInfo.showChannelOpSection) {
                ExpandableSubMenuCard(
                    icon = Icons.Default.Security,
                    title = "Channel Operator & Moderation",
                    subtitle = "Modes, kick, ban, timed ban & auto-op in ${contextInfo.channel}",
                    expanded = expandModeration,
                    onToggle = { expandModeration = !expandModeration },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.OP)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Op (+o)") }
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.DEOP)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Deop (-o)") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.HALFOP)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Halfop (+h)") }
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.DEHALFOP)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Dehalfop (-h)") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.VOICE)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Voice (+v)") }
                            OutlinedButton(
                                onClick = { onAction(NickActionPayload(NickAction.DEVOICE)); onDismiss() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Devoice (-v)") }
                        }

                        if (contextInfo.showProtectOwnerControls) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onAction(NickActionPayload(NickAction.PROTECT)); onDismiss() },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Protect (+a)") }
                                OutlinedButton(
                                    onClick = { onAction(NickActionPayload(NickAction.DEPROTECT)); onDismiss() },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Deprotect (-a)") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { onAction(NickActionPayload(NickAction.OWNER)); onDismiss() },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Owner (+q)") }
                                OutlinedButton(
                                    onClick = { onAction(NickActionPayload(NickAction.DEOWNER)); onDismiss() },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Deowner (-q)") }
                            }
                        }

                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Kick / Ban reason (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { requestModerationAction(NickActionPayload(NickAction.KICK, reason = reason)) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.PersonRemove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kick")
                            }
                            OutlinedButton(
                                onClick = { requestModerationAction(NickActionPayload(NickAction.BAN, reason = reason)) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Ban (+b)")
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = { requestModerationAction(NickActionPayload(NickAction.KICK_BAN, reason = reason)) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = NickCrimson,
                                    contentColor = Color.White,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Gavel, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Kick + Ban")
                            }
                            OutlinedButton(
                                onClick = { requestModerationAction(NickActionPayload(NickAction.TIMED_BAN_30M, reason = reason)) },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Ban 30m")
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.Shield,
                        title = if (contextInfo.isAutoOp) "Auto-Op: ON" else "Auto-Op: OFF",
                        subtitle = "Toggle /autoop for ${contextInfo.cleanNick}",
                        highlighted = contextInfo.isAutoOp,
                        onClick = { onAction(NickActionPayload(NickAction.TOGGLE_AUTO_OP)) },
                    )
                }
            }

            // =========================================================================
            // TIER 3 — IRCOP / NETWORK ADMIN (ONLY WHEN isIrcOp == true)
            // =========================================================================
            if (contextInfo.showIrcOpSection) {
                ExpandableSubMenuCard(
                    icon = Icons.Default.AdminPanelSettings,
                    title = "IRCop & Network Admin",
                    subtitle = "KILL, G/K/Z-Line, Shun, SAJOIN/SAPART, SAMODE & CHGHOST",
                    accentColor = NickCrimson,
                    expanded = expandIrcOp,
                    onToggle = { expandIrcOp = !expandIrcOp },
                ) {
                    SubMenuRow(
                        icon = Icons.Default.Dangerous,
                        title = "KILL (Disconnect User)",
                        subtitle = "/kill ${contextInfo.cleanNick} <reason>",
                        accentColor = NickCrimson,
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.KILL },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.PublicOff,
                        title = "G-Line (Global Network Ban)",
                        subtitle = "/gline ${contextInfo.userAtHost ?: "*@${contextInfo.cleanNick}"} 1d <reason>",
                        accentColor = NickCrimson,
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.GLINE },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.Dns,
                        title = "K-Line (Local Server Ban)",
                        subtitle = "/kline ${contextInfo.userAtHost ?: "*@${contextInfo.cleanNick}"} 1d <reason>",
                        accentColor = NickCrimson,
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.KLINE },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.Router,
                        title = "Z-Line (Global IP Ban)",
                        subtitle = "/zline ${contextInfo.targetHost ?: contextInfo.cleanNick} 1d <reason>",
                        accentColor = NickCrimson,
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.ZLINE },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.AutoMirrored.Filled.VolumeOff,
                        title = "Shun (Global Mute)",
                        subtitle = "/shun ${contextInfo.userAtHost ?: "*@${contextInfo.cleanNick}"} 1h <reason>",
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.SHUN },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.AutoMirrored.Filled.Login,
                        title = "SAJOIN (Force Join Channel)",
                        subtitle = if (contextInfo.isChannelContext) "Force join ${contextInfo.cleanNick} into ${contextInfo.channel} or another channel" else "Force join ${contextInfo.cleanNick} into a channel",
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.SAJOIN },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.AutoMirrored.Filled.ExitToApp,
                        title = "SAPART (Force Part Channel)",
                        subtitle = if (contextInfo.isChannelContext) "Force remove ${contextInfo.cleanNick} from ${contextInfo.channel}" else "Force remove ${contextInfo.cleanNick} from a channel",
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.SAPART },
                    )
                    if (contextInfo.isChannelContext) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onAction(NickActionPayload(NickAction.IRCOP_SAMODE_OP, param = contextInfo.channel))
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("SAMODE +o") }
                            OutlinedButton(
                                onClick = {
                                    onAction(NickActionPayload(NickAction.IRCOP_SAMODE_DEOP, param = contextInfo.channel))
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("SAMODE -o") }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.Badge,
                        title = "CHGHOST (Change vHost)",
                        subtitle = "Change ${contextInfo.cleanNick}'s displayed hostname",
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.CHGHOST },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    SubMenuRow(
                        icon = Icons.Default.Badge,
                        title = "CHGIDENT (Change Ident)",
                        subtitle = "Change ${contextInfo.cleanNick}'s ident username",
                        onClick = { activeIrcOpDialog = IrcOpDialogKind.CHGIDENT },
                    )
                }
            }

            // =========================================================================
            // DYNAMIC mIRC SCRIPT POPUPS (`menu nicklist { ... }`)
            // =========================================================================
            if (contextInfo.scriptMenuItems.isNotEmpty()) {
                ExpandableSubMenuCard(
                    icon = Icons.Default.Code,
                    title = "Script Commands",
                    subtitle = "${contextInfo.scriptMenuItems.size} custom nicklist popup command(s)",
                    expanded = expandScriptMenu,
                    onToggle = { expandScriptMenu = !expandScriptMenu },
                ) {
                    contextInfo.scriptMenuItems.forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                        }
                        SubMenuRow(
                            icon = Icons.Default.Terminal,
                            title = item.label,
                            subtitle = item.scriptName,
                            onClick = {
                                onAction(NickActionPayload(NickAction.SCRIPT_MENU_ITEM, param = item.id))
                                onDismiss()
                            },
                        )
                    }
                }
            }
        }
    }

    // Kick / Ban Confirmation Dialog (when confirmBeforeKickBan is enabled)
    pendingModerationAction?.let { payload ->
        val actionTitle = when (payload.action) {
            NickAction.KICK -> "Confirm Kick"
            NickAction.BAN -> "Confirm Ban"
            NickAction.KICK_BAN -> "Confirm Kick + Ban"
            NickAction.TIMED_BAN_30M -> "Confirm 30-Minute Ban"
            else -> "Confirm Action"
        }
        val confirmLabel = when (payload.action) {
            NickAction.KICK -> "Kick"
            NickAction.BAN -> "Ban"
            NickAction.KICK_BAN -> "Kick + Ban"
            NickAction.TIMED_BAN_30M -> "Ban 30m"
            else -> "Confirm"
        }
        val detailLines = buildString {
            when (payload.action) {
                NickAction.KICK -> append("Kick ${contextInfo.cleanNick} from ${contextInfo.channel}?")
                NickAction.BAN -> append("Ban ${contextInfo.cleanNick} (${contextInfo.banHostmask}) in ${contextInfo.channel}?")
                NickAction.KICK_BAN -> append("Kick and ban ${contextInfo.cleanNick} (${contextInfo.banHostmask}) from ${contextInfo.channel}?")
                NickAction.TIMED_BAN_30M -> append("Kick and apply a 30-minute ban to ${contextInfo.cleanNick} (${contextInfo.banHostmask}) in ${contextInfo.channel}?")
                else -> append("Proceed with this moderation action on ${contextInfo.cleanNick}?")
            }
            if (payload.reason.isNotBlank()) {
                append("\n\nReason: ${payload.reason.trim()}")
            }
        }
        AlertDialog(
            onDismissRequest = { pendingModerationAction = null },
            title = { Text(actionTitle, fontWeight = FontWeight.Bold) },
            text = { Text(detailLines, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NickCrimson,
                        contentColor = Color.White,
                    ),
                    onClick = {
                        pendingModerationAction = null
                        onAction(payload)
                        onDismiss()
                    },
                ) {
                    Text(confirmLabel)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingModerationAction = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    // IRCop Confirmation & Parameter Dialogs
    activeIrcOpDialog?.let { kind ->
        IrcOpCommandDialog(
            kind = kind,
            contextInfo = contextInfo,
            onConfirm = { payload ->
                activeIrcOpDialog = null
                onAction(payload)
                onDismiss()
            },
            onDismiss = { activeIrcOpDialog = null },
        )
    }
}

@Composable
private fun IrcOpCommandDialog(
    kind: IrcOpDialogKind,
    contextInfo: NickActionContext,
    onConfirm: (NickActionPayload) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultMask = contextInfo.userAtHost ?: "*@${contextInfo.targetHost ?: contextInfo.cleanNick}"
    val defaultIp = contextInfo.targetHost ?: contextInfo.cleanNick
    val defaultChan = if (contextInfo.isChannelContext) contextInfo.channel else "#"

    var targetField by remember(kind) {
        mutableStateOf(
            when (kind) {
                IrcOpDialogKind.GLINE, IrcOpDialogKind.KLINE, IrcOpDialogKind.SHUN -> defaultMask
                IrcOpDialogKind.ZLINE -> defaultIp
                IrcOpDialogKind.SAJOIN, IrcOpDialogKind.SAPART -> defaultChan
                IrcOpDialogKind.CHGHOST -> contextInfo.targetHost.orEmpty()
                IrcOpDialogKind.CHGIDENT -> ""
                IrcOpDialogKind.KILL -> contextInfo.cleanNick
            }
        )
    }
    var durationField by remember(kind) {
        mutableStateOf(
            when (kind) {
                IrcOpDialogKind.SHUN -> "1h"
                else -> "1d"
            }
        )
    }
    var reasonField by remember(kind) {
        mutableStateOf(
            when (kind) {
                IrcOpDialogKind.KILL -> "Disconnected by IRC Operator"
                IrcOpDialogKind.GLINE -> "Global network ban"
                IrcOpDialogKind.KLINE -> "Local server ban"
                IrcOpDialogKind.ZLINE -> "Global IP ban"
                IrcOpDialogKind.SHUN -> "Shunned by IRC Operator"
                else -> ""
            }
        )
    }

    val title = when (kind) {
        IrcOpDialogKind.KILL -> "KILL ${contextInfo.cleanNick}"
        IrcOpDialogKind.GLINE -> "G-Line (Global Ban)"
        IrcOpDialogKind.KLINE -> "K-Line (Local Server Ban)"
        IrcOpDialogKind.ZLINE -> "Z-Line (Global IP Ban)"
        IrcOpDialogKind.SHUN -> "Shun (Global Mute)"
        IrcOpDialogKind.SAJOIN -> "SAJOIN ${contextInfo.cleanNick}"
        IrcOpDialogKind.SAPART -> "SAPART ${contextInfo.cleanNick}"
        IrcOpDialogKind.CHGHOST -> "CHGHOST ${contextInfo.cleanNick}"
        IrcOpDialogKind.CHGIDENT -> "CHGIDENT ${contextInfo.cleanNick}"
    }

    val isDestructive = kind in setOf(
        IrcOpDialogKind.KILL,
        IrcOpDialogKind.GLINE,
        IrcOpDialogKind.KLINE,
        IrcOpDialogKind.ZLINE,
    )

    val canSubmit = when (kind) {
        IrcOpDialogKind.KILL -> true
        IrcOpDialogKind.GLINE, IrcOpDialogKind.KLINE, IrcOpDialogKind.ZLINE, IrcOpDialogKind.SHUN ->
            targetField.isNotBlank() && durationField.isNotBlank()
        IrcOpDialogKind.SAJOIN, IrcOpDialogKind.SAPART ->
            targetField.trim().startsWith("#") || targetField.trim().startsWith("&")
        IrcOpDialogKind.CHGHOST, IrcOpDialogKind.CHGIDENT ->
            targetField.isNotBlank()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (kind) {
                    IrcOpDialogKind.KILL -> {
                        Text(
                            text = "Forcefully disconnect ${contextInfo.cleanNick} from the IRC network?",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = reasonField,
                            onValueChange = { reasonField = it },
                            label = { Text("Kill reason") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IrcOpDialogKind.GLINE, IrcOpDialogKind.KLINE, IrcOpDialogKind.ZLINE, IrcOpDialogKind.SHUN -> {
                        OutlinedTextField(
                            value = targetField,
                            onValueChange = { targetField = it },
                            label = { Text(if (kind == IrcOpDialogKind.ZLINE) "IP / Host" else "Mask (user@host)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = durationField,
                            onValueChange = { durationField = it },
                            label = { Text("Duration (e.g. 1h, 1d, 7d, 0)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = reasonField,
                            onValueChange = { reasonField = it },
                            label = { Text("Reason") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IrcOpDialogKind.SAJOIN -> {
                        OutlinedTextField(
                            value = targetField,
                            onValueChange = { targetField = it },
                            label = { Text("Target channel (e.g. #lobby)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IrcOpDialogKind.SAPART -> {
                        OutlinedTextField(
                            value = targetField,
                            onValueChange = { targetField = it },
                            label = { Text("Target channel (e.g. #lobby)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = reasonField,
                            onValueChange = { reasonField = it },
                            label = { Text("Reason (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IrcOpDialogKind.CHGHOST -> {
                        OutlinedTextField(
                            value = targetField,
                            onValueChange = { targetField = it },
                            label = { Text("New vHost (e.g. staff.bdchat.net)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    IrcOpDialogKind.CHGIDENT -> {
                        OutlinedTextField(
                            value = targetField,
                            onValueChange = { targetField = it },
                            label = { Text("New ident username") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSubmit,
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(containerColor = NickCrimson, contentColor = Color.White)
                } else {
                    ButtonDefaults.buttonColors()
                },
                onClick = {
                    val payload = when (kind) {
                        IrcOpDialogKind.KILL -> NickActionPayload(
                            action = NickAction.IRCOP_KILL,
                            reason = reasonField.trim(),
                        )
                        IrcOpDialogKind.GLINE -> NickActionPayload(
                            action = NickAction.IRCOP_GLINE,
                            reason = reasonField.trim(),
                            param = durationField.trim(),
                            targetOverride = targetField.trim(),
                        )
                        IrcOpDialogKind.KLINE -> NickActionPayload(
                            action = NickAction.IRCOP_KLINE,
                            reason = reasonField.trim(),
                            param = durationField.trim(),
                            targetOverride = targetField.trim(),
                        )
                        IrcOpDialogKind.ZLINE -> NickActionPayload(
                            action = NickAction.IRCOP_ZLINE,
                            reason = reasonField.trim(),
                            param = durationField.trim(),
                            targetOverride = targetField.trim(),
                        )
                        IrcOpDialogKind.SHUN -> NickActionPayload(
                            action = NickAction.IRCOP_SHUN,
                            reason = reasonField.trim(),
                            param = durationField.trim(),
                            targetOverride = targetField.trim(),
                        )
                        IrcOpDialogKind.SAJOIN -> NickActionPayload(
                            action = NickAction.IRCOP_SAJOIN,
                            param = targetField.trim(),
                        )
                        IrcOpDialogKind.SAPART -> NickActionPayload(
                            action = NickAction.IRCOP_SAPART,
                            reason = reasonField.trim(),
                            param = targetField.trim(),
                        )
                        IrcOpDialogKind.CHGHOST -> NickActionPayload(
                            action = NickAction.IRCOP_CHGHOST,
                            param = targetField.trim(),
                        )
                        IrcOpDialogKind.CHGIDENT -> NickActionPayload(
                            action = NickAction.IRCOP_CHGIDENT,
                            param = targetField.trim(),
                        )
                    }
                    onConfirm(payload)
                },
            ) {
                Text(if (isDestructive) "Confirm" else "Execute")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ExpandableSubMenuCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider()
                    content()
                }
            }
        }
    }
}

@Composable
private fun SubMenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    accentColor: Color? = null,
    onClick: () -> Unit,
) {
    val tint = accentColor ?: if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val titleColor = accentColor ?: if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (highlighted || accentColor != null) FontWeight.SemiBold else FontWeight.Normal,
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

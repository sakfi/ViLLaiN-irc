package com.villain.mirc.feature.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val CrimsonDestructive = Color(0xFFD32F2F)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelActionSheet(
    state: ChannelActionState,
    onAction: (ChannelAction) -> Unit,
    onDismiss: () -> Unit,
) {
    var showTopicDialog by remember { mutableStateOf(false) }
    var showModesDialog by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var expandScriptMenu by remember { mutableStateOf(false) }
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
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Channel: ${state.channel}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                val summary = buildString {
                    if (state.modesSummary.isNotBlank()) {
                        append(state.modesSummary)
                        append(" • ")
                    }
                    append(state.topic.ifBlank { "No topic set" })
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.note.isNotBlank()) {
                    Text(
                        text = "Note: ${state.note}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Destructive Action: Leave Channel (Crimson Red)
            Button(
                onClick = {
                    onAction(ChannelAction.LeaveChannel)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonDestructive,
                    contentColor = Color.White,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Leave Channel (${state.channel})", fontWeight = FontWeight.SemiBold)
            }

            // Group 1: Channel Info & Modes
            SectionLabel("CHANNEL INFO & MODES")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ActionSheetRow(
                        icon = Icons.Default.Edit,
                        title = "View / Edit Topic",
                        subtitle = state.topic.ifBlank { "Tap to query or set channel topic (/topic)" },
                        onClick = { showTopicDialog = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Tune,
                        title = "Channel Modes",
                        subtitle = state.modesSummary.ifBlank { "+m, +i, +n, +t, +k, +l" },
                        onClick = { showModesDialog = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Gavel,
                        title = "View Ban List",
                        subtitle = if (state.banCount > 0) "${state.banCount} cached ban(s) • /mode ${state.channel} +b" else "/mode ${state.channel} +b",
                        onClick = {
                            onAction(ChannelAction.ViewBanList)
                            onDismiss()
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Shield,
                        title = "View Exception / Invite Lists",
                        subtitle = "Query +e (ban exceptions) & +I (invite exceptions)",
                        onClick = {
                            onAction(ChannelAction.ViewExceptionAndInviteLists)
                            onDismiss()
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Refresh,
                        title = "Cycle / Rejoin Channel",
                        subtitle = "Part and immediately rejoin ${state.channel} (/hop)",
                        onClick = {
                            onAction(ChannelAction.CycleChannel)
                            onDismiss()
                        },
                    )
                }
            }

            // Group 2: Organization & Moderation
            SectionLabel("ORGANIZATION & MODERATION")
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ActionSheetRow(
                        icon = if (state.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        title = if (state.isBookmarked) "Bookmarked (Auto-Join ON)" else "Bookmark / Auto-Join Channel",
                        subtitle = if (state.isBookmarked) "Tap to remove from auto-join list" else "Automatically join ${state.channel} on connect",
                        accentTint = if (state.isBookmarked) MaterialTheme.colorScheme.primary else null,
                        onClick = { onAction(ChannelAction.ToggleBookmark) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = if (state.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        title = if (state.isFavorite) "Remove from Favorites" else "Add to Favorites",
                        subtitle = if (state.isFavorite) "Pinned as a favorite channel" else "Highlight ${state.channel} in your channel list",
                        accentTint = if (state.isFavorite) MaterialTheme.colorScheme.secondary else null,
                        onClick = { onAction(ChannelAction.ToggleFavorite) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.EditNote,
                        title = "Edit Channel Note",
                        subtitle = state.note.ifBlank { "Add a private reminder or channel note" },
                        onClick = { showNoteDialog = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Search,
                        title = "Search Channel History",
                        subtitle = "Full-text search logged messages in ${state.channel}",
                        onClick = {
                            onDismiss()
                            onAction(ChannelAction.SearchHistory)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Download,
                        title = "Export Channel Log (SAF)",
                        subtitle = "Save today's ${state.channel}.log via Storage Access Framework",
                        onClick = {
                            onDismiss()
                            onAction(ChannelAction.ExportLog)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.CleaningServices,
                        title = "Clear Buffer",
                        subtitle = "Clear on-screen message scrollback for ${state.channel}",
                        onClick = {
                            onAction(ChannelAction.ClearBuffer)
                            onDismiss()
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                    ActionSheetRow(
                        icon = Icons.Default.Block,
                        title = if (state.isBlacklisted) "Remove Channel Blacklist" else "Blacklist / Ignore Channel",
                        subtitle = if (state.isBlacklisted) {
                            "Channel is currently blacklisted — tap to unmute"
                        } else {
                            "Mute incoming messages & block auto-join for ${state.channel}"
                        },
                        accentTint = if (state.isBlacklisted) CrimsonDestructive else null,
                        onClick = { onAction(ChannelAction.ToggleBlacklist) },
                    )
                }
            }

            // Dynamic mIRC Script Popups (`menu channel { ... }`)
            if (state.scriptMenuItems.isNotEmpty()) {
                SectionLabel("SCRIPT COMMANDS")
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { expandScriptMenu = !expandScriptMenu }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Script Commands", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "${state.scriptMenuItems.size} custom channel popup command(s)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = if (expandScriptMenu) Icons.Default.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = if (expandScriptMenu) "Collapse" else "Expand",
                            )
                        }
                        AnimatedVisibility(visible = expandScriptMenu) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                state.scriptMenuItems.forEach { item ->
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp))
                                    ActionSheetRow(
                                        icon = Icons.Default.Terminal,
                                        title = item.label,
                                        subtitle = item.scriptName,
                                        onClick = {
                                            onAction(ChannelAction.ExecuteScriptMenu(item.id))
                                            onDismiss()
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

    if (showTopicDialog) {
        var draftTopic by remember(state.topic) { mutableStateOf(state.topic) }
        AlertDialog(
            onDismissRequest = { showTopicDialog = false },
            title = { Text("Topic: ${state.channel}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draftTopic,
                        onValueChange = { draftTopic = it },
                        label = { Text("Channel topic") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            onAction(ChannelAction.ViewTopic)
                            showTopicDialog = false
                            onDismiss()
                        },
                    ) {
                        Text("Query Server Topic (/topic)")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAction(ChannelAction.SetTopic(draftTopic.trim()))
                        showTopicDialog = false
                        onDismiss()
                    },
                ) { Text("Set Topic") }
            },
            dismissButton = {
                TextButton(onClick = { showTopicDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showModesDialog) {
        var modeM by remember(state.activeModes) { mutableStateOf('m' in state.activeModes) }
        var modeI by remember(state.activeModes) { mutableStateOf('i' in state.activeModes) }
        var modeN by remember(state.activeModes) { mutableStateOf('n' in state.activeModes) }
        var modeT by remember(state.activeModes) { mutableStateOf('t' in state.activeModes) }
        var modeK by remember(state.activeModes) { mutableStateOf('k' in state.activeModes) }
        var keyText by remember(state.channelKey) { mutableStateOf(state.channelKey.orEmpty()) }
        var modeL by remember(state.activeModes) { mutableStateOf('l' in state.activeModes) }
        var limitText by remember(state.userLimit) { mutableStateOf(state.userLimit?.toString().orEmpty()) }

        AlertDialog(
            onDismissRequest = { showModesDialog = false },
            title = { Text("Channel Modes: ${state.channel}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModeCheckboxRow("+m  Moderated (voiced/ops only)", modeM) { modeM = it }
                    ModeCheckboxRow("+i  Invite-only channel", modeI) { modeI = it }
                    ModeCheckboxRow("+n  No external messages", modeN) { modeN = it }
                    ModeCheckboxRow("+t  Topic lock (ops only)", modeT) { modeT = it }
                    ModeCheckboxRow("+k  Channel key (password)", modeK) { modeK = it }
                    if (modeK) {
                        OutlinedTextField(
                            value = keyText,
                            onValueChange = { keyText = it },
                            label = { Text("Channel key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        )
                    }
                    ModeCheckboxRow("+l  User limit", modeL) { modeL = it }
                    if (modeL) {
                        OutlinedTextField(
                            value = limitText,
                            onValueChange = { limitText = it.filter(Char::isDigit) },
                            label = { Text("Max users") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cmd = buildModeDelta(
                            initialModes = state.activeModes,
                            initialKey = state.channelKey,
                            initialLimit = state.userLimit,
                            modeM = modeM,
                            modeI = modeI,
                            modeN = modeN,
                            modeT = modeT,
                            modeK = modeK,
                            keyText = keyText.trim(),
                            modeL = modeL,
                            limitVal = limitText.toIntOrNull(),
                        )
                        if (cmd.isNotBlank()) {
                            onAction(ChannelAction.ApplyModes(cmd))
                        }
                        showModesDialog = false
                        onDismiss()
                    },
                ) { Text("Apply Modes") }
            },
            dismissButton = {
                TextButton(onClick = { showModesDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showNoteDialog) {
        var noteDraft by remember(state.note) { mutableStateOf(state.note) }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Note for ${state.channel}") },
            text = {
                OutlinedTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it },
                    label = { Text("Channel note (leave blank to clear)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAction(ChannelAction.SaveNote(noteDraft))
                        showNoteDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun ActionSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    accentTint: Color? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentTint ?: MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = accentTint ?: MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun ModeCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

internal fun buildModeDelta(
    initialModes: Set<Char>,
    initialKey: String?,
    initialLimit: Int?,
    modeM: Boolean,
    modeI: Boolean,
    modeN: Boolean,
    modeT: Boolean,
    modeK: Boolean,
    keyText: String,
    modeL: Boolean,
    limitVal: Int?,
): String {
    val plusFlags = StringBuilder()
    val minusFlags = StringBuilder()
    val plusArgs = mutableListOf<String>()
    val minusArgs = mutableListOf<String>()

    fun toggleSimple(ch: Char, desired: Boolean) {
        val current = ch in initialModes
        if (desired && !current) plusFlags.append(ch)
        else if (!desired && current) minusFlags.append(ch)
    }

    toggleSimple('m', modeM)
    toggleSimple('i', modeI)
    toggleSimple('n', modeN)
    toggleSimple('t', modeT)

    val hadK = 'k' in initialModes
    if (modeK && keyText.isNotEmpty() && (!hadK || keyText != initialKey)) {
        plusFlags.append('k')
        plusArgs.add(keyText)
    } else if (!modeK && hadK) {
        minusFlags.append('k')
        minusArgs.add(initialKey?.ifBlank { "*" } ?: "*")
    }

    val hadL = 'l' in initialModes
    if (modeL && limitVal != null && limitVal > 0 && (!hadL || limitVal != initialLimit)) {
        plusFlags.append('l')
        plusArgs.add(limitVal.toString())
    } else if (!modeL && hadL) {
        minusFlags.append('l')
    }

    val flags = buildString {
        if (plusFlags.isNotEmpty()) append('+').append(plusFlags)
        if (minusFlags.isNotEmpty()) append('-').append(minusFlags)
    }
    if (flags.isEmpty()) return ""
    val allArgs = plusArgs + minusArgs
    return if (allArgs.isEmpty()) flags else "$flags ${allArgs.joinToString(" ")}"
}

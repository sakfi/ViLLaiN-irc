package com.villain.mirc.ui

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.villain.mirc.ImportUiState
import com.villain.mirc.core.irc.client.AutoJoinParser
import com.villain.mirc.core.irc.client.IdentifyMethod
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.ChatFontFamily
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.ui.settings.AppearanceSettingsSection
import com.villain.mirc.ui.settings.ChoiceDialogSpec
import com.villain.mirc.ui.settings.ChoiceSelectionDialog
import com.villain.mirc.ui.settings.DefenseAndScriptsSection
import com.villain.mirc.ui.settings.IdentitySettingsSection
import com.villain.mirc.ui.settings.ServersSettingsSection
import com.villain.mirc.ui.settings.StorageAndVaultSection
import com.villain.mirc.ui.settings.TextEditDialog
import com.villain.mirc.ui.settings.TextEditSpec
import com.villain.mirc.update.UpdateState

@Immutable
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
    val onOpenVColorsStudio: () -> Unit = {},
    val onCheckForUpdates: () -> Unit,
    val onDownloadUpdate: (UpdateState.UpdateAvailable) -> Unit,
    val onInstallUpdate: (Uri) -> Unit,
)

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
    "/testcolor [text]" to "Preview V-Colors styling locally without sending",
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
    openServersOnStart: Boolean = false,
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

    var showServersDialog by remember(openServersOnStart) { mutableStateOf(openServersOnStart) }
    var showIdentityDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var showIgnoreDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showAliasesDialog by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    var textEditDialog by remember { mutableStateOf<TextEditSpec?>(null) }
    var choiceDialog by remember { mutableStateOf<ChoiceDialogSpec?>(null) }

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

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "section_servers") {
                    ServersSettingsSection(
                        query = query,
                        prefs = prefs,
                        servers = servers,
                        batteryOptimizationIgnored = batteryOptimizationIgnored,
                        connectionExpanded = expandedSections["connection"] == true,
                        backgroundExpanded = expandedSections["background"] == true,
                        onToggleConnection = { toggleSection("connection") },
                        onToggleBackground = { toggleSection("background") },
                        onOpenServersDialog = { showServersDialog = true },
                        onOpenIdentityDialog = { showIdentityDialog = true },
                        onOpenTextEdit = { textEditDialog = it },
                        onOpenChoice = { choiceDialog = it },
                        callbacks = callbacks,
                    )
                }

                item(key = "section_identity") {
                    IdentitySettingsSection(
                        query = query,
                        prefs = prefs,
                        isAway = isAway,
                        awayExpanded = expandedSections["away"] == true,
                        writingExpanded = expandedSections["writing"] == true,
                        notificationsExpanded = expandedSections["notifications"] == true,
                        onToggleAway = { toggleSection("away") },
                        onToggleWriting = { toggleSection("writing") },
                        onToggleNotifications = { toggleSection("notifications") },
                        onOpenTextEdit = { textEditDialog = it },
                        onOpenChoice = { choiceDialog = it },
                        callbacks = callbacks,
                    )
                }

                item(key = "section_appearance") {
                    AppearanceSettingsSection(
                        query = query,
                        prefs = prefs,
                        appearanceExpanded = expandedSections["appearance"] == true,
                        displayExpanded = expandedSections["display"] == true,
                        onToggleAppearance = { toggleSection("appearance") },
                        onToggleDisplay = { toggleSection("display") },
                        onOpenChoice = { choiceDialog = it },
                        callbacks = callbacks,
                    )
                }

                item(key = "section_defense_scripts") {
                    DefenseAndScriptsSection(
                        query = query,
                        prefs = prefs,
                        radarEntryCount = radarEntryCount,
                        activeBanCount = activeBanCount,
                        mslScriptCount = mslScriptCount,
                        mslActiveScriptCount = mslActiveScriptCount,
                        builtInAliasCount = BUILT_IN_ALIASES.size,
                        protectionExpanded = expandedSections["protection"] == true,
                        commandsExpanded = expandedSections["commands"] == true,
                        onToggleProtection = { toggleSection("protection") },
                        onToggleCommands = { toggleSection("commands") },
                        onOpenAliasesDialog = { showAliasesDialog = true },
                        onOpenChoice = { choiceDialog = it },
                        onCloseSettings = onClose,
                        callbacks = callbacks,
                    )
                }

                item(key = "section_storage_vault") {
                    StorageAndVaultSection(
                        query = query,
                        prefs = prefs,
                        ignoreCount = ignores.size,
                        whitelistCount = whitelist.size,
                        vaultEntryCount = vaultEntries.size,
                        dccTransferCount = dccTransferCount,
                        importState = importState,
                        updateState = updateState,
                        messagesExpanded = expandedSections["messages"] == true,
                        securityExpanded = expandedSections["security"] == true,
                        aboutExpanded = expandedSections["about"] == true,
                        onToggleMessages = { toggleSection("messages") },
                        onToggleSecurity = { toggleSection("security") },
                        onToggleAbout = { toggleSection("about") },
                        onOpenVaultDialog = { showVaultDialog = true },
                        onOpenIgnoreDialog = { showIgnoreDialog = true },
                        onOpenWhitelistDialog = { showWhitelistDialog = true },
                        onOpenClearHistoryConfirm = { showClearHistoryConfirm = true },
                        onOpenResetConfirm = { showResetConfirm = true },
                        onOpenTextEdit = { textEditDialog = it },
                        onOpenChoice = { choiceDialog = it },
                        onCloseSettings = onClose,
                        callbacks = callbacks,
                    )
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    textEditDialog?.let { spec ->
        TextEditDialog(
            spec = spec,
            onDismiss = { textEditDialog = null },
        )
    }

    choiceDialog?.let { spec ->
        ChoiceSelectionDialog(
            spec = spec,
            onDismiss = { choiceDialog = null },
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

        var autoJoinText by remember(current) { mutableStateOf(current.autoJoinChannels) }
        var quickAddChannel by remember(current) { mutableStateOf("") }
        val parsedAutoJoin = remember(autoJoinText) { AutoJoinParser.parseEntries(autoJoinText) }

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
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = useTls,
                                role = Role.Switch,
                                onValueChange = { useTls = it },
                            ),
                    ) {
                        Text("Use TLS/SSL")
                        Switch(checked = useTls, onCheckedChange = null)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = autoConnect,
                                role = Role.Switch,
                                onValueChange = { autoConnect = it },
                            ),
                    ) {
                        Text("Auto-Connect on Startup")
                        Switch(checked = autoConnect, onCheckedChange = null)
                    }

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

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = autoIdentifyEnabled,
                                role = Role.Switch,
                                onValueChange = { autoIdentifyEnabled = it },
                            ),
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
                            onCheckedChange = null,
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
                            .defaultMinSize(minHeight = 48.dp)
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
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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

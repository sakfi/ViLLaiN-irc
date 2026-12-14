package com.villain.mirc.state

import android.content.Context
import android.net.Uri
import android.os.PowerManager
import com.villain.mirc.ImportUiState
import com.villain.mirc.core.storage.db.DefaultServerPresets
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import com.villain.mirc.core.storage.importer.SafConfigImporter
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.ChatFontFamily
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import com.villain.mirc.core.storage.security.CredentialVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Focused state holder for preferences, saved server profiles, ignore/whitelist lists,
 * hardware keystore credential vault summaries, and SAF mIRC config imports.
 */
class ServerSettingsStateHolder(
    private val scope: CoroutineScope,
    private val appContext: Context,
    private val appPreferences: AppPreferences,
    private val serverDao: ServerDao,
    private val moderationConfigDao: ModerationConfigDao,
    private val credentialVault: CredentialVault,
    private val safConfigImporter: SafConfigImporter,
    private val onSelectDefaultServer: (Long) -> Unit,
    private val onAutoConnectServer: (Long) -> Unit,
    private val onServerDeleted: (Long) -> Unit,
    private val claimStartupAutoConnect: () -> Boolean = { true },
) {
    private val autoConnectChecked = AtomicBoolean(false)

    val preferences: StateFlow<UserPreferencesSnapshot> = appPreferences.preferencesFlow
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), UserPreferencesSnapshot())

    val servers: StateFlow<List<ServerEntity>> = serverDao.observeAll()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ignores: StateFlow<List<IgnoreRuleEntity>> = moderationConfigDao.observeIgnores()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val whitelist: StateFlow<List<WhitelistEntity>> = moderationConfigDao.observeWhitelist()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ignoreCount: StateFlow<Int> = ignores
        .combine(whitelist) { ignoreList, _ -> ignoreList.size }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _vaultEntries = MutableStateFlow<List<String>>(emptyList())
    val vaultEntries: StateFlow<List<String>> = _vaultEntries.asStateFlow()

    private val _serverIdsWithPassword = MutableStateFlow<Set<Long>>(emptySet())
    val serverIdsWithPassword: StateFlow<Set<Long>> = _serverIdsWithPassword.asStateFlow()

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    fun start() {
        initializeDefaultServersAndAutoConnect()
        refreshVaultEntries()
    }

    private fun initializeDefaultServersAndAutoConnect() {
        scope.launch(Dispatchers.IO) {
            appPreferences.migrateVColorsWrappersIfNeeded()
            cleanupLegacyLiberaSeedSuspend()
            migrateLegacyDefaultIdentitySuspend()
            ensureDefaultBdchatPresetSuspend()
            maybeAutoConnectOnStartupSuspend()
        }
    }

    private suspend fun cleanupLegacyLiberaSeedSuspend() {
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrNull() ?: return
        if (prefs.defaultLiberaCleaned) return
        val all = serverDao.getAll()
        all.filter {
            it.name.equals("Libera.Chat TLS", ignoreCase = true) &&
                it.host.equals("irc.libera.chat", ignoreCase = true) &&
                !it.isDefault
        }.forEach { serverDao.deleteById(it.id) }
        appPreferences.markDefaultLiberaCleaned()
    }

    private suspend fun migrateLegacyDefaultIdentitySuspend() {
        val migrated = appPreferences.migrateLegacyDefaultIdentityIfNeeded()
        if (!migrated) return
        val updatedServers = serverDao.getAll().mapNotNull { srv ->
            DefaultServerPresets.migrateLegacyIdentity(srv)
        }
        if (updatedServers.isNotEmpty()) {
            serverDao.insertAll(updatedServers)
        }
    }

    private suspend fun ensureDefaultBdchatPresetSuspend() {
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrElse { UserPreferencesSnapshot() }
        val all = serverDao.getAll()
        if (all.isEmpty()) {
            val insertedId = serverDao.insert(
                DefaultServerPresets.bdchatPrimary(
                    nick = prefs.defaultNick,
                    altNick = prefs.defaultAltNick,
                    ident = prefs.defaultIdent,
                    realName = prefs.defaultRealName,
                )
            )
            onSelectDefaultServer(insertedId)
            if (!prefs.defaultBdchatAutoJoinSeeded) {
                appPreferences.markDefaultBdchatAutoJoinSeeded()
            }
            return
        }
        val fillEmptyAutoJoin = !prefs.defaultBdchatAutoJoinSeeded
        val normalized = all.mapNotNull {
            DefaultServerPresets.normalizeLegacyBdchatPreset(it, fillEmptyAutoJoin = fillEmptyAutoJoin)
        }
        if (normalized.isNotEmpty()) {
            serverDao.insertAll(normalized)
        }
        if (fillEmptyAutoJoin) {
            appPreferences.markDefaultBdchatAutoJoinSeeded()
        }
        val effective = all.map { existing ->
            normalized.firstOrNull { it.id == existing.id } ?: existing
        }
        if (effective.none { it.isDefault }) {
            val bdchat = effective.firstOrNull {
                it.host.equals(DefaultServerPresets.BDCHAT_HOST, ignoreCase = true)
            }
            if (bdchat != null) {
                serverDao.insert(bdchat.copy(isDefault = true))
            }
        }
    }

    private suspend fun maybeAutoConnectOnStartupSuspend() {
        if (!autoConnectChecked.compareAndSet(false, true)) return
        if (!claimStartupAutoConnect()) return
        val prefs = runCatching { appPreferences.preferencesFlow.first() }.getOrNull() ?: return
        if (!prefs.autoConnectOnStartup) return
        val savedServers = serverDao.getAll()
        val toConnect = savedServers.filter { it.autoConnect }.ifEmpty {
            listOfNotNull(savedServers.firstOrNull { it.isDefault } ?: savedServers.firstOrNull())
        }
        for (srv in toConnect) {
            onAutoConnectServer(srv.id)
        }
    }

    // --- Settings Persistence APIs ---
    fun setThemeMode(mode: AppThemeMode) { scope.launch { appPreferences.setThemeMode(mode) } }
    fun setWallpaperOverlay(enabled: Boolean) { scope.launch { appPreferences.setWallpaperOverlay(enabled) } }
    fun setWallpaperAlpha(alpha: Float) { scope.launch { appPreferences.setWallpaperAlpha(alpha) } }
    fun setMessageFontFamily(family: ChatFontFamily) { scope.launch { appPreferences.setMessageFontFamily(family) } }
    fun setMessageFontSizeSp(sizeSp: Int) { scope.launch { appPreferences.setMessageFontSizeSp(sizeSp) } }
    fun setMessageSpacingDp(spacingDp: Int) { scope.launch { appPreferences.setMessageSpacingDp(spacingDp) } }
    fun setShowTimestamps(enabled: Boolean) { scope.launch { appPreferences.setShowTimestamps(enabled) } }
    fun setTimestampFormat(format: String) { scope.launch { appPreferences.setTimestampFormat(format) } }
    fun setShowUnreadMarker(enabled: Boolean) { scope.launch { appPreferences.setShowUnreadMarker(enabled) } }
    fun setRenderMircColors(enabled: Boolean) { scope.launch { appPreferences.setRenderMircColors(enabled) } }
    fun setColorizeNicks(enabled: Boolean) { scope.launch { appPreferences.setColorizeNicks(enabled) } }
    fun setShowSendButton(enabled: Boolean) { scope.launch { appPreferences.setShowSendButton(enabled) } }
    fun setShowRawCommands(enabled: Boolean) { scope.launch { appPreferences.setShowRawCommands(enabled) } }
    fun setTabSortAlphabetical(enabled: Boolean) { scope.launch { appPreferences.setTabSortAlphabetical(enabled) } }
    fun setKeepScreenAwake(enabled: Boolean) { scope.launch { appPreferences.setKeepScreenAwake(enabled) } }
    fun setPartMessage(msg: String) { scope.launch { appPreferences.setPartMessage(msg) } }
    fun setQuitMessage(msg: String) { scope.launch { appPreferences.setQuitMessage(msg) } }
    fun setCtcpVersionReply(reply: String) { scope.launch { appPreferences.setCtcpVersionReply(reply) } }
    fun setHideJoinMessages(hide: Boolean) { scope.launch { appPreferences.setHideJoinMessages(hide) } }
    fun setHidePartMessages(hide: Boolean) { scope.launch { appPreferences.setHidePartMessages(hide) } }
    fun setHideQuitMessages(hide: Boolean) { scope.launch { appPreferences.setHideQuitMessages(hide) } }
    fun setLoggingEnabled(enabled: Boolean) { scope.launch { appPreferences.setLoggingEnabled(enabled) } }
    fun setMaxScrollbackLines(lines: Int) { scope.launch { appPreferences.setMaxScrollbackLines(lines) } }

    fun setDefaultIdentity(nick: String, altNick: String, ident: String, realName: String) {
        scope.launch { appPreferences.setDefaultIdentity(nick, altNick, ident, realName) }
    }

    fun setAutoReconnect(enabled: Boolean, delaySec: Int? = null) {
        scope.launch { appPreferences.setAutoReconnect(enabled, delaySec) }
    }

    fun setAutoRejoinOnKick(enabled: Boolean) { scope.launch { appPreferences.setAutoRejoinOnKick(enabled) } }
    fun setAutoConnectOnStartup(enabled: Boolean) { scope.launch { appPreferences.setAutoConnectOnStartup(enabled) } }
    fun setLagPingIntervalSec(seconds: Int) { scope.launch { appPreferences.setLagPingIntervalSec(seconds) } }
    fun setReconnectOnNetworkHandoff(enabled: Boolean) { scope.launch { appPreferences.setReconnectOnNetworkHandoff(enabled) } }
    fun setDccPassiveDefault(enabled: Boolean) { scope.launch { appPreferences.setDccPassiveDefault(enabled) } }
    fun setDccBlockDangerousExts(enabled: Boolean) { scope.launch { appPreferences.setDccBlockDangerousExts(enabled) } }
    fun setAwayDefaultReason(reason: String) { scope.launch { appPreferences.setAwayDefaultReason(reason) } }
    fun setAwayNickPattern(pattern: String) { scope.launch { appPreferences.setAwayNickPattern(pattern) } }
    fun setAutoAway(enabled: Boolean, minutes: Int? = null) { scope.launch { appPreferences.setAutoAway(enabled, minutes) } }
    fun setAutoUnawayOnSend(enabled: Boolean) { scope.launch { appPreferences.setAutoUnawayOnSend(enabled) } }
    fun setAwayDisableNotifications(enabled: Boolean) { scope.launch { appPreferences.setAwayDisableNotifications(enabled) } }
    fun setNotificationsEnabled(enabled: Boolean) { scope.launch { appPreferences.setNotificationsEnabled(enabled) } }
    fun setNotifyOnMentions(enabled: Boolean) { scope.launch { appPreferences.setNotifyOnMentions(enabled) } }
    fun setNotifyOnPrivateMessages(enabled: Boolean) { scope.launch { appPreferences.setNotifyOnPrivateMessages(enabled) } }
    fun setNotifyOnAllMessages(enabled: Boolean) { scope.launch { appPreferences.setNotifyOnAllMessages(enabled) } }
    fun setDoNotDisturb(enabled: Boolean) { scope.launch { appPreferences.setDoNotDisturb(enabled) } }

    fun addHighlightWord(word: String) {
        val cleaned = word.trim()
        if (cleaned.isEmpty()) return
        val updated = (preferences.value.highlightWords + cleaned).distinctBy { it.lowercase() }
        scope.launch { appPreferences.setHighlightWords(updated) }
    }

    fun removeHighlightWord(word: String) {
        val updated = preferences.value.highlightWords.filterNot { it.equals(word, ignoreCase = true) }
        scope.launch { appPreferences.setHighlightWords(updated) }
    }

    fun setEnterKeySends(enabled: Boolean) { scope.launch { appPreferences.setEnterKeySends(enabled) } }
    fun setNickCompleteEnabled(enabled: Boolean) { scope.launch { appPreferences.setNickCompleteEnabled(enabled) } }
    fun setNickCompleteSuffix(suffix: String) { scope.launch { appPreferences.setNickCompleteSuffix(suffix) } }
    fun setDecorEnabled(enabled: Boolean) { scope.launch { appPreferences.setDecorEnabled(enabled) } }
    fun setDecorBold(enabled: Boolean) { scope.launch { appPreferences.setDecorBold(enabled) } }
    fun setDecorUnderline(enabled: Boolean) { scope.launch { appPreferences.setDecorUnderline(enabled) } }

    fun setVColorsEnabled(enabled: Boolean) { scope.launch { appPreferences.setVColorsEnabled(enabled) } }

    fun updateVColors(
        enabled: Boolean? = null,
        mode: String? = null,
        selectedPresetId: String? = null,
        fg: Int? = null,
        bg: Int? = null,
        clearBg: Boolean = false,
        bold: Boolean? = null,
        underline: Boolean? = null,
        italic: Boolean? = null,
        textPrefix: String? = null,
        textSuffix: String? = null,
        nickWrapEnabled: Boolean? = null,
        nickIncludeRank: Boolean? = null,
        nickPrefix: String? = null,
        nickSuffix: String? = null,
        emotionsClassicEnabled: Boolean? = null,
        emotionsBdchatEnabled: Boolean? = null,
        matrixOled: Boolean? = null,
    ) {
        scope.launch {
            appPreferences.updateVColors(
                enabled = enabled,
                mode = mode,
                selectedPresetId = selectedPresetId,
                fg = fg,
                bg = bg,
                clearBg = clearBg,
                bold = bold,
                underline = underline,
                italic = italic,
                textPrefix = textPrefix,
                textSuffix = textSuffix,
                nickWrapEnabled = nickWrapEnabled,
                nickIncludeRank = nickIncludeRank,
                nickPrefix = nickPrefix,
                nickSuffix = nickSuffix,
                emotionsClassicEnabled = emotionsClassicEnabled,
                emotionsBdchatEnabled = emotionsBdchatEnabled,
                matrixOled = matrixOled,
            )
        }
    }

    fun setDefenseFlags(
        udsEnabled: Boolean? = null,
        floodEnabled: Boolean? = null,
        inviteEnabled: Boolean? = null,
        profanityEnabled: Boolean? = null,
        banManagerEnabled: Boolean? = null,
        badNickEnabled: Boolean? = null,
        pmBanEnabled: Boolean? = null,
        autoOpEnabled: Boolean? = null,
        banDurationSec: Long? = null,
        banType: Int? = null,
        confirmBeforeKickBan: Boolean? = null,
    ) {
        scope.launch {
            appPreferences.setDefenseFlags(
                udsEnabled = udsEnabled,
                floodEnabled = floodEnabled,
                inviteEnabled = inviteEnabled,
                profanityEnabled = profanityEnabled,
                banManagerEnabled = banManagerEnabled,
                badNickEnabled = badNickEnabled,
                pmBanEnabled = pmBanEnabled,
                autoOpEnabled = autoOpEnabled,
                banDurationSec = banDurationSec,
                banType = banType,
                confirmBeforeKickBan = confirmBeforeKickBan,
            )
        }
    }

    fun setAllowScreenshots(allowed: Boolean) { scope.launch { appPreferences.setAllowScreenshots(allowed) } }
    fun setKeepConnectionAlive(enabled: Boolean) { scope.launch { appPreferences.setKeepConnectionAlive(enabled) } }

    fun addServiceNick(nick: String) {
        val cleaned = nick.trim()
        if (cleaned.isEmpty()) return
        val updated = (preferences.value.serviceNicks + cleaned).distinctBy { it.lowercase() }
        scope.launch { appPreferences.setServiceNicks(updated) }
    }

    fun removeServiceNick(nick: String) {
        val updated = preferences.value.serviceNicks.filterNot { it.equals(nick, ignoreCase = true) }
        scope.launch { appPreferences.setServiceNicks(updated) }
    }

    fun resetAllSettings() { scope.launch { appPreferences.resetAllToDefaults() } }

    // --- Server / Ignore / Whitelist / Vault Management ---
    fun saveServer(server: ServerEntity, identifyPassword: String? = null) {
        scope.launch(Dispatchers.IO) {
            val insertedId = serverDao.insert(server)
            val effectiveId = if (server.id > 0L) server.id else insertedId
            if (identifyPassword != null && effectiveId > 0L) {
                credentialVault.setServerIdentifyPassword(effectiveId, identifyPassword)
                refreshVaultEntries()
            }
        }
    }

    suspend fun getServerIdentifyPassword(serverId: Long): String {
        if (serverId <= 0L) return ""
        return withContext(Dispatchers.IO) {
            runCatching { credentialVault.getServerIdentifyPassword(serverId).orEmpty() }.getOrDefault("")
        }
    }

    fun deleteServer(serverId: Long) {
        onServerDeleted(serverId)
        scope.launch(Dispatchers.IO) {
            serverDao.deleteById(serverId)
            credentialVault.removeServerIdentifyPassword(serverId)
            if (serverDao.getAll().isEmpty()) {
                ensureDefaultBdchatPresetSuspend()
            }
            refreshVaultEntries()
        }
    }

    fun addIgnoreRule(hostmask: String, network: String = "*") {
        val mask = hostmask.trim()
        if (mask.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            moderationConfigDao.insertIgnores(
                listOf(IgnoreRuleEntity(hostmask = mask, network = network.ifBlank { "*" }, flags = "ALL"))
            )
        }
    }

    fun deleteIgnoreRule(id: Long) {
        scope.launch(Dispatchers.IO) {
            moderationConfigDao.deleteIgnoreById(id)
        }
    }

    fun addWhitelistEntry(entry: String) {
        val cleaned = entry.trim()
        if (cleaned.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            moderationConfigDao.insertWhitelist(listOf(WhitelistEntity(entry = cleaned)))
        }
    }

    fun deleteWhitelistEntry(id: Long) {
        scope.launch(Dispatchers.IO) {
            moderationConfigDao.deleteWhitelistById(id)
        }
    }

    fun saveNickServCredential(network: String, nick: String, password: String) {
        if (network.isBlank() || nick.isBlank() || password.isBlank()) return
        scope.launch(Dispatchers.IO) {
            credentialVault.setNickServPassword(network.trim(), nick.trim(), password)
            refreshVaultEntries()
        }
    }

    fun saveSaslCredential(network: String, username: String, password: String) {
        if (network.isBlank() || username.isBlank() || password.isBlank()) return
        scope.launch(Dispatchers.IO) {
            credentialVault.setSaslCredentials(network.trim(), username.trim(), password)
            refreshVaultEntries()
        }
    }

    fun clearCredentialVault() {
        scope.launch(Dispatchers.IO) {
            credentialVault.clearAll()
            refreshVaultEntries()
        }
    }

    private fun refreshVaultEntries() {
        scope.launch(Dispatchers.IO) {
            _vaultEntries.value = runCatching { credentialVault.listEntrySummaries() }.getOrDefault(emptyList())
            _serverIdsWithPassword.value = runCatching { credentialVault.listServerIdsWithPassword() }.getOrDefault(emptySet())
        }
    }

    fun isBatteryOptimizationIgnored(): Boolean {
        val pm = appContext.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(appContext.packageName)
    }

    fun dismissBatteryPrompt() {
        scope.launch { appPreferences.setBatteryPromptDismissed(true) }
    }

    fun importMircFolder(treeUri: Uri) {
        scope.launch {
            _importState.value = ImportUiState(isImporting = true)
            val result = safConfigImporter.importFromTreeUri(treeUri)
            _importState.value = result.fold(
                onSuccess = { ImportUiState(isImporting = false, lastSummary = it) },
                onFailure = { ImportUiState(isImporting = false, errorMessage = it.message ?: "Import failed") },
            )
        }
    }
}

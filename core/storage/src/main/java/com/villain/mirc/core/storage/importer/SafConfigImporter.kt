package com.villain.mirc.core.storage.importer

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.core.storage.prefs.AppThemeMode
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ImportSummary(
    val serversImported: Int = 0,
    val ignoresImported: Int = 0,
    val userLevelsImported: Int = 0,
    val whitelistImported: Int = 0,
    val badNicksImported: Int = 0,
    val banPatternsImported: Int = 0,
    val kickMessagesImported: Int = 0,
    val themeImported: String? = null,
    val skippedSensitiveFiles: List<String> = emptyList(),
)

/**
 * Storage Access Framework (SAF) importer for a user-selected ViLLaiN mIRC directory.
 * Strictly skips perform.ini, Vars.ini passwords, and any credential files.
 */
@Singleton
class SafConfigImporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val serverDao: ServerDao,
    private val moderationDao: ModerationConfigDao,
    private val appPreferences: AppPreferences,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun importFromTreeUri(treeUri: Uri): Result<ImportSummary> = withContext(ioDispatcher) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Unable to open selected folder via SAF")

            var serversCount = 0
            var ignoresCount = 0
            var levelsCount = 0
            var whitelistCount = 0
            var badNicksCount = 0
            var banPatternsCount = 0
            var kickMsgsCount = 0
            var themeName: String? = null
            val skipped = mutableListOf<String>()

            if (root.findFile("perform.ini") != null) {
                skipped.add("perform.ini (credentials intentionally not imported)")
            }

            readTextFile(root, "mirc.ini")?.let { text ->
                val parsed = MircConfigParsers.parseMircIni(text)
                if (parsed.nick != null || parsed.altNick != null) {
                    appPreferences.setDefaultIdentity(
                        nick = parsed.nick ?: UserPreferencesSnapshot.DEFAULT_NICK,
                        altNick = parsed.altNick ?: UserPreferencesSnapshot.DEFAULT_ALT_NICK,
                    )
                }
                val targetTheme = if (parsed.darkMode) {
                    AppThemeMode.MONOCHROME_STATE
                } else {
                    AppThemeMode.MIRC_CLASSIC
                }
                appPreferences.setThemeMode(targetTheme)
                themeName = targetTheme.name
            }

            readTextFile(root, "servers.ini")?.let { text ->
                val servers = MircConfigParsers.parseServersIni(text)
                if (servers.isNotEmpty()) {
                    serverDao.insertAll(servers)
                    serversCount = servers.size
                }
            }

            readTextFile(root, "control.ini")?.let { text ->
                val ignores = MircConfigParsers.parseControlIni(text)
                if (ignores.isNotEmpty()) {
                    moderationDao.insertIgnores(ignores)
                    ignoresCount = ignores.size
                }
            }

            val scriptsDir = root.findFile("scripts")
            if (scriptsDir != null && scriptsDir.isDirectory) {
                readTextFile(scriptsDir, "users.ini")?.let { text ->
                    val levels = MircConfigParsers.parseUsersIni(text)
                    if (levels.isNotEmpty()) {
                        moderationDao.insertUserLevels(levels)
                        levelsCount = levels.size
                    }
                }
            }

            readTextFile(root, "whitelist.txt")?.let { text ->
                val entries = MircConfigParsers.parseWhitelist(text)
                if (entries.isNotEmpty()) {
                    moderationDao.insertWhitelist(entries)
                    whitelistCount = entries.size
                }
            }

            readTextFile(root, "badnick.txt")?.let { text ->
                val entries = MircConfigParsers.parseBadNicks(text)
                if (entries.isNotEmpty()) {
                    moderationDao.insertBadNicks(entries)
                    badNicksCount = entries.size
                }
            }

            readTextFile(root, "banpatterns.txt")?.let { text ->
                val entries = MircConfigParsers.parseBanPatterns(text)
                if (entries.isNotEmpty()) {
                    moderationDao.insertBanPatterns(entries)
                    banPatternsCount = entries.size
                }
            }

            readTextFile(root, "kick_msgs.txt")?.let { text ->
                val entries = MircConfigParsers.parseKickMessages(text)
                if (entries.isNotEmpty()) {
                    moderationDao.insertKickMessages(entries)
                    kickMsgsCount = entries.size
                }
            }

            ImportSummary(
                serversImported = serversCount,
                ignoresImported = ignoresCount,
                userLevelsImported = levelsCount,
                whitelistImported = whitelistCount,
                badNicksImported = badNicksCount,
                banPatternsImported = banPatternsCount,
                kickMessagesImported = kickMsgsCount,
                themeImported = themeName,
                skippedSensitiveFiles = skipped,
            )
        }
    }

    private fun readTextFile(dir: DocumentFile, fileName: String): String? {
        val file = dir.findFile(fileName) ?: return null
        if (!file.isFile) return null
        return context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
    }
}

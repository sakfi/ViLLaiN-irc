package com.villain.mirc.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.villain.mirc.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class UpdateAvailable(
        val latestVersion: String,
        val tagName: String,
        val releaseTitle: String,
        val releaseNotes: String,
        val apkUrl: String,
        val apkSizeBytes: Long,
        val apkFileName: String = "",
        val htmlUrl: String = GitHubReleaseParser.RELEASES_HTML_URL,
    ) : UpdateState

    data class Downloading(
        val latestVersion: String,
        val progressPercent: Int,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = -1L,
    ) : UpdateState

    data class ReadyToInstall(
        val latestVersion: String,
        val apkUri: Uri,
    ) : UpdateState

    data class Error(val message: String) : UpdateState
}

data class GitHubReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
)

data class GitHubReleaseInfo(
    val tagName: String,
    val version: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val selectedApk: GitHubReleaseAsset?,
)

/**
 * Pure-Kotlin GitHub Releases JSON parser and semantic version comparator.
 */
object GitHubReleaseParser {
    const val REPO_OWNER = "sakfi"
    const val REPO_NAME = "ViLLaiN-irc"
    const val LATEST_RELEASE_API_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASES_HTML_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private val json = Json { ignoreUnknownKeys = true }

    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * Compares two semantic version strings (e.g., `v1.0.1` vs `1.0.0`, `v1.1.0` vs `1.0.9`).
     * Returns > 0 if [candidate] is newer than [current], 0 if equal, < 0 if older.
     */
    fun compareVersions(candidate: String, current: String): Int {
        val (candCore, candPre) = splitVersion(candidate)
        val (currCore, currPre) = splitVersion(current)

        val maxLen = maxOf(candCore.size, currCore.size)
        for (i in 0 until maxLen) {
            val a = candCore.getOrElse(i) { 0 }
            val b = currCore.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }

        // Stable release beats pre-release with the same numeric version (1.0.1 > 1.0.1-beta1)
        if (candPre.isEmpty() && currPre.isNotEmpty()) return 1
        if (candPre.isNotEmpty() && currPre.isEmpty()) return -1
        return candPre.compareTo(currPre, ignoreCase = true)
    }

    fun isNewerVersion(latestTag: String, currentVersion: String): Boolean {
        return compareVersions(latestTag, currentVersion) > 0
    }

    /**
     * Selects the best APK asset from a GitHub release:
     * 1) Signed `*-release.apk` (or any release APK without `unsigned`)
     * 2) Any `*-release*.apk`
     * 3) `*-debug.apk`
     * 4) Any `.apk` asset
     */
    fun selectBestApkAsset(assets: List<GitHubReleaseAsset>): GitHubReleaseAsset? {
        val apks = assets.filter {
            it.name.endsWith(".apk", ignoreCase = true) && it.downloadUrl.isNotBlank()
        }
        if (apks.isEmpty()) return null

        return apks.firstOrNull {
            it.name.endsWith("-release.apk", ignoreCase = true) &&
                !it.name.contains("unsigned", ignoreCase = true)
        } ?: apks.firstOrNull {
            it.name.contains("release", ignoreCase = true) &&
                !it.name.contains("unsigned", ignoreCase = true)
        } ?: apks.firstOrNull {
            it.name.contains("release", ignoreCase = true)
        } ?: apks.firstOrNull {
            it.name.endsWith("-debug.apk", ignoreCase = true) ||
                it.name.contains("debug", ignoreCase = true)
        } ?: apks.first()
    }

    fun parseLatestReleaseJson(rawJson: String): GitHubReleaseInfo {
        val root = json.parseToJsonElement(rawJson).jsonObject
        val tagName = root.stringField("tag_name")
        val version = normalizeVersion(tagName)
        val title = root.stringField("name").ifBlank {
            if (version.isNotBlank()) "ViLLaiN Irc v$version" else tagName
        }
        val body = root.stringField("body").trim()
        val htmlUrl = root.stringField("html_url").ifBlank { RELEASES_HTML_URL }

        val assetsArray = root["assets"] as? JsonArray
        val assets = assetsArray?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val name = obj.stringField("name")
            val downloadUrl = obj.stringField("browser_download_url")
            val size = (obj["size"] as? JsonPrimitive)?.longOrNull ?: 0L
            if (name.isBlank() || downloadUrl.isBlank()) null
            else GitHubReleaseAsset(name = name, downloadUrl = downloadUrl, sizeBytes = size)
        }.orEmpty()

        return GitHubReleaseInfo(
            tagName = tagName,
            version = version,
            title = title,
            releaseNotes = body,
            htmlUrl = htmlUrl,
            selectedApk = selectBestApkAsset(assets),
        )
    }

    fun formatByteSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private fun splitVersion(raw: String): Pair<List<Int>, String> {
        val cleaned = normalizeVersion(raw).substringBefore('+')
        val dashIdx = cleaned.indexOf('-')
        val corePart = if (dashIdx >= 0) cleaned.substring(0, dashIdx) else cleaned
        val prePart = if (dashIdx >= 0) cleaned.substring(dashIdx + 1) else ""
        val numbers = corePart
            .split('.')
            .map { segment ->
                val digits = segment.takeWhile { it.isDigit() }
                digits.toIntOrNull() ?: 0
            }
        return numbers to prePart
    }

    private fun JsonObject.stringField(key: String): String {
        return (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    }
}

@Singleton
class GitHubUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    private val downloadMutex = Mutex()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME,
        silent: Boolean = false,
    ): UpdateState {
        if (!silent) {
            _state.value = UpdateState.Checking
        }

        return try {
            withContext(ioDispatcher) {
            try {
                val (code, body) = httpGetText(GitHubReleaseParser.LATEST_RELEASE_API_URL)
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    val next = if (silent) {
                        UpdateState.Idle
                    } else {
                        UpdateState.UpToDate(currentVersion)
                    }
                    _state.value = next
                    return@withContext next
                }
                if (code !in 200..299) {
                    val err = if (silent) {
                        UpdateState.Idle
                    } else {
                        UpdateState.Error("GitHub returned HTTP $code")
                    }
                    _state.value = err
                    return@withContext err
                }

                val release = GitHubReleaseParser.parseLatestReleaseJson(body)
                if (release.version.isBlank()) {
                    val next = if (silent) UpdateState.Idle else UpdateState.UpToDate(currentVersion)
                    _state.value = next
                    return@withContext next
                }

                if (!GitHubReleaseParser.isNewerVersion(release.tagName, currentVersion)) {
                    val next = UpdateState.UpToDate(currentVersion)
                    _state.value = next
                    return@withContext next
                }

                val apk = release.selectedApk
                if (apk == null) {
                    val next = if (silent) {
                        UpdateState.Idle
                    } else {
                        UpdateState.Error("Release ${release.tagName} has no APK asset attached.")
                    }
                    _state.value = next
                    return@withContext next
                }

                val available = UpdateState.UpdateAvailable(
                    latestVersion = release.version,
                    tagName = release.tagName,
                    releaseTitle = release.title,
                    releaseNotes = release.releaseNotes,
                    apkUrl = apk.downloadUrl,
                    apkSizeBytes = apk.sizeBytes,
                    apkFileName = apk.name,
                    htmlUrl = release.htmlUrl,
                )
                _state.value = available
                available
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val next = if (silent) {
                    UpdateState.Idle
                } else {
                    UpdateState.Error(e.message ?: "Unable to reach GitHub")
                }
                _state.value = next
                next
            }
        }
        } finally {
            if (_state.value is UpdateState.Checking) {
                _state.value = UpdateState.Idle
            }
        }
    }

    suspend fun downloadUpdate(update: UpdateState.UpdateAvailable): Uri? {
        if (!downloadMutex.tryLock()) {
            return null
        }

        return try {
            _state.value = UpdateState.Downloading(
                latestVersion = update.latestVersion,
                progressPercent = 0,
                downloadedBytes = 0L,
                totalBytes = update.apkSizeBytes,
            )

            withContext(ioDispatcher) {
                var partFile: File? = null
                try {
                    val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
                    // Remove older cached APKs before writing the new update
                    updatesDir.listFiles()?.forEach { existing ->
                        if (existing.isFile) runCatching { existing.delete() }
                    }

                    val safeVersion = update.latestVersion.replace(Regex("[^A-Za-z0-9._-]"), "_")
                    val targetFile = File(updatesDir, "ViLLaiN-Irc-$safeVersion.apk")
                    val downloadPartFile = File(updatesDir, "ViLLaiN-Irc-$safeVersion.apk.part")
                    partFile = downloadPartFile

                    val connection = openConnectionFollowingRedirects(
                        urlString = update.apkUrl,
                        acceptHeader = "application/octet-stream",
                    )
                    var totalRead = 0L
                    val contentLength: Long
                    try {
                        val responseCode = connection.responseCode
                        if (responseCode !in 200..299) {
                            throw IOException("Download failed with HTTP $responseCode")
                        }

                        contentLength = connection.contentLengthLong.takeIf { it > 0L }
                            ?: update.apkSizeBytes.takeIf { it > 0L }
                            ?: -1L

                        connection.inputStream.use { input ->
                            FileOutputStream(downloadPartFile).use { output ->
                                val buffer = ByteArray(16 * 1024)
                                var lastEmittedPct = -1
                                var lastEmittedBytes = 0L
                                while (true) {
                                    coroutineContext.ensureActive()
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    output.write(buffer, 0, read)
                                    totalRead += read
                                    val pct = if (contentLength > 0L) {
                                        ((totalRead * 100L) / contentLength).toInt().coerceIn(0, 100)
                                    } else {
                                        0
                                    }
                                    if (pct != lastEmittedPct || totalRead - lastEmittedBytes >= 131_072L) {
                                        lastEmittedPct = pct
                                        lastEmittedBytes = totalRead
                                        _state.value = UpdateState.Downloading(
                                            latestVersion = update.latestVersion,
                                            progressPercent = pct,
                                            downloadedBytes = totalRead,
                                            totalBytes = contentLength,
                                        )
                                    }
                                }
                                output.flush()
                            }
                        }
                    } finally {
                        connection.disconnect()
                    }

                    if (totalRead <= 0L) {
                        runCatching { downloadPartFile.delete() }
                        throw IOException("Downloaded APK is empty.")
                    }
                    if (contentLength > 0L && totalRead != contentLength) {
                        runCatching { downloadPartFile.delete() }
                        throw IOException(
                            "Incomplete APK download ($totalRead of $contentLength bytes received). Please retry."
                        )
                    }

                    if (targetFile.exists()) targetFile.delete()
                    if (!downloadPartFile.renameTo(targetFile)) {
                        downloadPartFile.copyTo(targetFile, overwrite = true)
                        downloadPartFile.delete()
                    }

                    val apkUri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        targetFile,
                    )
                    _state.value = UpdateState.ReadyToInstall(
                        latestVersion = update.latestVersion,
                        apkUri = apkUri,
                    )
                    apkUri
                } catch (ce: CancellationException) {
                    partFile?.let { runCatching { it.delete() } }
                    throw ce
                } catch (e: Exception) {
                    partFile?.let { runCatching { it.delete() } }
                    _state.value = UpdateState.Error(e.message ?: "APK download failed")
                    null
                }
            }
        } finally {
            if (_state.value is UpdateState.Downloading) {
                _state.value = UpdateState.Idle
            }
            downloadMutex.unlock()
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = "package:${context.packageName}".toUri()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallApkIntent(apkUri: Uri): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun httpGetText(urlString: String): Pair<Int, String> {
        val connection = openConnectionFollowingRedirects(
            urlString = urlString,
            acceptHeader = "application/vnd.github+json",
        )
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            code to text
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnectionFollowingRedirects(
        urlString: String,
        acceptHeader: String,
        maxRedirects: Int = 5,
    ): HttpURLConnection {
        var currentUrl = validateHttpsUrl(urlString)
        var redirects = 0
        while (true) {
            val conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "ViLLaiN-Irc-Android/${BuildConfig.VERSION_NAME}")
                if (redirects == 0 && acceptHeader.isNotBlank()) {
                    setRequestProperty("Accept", acceptHeader)
                }
            }
            val code = conn.responseCode
            val location = conn.getHeaderField("Location")
            if (code in REDIRECT_STATUS_CODES && !location.isNullOrBlank()) {
                conn.disconnect()
                if (redirects >= maxRedirects) {
                    throw IOException("Too many redirects while contacting update server.")
                }
                currentUrl = resolveAndValidateHttpsRedirect(currentUrl, location)
                redirects++
            } else {
                return conn
            }
        }
    }

    companion object {
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)

        internal fun validateHttpsUrl(urlString: String): URL {
            val parsed = URL(urlString)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Blocked non-HTTPS update URL (${parsed.protocol}://)")
            }
            return parsed
        }

        internal fun resolveAndValidateHttpsRedirect(baseUrl: URL, location: String): URL {
            val resolved = URL(baseUrl, location)
            if (!resolved.protocol.equals("https", ignoreCase = true)) {
                throw IOException("Blocked non-HTTPS redirect during update (${resolved.protocol}://)")
            }
            return resolved
        }
    }
}

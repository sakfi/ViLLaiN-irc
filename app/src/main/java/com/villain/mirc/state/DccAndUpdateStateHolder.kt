package com.villain.mirc.state

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.villain.mirc.core.irc.dcc.DccExtensionBlocklist
import com.villain.mirc.core.irc.dcc.DccTransferItem
import com.villain.mirc.core.irc.dcc.DccTransferManager
import com.villain.mirc.core.storage.prefs.AppPreferences
import com.villain.mirc.service.MediaStoreDccStorage
import com.villain.mirc.update.GitHubUpdateManager
import com.villain.mirc.update.UpdateState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Focused state holder for DCC file transfers and GitHub Releases auto-update flows.
 */
class DccAndUpdateStateHolder(
    private val scope: CoroutineScope,
    private val applicationScope: CoroutineScope,
    private val appContext: Context,
    private val appPreferences: AppPreferences,
    private val dccTransferManager: DccTransferManager,
    private val mediaStoreDccStorage: MediaStoreDccStorage,
    private val gitHubUpdateManager: GitHubUpdateManager,
    private val activeServerIdProvider: () -> Long,
    private val appendNoticeToActiveBuffer: (serverId: Long, sender: String, content: String) -> Unit,
) {
    val dccTransfers: StateFlow<List<DccTransferItem>> = dccTransferManager.transfers
    val updateState: StateFlow<UpdateState> = gitHubUpdateManager.state

    private val _showStartupUpdatePopup = MutableStateFlow(false)
    val showStartupUpdatePopup: StateFlow<Boolean> = _showStartupUpdatePopup.asStateFlow()

    fun start() {
        checkForUpdatesOnStartup()
    }

    fun acceptDccDownload(transferId: Long) {
        dccTransferManager.acceptDownload(applicationScope, transferId) { fileName ->
            mediaStoreDccStorage.openDownloadStream(fileName)
        }
    }

    fun rejectDccTransfer(transferId: Long) {
        dccTransferManager.rejectTransfer(transferId)
    }

    fun sendPassiveDccFile(targetNick: String, fileUri: Uri) {
        val serverId = activeServerIdProvider()
        applicationScope.launch(Dispatchers.IO) {
            var displayName = "file.bin"
            var fileSize = 0L
            runCatching {
                appContext.contentResolver.query(
                    fileUri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { c ->
                    if (c.moveToFirst()) {
                        if (!c.isNull(0)) displayName = c.getString(0) ?: displayName
                        if (!c.isNull(1)) fileSize = c.getLong(1)
                    }
                }
            }
            if (fileSize <= 0L) {
                fileSize = runCatching {
                    appContext.contentResolver.openAssetFileDescriptor(fileUri, "r")?.use {
                        it.length.coerceAtLeast(0L)
                    } ?: 0L
                }.getOrDefault(0L)
            }
            dccTransferManager.initiatePassiveSend(
                scope = applicationScope,
                serverId = serverId,
                targetNick = targetNick,
                fileName = displayName,
                fileSize = fileSize,
                inputStreamProvider = {
                    runCatching { appContext.contentResolver.openInputStream(fileUri) }.getOrNull()
                },
            )
            appendNoticeToActiveBuffer(
                serverId,
                "DCC",
                "*** [DCC] Sent passive offer to $targetNick: ${DccExtensionBlocklist.sanitizeFileName(displayName)} ($fileSize bytes)",
            )
        }
    }

    private fun checkForUpdatesOnStartup() {
        scope.launch {
            delay(2_500L)
            val currentState = updateState.value
            if (currentState is UpdateState.Checking || currentState is UpdateState.Downloading) {
                return@launch
            }
            val result = gitHubUpdateManager.checkForUpdate(silent = true)
            if (result is UpdateState.UpdateAvailable) {
                val dismissedTag = appPreferences.preferencesFlow.first().dismissedUpdateTag
                if (!result.tagName.equals(dismissedTag, ignoreCase = true)) {
                    _showStartupUpdatePopup.value = true
                }
            }
        }
    }

    fun checkForUpdatesManual() {
        val currentState = updateState.value
        if (currentState is UpdateState.Checking || currentState is UpdateState.Downloading) return
        scope.launch {
            gitHubUpdateManager.checkForUpdate(silent = false)
        }
    }

    fun downloadUpdate(update: UpdateState.UpdateAvailable) {
        if (updateState.value is UpdateState.Downloading) return
        scope.launch {
            gitHubUpdateManager.downloadUpdate(update)
        }
    }

    fun dismissStartupUpdatePopup(dismissTag: String?) {
        _showStartupUpdatePopup.value = false
        if (!dismissTag.isNullOrBlank()) {
            scope.launch {
                appPreferences.setDismissedUpdateTag(dismissTag)
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean = gitHubUpdateManager.canRequestPackageInstalls()

    fun createUnknownSourcesSettingsIntent(): Intent = gitHubUpdateManager.createUnknownSourcesSettingsIntent()

    fun createInstallApkIntent(apkUri: Uri): Intent = gitHubUpdateManager.createInstallApkIntent(apkUri)
}

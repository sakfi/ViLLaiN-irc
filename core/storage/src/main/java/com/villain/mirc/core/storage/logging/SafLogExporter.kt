package com.villain.mirc.core.storage.logging

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class LogExportResult(
    val dateFolder: String,
    val filesWritten: Int,
    val messagesExported: Int,
)

/**
 * Exports Room chat logs for a given day into plain-text daily .log files
 * inside a user-selected Android SAF directory (YYYY-MM-DD/<buffer>.log).
 */
@Singleton
class SafLogExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val chatMessageDao: ChatMessageDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun exportTodayToTreeUri(treeUri: Uri): Result<LogExportResult> =
        exportRangeToTreeUri(treeUri, bufferFilter = null)

    suspend fun exportChannelToTreeUri(treeUri: Uri, bufferName: String): Result<LogExportResult> =
        exportRangeToTreeUri(treeUri, bufferFilter = bufferName)

    private suspend fun exportRangeToTreeUri(
        treeUri: Uri,
        bufferFilter: String?,
    ): Result<LogExportResult> = withContext(ioDispatcher) {
        runCatching {
            val root = DocumentFile.fromTreeUri(context, treeUri)
                ?: error("Unable to open export folder via SAF")

            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startMs = cal.timeInMillis
            val endMs = startMs + 86_400_000L - 1L
            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(startMs))
            val timeFmt = SimpleDateFormat("HH:mm", Locale.US)

            val allMessages = chatMessageDao.getMessagesInRange(startMs, endMs)
            val messages = if (bufferFilter.isNullOrBlank()) {
                allMessages
            } else {
                allMessages.filter { it.bufferName.equals(bufferFilter, ignoreCase = true) }
            }
            val dateDir = root.findFile(dateStr) ?: root.createDirectory(dateStr)
                ?: error("Unable to create date folder $dateStr")

            val grouped = messages.groupBy { it.bufferName }
            var filesWritten = 0

            for ((buffer, list) in grouped) {
                val safeName = buffer.replace(Regex("[^a-zA-Z0-9._#-]"), "_") + ".log"
                val existing = dateDir.findFile(safeName)
                val targetFile = existing
                    ?: dateDir.createFile("application/octet-stream", safeName)
                    ?: continue

                val outputStream = runCatching {
                    context.contentResolver.openOutputStream(targetFile.uri, "wt")
                }.getOrNull() ?: context.contentResolver.openOutputStream(targetFile.uri, "w")

                if (outputStream != null) {
                    outputStream.bufferedWriter().use { writer ->
                        for (m in list) {
                            val ts = timeFmt.format(Date(m.timestampMillis))
                            val cleanContent = stripMircControlCodes(m.content)
                            val line = when (m.messageType) {
                                "ACTION" -> "[$ts] * ${m.senderNick} $cleanContent"
                                "JOIN", "PART", "KICK", "QUIT" -> "[$ts] $cleanContent"
                                else -> "[$ts] <${m.senderNick}> $cleanContent"
                            }
                            writer.appendLine(line)
                        }
                    }
                    filesWritten++
                }
            }

            LogExportResult(
                dateFolder = dateStr,
                filesWritten = filesWritten,
                messagesExported = messages.size,
            )
        }
    }

    private fun stripMircControlCodes(raw: String): String {
        if (raw.isEmpty()) return raw
        return MIRC_CONTROL_REGEX.replace(raw, "")
    }

    companion object {
        private val MIRC_CONTROL_REGEX = Regex(
            "\u0003\\d{1,2}(?:,\\d{1,2})?|\u0004[0-9a-fA-F]{6}(?:,[0-9a-fA-F]{6})?|[\u0002\u0003\u0004\u000F\u0011\u0016\u001D\u001E\u001F]"
        )
    }
}

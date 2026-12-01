package com.villain.mirc.service

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.villain.mirc.core.irc.dcc.CommitableDccStream
import com.villain.mirc.core.irc.dcc.DccExtensionBlocklist
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Scoped-Storage compliant output writer for DCC downloads saving to Downloads/ViLLaiN-mIRC/.
 * Uses `MediaStore.Downloads` with `IS_PENDING` on API 29+ so partial or failed downloads
 * are never exposed to other apps and are automatically cleaned up on abort.
 */
@Singleton
class MediaStoreDccStorage @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    fun openDownloadStream(fileName: String): OutputStream? {
        val safeName = DccExtensionBlocklist.sanitizeFileName(fileName)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val ext = safeName.substringAfterLast('.', "").lowercase()
            val mimeType = if (ext.isNotEmpty()) {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            } else {
                "application/octet-stream"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ViLLaiN-mIRC")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return null
            val raw = resolver.openOutputStream(uri)
            if (raw == null) {
                runCatching { resolver.delete(uri, null, null) }
                return null
            }
            MediaStorePendingOutputStream(resolver, uri, raw)
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "ViLLaiN-mIRC")
            dir.mkdirs()
            val target = File(dir, safeName)
            LegacyFileDccOutputStream(target, FileOutputStream(target))
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private class MediaStorePendingOutputStream(
        private val resolver: ContentResolver,
        private val uri: Uri,
        delegate: OutputStream,
    ) : FilterOutputStream(delegate), CommitableDccStream {
        private val finalized = AtomicBoolean(false)

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun commit() {
            if (!finalized.compareAndSet(false, true)) return
            runCatching { out.flush() }
            runCatching { out.close() }
            val ready = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            runCatching { resolver.update(uri, ready, null, null) }
        }

        override fun abort() {
            if (!finalized.compareAndSet(false, true)) return
            runCatching { out.close() }
            runCatching { resolver.delete(uri, null, null) }
        }

        override fun close() {
            if (finalized.get()) return
            // Default to abort if closed without an explicit commit() so corrupted partial files aren't published
            abort()
        }
    }

    private class LegacyFileDccOutputStream(
        private val file: File,
        delegate: OutputStream,
    ) : FilterOutputStream(delegate), CommitableDccStream {
        private val finalized = AtomicBoolean(false)

        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun commit() {
            if (!finalized.compareAndSet(false, true)) return
            runCatching { out.flush() }
            runCatching { out.close() }
        }

        override fun abort() {
            if (!finalized.compareAndSet(false, true)) return
            runCatching { out.close() }
            runCatching { file.delete() }
        }

        override fun close() {
            if (finalized.get()) return
            abort()
        }
    }
}

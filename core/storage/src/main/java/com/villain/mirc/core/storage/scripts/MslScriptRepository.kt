package com.villain.mirc.core.storage.scripts

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class StoredScriptMeta(
    val id: String,
    val fileName: String,
    val enabled: Boolean = true,
    val importedAtMillis: Long = System.currentTimeMillis(),
    val disabledGroups: Set<String> = emptySet(),
)

data class StoredScriptRecord(
    val meta: StoredScriptMeta,
    val sourceCode: String,
    val file: File,
)

@Serializable
private data class ScriptIndexFile(
    val scripts: List<StoredScriptMeta> = emptyList(),
)

/**
 * Manages imported mIRC scripts (.mrc / .ini / .spo) and persistent %global variables
 * inside internal app storage (`filesDir/msl_scripts`) so SAF permissions never expire
 * and `$scriptdir` maps safely to a sandboxed directory.
 */
@Singleton
class MslScriptRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val lock = Any()

    val scriptDir: File by lazy {
        File(context.filesDir, "msl_scripts").apply { mkdirs() }
    }

    private val metaFile: File
        get() = File(scriptDir, "_scripts_meta.json")

    private val globalsFile: File
        get() = File(scriptDir, "_msl_globals.json")

    fun listScripts(): List<StoredScriptRecord> = synchronized(lock) {
        val index = readIndexLocked()
        val valid = mutableListOf<StoredScriptRecord>()
        for (meta in index.scripts) {
            val file = resolveScriptFile(meta)
            if (file.exists() && file.isFile) {
                val source = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                valid.add(StoredScriptRecord(meta = meta, sourceCode = source, file = file))
            }
        }
        valid
    }

    fun importFromUri(uri: Uri): Result<StoredScriptRecord> = runCatching {
        val rawName = resolveDisplayName(uri)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "script_${System.currentTimeMillis()}.mrc"
        val safeName = sanitizeFileName(rawName)
        val sourceText = context.contentResolver.openInputStream(uri)?.use { stream ->
            stream.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Unable to open script file stream")

        importRawScript(safeName, sourceText)
    }

    fun importRawScript(fileName: String, sourceCode: String): StoredScriptRecord = synchronized(lock) {
        val safeName = sanitizeFileName(fileName)
        val index = readIndexLocked()
        val existing = index.scripts.firstOrNull { it.fileName.equals(safeName, ignoreCase = true) }
        val meta = existing?.copy(
            enabled = true,
            importedAtMillis = System.currentTimeMillis(),
        ) ?: StoredScriptMeta(
            id = UUID.randomUUID().toString(),
            fileName = safeName,
            enabled = true,
            importedAtMillis = System.currentTimeMillis(),
        )
        val targetFile = resolveScriptFile(meta)
        targetFile.parentFile?.mkdirs()
        targetFile.writeText(sourceCode, Charsets.UTF_8)

        val updatedList = index.scripts.filterNot { it.id == meta.id } + meta
        writeIndexLocked(ScriptIndexFile(updatedList))
        StoredScriptRecord(meta = meta, sourceCode = sourceCode, file = targetFile)
    }

    fun saveScriptSource(id: String, newSource: String): StoredScriptRecord? = synchronized(lock) {
        val index = readIndexLocked()
        val meta = index.scripts.firstOrNull { it.id == id } ?: return null
        val targetFile = resolveScriptFile(meta)
        targetFile.writeText(newSource, Charsets.UTF_8)
        StoredScriptRecord(meta = meta, sourceCode = newSource, file = targetFile)
    }

    fun setScriptEnabled(id: String, enabled: Boolean): StoredScriptRecord? = synchronized(lock) {
        val index = readIndexLocked()
        val existing = index.scripts.firstOrNull { it.id == id } ?: return null
        val updated = existing.copy(enabled = enabled)
        writeIndexLocked(ScriptIndexFile(index.scripts.map { if (it.id == id) updated else it }))
        val file = resolveScriptFile(updated)
        val source = if (file.exists()) runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("") else ""
        StoredScriptRecord(meta = updated, sourceCode = source, file = file)
    }

    fun updateDisabledGroups(id: String, disabledGroups: Set<String>) {
        synchronized(lock) {
            val index = readIndexLocked()
            if (index.scripts.none { it.id == id }) return
            val updated = index.scripts.map {
                if (it.id == id) it.copy(disabledGroups = disabledGroups) else it
            }
            writeIndexLocked(ScriptIndexFile(updated))
        }
    }

    fun deleteScript(id: String): Boolean = synchronized(lock) {
        val index = readIndexLocked()
        val target = index.scripts.firstOrNull { it.id == id } ?: return false
        runCatching { resolveScriptFile(target).delete() }
        writeIndexLocked(ScriptIndexFile(index.scripts.filterNot { it.id == id }))
        true
    }

    fun loadGlobalVariables(): Map<String, String> = synchronized(lock) {
        if (!globalsFile.exists()) return emptyMap()
        runCatching {
            json.decodeFromString<Map<String, String>>(globalsFile.readText(Charsets.UTF_8))
        }.getOrDefault(emptyMap())
    }

    fun saveGlobalVariables(vars: Map<String, String>) {
        synchronized(lock) {
            runCatching {
                globalsFile.parentFile?.mkdirs()
                globalsFile.writeText(json.encodeToString(vars), Charsets.UTF_8)
            }
        }
    }

    private fun resolveScriptFile(meta: StoredScriptMeta): File = File(scriptDir, meta.fileName)

    private fun readIndexLocked(): ScriptIndexFile {
        if (!metaFile.exists()) return ScriptIndexFile()
        return runCatching {
            json.decodeFromString<ScriptIndexFile>(metaFile.readText(Charsets.UTF_8))
        }.getOrDefault(ScriptIndexFile())
    }

    private fun writeIndexLocked(index: ScriptIndexFile) {
        metaFile.parentFile?.mkdirs()
        metaFile.writeText(json.encodeToString(index), Charsets.UTF_8)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trimStart('.')
            .ifBlank { "script.mrc" }
        return if (cleaned.startsWith("_")) "s$cleaned" else cleaned
    }
}

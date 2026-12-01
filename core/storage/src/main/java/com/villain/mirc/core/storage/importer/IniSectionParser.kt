package com.villain.mirc.core.storage.importer

/**
 * Pure-Kotlin mIRC INI parser. Preserves section names case-insensitively and
 * maintains entry order for indexed keys (n0, n1, ...).
 */
object IniSectionParser {
    fun parse(content: String): Map<String, List<Pair<String, String>>> {
        val sections = linkedMapOf<String, MutableList<Pair<String, String>>>()
        var currentSection = ""

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith(";")) return@forEach

            if (line.startsWith("[") && line.endsWith("]") && line.length > 2) {
                currentSection = line.substring(1, line.length - 1).trim().lowercase()
                sections.putIfAbsent(currentSection, mutableListOf())
                return@forEach
            }

            val eqIdx = line.indexOf('=')
            if (eqIdx > 0) {
                val key = line.substring(0, eqIdx).trim()
                val value = line.substring(eqIdx + 1).trim()
                sections.getOrPut(currentSection) { mutableListOf() }.add(key to value)
            }
        }
        return sections
    }
}

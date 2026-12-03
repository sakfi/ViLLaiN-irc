package com.villain.mirc.core.storage.db

/**
 * Pure-Kotlin mIRC control code stripper for FTS4 search indexing and log storage.
 * Strips:
 * - 0x02 (Ctrl+B): Bold
 * - 0x03 (Ctrl+K): Foreground[,Background] color indices (1-2 digits each)
 * - 0x04: 6-digit Hex RGB Foreground[,Background] colors
 * - 0x0F (Ctrl+O): Reset
 * - 0x11: Monospace
 * - 0x16 (Ctrl+R): Reverse
 * - 0x1D (Ctrl+I): Italic
 * - 0x1E: Strikethrough
 * - 0x1F (Ctrl+U): Underline
 * - 0x00: NUL byte
 */
object MircControlCodeStripper {
    private const val CTRL_NUL = '\u0000'
    private const val CTRL_BOLD = '\u0002'
    private const val CTRL_COLOR = '\u0003'
    private const val CTRL_HEX = '\u0004'
    private const val CTRL_RESET = '\u000F'
    private const val CTRL_MONO = '\u0011'
    private const val CTRL_REVERSE = '\u0016'
    private const val CTRL_ITALIC = '\u001D'
    private const val CTRL_STRIKE = '\u001E'
    private const val CTRL_UNDERLINE = '\u001F'

    fun containsControlCodes(raw: String): Boolean {
        for (i in raw.indices) {
            when (raw[i]) {
                CTRL_NUL,
                CTRL_BOLD,
                CTRL_COLOR,
                CTRL_HEX,
                CTRL_RESET,
                CTRL_MONO,
                CTRL_REVERSE,
                CTRL_ITALIC,
                CTRL_STRIKE,
                CTRL_UNDERLINE,
                -> return true
            }
        }
        return false
    }

    fun strip(raw: String): String {
        if (raw.isEmpty() || !containsControlCodes(raw)) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            when (val c = raw[i]) {
                CTRL_NUL,
                CTRL_BOLD,
                CTRL_ITALIC,
                CTRL_UNDERLINE,
                CTRL_STRIKE,
                CTRL_MONO,
                CTRL_REVERSE,
                CTRL_RESET,
                -> i++

                CTRL_COLOR -> {
                    i++
                    val fgLen = readUpToTwoDigitsLen(raw, i)
                    if (fgLen > 0) {
                        i += fgLen
                        if (i < raw.length && raw[i] == ',') {
                            val bgLen = readUpToTwoDigitsLen(raw, i + 1)
                            if (bgLen > 0) {
                                i += 1 + bgLen
                            }
                        }
                    }
                }

                CTRL_HEX -> {
                    i++
                    if (hasHex6(raw, i)) {
                        i += 6
                        if (i < raw.length && raw[i] == ',' && hasHex6(raw, i + 1)) {
                            i += 7
                        }
                    }
                }

                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun readUpToTwoDigitsLen(s: String, start: Int): Int {
        if (start >= s.length || !s[start].isDigit()) return 0
        return if (start + 1 < s.length && s[start + 1].isDigit()) 2 else 1
    }

    private fun hasHex6(s: String, start: Int): Boolean {
        if (start + 6 > s.length) return false
        for (k in start until start + 6) {
            val c = s[k]
            val isHex = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
            if (!isHex) return false
        }
        return true
    }
}

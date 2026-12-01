package com.villain.mirc.core.formatting

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration

/**
 * Stateful mIRC control-code parser emitting Jetpack Compose [AnnotatedString].
 * Supports:
 * - 0x02 (Ctrl+B): Bold
 * - 0x03 (Ctrl+K): Foreground/Background colors (0-98, 99 = default)
 * - 0x04: 6-digit Hex RGB foreground/background (RRGGBB[,RRGGBB])
 * - 0x0F (Ctrl+O): Reset all attributes
 * - 0x11: Monospace
 * - 0x16 (Ctrl+R): Reverse video (swaps active fg/bg)
 * - 0x1D (Ctrl+I): Italic
 * - 0x1E: Strikethrough
 * - 0x1F (Ctrl+U): Underline
 */
object MircFormatter {
    const val CTRL_BOLD = '\u0002'
    const val CTRL_COLOR = '\u0003'
    const val CTRL_HEX = '\u0004'
    const val CTRL_RESET = '\u000F'
    const val CTRL_MONO = '\u0011'
    const val CTRL_REVERSE = '\u0016'
    const val CTRL_ITALIC = '\u001D'
    const val CTRL_STRIKE = '\u001E'
    const val CTRL_UNDERLINE = '\u001F'

    fun format(
        raw: String,
        defaultFg: Color = Color.Unspecified,
        defaultBg: Color = Color.Unspecified,
    ): AnnotatedString {
        if (raw.isEmpty()) return AnnotatedString("")

        return buildAnnotatedString {
            var bold = false
            var italic = false
            var underline = false
            var strike = false
            var mono = false
            var reverse = false
            var fg: Color? = null
            var bg: Color? = null

            val segment = StringBuilder()

            fun flushSegment() {
                if (segment.isEmpty()) return
                val effectiveFg = if (reverse) (bg ?: defaultBg) else (fg ?: defaultFg)
                val effectiveBg = if (reverse) (fg ?: defaultFg) else (bg ?: Color.Unspecified)
                val decorations = buildList {
                    if (underline) add(TextDecoration.Underline)
                    if (strike) add(TextDecoration.LineThrough)
                }
                val decoration = when (decorations.size) {
                    0 -> null
                    1 -> decorations[0]
                    else -> TextDecoration.combine(decorations)
                }

                val hasStyle = bold || italic || decoration != null || mono ||
                    effectiveFg != Color.Unspecified || effectiveBg != Color.Unspecified

                if (hasStyle) {
                    pushStyle(
                        SpanStyle(
                            color = effectiveFg,
                            background = effectiveBg,
                            fontWeight = if (bold) FontWeight.Bold else null,
                            fontStyle = if (italic) FontStyle.Italic else null,
                            textDecoration = decoration,
                            fontFamily = if (mono) FontFamily.Monospace else null,
                        )
                    )
                    append(segment.toString())
                    pop()
                } else {
                    append(segment.toString())
                }
                segment.setLength(0)
            }

            var i = 0
            while (i < raw.length) {
                when (val c = raw[i]) {
                    CTRL_BOLD -> {
                        flushSegment()
                        bold = !bold
                        i++
                    }
                    CTRL_ITALIC -> {
                        flushSegment()
                        italic = !italic
                        i++
                    }
                    CTRL_UNDERLINE -> {
                        flushSegment()
                        underline = !underline
                        i++
                    }
                    CTRL_STRIKE -> {
                        flushSegment()
                        strike = !strike
                        i++
                    }
                    CTRL_MONO -> {
                        flushSegment()
                        mono = !mono
                        i++
                    }
                    CTRL_REVERSE -> {
                        flushSegment()
                        reverse = !reverse
                        i++
                    }
                    CTRL_RESET -> {
                        flushSegment()
                        bold = false
                        italic = false
                        underline = false
                        strike = false
                        mono = false
                        reverse = false
                        fg = null
                        bg = null
                        i++
                    }
                    CTRL_COLOR -> {
                        flushSegment()
                        i++
                        val fgDigits = readUpToTwoDigits(raw, i)
                        if (fgDigits == null) {
                            // Bare Ctrl+K resets colors
                            fg = null
                            bg = null
                        } else {
                            i += fgDigits.length
                            val fgCode = fgDigits.toInt()
                            fg = if (fgCode == 99) null else MircPalettes.colorForCode(fgCode)
                            if (i < raw.length && raw[i] == ',') {
                                val bgDigits = readUpToTwoDigits(raw, i + 1)
                                if (bgDigits != null) {
                                    i += 1 + bgDigits.length
                                    val bgCode = bgDigits.toInt()
                                    bg = if (bgCode == 99) null else MircPalettes.colorForCode(bgCode)
                                }
                            }
                        }
                    }
                    CTRL_HEX -> {
                        flushSegment()
                        i++
                        val fgHex = readHex6(raw, i)
                        if (fgHex == null) {
                            fg = null
                            bg = null
                        } else {
                            i += 6
                            fg = parseHexColor(fgHex)
                            if (i < raw.length && raw[i] == ',') {
                                val bgHex = readHex6(raw, i + 1)
                                if (bgHex != null) {
                                    i += 7
                                    bg = parseHexColor(bgHex)
                                }
                            }
                        }
                    }
                    else -> {
                        segment.append(c)
                        i++
                    }
                }
            }
            flushSegment()
        }
    }

    /**
     * Strips all mIRC control codes (Ctrl+K/Hex/B/I/U/R/O/Mono/Strike) for plain-text logs,
     * FTS search indexing, and defense profanity/flood inspection.
     */
    fun stripFormatting(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            when (val c = raw[i]) {
                CTRL_BOLD, CTRL_ITALIC, CTRL_UNDERLINE, CTRL_STRIKE, CTRL_MONO, CTRL_REVERSE, CTRL_RESET -> i++
                CTRL_COLOR -> {
                    i++
                    val fg = readUpToTwoDigits(raw, i)
                    if (fg != null) {
                        i += fg.length
                        if (i < raw.length && raw[i] == ',') {
                            val bg = readUpToTwoDigits(raw, i + 1)
                            if (bg != null) i += 1 + bg.length
                        }
                    }
                }
                CTRL_HEX -> {
                    i++
                    val fg = readHex6(raw, i)
                    if (fg != null) {
                        i += 6
                        if (i < raw.length && raw[i] == ',') {
                            val bg = readHex6(raw, i + 1)
                            if (bg != null) i += 7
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

    private fun readUpToTwoDigits(s: String, start: Int): String? {
        if (start >= s.length || !s[start].isDigit()) return null
        return if (start + 1 < s.length && s[start + 1].isDigit()) {
            s.substring(start, start + 2)
        } else {
            s.substring(start, start + 1)
        }
    }

    private fun readHex6(s: String, start: Int): String? {
        if (start + 6 > s.length) return null
        val sub = s.substring(start, start + 6)
        return if (sub.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) sub else null
    }

    private fun parseHexColor(hex6: String): Color {
        val rgb = hex6.toLong(16)
        return Color(0xFF000000L or rgb)
    }
}

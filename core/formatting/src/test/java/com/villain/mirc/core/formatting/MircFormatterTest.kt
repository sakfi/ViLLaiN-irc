package com.villain.mirc.core.formatting

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MircFormatterTest {

    @Test
    fun parsesColorsBoldUnderlineAndReset() {
        val input = "\u000304,01ALERT\u000F \u0002Bold\u0002 \u001FUnder\u001F \u001DItal\u001D"
        val formatted = MircFormatter.format(input)

        assertEquals("ALERT Bold Under Ital", formatted.text)
        val alertSpan = formatted.spanStyles.first { it.start == 0 && it.end == 5 }.item
        assertEquals(Color(0xFFFF0000), alertSpan.color)
        assertEquals(Color(0xFF000000), alertSpan.background)

        val boldSpan = formatted.spanStyles.first { it.start == 6 && it.end == 10 }.item
        assertEquals(FontWeight.Bold, boldSpan.fontWeight)

        val underSpan = formatted.spanStyles.first { it.start == 11 && it.end == 16 }.item
        assertEquals(TextDecoration.Underline, underSpan.textDecoration)

        val italSpan = formatted.spanStyles.first { it.start == 17 && it.end == 21 }.item
        assertEquals(FontStyle.Italic, italSpan.fontStyle)
    }

    @Test
    fun parsesHexRgbAndReverseVideo() {
        val input = "\u000400E5FF,112233Cyan\u0016Swapped"
        val formatted = MircFormatter.format(input)

        assertEquals("CyanSwapped", formatted.text)
        val cyanSpan = formatted.spanStyles.first { it.start == 0 && it.end == 4 }.item
        assertEquals(Color(0xFF00E5FF), cyanSpan.color)
        assertEquals(Color(0xFF112233), cyanSpan.background)

        val swappedSpan = formatted.spanStyles.first { it.start == 4 && it.end == 11 }.item
        assertEquals(Color(0xFF112233), swappedSpan.color)
        assertEquals(Color(0xFF00E5FF), swappedSpan.background)
    }

    @Test
    fun stripFormattingRemovesAllControlCodes() {
        val raw = "\u000314,01◘\u000311,01■\u000314,01◘ \u0002\u000304BANNED:\u000F \u0004AABBCCAccess Denied"
        assertEquals("◘■◘ BANNED: Access Denied", MircFormatter.stripFormatting(raw))
        assertTrue(MircPalettes.Full99.size == 99)
    }

    @Test
    fun reverseVideoUsesThemeDefaultsAndResetsCleanly() {
        val oledFg = Color(0xFFD2D2D2)
        val oledBg = Color(0xFF000000)
        val input = "\u0016Inverted\u000FNormal\u000352Extended\u000399Default\u0011Mono\u001EStrike"
        val formatted = MircFormatter.format(input, defaultFg = oledFg, defaultBg = oledBg)

        assertEquals("InvertedNormalExtendedDefaultMonoStrike", formatted.text)
        val invertedSpan = formatted.spanStyles.first { it.start == 0 && it.end == 8 }.item
        assertEquals(oledBg, invertedSpan.color)
        assertEquals(oledFg, invertedSpan.background)

        val extendedSpan = formatted.spanStyles.first { it.start == 14 && it.end == 22 }.item
        assertEquals(MircPalettes.Full99[52], extendedSpan.color)

        val defaultSpan = formatted.spanStyles.first { it.start == 22 && it.end == 29 }.item
        assertEquals(oledFg, defaultSpan.color)
    }
}

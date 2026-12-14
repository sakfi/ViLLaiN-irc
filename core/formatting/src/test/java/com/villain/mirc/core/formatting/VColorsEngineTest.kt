package com.villain.mirc.core.formatting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VColorsEngineTest {

    @Test
    fun presetCatalogHasExactExpectedCounts() {
        assertEquals(6, VColorsPresets.transformers.size)
        assertEquals(85, VColorsPresets.staticPresets.size)
        assertEquals(91, VColorsPresets.allPresets.size)

        assertEquals(6, VColorsPresets.byCategory(VColorsPresetCategory.TRANSFORMER).size)
        assertEquals(12, VColorsPresets.byCategory(VColorsPresetCategory.KOOL).size)
        assertEquals(5, VColorsPresets.byCategory(VColorsPresetCategory.KOOL_COLORS).size)
        assertEquals(5, VColorsPresets.byCategory(VColorsPresetCategory.STAR).size)
        assertEquals(16, VColorsPresets.byCategory(VColorsPresetCategory.COLORZ).size)
        assertEquals(47, VColorsPresets.byCategory(VColorsPresetCategory.DESIGN).size)

        // All IDs unique and col.13 (Design-13) included
        assertEquals(91, VColorsPresets.allPresets.map { it.id }.toSet().size)
        assertNotNull(VColorsPresets.byId("design_13"))
    }

    @Test
    fun droppedPersonalAndSpamPresetsAreStrictlyExcluded() {
        val forbiddenFragments = listOf(
            "cheat", "saku", "candy_shop", "my.one", "my_one", "arif", "sakib",
        )
        val forbiddenExact = setOf("colorz.1", "colorz.2", "colorz_1", "colorz_2")
        for (preset in VColorsPresets.allPresets) {
            val idLower = preset.id.lowercase()
            val nameLower = preset.displayName.lowercase()
            assertFalse("Forbidden exact id: ${preset.id}", idLower in forbiddenExact)
            assertFalse("Forbidden exact displayName: ${preset.displayName}", nameLower in forbiddenExact)
            for (bad in forbiddenFragments) {
                assertFalse("Forbidden id matched '$bad': ${preset.id}", idLower.contains(bad))
                assertFalse("Forbidden displayName matched '$bad': ${preset.displayName}", nameLower.contains(bad))
            }
            if (preset is VColorsPreset.StaticFrame) {
                val stripped = MircFormatter.stripFormatting(preset.prefix + preset.suffix).lowercase()
                assertFalse("Personal nick leaked in ${preset.id}: $stripped", stripped.contains("sakib"))
                assertFalse("Personal nick leaked in ${preset.id}: $stripped", stripped.contains("arif"))
                assertFalse("Personal nick leaked in ${preset.id}: $stripped", stripped.contains("candy_shop"))
            }
        }
    }

    @Test
    fun emotionCatalogHasExactCountsAndDeduplicatesBbsAndCapsK0() {
        assertEquals(34, VColorsEmotions.classicEntries.size)
        assertEquals(46, VColorsEmotions.bdchatEntries.size)
        assertEquals(80, VColorsEmotions.allEntries.size)

        // Unique lowercase triggers
        assertEquals(80, VColorsEmotions.allEntries.map { it.trigger.lowercase() }.toSet().size)
        assertEquals(1, VColorsEmotions.allEntries.count { it.trigger.equals("bbs", ignoreCase = true) })

        val k0 = VColorsEmotions.lookup("k0", classicEnabled = true, bdchatEnabled = true)
        assertNotNull(k0)
        assertTrue(k0!!.contains(":)"))
        assertTrue("k0 expansion must be safely capped, was ${k0.length}", k0.toByteArray(Charsets.UTF_8).size <= 64)
    }

    @Test
    fun emotionExpanderMatchesWholeTokensAndRespectsPacks() {
        // Classic pack enabled, BDCHAT disabled
        val classicOnly = VColorsEngine.expandEmotions(
            text = "hi welcome brb joss",
            classicEnabled = true,
            bdchatEnabled = false,
        )
        assertTrue("Expected classic 'brb' to expand", classicOnly.contains(MircFormatter.CTRL_COLOR))
        assertTrue("Whole-token 'welcome' must remain untouched", classicOnly.contains("welcome"))
        assertTrue("Disabled BDCHAT token 'joss' must remain literal", classicOnly.endsWith("joss"))

        // BDCHAT pack enabled, Classic disabled
        val bdchatOnly = VColorsEngine.expandEmotions(
            text = "brb joss okay",
            classicEnabled = false,
            bdchatEnabled = true,
        )
        assertTrue("Disabled classic token 'brb' must remain literal", bdchatOnly.startsWith("brb "))
        assertTrue("Expected BDCHAT 'joss' to expand", bdchatOnly.contains(MircFormatter.CTRL_COLOR))
        assertTrue("Substring 'okay' must not be mangled by 'ok'", bdchatOnly.endsWith("okay"))

        // Custom shortcut override
        val custom = VColorsEngine.expandEmotions(
            text = "gg team",
            classicEnabled = false,
            bdchatEnabled = false,
            customShortcuts = mapOf("gg" to "\u0002\u000309GOOD GAME\u000F"),
        )
        assertEquals("\u0002\u000309GOOD GAME\u000F team", custom)
    }

    @Test
    fun channelNickAutoWrapperMatchesCaseInsensitivelyWithOptionalRankAndSkipsPm() {
        val members = mapOf(
            "VillainBot" to "@",
            "BDUser" to "+",
            "QuietUser" to "",
        )
        val wrappedWithRank = VColorsEngine.wrapChannelNicks(
            text = "Hey villainbot, welcome bduser and quietuser!",
            bufferName = "#bangladesh",
            channelNicks = members,
            nickPrefix = "[",
            nickSuffix = "]",
            includeRankPrefix = true,
        )
        assertEquals("Hey [@VillainBot], welcome [+BDUser] and [QuietUser]!", wrappedWithRank)

        val wrappedNoRank = VColorsEngine.wrapChannelNicks(
            text = "Hey villainbot and bduser",
            bufferName = "#bangladesh",
            channelNicks = members,
            nickPrefix = "<",
            nickSuffix = ">",
            includeRankPrefix = false,
        )
        assertEquals("Hey <VillainBot> and <BDUser>", wrappedNoRank)

        // PM buffer (no leading '#') must NOT wrap nicks
        val pmUnchanged = VColorsEngine.wrapChannelNicks(
            text = "Hey villainbot",
            bufferName = "VillainBot",
            channelNicks = members,
            nickPrefix = "[",
            nickSuffix = "]",
            includeRankPrefix = true,
        )
        assertEquals("Hey villainbot", pmUnchanged)
    }

    @Test
    fun normalColorModeFormatsColorsAttributesAndWrapper() {
        val cfg = VColorsConfig(
            enabled = true,
            mode = VColorsMode.NORMAL,
            fg = 4,
            bg = 1,
            bold = true,
            underline = true,
            italic = true,
            textPrefix = "» ",
            textSuffix = " «",
        )
        val out = VColorsEngine.formatOutgoing("hello", "#bangladesh", cfg)
        assertTrue(out.contains("\u000304,01"))
        assertTrue(out.contains(MircFormatter.CTRL_BOLD))
        assertTrue(out.contains(MircFormatter.CTRL_UNDERLINE))
        assertTrue(out.contains(MircFormatter.CTRL_ITALIC))
        assertEquals("» hello «", MircFormatter.stripFormatting(out))
    }

    @Test
    fun allSixTransformersProduceExpectedStyledOutput() {
        val sample = "Hello IRC"

        val block = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_block", fg = 4),
        )
        assertTrue(block.contains("[H]") && block.contains("[C]"))
        assertTrue(block.contains(MircFormatter.CTRL_COLOR))

        val randCol = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_randcol"),
        )
        assertTrue(randCol.contains(MircFormatter.CTRL_COLOR))
        assertEquals(sample, MircFormatter.stripFormatting(randCol).replace('\u00A0', ' '))

        // Random-Color bypasses when > 232 chars (original randcol rule)
        val longText = "a".repeat(240)
        val longRand = VColorsEngine.transformRandomColor(longText)
        assertEquals(longText, longRand)

        val ascii = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_ascii"),
        )
        assertNotEquals(sample, MircFormatter.stripFormatting(ascii))

        val confusion = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_confusion"),
        )
        assertTrue(confusion.contains(MircFormatter.CTRL_COLOR) || confusion.contains(MircFormatter.CTRL_UNDERLINE) || confusion.contains(MircFormatter.CTRL_BOLD))

        val bw = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_bw"),
        )
        assertTrue(bw.contains(MircFormatter.CTRL_COLOR))
        assertTrue(MircFormatter.stripFormatting(bw).replace('\u00A0', ' ').contains(sample))

        val matrixClassic = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(
                enabled = true,
                mode = VColorsMode.DESIGN,
                selectedPresetId = "tx_matrix",
                matrixOledVariant = false,
            ),
        )
        val matrixOled = VColorsEngine.formatPreview(
            sample,
            VColorsConfig(
                enabled = true,
                mode = VColorsMode.DESIGN,
                selectedPresetId = "tx_matrix",
                matrixOledVariant = true,
            ),
        )
        assertNotEquals(matrixClassic, matrixOled)
        assertTrue("Matrix-OLED should use 09/03 on 01", matrixOled.contains("\u000309,01") || matrixOled.contains("\u000303,01"))
    }

    @Test
    fun commandsBangTriggersStatusWindowAndDisabledStateAreBypassed() {
        val activeDesign = VColorsConfig(
            enabled = true,
            mode = VColorsMode.DESIGN,
            selectedPresetId = "kool_1",
            emotionsClassicEnabled = true,
            emotionsBdchatEnabled = true,
            nickWrapEnabled = true,
        )
        val members = mapOf("VillainBot" to "@")

        assertEquals("/join #bangladesh", VColorsEngine.formatOutgoing("/join #bangladesh", "#bangladesh", activeDesign, members))
        assertEquals("/me waves at VillainBot", VColorsEngine.formatOutgoing("/me waves at VillainBot", "#bangladesh", activeDesign, members))
        assertEquals("!seen VillainBot", VColorsEngine.formatOutgoing("!seen VillainBot", "#bangladesh", activeDesign, members))
        assertEquals("brb VillainBot", VColorsEngine.formatOutgoing("brb VillainBot", "", activeDesign, members))
        assertEquals("brb VillainBot", VColorsEngine.formatOutgoing("brb VillainBot", "#bangladesh", activeDesign.copy(enabled = false), members))
    }

    @Test
    fun longMessageWithHeavyFrameFallsBackWithin400ByteIrcLimit() {
        val cfg = VColorsConfig(
            enabled = true,
            mode = VColorsMode.DESIGN,
            selectedPresetId = "koolcolors_3", // heaviest static frame (~242 bytes)
            fg = 11,
        )
        val longMsg = "This is a deliberately long IRC message that together with a heavy decorative frame will exceed four hundred UTF-8 bytes cleanly and trigger fallback protection."
        val out = VColorsEngine.formatOutgoing(longMsg, "#bangladesh", cfg)
        assertTrue(
            "Outgoing message must stay within 400 UTF-8 bytes when possible, was ${out.toByteArray(Charsets.UTF_8).size}",
            out.toByteArray(Charsets.UTF_8).size <= VColorsEngine.MAX_SAFE_IRC_BYTES,
        )
        assertTrue(MircFormatter.stripFormatting(out).contains(longMsg))
    }

    @Test
    fun all85StaticFramesRenderCleanlyThroughMircFormatter() {
        for (preset in VColorsPresets.staticPresets) {
            val rendered = VColorsEngine.applyStaticFrame(preset, "Test123")
            assertTrue("Preset ${preset.id} must embed message text", MircFormatter.stripFormatting(rendered).contains("Test123"))
            val annotated = MircFormatter.format(rendered)
            assertTrue("Preset ${preset.id} must produce non-empty AnnotatedString", annotated.text.isNotEmpty())
        }
    }
}

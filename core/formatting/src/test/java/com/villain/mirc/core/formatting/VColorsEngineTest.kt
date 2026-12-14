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

    @Test
    fun all85StaticFramesAreNormalizedWithoutMidLineResetsBareColorOrTrailingOverhang() {
        val bareColorRegex = Regex("\u0003(?!\\d)")
        val singleDigitFgRegex = Regex("\u0003\\d(?!\\d)")
        val singleDigitBgRegex = Regex("\u0003\\d\\d,\\d(?!\\d)")

        for (preset in VColorsPresets.staticPresets) {
            assertFalse(
                "Prefix of ${preset.id} must not contain CTRL_RESET (0x0F)",
                preset.prefix.contains(MircFormatter.CTRL_RESET),
            )
            assertFalse(
                "Prefix of ${preset.id} must not contain bare CTRL_COLOR (0x03)",
                bareColorRegex.containsMatchIn(preset.prefix),
            )
            assertFalse(
                "Prefix of ${preset.id} must use 2-digit FG codes",
                singleDigitFgRegex.containsMatchIn(preset.prefix),
            )
            assertFalse(
                "Prefix of ${preset.id} must use 2-digit BG codes",
                singleDigitBgRegex.containsMatchIn(preset.prefix),
            )

            assertTrue(
                "Suffix of ${preset.id} must end cleanly with CTRL_RESET (0x0F)",
                preset.suffix.endsWith(MircFormatter.CTRL_RESET),
            )
            val resetIndex = preset.suffix.indexOf(MircFormatter.CTRL_RESET)
            assertEquals(
                "Suffix of ${preset.id} must contain CTRL_RESET only as final character",
                preset.suffix.lastIndex,
                resetIndex,
            )
            assertFalse(
                "Suffix of ${preset.id} must not contain bare CTRL_COLOR (0x03)",
                bareColorRegex.containsMatchIn(preset.suffix),
            )
            assertFalse(
                "Suffix of ${preset.id} must use 2-digit FG codes",
                singleDigitFgRegex.containsMatchIn(preset.suffix),
            )
            assertFalse(
                "Suffix of ${preset.id} must use 2-digit BG codes",
                singleDigitBgRegex.containsMatchIn(preset.suffix),
            )
            val strippedSuffix = MircFormatter.stripFormatting(preset.suffix)
            assertFalse(
                "Suffix of ${preset.id} must not have trailing whitespace overhang: '$strippedSuffix'",
                strippedSuffix.endsWith(" ") || strippedSuffix.endsWith("\u00A0"),
            )
            if (preset.innerBg != null) {
                val parsedPrefix = parseMircBackgroundStates(preset.prefix)
                assertTrue(
                    "Prefix of ${preset.id} (innerBg=${preset.innerBg}) has uncolored bg==null chars: ${parsedPrefix.filter { it.second == null }}",
                    parsedPrefix.none { it.second == null },
                )
                val parsedSuffix = parseMircBackgroundStates(preset.suffix.removeSuffix("\u000F"))
                assertTrue(
                    "Suffix of ${preset.id} (innerBg=${preset.innerBg}) has uncolored bg==null chars: ${parsedSuffix.filter { it.second == null }}",
                    parsedSuffix.none { it.second == null },
                )
            }
        }
    }

    @Test
    fun all80EmotionsAreNormalizedBalancedAndFreeOfResetsOrTrailingWhitespace() {
        val bareColorRegex = Regex("\u0003(?!\\d)")
        val singleDigitFgRegex = Regex("\u0003\\d(?!\\d)")
        val singleDigitBgRegex = Regex("\u0003\\d\\d,\\d(?!\\d)")

        for (entry in VColorsEmotions.allEntries) {
            val exp = entry.expansion
            assertFalse("Emotion '${entry.trigger}' must not contain 0x0F reset", exp.contains(MircFormatter.CTRL_RESET))
            assertFalse("Emotion '${entry.trigger}' must not contain bare 0x03", bareColorRegex.containsMatchIn(exp))
            assertFalse("Emotion '${entry.trigger}' must use 2-digit FG", singleDigitFgRegex.containsMatchIn(exp))
            assertFalse("Emotion '${entry.trigger}' must use 2-digit BG", singleDigitBgRegex.containsMatchIn(exp))
            val stripped = MircFormatter.stripFormatting(exp)
            assertEquals(
                "Emotion '${entry.trigger}' must not have leading/trailing whitespace padding",
                stripped.trim(),
                stripped,
            )
            assertEquals(
                "Emotion '${entry.trigger}' must have balanced CTRL_BOLD toggles",
                0,
                exp.count { it == MircFormatter.CTRL_BOLD } % 2,
            )
            assertEquals(
                "Emotion '${entry.trigger}' must have balanced CTRL_UNDERLINE toggles",
                0,
                exp.count { it == MircFormatter.CTRL_UNDERLINE } % 2,
            )
        }
    }

    @Test
    fun all91PresetsAndTransformersPassCrossClientInvariantsWithWrappedNickAndEmotion() {
        val channelNicks = mapOf("ViLLaiN" to "@")
        val sample = "hello @ViLLaiN lol test"

        // All 91 catalog presets (6 transformers + 85 static frames) with default fg = 99 (unset)
        for (preset in VColorsPresets.allPresets) {
            val cfg = VColorsConfig(
                enabled = true,
                mode = VColorsMode.DESIGN,
                selectedPresetId = preset.id,
                fg = 99,
                bg = null,
                nickWrapEnabled = true,
                nickIncludeRank = true,
                emotionsClassicEnabled = true,
                emotionsBdchatEnabled = true,
            )
            val out = VColorsEngine.formatOutgoing(sample, "#bangladesh", cfg, channelNicks)
            assertCrossClientInvariants("preset:${preset.id}", out)
            val stripped = MircFormatter.stripFormatting(out).replace('\u00A0', ' ')
            assertTrue("preset:${preset.id} lost wrapped nick in '$stripped'", stripped.contains("@ViLLaiN"))
            assertTrue("preset:${preset.id} lost trailing text in '$stripped'", stripped.contains("test") || preset.id == "tx_block" || preset.id == "tx_confusion")
            assertTrue("preset:${preset.id} failed MircFormatter.format", MircFormatter.format(out).text.isNotEmpty())
        }

        // Matrix-OLED variant
        val oledOut = VColorsEngine.formatOutgoing(
            sample,
            "#bangladesh",
            VColorsConfig(
                enabled = true,
                mode = VColorsMode.DESIGN,
                selectedPresetId = "tx_matrix",
                matrixOledVariant = true,
                nickWrapEnabled = true,
                emotionsClassicEnabled = true,
                emotionsBdchatEnabled = true,
            ),
            channelNicks,
        )
        assertCrossClientInvariants("preset:tx_matrix_oled", oledOut)
        assertTrue(oledOut.contains("\u000309,01"))

        // Normal Mode variants (unset fg, colored fg+bg, bold+ul+italic+wrapper)
        val normalConfigs = listOf(
            "normal_default" to VColorsConfig(
                enabled = true,
                mode = VColorsMode.NORMAL,
                fg = 99,
                bg = null,
                nickWrapEnabled = true,
                emotionsClassicEnabled = true,
            ),
            "normal_dark_bg" to VColorsConfig(
                enabled = true,
                mode = VColorsMode.NORMAL,
                fg = 11,
                bg = 1,
                bold = true,
                underline = true,
                italic = true,
                textPrefix = "\u000304» ",
                textSuffix = " \u000304«",
                nickWrapEnabled = true,
                emotionsClassicEnabled = true,
            ),
        )
        for ((label, cfg) in normalConfigs) {
            val out = VColorsEngine.formatOutgoing(sample, "#bangladesh", cfg, channelNicks)
            assertCrossClientInvariants(label, out)
        }
    }

    @Test
    fun exhaustive92ConfigSweepWithDefaultNickWrapperAndMultipleEmotions() {
        assertEquals("\u000314[\u000304", VColorsConfig.DEFAULT_NICK_PREFIX)
        assertEquals("\u000314]", VColorsConfig.DEFAULT_NICK_SUFFIX)

        val channelNicks = mapOf(
            "ViLLaiN" to "@",
            "Elayna" to "",
        )
        val compactSample = "hello @ViLLaiN lol test"
        val richSample = "hello @ViLLaiN Elayna lol wc joss hhmg test"

        data class SweepEntry(
            val label: String,
            val config: VColorsConfig,
            val requiresContinuousBg: Boolean,
            val expectedDarkInnerBg: Int? = null,
            val innerFg: Int? = null,
        )

        val configs = buildList {
            // 1. All 91 presets (6 transformers + 85 static frames)
            for (preset in VColorsPresets.allPresets) {
                val hasBg = when (preset) {
                    is VColorsPreset.StaticFrame -> preset.innerBg != null
                    is VColorsPreset.Transformer -> preset.transformerId == VColorsTransformerId.BLACK_WHITE ||
                        preset.transformerId == VColorsTransformerId.MATRIX
                }
                val darkBg = when (preset) {
                    is VColorsPreset.StaticFrame -> preset.innerBg?.takeIf { it != 0 }
                    is VColorsPreset.Transformer -> if (preset.transformerId == VColorsTransformerId.BLACK_WHITE) 1 else null
                }
                val frameFg = (preset as? VColorsPreset.StaticFrame)?.innerFg
                add(
                    SweepEntry(
                        label = "preset:${preset.id}",
                        config = VColorsConfig(
                            enabled = true,
                            mode = VColorsMode.DESIGN,
                            selectedPresetId = preset.id,
                            fg = 99,
                            bg = null,
                            nickWrapEnabled = true,
                            nickIncludeRank = true,
                            nickPrefix = VColorsConfig.DEFAULT_NICK_PREFIX,
                            nickSuffix = VColorsConfig.DEFAULT_NICK_SUFFIX,
                            emotionsClassicEnabled = true,
                            emotionsBdchatEnabled = true,
                        ),
                        requiresContinuousBg = hasBg,
                        expectedDarkInnerBg = darkBg,
                        innerFg = frameFg,
                    )
                )
            }
            // 2. Normal mode (92nd configuration)
            add(
                SweepEntry(
                    label = "mode:normal",
                    config = VColorsConfig(
                        enabled = true,
                        mode = VColorsMode.NORMAL,
                        fg = 11,
                        bg = 1,
                        nickWrapEnabled = true,
                        nickIncludeRank = true,
                        nickPrefix = VColorsConfig.DEFAULT_NICK_PREFIX,
                        nickSuffix = VColorsConfig.DEFAULT_NICK_SUFFIX,
                        emotionsClassicEnabled = true,
                        emotionsBdchatEnabled = true,
                    ),
                    requiresContinuousBg = true,
                    expectedDarkInnerBg = 1,
                    innerFg = 11,
                )
            )
            // 3. Matrix-OLED variant (bonus 93rd configuration)
            add(
                SweepEntry(
                    label = "preset:tx_matrix_oled",
                    config = VColorsConfig(
                        enabled = true,
                        mode = VColorsMode.DESIGN,
                        selectedPresetId = "tx_matrix",
                        matrixOledVariant = true,
                        nickWrapEnabled = true,
                        nickIncludeRank = true,
                        nickPrefix = VColorsConfig.DEFAULT_NICK_PREFIX,
                        nickSuffix = VColorsConfig.DEFAULT_NICK_SUFFIX,
                        emotionsClassicEnabled = true,
                        emotionsBdchatEnabled = true,
                    ),
                    requiresContinuousBg = true,
                    expectedDarkInnerBg = 1,
                    innerFg = 9,
                )
            )
        }
        assertEquals(93, configs.size)

        for (entry in configs) {
            // (A) Outgoing path with compact sample (fits within 400-byte limit for every frame)
            val compactOut = VColorsEngine.formatOutgoing(compactSample, "#bangladesh", entry.config, channelNicks)
            assertSweepOutput(
                label = "${entry.label}[compact]",
                out = compactOut,
                expectedNicks = listOf("@ViLLaiN"),
                requiresContinuousBg = entry.requiresContinuousBg,
                expectedDarkInnerBg = entry.expectedDarkInnerBg,
                innerFg = entry.innerFg,
            )

            // (B) Preview path with BOTH nicks + 4 emotions (no 400-byte truncation -> validates full frame continuity)
            val richPreview = VColorsEngine.formatPreview(richSample, entry.config, "#bangladesh", channelNicks)
            assertSweepOutput(
                label = "${entry.label}[rich-preview]",
                out = richPreview,
                expectedNicks = listOf("@ViLLaiN", "Elayna"),
                requiresContinuousBg = entry.requiresContinuousBg,
                expectedDarkInnerBg = entry.expectedDarkInnerBg,
                innerFg = entry.innerFg,
            )

            // (C) Outgoing path with rich sample (validates zero literal digits & clean invariants even under 400-byte fallback)
            val richOutgoing = VColorsEngine.formatOutgoing(richSample, "#bangladesh", entry.config, channelNicks)
            assertSweepOutput(
                label = "${entry.label}[rich-outgoing]",
                out = richOutgoing,
                expectedNicks = listOf("@ViLLaiN", "Elayna"),
                requiresContinuousBg = false, // 400-byte fallback may legitimately drop heavy frame
                expectedDarkInnerBg = null,
                innerFg = entry.innerFg,
            )
        }
    }

    @Test
    fun strippedNickWrappersAndEditableMircTokensAreRepairedAndPreserved() {
        assertEquals("\u000314[\u000304", VColorsEngine.repairStrippedColorWrapper("14[04"))
        assertEquals("\u000314]", VColorsEngine.repairStrippedColorWrapper("14]"))
        assertEquals("\u000311\u00AB\u000300", VColorsEngine.repairStrippedColorWrapper("11\u00AB00"))
        assertEquals("\u000311\u00BB", VColorsEngine.repairStrippedColorWrapper("11\u00BB"))
        assertEquals("\u000304(\u000315", VColorsEngine.repairStrippedColorWrapper("04(15"))
        assertEquals("\u000304)", VColorsEngine.repairStrippedColorWrapper("04)"))
        assertEquals("\u000314[\u000304", VColorsEngine.repairStrippedColorWrapper("\u0002\u000314[\u000304"))
        assertEquals("\u000314]", VColorsEngine.repairStrippedColorWrapper("\u000314]\u000F"))

        // Plain non-color prefixes remain untouched
        assertEquals("» ", VColorsEngine.repairStrippedColorWrapper("» "))
        assertEquals("[", VColorsEngine.repairStrippedColorWrapper("["))

        // Editable ^K/^B/^U token encoding round-trip preserves control bytes
        val samples = listOf(
            "\u000314[\u000304",
            "\u000314]",
            "\u000311\u00AB\u000300",
            "\u000304(\u000315",
            "\u0002\u001F\u000309,01>> ",
        )
        for (raw in samples) {
            val encoded = VColorsEngine.encodeEditableMirc(raw)
            assertFalse("Encoded form must not contain raw control bytes", encoded.any { it.code < 0x20 })
            assertEquals(raw, VColorsEngine.decodeEditableMirc(encoded))
        }

        // End-to-end formatting with corrupted DataStore strings still emits real 0x03 bytes
        val corruptedCfg = VColorsConfig(
            enabled = true,
            mode = VColorsMode.DESIGN,
            selectedPresetId = "tx_matrix",
            matrixOledVariant = true,
            nickWrapEnabled = true,
            nickIncludeRank = true,
            nickPrefix = "14[04",
            nickSuffix = "14]",
            emotionsClassicEnabled = true,
        )
        val out = VColorsEngine.formatOutgoing(
            rawText = "hello @ViLLaiN lol test",
            bufferName = "#bangladesh",
            config = corruptedCfg,
            channelNicks = mapOf("ViLLaiN" to "@"),
        )
        assertTrue("Expected repaired wrapped nick in output", out.contains("\u000314[\u000304@ViLLaiN\u000314]"))
        assertFalse("Must never emit literal 14[04", out.contains("14[04"))
        assertFalse("Must never emit literal 04@ViLLaiN14", out.contains("04@ViLLaiN14"))
        assertCrossClientInvariants("corrupted_wrapper_recovery", out)
    }

    @Test
    fun allSixTransformersEmitValid2DigitColorCodesWhenFgIsUnset() {
        val channelNicks = mapOf("ViLLaiN" to "@")
        val validColorRegex = Regex("\u0003\\d\\d")

        val transformerConfigs = listOf(
            "tx_block" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_block", fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_randcol" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_randcol", fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_ascii" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_ascii", fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_confusion" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_confusion", fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_bw" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_bw", fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_matrix_classic" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_matrix", matrixOledVariant = false, fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
            "tx_matrix_oled" to VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_matrix", matrixOledVariant = true, fg = 99, bg = null, nickWrapEnabled = true, emotionsClassicEnabled = true),
        )

        for ((label, cfg) in transformerConfigs) {
            for (input in listOf("hello @ViLLaiN lol test", "hello world", "123")) {
                val out = VColorsEngine.formatOutgoing(input, "#bangladesh", cfg, channelNicks)
                assertCrossClientInvariants("$label($input)", out)
                assertTrue(
                    "$label($input) must emit valid 2-digit \\u0003 color codes even when fg=99",
                    validColorRegex.containsMatchIn(out),
                )
            }
        }

        // Verify T4 Confusion never leaks CTRL_REVERSE (0x16)
        val confusionOut = VColorsEngine.formatOutgoing(
            "abcdefghijklmnopqrstuvwxyz? 123",
            "#bangladesh",
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_confusion", fg = 99),
        )
        assertEquals(
            "Confusion must not leak unbalanced reverse toggle",
            0,
            confusionOut.count { it == MircFormatter.CTRL_REVERSE } % 2,
        )

        // Verify T5 Black-White & T6 Matrix have zero trailing overhang past closing border
        val bwOut = VColorsEngine.formatOutgoing(
            "hello @ViLLaiN lol test",
            "#bangladesh",
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_bw", nickWrapEnabled = true, emotionsClassicEnabled = true),
            channelNicks,
        )
        assertTrue("Black-White must end cleanly at right '_' + 0x0F", bwOut.endsWith("_\u000F"))
        assertTrue("Black-White must restore 01 BG after wrapped nick/emotion", bwOut.contains("\u000315,01"))

        val matrixOledOut = VColorsEngine.formatOutgoing(
            "hello @ViLLaiN lol test",
            "#bangladesh",
            VColorsConfig(enabled = true, mode = VColorsMode.DESIGN, selectedPresetId = "tx_matrix", matrixOledVariant = true, nickWrapEnabled = true, emotionsClassicEnabled = true),
            channelNicks,
        )
        assertTrue("Matrix-OLED must end cleanly at right ']' + 0x0F", matrixOledOut.endsWith("]\u000F"))
        assertTrue("Matrix-OLED must restore 09,01 after wrapped nick/emotion", matrixOledOut.contains("\u000309,01"))
    }

    @Test
    fun allStaticFramesWithBackgroundRestoreFgBgAfterWrappedNicksAndEmotions() {
        val channelNicks = mapOf("ViLLaiN" to "@")
        val sample = "hello @ViLLaiN lol test"
        val bgFrames = VColorsPresets.staticPresets.filter { it.innerBg != null }
        assertTrue("Expected multiple static frames with innerBg", bgFrames.size >= 25)

        for (preset in bgFrames) {
            val fg = preset.innerFg
            val bg = preset.innerBg
            assertNotNull("Frame ${preset.id} with innerBg=$bg must declare innerFg", fg)
            val expectedRestore = "\u0003${"%02d".format(fg)},${"%02d".format(bg)}"

            for (boldFlag in listOf(false, true)) {
                val cfg = VColorsConfig(
                    enabled = true,
                    mode = VColorsMode.DESIGN,
                    selectedPresetId = preset.id,
                    bold = boldFlag,
                    nickWrapEnabled = true,
                    nickIncludeRank = true,
                    emotionsClassicEnabled = true,
                    emotionsBdchatEnabled = true,
                )
                val out = VColorsEngine.formatOutgoing(sample, "#bangladesh", cfg, channelNicks)
                assertCrossClientInvariants("${preset.id}(bold=$boldFlag)", out)

                // Must restore FG,BG immediately after wrapped @ViLLaiN (which ends with ']')
                val afterNickIndex = out.indexOf("@ViLLaiN")
                assertTrue("${preset.id} missing @ViLLaiN", afterNickIndex >= 0)
                val nickEndBracket = out.indexOf(']', afterNickIndex)
                assertTrue("${preset.id} missing nick closing bracket", nickEndBracket > afterNickIndex)
                val betweenNickAndTest = out.substring(nickEndBracket + 1)
                assertTrue(
                    "Frame ${preset.id} (bold=$boldFlag) must restore $expectedRestore after wrapped nick",
                    betweenNickAndTest.contains(expectedRestore),
                )

                // Must restore FG,BG immediately before trailing " test" (after expanded 'lol' emotion)
                val trailingTestIdx = out.lastIndexOf(" test")
                assertTrue("${preset.id} missing trailing ' test'", trailingTestIdx > nickEndBracket)
                val beforeTrailingTest = out.substring(maxOf(0, trailingTestIdx - 12), trailingTestIdx)
                assertTrue(
                    "Frame ${preset.id} (bold=$boldFlag) must restore $expectedRestore immediately after emotion before ' test', got '$beforeTrailingTest'",
                    beforeTrailingTest.contains(expectedRestore),
                )
            }
        }
    }

    @Test
    fun all80EmotionsCombinedWithWrappedNickPreserveStyleAcrossDarkFramesTransformersAndNormalMode() {
        val channelNicks = mapOf("ViLLaiN" to "@")
        val modes = listOf(
            Triple(
                "design_1",
                VColorsConfig(
                    enabled = true,
                    mode = VColorsMode.DESIGN,
                    selectedPresetId = "design_1",
                    nickWrapEnabled = true,
                    emotionsClassicEnabled = true,
                    emotionsBdchatEnabled = true,
                ),
                "\u000300,01",
            ),
            Triple(
                "tx_bw",
                VColorsConfig(
                    enabled = true,
                    mode = VColorsMode.DESIGN,
                    selectedPresetId = "tx_bw",
                    nickWrapEnabled = true,
                    emotionsClassicEnabled = true,
                    emotionsBdchatEnabled = true,
                ),
                "\u000315,01",
            ),
            Triple(
                "tx_matrix_oled",
                VColorsConfig(
                    enabled = true,
                    mode = VColorsMode.DESIGN,
                    selectedPresetId = "tx_matrix",
                    matrixOledVariant = true,
                    nickWrapEnabled = true,
                    emotionsClassicEnabled = true,
                    emotionsBdchatEnabled = true,
                ),
                "\u000309,01",
            ),
            Triple(
                "normal_11_01",
                VColorsConfig(
                    enabled = true,
                    mode = VColorsMode.NORMAL,
                    fg = 11,
                    bg = 1,
                    nickWrapEnabled = true,
                    emotionsClassicEnabled = true,
                    emotionsBdchatEnabled = true,
                ),
                "\u000311,01",
            ),
        )

        for ((modeLabel, cfg, expectedRestore) in modes) {
            for (entry in VColorsEmotions.allEntries) {
                val input = "hello @ViLLaiN ${entry.trigger} test"
                val out = VColorsEngine.formatOutgoing(input, "#bangladesh", cfg, channelNicks)
                assertCrossClientInvariants("$modeLabel+${entry.trigger}", out)
                assertTrue(
                    "$modeLabel+${entry.trigger} must restore $expectedRestore after emotion/nick",
                    out.contains(expectedRestore),
                )
            }
        }
    }

    private fun assertSweepOutput(
        label: String,
        out: String,
        expectedNicks: List<String>,
        requiresContinuousBg: Boolean,
        expectedDarkInnerBg: Int?,
        innerFg: Int?,
    ) {
        assertCrossClientInvariants(label, out)
        val strippedBeforeReset = MircFormatter.stripFormatting(out.removeSuffix("\u000F"))
        assertFalse(
            "$label must have zero trailing spaces before 0x0F: '$strippedBeforeReset'",
            strippedBeforeReset.endsWith(" ") || strippedBeforeReset.endsWith("\u00A0"),
        )
        val parsedFull = parseMircColorStates(out.removeSuffix("\u000F"))
        val plainText = parsedFull.map { it.first }.joinToString("")

        for (nick in expectedNicks) {
            val wrappedPlain = "[$nick]"
            val idx = plainText.indexOf(wrappedPlain)
            assertTrue("$label missing wrapped nick '$wrappedPlain' in '$plainText'", idx >= 0)
            // Verify stateful rendered colors: '[' is FG=14, nick chars are FG=04, ']' is FG=14
            assertEquals("$label '[' must render in FG=14", 14, parsedFull[idx].second)
            for (offset in 1..nick.length) {
                assertEquals(
                    "$label nick char '${nick[offset - 1]}' must render in FG=04",
                    4,
                    parsedFull[idx + offset].second,
                )
            }
            assertEquals("$label ']' must render in FG=14", 14, parsedFull[idx + nick.length + 1].second)

            // Verify real 0x03 control bytes in wire string (leading \u000314 is present whenever FG wasn't already 14)
            assertTrue(
                "$label must emit real 0x03 bytes for wrapped nick '$nick', got: $out",
                out.contains("\u000304$nick\u000314]"),
            )
            if (innerFg != 14) {
                assertTrue(
                    "$label (innerFg=$innerFg) must emit full '\\u000314[\\u000304$nick\\u000314]', got: $out",
                    out.contains("\u000314[\u000304$nick\u000314]"),
                )
            }
        }
        assertFalse("$label leaked literal '14[04'", out.contains("14[04"))
        assertFalse("$label leaked literal '04@ViLLaiN14'", out.contains("04@ViLLaiN14"))
        assertFalse("$label leaked literal '04Elayna14'", out.contains("04Elayna14"))

        if (requiresContinuousBg) {
            val nullBgSpaces = parsedFull.filter { (ch, _, bg) -> (ch == ' ' || ch == '\u00A0') && bg == null }
            assertTrue(
                "$label dropped background color on whitespace: $nullBgSpaces",
                nullBgSpaces.isEmpty(),
            )
            val nullBgAny = parsedFull.filter { (_, _, bg) -> bg == null }
            assertTrue(
                "$label has uncolored (bg==null) characters inside backgrounded frame: $nullBgAny",
                nullBgAny.isEmpty(),
            )
            if (expectedDarkInnerBg != null) {
                val whiteBgSpaces = parsedFull.filter { (ch, _, bg) -> (ch == ' ' || ch == '\u00A0') && bg == 0 }
                assertTrue(
                    "$label dropped dark innerBg=$expectedDarkInnerBg to white (bg==0) on whitespace: $whiteBgSpaces",
                    whiteBgSpaces.isEmpty(),
                )
            }
        }
    }

    private fun parseMircBackgroundStates(raw: String): List<Pair<Char, Int?>> =
        parseMircColorStates(raw).map { (ch, _, bg) -> ch to bg }

    private fun parseMircColorStates(raw: String): List<Triple<Char, Int?, Int?>> {
        val result = ArrayList<Triple<Char, Int?, Int?>>(raw.length)
        var fg: Int? = null
        var bg: Int? = null
        var i = 0
        while (i < raw.length) {
            when (val c = raw[i]) {
                MircFormatter.CTRL_COLOR -> {
                    i++
                    if (i < raw.length && raw[i].isDigit()) {
                        val fgStart = i
                        i++
                        if (i < raw.length && raw[i].isDigit()) i++
                        val parsedFg = raw.substring(fgStart, i).toInt()
                        fg = if (parsedFg == 99) null else parsedFg
                        if (i < raw.length && raw[i] == ',' && i + 1 < raw.length && raw[i + 1].isDigit()) {
                            i++
                            val bgStart = i
                            i++
                            if (i < raw.length && raw[i].isDigit()) i++
                            val parsedBg = raw.substring(bgStart, i).toInt()
                            bg = if (parsedBg == 99) null else parsedBg
                        }
                    } else {
                        fg = null
                        bg = null
                    }
                }
                MircFormatter.CTRL_BOLD,
                MircFormatter.CTRL_UNDERLINE,
                MircFormatter.CTRL_ITALIC,
                MircFormatter.CTRL_REVERSE -> i++
                MircFormatter.CTRL_RESET -> {
                    fg = null
                    bg = null
                    i++
                }
                else -> {
                    result.add(Triple(c, fg, bg))
                    i++
                }
            }
        }
        return result
    }

    private fun assertCrossClientInvariants(label: String, out: String) {
        val bareColorRegex = Regex("\u0003(?!\\d)")
        val singleDigitFgRegex = Regex("\u0003\\d(?!\\d)")
        val singleDigitBgRegex = Regex("\u0003\\d\\d,\\d(?!\\d)")

        assertTrue("$label must end cleanly with CTRL_RESET (0x0F)", out.endsWith(MircFormatter.CTRL_RESET))
        val firstReset = out.indexOf(MircFormatter.CTRL_RESET)
        assertEquals(
            "$label must have zero CTRL_RESET (0x0F) before the final character (found at $firstReset of ${out.lastIndex})",
            out.lastIndex,
            firstReset,
        )
        assertFalse(
            "$label must have zero bare CTRL_COLOR (0x03) without digits",
            bareColorRegex.containsMatchIn(out),
        )
        assertFalse(
            "$label must use 2-digit FG codes everywhere",
            singleDigitFgRegex.containsMatchIn(out),
        )
        assertFalse(
            "$label must use 2-digit BG codes everywhere",
            singleDigitBgRegex.containsMatchIn(out),
        )
        assertFalse(
            "$label must have zero trailing whitespace after final 0x0F",
            out.last().isWhitespace(),
        )
    }
}

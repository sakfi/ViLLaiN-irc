package com.villain.mirc.core.formatting

import androidx.compose.runtime.Immutable

enum class VColorsMode(val label: String) {
    NORMAL("Normal"),
    DESIGN("Designs & Effects"),
}

@Immutable
data class VColorsConfig(
    val enabled: Boolean = false,
    val mode: VColorsMode = VColorsMode.NORMAL,
    val selectedPresetId: String = VColorsPresets.DEFAULT_PRESET_ID,
    val fg: Int = 99,
    val bg: Int? = null,
    val bold: Boolean = false,
    val underline: Boolean = false,
    val italic: Boolean = false,
    val textPrefix: String = "",
    val textSuffix: String = "",
    val nickWrapEnabled: Boolean = false,
    val nickIncludeRank: Boolean = true,
    val nickPrefix: String = DEFAULT_NICK_PREFIX,
    val nickSuffix: String = DEFAULT_NICK_SUFFIX,
    val emotionsClassicEnabled: Boolean = false,
    val emotionsBdchatEnabled: Boolean = false,
    val matrixOledVariant: Boolean = false,
    val customShortcuts: Map<String, String> = emptyMap(),
) {
    companion object {
        const val DEFAULT_NICK_PREFIX = "\u000314[\u000304"
        const val DEFAULT_NICK_SUFFIX = "\u000314]"
    }
}

/**
 * Active mIRC text style context used by the global state-tracking color pipeline so that
 * Stage 1 (Nick Wrapper) and Stage 2 (Emotion Expander) fragments never split background bars,
 * leak unclosed toggles, or emit mid-line `\u000F` resets / bare `\u0003` clears.
 */
@Immutable
data class ActiveColorContext(
    val baseFg: Int? = null,
    val baseBg: Int? = null,
    val bold: Boolean = false,
    val underline: Boolean = false,
    val italic: Boolean = false,
) {
    val validFg: Int?
        get() = baseFg?.takeIf { it in 0..98 }

    val validBg: Int?
        get() = baseBg?.takeIf { it in 0..98 }

    val hasFormatting: Boolean
        get() = validFg != null || validBg != null || bold || underline || italic

    /**
     * Explicit 2-digit mIRC color sequence (`\u0003FG,BG`, `\u0003FG`, or `\u000399,BG`).
     */
    fun colorCode(): String {
        val fg = validFg
        val bg = validBg
        return when {
            fg != null && bg != null -> "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)},${"%02d".format(bg)}"
            fg != null -> "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)}"
            bg != null -> "${MircFormatter.CTRL_COLOR}99,${"%02d".format(bg)}"
            else -> ""
        }
    }

    /**
     * Full opening sequence from a neutral mIRC state.
     */
    fun openSequence(): String = buildString {
        append(colorCode())
        if (bold) append(MircFormatter.CTRL_BOLD)
        if (underline) append(MircFormatter.CTRL_UNDERLINE)
        if (italic) append(MircFormatter.CTRL_ITALIC)
    }
}

/**
 * Native Kotlin port of ViLLaiN's mIRC Auto Color Addon (`docs/reference/V-Colors.mrc`),
 * engineered with a global state-tracking mIRC serializer for cross-client fidelity across
 * desktop mIRC, web IRC clients (white backgrounds), and ViLLaiN Irc Android.
 *
 * 3-stage outgoing message pipeline:
 * 1. Channel Nick Auto-Wrapper (`ON *:input:*`)
 * 2. Emotion & BDCHAT Shortcut Expander (`alias emotion`)
 * 3. Normal Color / Algorithmic Transformers (T1-T6) / Static Decorative Frames (`alias col`)
 */
object VColorsEngine {
    const val MAX_SAFE_IRC_BYTES = 400
    const val RANDCOL_MAX_LENGTH = 232
    const val BLOCK_DEFAULT_FG = 12
    const val ASCII_DEFAULT_FG = 2

    private const val BW_FRAME_PREFIX =
        "\u000301,00\u0002\u001F_\u0002\u001F\u000300,01\u0002\u001F\u00AF\u0002\u001F x\u000314\u00B7\u000315\u00B7 \u000301  \u0002"
    private const val BW_FRAME_SUFFIX =
        "\u0002\u000301,01  \u000314\u00B7\u000315\u00B7\u000300x \u0002\u001F\u00AF\u0002\u001F\u000301,00\u0002\u001F_\u000F"

    private const val MATRIX_FRAME_PREFIX =
        "\u000301,00\u0002\u001F_\u0002\u001F\u000300,01\u0002\u001F\u00AF\u0002\u001F x\u000314\u00B7\u000315\u00B7 \u000301  \u0002"
    private const val MATRIX_FRAME_SUFFIX =
        "\u0002\u000301,01  \u000314\u00B7\u000315\u00B7\u000300x \u0002\u001F\u00AF\u0002\u001F\u000301,00\u0002\u001F_\u000F"

    private const val MATRIX_OLED_FRAME_PREFIX =
        "\u0002\u000303,01[\u000309,01\u00B7\u000303,01=\u000309,01\u00B7 "
    private const val MATRIX_OLED_FRAME_SUFFIX =
        "\u000309,01 \u00B7\u000303,01=\u000309,01\u00B7\u000303,01]\u000F"

    private val STRIPPED_WRAPPER_BOTH_REGEX =
        Regex("^(\\d{1,2}(?:,\\d{1,2})?)([^\\d\\s]+)(\\d{1,2}(?:,\\d{1,2})?)$")
    private val STRIPPED_WRAPPER_LEAD_REGEX =
        Regex("^(\\d{1,2}(?:,\\d{1,2})?)([\\[\\]<>()\\u00AB\\u00BB{}|\\u2022\\u00B7*_~:=\\-]+)$")
    private val STRIPPED_WRAPPER_TRAIL_REGEX =
        Regex("^([\\[\\]<>()\\u00AB\\u00BB{}|\\u2022\\u00B7*_~:=\\-]+)(\\d{1,2}(?:,\\d{1,2})?)$")
    private const val WRAPPER_DELIMITERS = "[]<>()\u00AB\u00BB{}|\u2022\u00B7*_~:-="

    /**
     * Converts raw mIRC control bytes into printable caret tokens (`^K`, `^B`, `^U`, `^I`, `^R`, `^O`)
     * for safe display and editing inside Compose text fields without IME control-byte stripping.
     */
    fun encodeEditableMirc(raw: String): String {
        if (raw.isEmpty()) return raw
        val sb = StringBuilder(raw.length + 8)
        for (c in raw) {
            when (c) {
                MircFormatter.CTRL_COLOR -> sb.append("^K")
                MircFormatter.CTRL_BOLD -> sb.append("^B")
                MircFormatter.CTRL_UNDERLINE -> sb.append("^U")
                MircFormatter.CTRL_ITALIC -> sb.append("^I")
                MircFormatter.CTRL_REVERSE -> sb.append("^R")
                MircFormatter.CTRL_RESET -> sb.append("^O")
                else -> sb.append(c)
            }
        }
        return sb.toString()
    }

    /**
     * Decodes printable caret tokens (`^K`, `^B`, `^U`, `^I`, `^R`, `^O`) back into raw mIRC
     * control bytes (`0x03`, `0x02`, `0x1F`, `0x1D`, `0x16`, `0x0F`) and repairs stripped color digits.
     */
    fun decodeEditableMirc(input: String): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            if (input[i] == '^' && i + 1 < input.length) {
                val ctrl = when (input[i + 1].uppercaseChar()) {
                    'K' -> MircFormatter.CTRL_COLOR
                    'B' -> MircFormatter.CTRL_BOLD
                    'U' -> MircFormatter.CTRL_UNDERLINE
                    'I' -> MircFormatter.CTRL_ITALIC
                    'R' -> MircFormatter.CTRL_REVERSE
                    'O' -> MircFormatter.CTRL_RESET
                    else -> null
                }
                if (ctrl != null) {
                    sb.append(ctrl)
                    i += 2
                    continue
                }
            }
            sb.append(input[i])
            i++
        }
        return repairStrippedColorWrapper(sb.toString())
    }

    private fun formatWrapperColorToken(token: String): String? {
        val parts = token.split(',')
        val fg = parts[0].toIntOrNull() ?: return null
        if (fg !in 0..15 && fg != 99) return null
        if (parts.size == 1) return "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)}"
        val bg = parts[1].toIntOrNull() ?: return null
        if (bg !in 0..15 && bg != 99) return null
        return "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)},${"%02d".format(bg)}"
    }

    /**
     * Repairs persisted or pasted mIRC wrapper strings whose `\u0003` bytes were stripped
     * (e.g. `"14[04"` -> `"\u000314[\u000304"`, `"14]"` -> `"\u000314]"`).
     */
    fun repairStrippedColorWrapper(raw: String): String {
        if (raw.isEmpty()) return raw
        if (raw == "\u0002\u000314[\u000304") return VColorsConfig.DEFAULT_NICK_PREFIX
        if (raw == "\u000314]\u000F") return VColorsConfig.DEFAULT_NICK_SUFFIX
        if (raw.indexOf(MircFormatter.CTRL_COLOR) >= 0) return raw

        STRIPPED_WRAPPER_BOTH_REGEX.matchEntire(raw)?.let { m ->
            val mid = m.groupValues[2]
            if (mid.any { it in WRAPPER_DELIMITERS }) {
                val left = formatWrapperColorToken(m.groupValues[1])
                val right = formatWrapperColorToken(m.groupValues[3])
                if (left != null && right != null) return "$left$mid$right"
            }
        }
        STRIPPED_WRAPPER_LEAD_REGEX.matchEntire(raw)?.let { m ->
            val left = formatWrapperColorToken(m.groupValues[1])
            if (left != null) return "$left${m.groupValues[2]}"
        }
        STRIPPED_WRAPPER_TRAIL_REGEX.matchEntire(raw)?.let { m ->
            val right = formatWrapperColorToken(m.groupValues[2])
            if (right != null) return "${m.groupValues[1]}$right"
        }
        return raw
    }

    private val RANDCOL_CYCLE = intArrayOf(6, 7, 2, 12, 3, 4)

    private val TOKEN_REGEX = Regex("\\S+")

    private sealed interface PipelineSegment {
        data class PlainText(val text: String) : PipelineSegment
        data class StyledFragment(val rawMirc: String) : PipelineSegment
    }

    private data class MircStyleState(
        var fg: Int? = null,
        var bg: Int? = null,
        var bold: Boolean = false,
        var underline: Boolean = false,
        var italic: Boolean = false,
        var reverse: Boolean = false,
    ) {
        fun copyFrom(ctx: ActiveColorContext) {
            fg = ctx.validFg
            bg = ctx.validBg
            bold = ctx.bold
            underline = ctx.underline
            italic = ctx.italic
            reverse = false
        }
    }

    private data class StyledChar(
        val ch: Char,
        val fg: Int?,
        val bg: Int?,
        val bold: Boolean,
        val underline: Boolean,
        val italic: Boolean,
        val reverse: Boolean,
    )

    private data class ConfusionSpec(
        val fg: Int,
        val text: String,
        val bold: Boolean = false,
        val underline: Boolean = false,
    )

    private val CONFUSION_MAP: Map<Char, ConfusionSpec> = mapOf(
        'a' to ConfusionSpec(4, "a"),
        'b' to ConfusionSpec(3, "B"),
        'c' to ConfusionSpec(6, "c"),
        'd' to ConfusionSpec(7, "D"),
        'e' to ConfusionSpec(4, "e"),
        'f' to ConfusionSpec(12, "F"),
        'g' to ConfusionSpec(13, "G"),
        'h' to ConfusionSpec(6, "H", bold = true),
        'i' to ConfusionSpec(4, "i", underline = true),
        'j' to ConfusionSpec(2, "J", bold = true),
        'k' to ConfusionSpec(3, "K", underline = true),
        'l' to ConfusionSpec(10, "L", bold = true),
        'm' to ConfusionSpec(4, "M", bold = true),
        'n' to ConfusionSpec(6, "N", bold = true, underline = true),
        'o' to ConfusionSpec(4, "O", bold = true),
        'p' to ConfusionSpec(12, "P", bold = true),
        'q' to ConfusionSpec(5, "Q", underline = true),
        'r' to ConfusionSpec(13, "R", bold = true),
        's' to ConfusionSpec(7, "S", underline = true),
        't' to ConfusionSpec(3, "t", bold = true),
        'u' to ConfusionSpec(4, "u"),
        'v' to ConfusionSpec(12, "V", bold = true, underline = true),
        'w' to ConfusionSpec(12, "W", underline = true),
        'x' to ConfusionSpec(7, "X", bold = true),
        'y' to ConfusionSpec(6, "Y", underline = true),
        'z' to ConfusionSpec(6, "z"),
    )

    /**
     * Formats an outgoing user message for IRC transmission.
     * Skips formatting when disabled, blank, targeting Status Window (`""`), or starting with `/` or `!`.
     *
     * @param channelNicks Map of canonical channel member nickname -> highest status prefix (`"@"`, `"%"`, `"+"`, `"~"`, `"&"`, or `""`).
     */
    fun formatOutgoing(
        rawText: String,
        bufferName: String,
        config: VColorsConfig,
        channelNicks: Map<String, String> = emptyMap(),
    ): String {
        if (!config.enabled) return rawText
        if (rawText.isBlank()) return rawText
        if (rawText.startsWith("/") || rawText.startsWith("!")) return rawText
        if (bufferName.isBlank()) return rawText

        return formatPipeline(
            rawText = rawText,
            bufferName = bufferName,
            config = config,
            channelNicks = channelNicks,
            enforceByteLimit = true,
        )
    }

    /**
     * Formats sample text for live Studio UI preview or `/testcolor`, bypassing the enabled/status-window guard.
     */
    fun formatPreview(
        sampleText: String,
        config: VColorsConfig,
        bufferName: String = "#preview",
        channelNicks: Map<String, String> = emptyMap(),
    ): String {
        if (sampleText.isBlank()) return ""
        return formatPipeline(
            rawText = sampleText,
            bufferName = bufferName,
            config = config,
            channelNicks = channelNicks,
            enforceByteLimit = false,
        )
    }

    private fun formatPipeline(
        rawText: String,
        bufferName: String,
        config: VColorsConfig,
        channelNicks: Map<String, String>,
        enforceByteLimit: Boolean,
    ): String {
        // Stages 1 & 2: Tokenize into PlainText and pre-styled Nick/Emotion fragments
        val segments = buildPipelineSegments(
            rawText = rawText,
            bufferName = bufferName,
            config = config,
            channelNicks = channelNicks,
            enableNicks = config.nickWrapEnabled && bufferName.startsWith("#"),
            enableEmotions = config.emotionsClassicEnabled ||
                config.emotionsBdchatEnabled ||
                config.customShortcuts.isNotEmpty(),
        )

        // Stage 3: Normal Color or Design/Transformer with global ActiveColorContext tracking
        val styled = when (config.mode) {
            VColorsMode.NORMAL -> renderNormalSegments(segments, config)
            VColorsMode.DESIGN -> renderDesignOrTransformer(segments, config)
        }

        if (!enforceByteLimit || styled.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return styled
        }

        // Safe fallback when a heavy decorative frame + long message exceeds 400 UTF-8 bytes
        val normalFallback = renderNormalSegments(segments, config)
        if (normalFallback.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return normalFallback
        }
        val neutralAll = renderSegmentsNeutral(segments)
        if (neutralAll.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return neutralAll
        }
        val nickOnlySegments = buildPipelineSegments(
            rawText = rawText,
            bufferName = bufferName,
            config = config,
            channelNicks = channelNicks,
            enableNicks = config.nickWrapEnabled && bufferName.startsWith("#"),
            enableEmotions = false,
        )
        val neutralNicks = renderSegmentsNeutral(nickOnlySegments)
        if (neutralNicks.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return neutralNicks
        }
        return rawText
    }

    private fun buildPipelineSegments(
        rawText: String,
        bufferName: String,
        config: VColorsConfig,
        channelNicks: Map<String, String>,
        enableNicks: Boolean,
        enableEmotions: Boolean,
    ): List<PipelineSegment> {
        val nickLookup: Map<String, Pair<String, String>> = if (enableNicks && bufferName.startsWith("#") && channelNicks.isNotEmpty()) {
            HashMap<String, Pair<String, String>>(channelNicks.size).apply {
                for ((nick, rank) in channelNicks) {
                    if (nick.isNotBlank()) put(nick.lowercase(), nick to rank)
                }
            }
        } else {
            emptyMap()
        }

        val rawSegments = ArrayList<PipelineSegment>()
        var cursor = 0
        for (match in TOKEN_REGEX.findAll(rawText)) {
            if (match.range.first > cursor) {
                rawSegments.add(PipelineSegment.PlainText(rawText.substring(cursor, match.range.first)))
            }
            val token = match.value
            val nickMatch = if (nickLookup.isNotEmpty()) matchChannelNickToken(token, nickLookup) else null
            if (nickMatch != null) {
                val (canonicalNick, rank, trailing) = nickMatch
                val displayNick = if (config.nickIncludeRank && rank.isNotEmpty()) "$rank$canonicalNick" else canonicalNick
                val safeNickPrefix = repairStrippedColorWrapper(config.nickPrefix)
                val safeNickSuffix = repairStrippedColorWrapper(config.nickSuffix)
                rawSegments.add(PipelineSegment.StyledFragment("$safeNickPrefix$displayNick$safeNickSuffix"))
                if (trailing.isNotEmpty()) {
                    rawSegments.add(PipelineSegment.PlainText(trailing))
                }
            } else if (enableEmotions) {
                val expansion = VColorsEmotions.lookup(
                    token = token,
                    classicEnabled = config.emotionsClassicEnabled,
                    bdchatEnabled = config.emotionsBdchatEnabled,
                    customShortcuts = config.customShortcuts,
                )
                if (expansion != null) {
                    rawSegments.add(PipelineSegment.StyledFragment(expansion))
                } else {
                    rawSegments.add(PipelineSegment.PlainText(token))
                }
            } else {
                rawSegments.add(PipelineSegment.PlainText(token))
            }
            cursor = match.range.last + 1
        }
        if (cursor < rawText.length) {
            rawSegments.add(PipelineSegment.PlainText(rawText.substring(cursor)))
        }

        // Coalesce adjacent PlainText segments
        val merged = ArrayList<PipelineSegment>(rawSegments.size)
        for (seg in rawSegments) {
            val prev = merged.lastOrNull()
            if (seg is PipelineSegment.PlainText && prev is PipelineSegment.PlainText) {
                merged[merged.lastIndex] = PipelineSegment.PlainText(prev.text + seg.text)
            } else {
                merged.add(seg)
            }
        }
        return merged
    }

    private data class NickMatch(
        val canonicalNick: String,
        val rank: String,
        val trailingPunctuation: String,
    )

    private fun matchChannelNickToken(
        token: String,
        lookup: Map<String, Pair<String, String>>,
    ): NickMatch? {
        val exactHit = lookup[token.lowercase()]
        if (exactHit != null) {
            return NickMatch(exactHit.first, exactHit.second, "")
        }
        // Also support users typing "@ViLLaiN" directly when ViLLaiN is a channel member
        if (token.length > 1 && token[0] in "@%+~&") {
            val withoutRank = token.substring(1)
            val rankExact = lookup[withoutRank.lowercase()]
            if (rankExact != null) {
                return NickMatch(rankExact.first, rankExact.second.ifEmpty { token[0].toString() }, "")
            }
        }
        // RFC 2812 forbids , : ; ! ? . in IRC nicknames; peel trailing punctuation safely
        var end = token.length
        while (end > 0 && token[end - 1] in ",:;!?.") {
            end--
        }
        if (end == 0 || end == token.length) return null
        val core = token.substring(0, end)
        val trailing = token.substring(end)
        val coreHit = lookup[core.lowercase()]
        if (coreHit != null) {
            return NickMatch(coreHit.first, coreHit.second, trailing)
        }
        if (core.length > 1 && core[0] in "@%+~&") {
            val rankCore = lookup[core.substring(1).lowercase()]
            if (rankCore != null) {
                return NickMatch(rankCore.first, rankCore.second.ifEmpty { core[0].toString() }, trailing)
            }
        }
        return null
    }

    /**
     * Stage 1 standalone helper: Scans whitespace-delimited tokens against active channel members
     * (case-insensitive whole-nick match) and wraps matches with [nickPrefix] and [nickSuffix],
     * optionally prepending channel status rank (`@`/`+`/`%`).
     */
    fun wrapChannelNicks(
        text: String,
        bufferName: String,
        channelNicks: Map<String, String>,
        nickPrefix: String,
        nickSuffix: String,
        includeRankPrefix: Boolean,
    ): String {
        if (text.isBlank() || !bufferName.startsWith("#") || channelNicks.isEmpty()) return text
        val lookup = HashMap<String, Pair<String, String>>(channelNicks.size)
        for ((nick, rank) in channelNicks) {
            if (nick.isNotBlank()) {
                lookup[nick.lowercase()] = nick to rank
            }
        }
        if (lookup.isEmpty()) return text

        val safePrefix = repairStrippedColorWrapper(nickPrefix)
        val safeSuffix = repairStrippedColorWrapper(nickSuffix)
        return TOKEN_REGEX.replace(text) { match ->
            val token = match.value
            val hit = matchChannelNickToken(token, lookup) ?: return@replace token
            val displayNick = if (includeRankPrefix && hit.rank.isNotEmpty()) "${hit.rank}${hit.canonicalNick}" else hit.canonicalNick
            "$safePrefix$displayNick$safeSuffix${hit.trailingPunctuation}"
        }
    }

    /**
     * Stage 2 standalone helper: Expands whole-token triggers from Classic IRC (34), BDCHAT/Banglish (46),
     * and optional [customShortcuts] without touching substrings inside normal words.
     */
    fun expandEmotions(
        text: String,
        classicEnabled: Boolean,
        bdchatEnabled: Boolean,
        customShortcuts: Map<String, String> = emptyMap(),
    ): String {
        if (text.isBlank()) return text
        if (!classicEnabled && !bdchatEnabled && customShortcuts.isEmpty()) return text

        return TOKEN_REGEX.replace(text) { match ->
            val token = match.value
            VColorsEmotions.lookup(
                token = token,
                classicEnabled = classicEnabled,
                bdchatEnabled = bdchatEnabled,
                customShortcuts = customShortcuts,
            ) ?: token
        }
    }

    /**
     * Stage 3 (Normal Mode): Applies user FG (00-15 or 99), optional BG (00-15),
     * Bold, Underline, Italic, and custom prefix/suffix with zero mid-line resets.
     */
    fun applyNormalColor(text: String, config: VColorsConfig): String {
        if (text.isEmpty()) return text
        val segments = listOf(
            if (containsMircControl(text)) PipelineSegment.StyledFragment(text)
            else PipelineSegment.PlainText(text)
        )
        return renderNormalSegments(segments, config)
    }

    private fun renderNormalSegments(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        if (segments.isEmpty()) return ""
        val ctx = ActiveColorContext(
            baseFg = config.fg.takeIf { it in 0..98 },
            baseBg = config.bg?.takeIf { it in 0..98 },
            bold = config.bold,
            underline = config.underline,
            italic = config.italic,
        )
        val safeTextPrefix = repairStrippedColorWrapper(config.textPrefix)
        val safeTextSuffix = repairStrippedColorWrapper(config.textSuffix)
        val hasStyledFragment = segments.any { it is PipelineSegment.StyledFragment }
        val hasPrefixOrSuffix = safeTextPrefix.isNotEmpty() || safeTextSuffix.isNotEmpty()
        if (!ctx.hasFormatting && !hasStyledFragment && !hasPrefixOrSuffix) {
            return segments.joinToString("") { (it as PipelineSegment.PlainText).text }
        }

        val neutralCtx = ActiveColorContext()
        val sb = StringBuilder()
        val actual = MircStyleState()

        if (safeTextPrefix.isNotEmpty()) {
            emitFragmentInto(sb, actual, safeTextPrefix, neutralCtx, restoreAfter = false)
        }

        if (ctx.hasFormatting) {
            emitTransitionToContext(sb, actual, ctx, forceColor = false)
        } else if (actual.fg != null || actual.bg != null || actual.bold || actual.underline || actual.italic || actual.reverse) {
            emitTransitionToContext(sb, actual, neutralCtx, forceColor = false)
        }

        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex || safeTextSuffix.isNotEmpty()
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> {
                    if (seg.text.isNotEmpty() && seg.text[0] == ',' && actual.fg != null && actual.bg == null && sb.isNotEmpty() && sb.last().isDigit()) {
                        sb.append(",99")
                    }
                    sb.append(seg.text)
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
                }
            }
        }

        if (safeTextSuffix.isNotEmpty()) {
            emitTransitionToContext(sb, actual, neutralCtx, forceColor = false)
            emitFragmentInto(sb, actual, safeTextSuffix, neutralCtx, restoreAfter = false)
        }

        val result = sb.toString()
        val hasControl = containsMircControl(result)
        return if (hasControl) "$result${MircFormatter.CTRL_RESET}" else result
    }

    private fun renderSegmentsNeutral(segments: List<PipelineSegment>): String {
        val ctx = ActiveColorContext()
        val sb = StringBuilder()
        val actual = MircStyleState()
        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> sb.append(seg.text)
                is PipelineSegment.StyledFragment -> emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
            }
        }
        val result = sb.toString()
        return if (containsMircControl(result)) "$result${MircFormatter.CTRL_RESET}" else result
    }

    fun applyDesignOrTransformer(text: String, config: VColorsConfig): String {
        val segments = listOf(
            if (containsMircControl(text)) PipelineSegment.StyledFragment(text)
            else PipelineSegment.PlainText(text)
        )
        return renderDesignOrTransformer(segments, config)
    }

    private fun renderDesignOrTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        val preset = VColorsPresets.byId(config.selectedPresetId) ?: return renderNormalSegments(segments, config)
        return when (preset) {
            is VColorsPreset.Transformer -> renderTransformer(preset.transformerId, segments, config)
            is VColorsPreset.StaticFrame -> renderStaticFrame(preset, segments, config.bold)
        }
    }

    fun applyStaticFrame(
        preset: VColorsPreset.StaticFrame,
        text: String,
        boldEnabled: Boolean = false,
    ): String {
        val segments = listOf(
            if (containsMircControl(text)) PipelineSegment.StyledFragment(text)
            else PipelineSegment.PlainText(text)
        )
        return renderStaticFrame(preset, segments, boldEnabled)
    }

    private fun renderStaticFrame(
        preset: VColorsPreset.StaticFrame,
        segments: List<PipelineSegment>,
        boldEnabled: Boolean,
    ): String {
        val outerBold = preset.honorsBoldToggle && boldEnabled
        val ctx = ActiveColorContext(
            baseFg = preset.innerFg,
            baseBg = preset.innerBg,
            bold = preset.innerBold xor outerBold,
            underline = preset.innerUnderline,
            italic = false,
        )
        val sb = StringBuilder()
        if (outerBold) sb.append(MircFormatter.CTRL_BOLD)
        sb.append(preset.prefix)

        val actual = MircStyleState().apply { copyFrom(ctx) }
        for (seg in segments) {
            when (seg) {
                is PipelineSegment.PlainText -> {
                    if (seg.text.isNotEmpty() && seg.text[0] == ',' && actual.fg != null && actual.bg == null && sb.isNotEmpty() && sb.last().isDigit()) {
                        sb.append(",99")
                    }
                    sb.append(seg.text)
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = true)
                }
            }
        }
        sb.append(preset.suffix)
        return sb.toString()
    }

    fun applyTransformer(
        transformerId: VColorsTransformerId,
        text: String,
        config: VColorsConfig = VColorsConfig(),
    ): String {
        val segments = listOf(
            if (containsMircControl(text)) PipelineSegment.StyledFragment(text)
            else PipelineSegment.PlainText(text)
        )
        return renderTransformer(transformerId, segments, config)
    }

    private fun renderTransformer(
        transformerId: VColorsTransformerId,
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String = when (transformerId) {
        VColorsTransformerId.BLOCK -> renderBlockTransformer(segments, config)
        VColorsTransformerId.RANDOM_COLOR -> renderRandomColorTransformer(segments, config)
        VColorsTransformerId.ASCII -> renderAsciiTransformer(segments, config)
        VColorsTransformerId.CONFUSION -> renderConfusionTransformer(segments, config)
        VColorsTransformerId.BLACK_WHITE -> renderBlackWhiteTransformer(segments)
        VColorsTransformerId.MATRIX -> renderMatrixTransformer(segments, config)
    }

    private fun renderBlockTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        val ctx = ActiveColorContext(
            baseFg = config.fg.takeIf { it in 0..98 } ?: BLOCK_DEFAULT_FG,
            baseBg = config.bg?.takeIf { it in 0..98 },
            bold = config.bold,
            underline = config.underline,
            italic = config.italic,
        )
        val sb = StringBuilder()
        sb.append(ctx.openSequence())
        val actual = MircStyleState().apply { copyFrom(ctx) }

        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> sb.append(transformBlock(seg.text))
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
                }
            }
        }
        sb.append(MircFormatter.CTRL_RESET)
        return sb.toString()
    }

    private fun renderRandomColorTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        val effectiveBg = config.bg?.takeIf { it in 0..98 }
        val plainLength = segments.sumOf { if (it is PipelineSegment.PlainText) it.text.length else 0 }
        if (plainLength > RANDCOL_MAX_LENGTH) {
            // Bypass per-char cycling on very long lines, still emitting explicit color + clean reset
            val fallbackConfig = config.copy(fg = config.fg.takeIf { it in 0..98 } ?: BLOCK_DEFAULT_FG)
            return renderNormalSegments(segments, fallbackConfig)
        }

        val ctx = ActiveColorContext(
            baseFg = null,
            baseBg = effectiveBg,
            bold = config.bold,
            underline = config.underline,
            italic = config.italic,
        )
        val sb = StringBuilder()
        if (ctx.bold) sb.append(MircFormatter.CTRL_BOLD)
        if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
        if (ctx.italic) sb.append(MircFormatter.CTRL_ITALIC)

        val actual = MircStyleState(
            fg = null,
            bg = null,
            bold = ctx.bold,
            underline = ctx.underline,
            italic = ctx.italic,
            reverse = false,
        )
        var colorIndex = 0
        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> {
                    for (ch in seg.text) {
                        val fg = RANDCOL_CYCLE[colorIndex]
                        colorIndex = (colorIndex + 1) % RANDCOL_CYCLE.size
                        if (ch == ' ') {
                            if (effectiveBg != null && actual.bg != effectiveBg) {
                                emitColorTransition(sb, actual, fg, effectiveBg, forceBg = true)
                            }
                            sb.append('\u00A0')
                        } else {
                            val forceBg = ch == ',' || (effectiveBg != null && actual.bg != effectiveBg)
                            emitColorTransition(sb, actual, fg, effectiveBg, forceBg = forceBg)
                            sb.append(ch)
                        }
                    }
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
                }
            }
        }
        sb.append(MircFormatter.CTRL_RESET)
        return sb.toString()
    }

    private fun renderAsciiTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        val effectiveFg = config.fg.takeIf { it in 0..98 } ?: ASCII_DEFAULT_FG
        val effectiveBg = config.bg?.takeIf { it in 0..98 }
        val ctx = ActiveColorContext(
            baseFg = effectiveFg,
            baseBg = effectiveBg,
            bold = config.bold,
            underline = config.underline,
            italic = config.italic,
        )
        val sb = StringBuilder()
        val barFg = if (effectiveBg == 1) 15 else 1
        sb.append(MircFormatter.CTRL_BOLD).append(MircFormatter.CTRL_UNDERLINE)
        sb.append(formatColor(barFg, effectiveBg, includeBg = effectiveBg != null))
        sb.append('|')
        if (!ctx.bold) sb.append(MircFormatter.CTRL_BOLD)
        if (!ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
        if (ctx.italic) sb.append(MircFormatter.CTRL_ITALIC)
        sb.append(ctx.colorCode()).append(' ')

        val actual = MircStyleState().apply { copyFrom(ctx) }
        val accentDark = if (effectiveBg == 1) 15 else 1
        val accentBlue = if (effectiveBg == 2) 11 else 2

        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> {
                    for (ch in seg.text) {
                        when (ch.lowercaseChar()) {
                            'a' -> {
                                emitColorTransition(sb, actual, 12, effectiveBg, forceBg = false)
                                sb.append('a')
                                emitColorTransition(sb, actual, effectiveFg, effectiveBg, forceBg = false)
                            }
                            'b' -> sb.append('\u00DF')
                            'd' -> sb.append('\u00D0')
                            'e' -> {
                                emitColorTransition(sb, actual, accentDark, effectiveBg, forceBg = false)
                                sb.append('e')
                                emitColorTransition(sb, actual, effectiveFg, effectiveBg, forceBg = false)
                            }
                            'i' -> {
                                emitColorTransition(sb, actual, accentDark, effectiveBg, forceBg = false)
                                sb.append('i')
                                emitColorTransition(sb, actual, effectiveFg, effectiveBg, forceBg = false)
                            }
                            'o' -> {
                                emitColorTransition(sb, actual, accentBlue, effectiveBg, forceBg = false)
                                sb.append('\u00F0')
                                emitColorTransition(sb, actual, effectiveFg, effectiveBg, forceBg = false)
                            }
                            'p' -> sb.append('\u00FE')
                            'x' -> sb.append('X')
                            'y' -> sb.append('Y')
                            else -> sb.append(ch)
                        }
                    }
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
                }
            }
        }
        sb.append(MircFormatter.CTRL_RESET)
        return sb.toString()
    }

    private fun renderConfusionTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        val effectiveFg = config.fg.takeIf { it in 0..98 } ?: BLOCK_DEFAULT_FG
        val effectiveBg = config.bg?.takeIf { it in 0..98 }
        val ctx = ActiveColorContext(
            baseFg = effectiveFg,
            baseBg = effectiveBg,
            bold = config.bold,
            underline = config.underline,
            italic = config.italic,
        )
        val sb = StringBuilder()
        if (ctx.bold) sb.append(MircFormatter.CTRL_BOLD)
        if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
        if (ctx.italic) sb.append(MircFormatter.CTRL_ITALIC)

        val actual = MircStyleState(
            fg = null,
            bg = null,
            bold = ctx.bold,
            underline = ctx.underline,
            italic = ctx.italic,
            reverse = false,
        )

        for (index in segments.indices) {
            val hasMore = index < segments.lastIndex
            when (val seg = segments[index]) {
                is PipelineSegment.PlainText -> {
                    for (ch in seg.text) {
                        val lower = ch.lowercaseChar()
                        val spec = CONFUSION_MAP[lower]
                        when {
                            spec != null -> {
                                val targetBold = ctx.bold || spec.bold
                                val targetUl = ctx.underline || spec.underline
                                emitAttrDelta(sb, actual, targetBold, targetUl, ctx.italic, false)
                                val needBg = effectiveBg != null && actual.bg != effectiveBg
                                emitColorTransition(sb, actual, spec.fg, effectiveBg, forceBg = needBg)
                                sb.append(spec.text)
                                emitAttrDelta(sb, actual, ctx.bold, ctx.underline, ctx.italic, false)
                            }
                            ch == '?' -> {
                                emitAttrDelta(sb, actual, true, ctx.underline, ctx.italic, false)
                                val needBg = effectiveBg != null && actual.bg != effectiveBg
                                emitColorTransition(sb, actual, 12, effectiveBg, forceBg = needBg)
                                sb.append('\u00BF')
                                emitAttrDelta(sb, actual, ctx.bold, ctx.underline, ctx.italic, false)
                                emitColorTransition(sb, actual, 15, effectiveBg, forceBg = false)
                                sb.append('?')
                            }
                            else -> {
                                emitAttrDelta(sb, actual, ctx.bold, ctx.underline, ctx.italic, false)
                                if (actual.fg != effectiveFg || actual.bg != effectiveBg) {
                                    val forceBg = ch == ',' || (effectiveBg != null && actual.bg != effectiveBg)
                                    emitColorTransition(sb, actual, effectiveFg, effectiveBg, forceBg = forceBg)
                                }
                                sb.append(ch)
                            }
                        }
                    }
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = hasMore)
                }
            }
        }
        sb.append(MircFormatter.CTRL_RESET)
        return sb.toString()
    }

    private fun renderBlackWhiteTransformer(segments: List<PipelineSegment>): String {
        val ctx = ActiveColorContext(
            baseFg = 15,
            baseBg = 1,
            bold = true,
            underline = false,
            italic = false,
        )
        val sb = StringBuilder()
        sb.append(BW_FRAME_PREFIX)
        val actual = MircStyleState(fg = 1, bg = 1, bold = true, underline = false, italic = false, reverse = false)
        var alt = false

        for (seg in segments) {
            when (seg) {
                is PipelineSegment.PlainText -> {
                    for (ch in seg.text) {
                        val fg = if (!alt) 15 else 0
                        alt = !alt
                        emitColorTransition(sb, actual, fg, 1, forceBg = true)
                        sb.append(ch)
                    }
                }
                is PipelineSegment.StyledFragment -> {
                    emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = true)
                }
            }
        }
        sb.append(BW_FRAME_SUFFIX)
        return sb.toString()
    }

    private fun renderMatrixTransformer(
        segments: List<PipelineSegment>,
        config: VColorsConfig,
    ): String {
        return if (config.matrixOledVariant) {
            val ctx = ActiveColorContext(
                baseFg = 9,
                baseBg = 1,
                bold = true,
                underline = config.underline,
                italic = false,
            )
            val sb = StringBuilder()
            sb.append(MATRIX_OLED_FRAME_PREFIX)
            if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
            val actual = MircStyleState(fg = 9, bg = 1, bold = true, underline = ctx.underline, italic = false, reverse = false)
            var alt = false

            for (seg in segments) {
                when (seg) {
                    is PipelineSegment.PlainText -> {
                        for (ch in seg.text) {
                            val fg = if (!alt) 9 else 3
                            alt = !alt
                            emitColorTransition(sb, actual, fg, 1, forceBg = true)
                            sb.append(ch)
                        }
                    }
                    is PipelineSegment.StyledFragment -> {
                        emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = true)
                    }
                }
            }
            if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
            sb.append(MATRIX_OLED_FRAME_SUFFIX)
            sb.toString()
        } else {
            val ctx = ActiveColorContext(
                baseFg = 4,
                baseBg = 0,
                bold = true,
                underline = config.underline,
                italic = false,
            )
            val sb = StringBuilder()
            sb.append(MATRIX_FRAME_PREFIX)
            if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
            val actual = MircStyleState(fg = 1, bg = 1, bold = true, underline = ctx.underline, italic = false, reverse = false)
            var alt = false

            for (seg in segments) {
                when (seg) {
                    is PipelineSegment.PlainText -> {
                        for (ch in seg.text) {
                            val fg = if (!alt) 4 else 5
                            alt = !alt
                            emitColorTransition(sb, actual, fg, 0, forceBg = true)
                            sb.append(ch)
                        }
                    }
                    is PipelineSegment.StyledFragment -> {
                        emitFragmentInto(sb, actual, seg.rawMirc, ctx, restoreAfter = true)
                    }
                }
            }
            if (ctx.underline) sb.append(MircFormatter.CTRL_UNDERLINE)
            sb.append(MATRIX_FRAME_SUFFIX)
            sb.toString()
        }
    }

    /**
     * Emits an inline styled fragment (wrapped nick, emotion expansion, or custom shortcut)
     * into [sb] while:
     * 1. Neutralizing all embedded `\u000F` resets and bare `\u0003` clears
     * 2. Inheriting [ctx]'s background/foreground whenever the fragment omits them
     * 3. Emitting explicit 2-digit `\u0003%02d[,%02d]` codes
     * 4. Immediately restoring [ctx] (including explicit `\u0003FG,BG` when `ctx.validBg != null`)
     *    when [restoreAfter] is true.
     */
    private fun emitFragmentInto(
        sb: StringBuilder,
        actual: MircStyleState,
        rawMirc: String,
        ctx: ActiveColorContext,
        restoreAfter: Boolean,
    ) {
        val parsed = parseStyledChars(rawMirc)
        val fragTouchesBold = rawMirc.indexOf(MircFormatter.CTRL_BOLD) >= 0
        val fragTouchesUl = rawMirc.indexOf(MircFormatter.CTRL_UNDERLINE) >= 0
        val fragTouchesIt = rawMirc.indexOf(MircFormatter.CTRL_ITALIC) >= 0

        for (item in parsed) {
            val targetFg = item.fg ?: ctx.validFg
            val targetBg = item.bg ?: ctx.validBg
            val targetBold = if (fragTouchesBold) item.bold else ctx.bold
            val targetUl = if (fragTouchesUl) item.underline else ctx.underline
            val targetIt = if (fragTouchesIt) item.italic else ctx.italic
            val targetRev = item.reverse

            emitAttrDelta(sb, actual, targetBold, targetUl, targetIt, targetRev)
            val forceBg = item.ch == ',' && (targetBg != null || targetFg != null)
            emitColorTransition(sb, actual, targetFg, targetBg, forceBg = forceBg)
            sb.append(item.ch)
        }

        if (restoreAfter) {
            // Always emit explicit \u0003FG,BG when inside a background context (static frames / Normal BG / BW / Matrix)
            val forceRestoreColor = ctx.validBg != null || actual.fg != ctx.validFg || actual.bg != ctx.validBg
            emitTransitionToContext(sb, actual, ctx, forceColor = forceRestoreColor)
        }
    }

    private fun emitTransitionToContext(
        sb: StringBuilder,
        actual: MircStyleState,
        ctx: ActiveColorContext,
        forceColor: Boolean,
    ) {
        emitAttrDelta(sb, actual, ctx.bold, ctx.underline, ctx.italic, false)
        val targetFg = ctx.validFg
        val targetBg = ctx.validBg
        if (forceColor || actual.fg != targetFg || actual.bg != targetBg) {
            val forceBg = targetBg != null
            emitColorTransition(sb, actual, targetFg, targetBg, forceBg = forceBg)
        }
    }

    private fun emitAttrDelta(
        sb: StringBuilder,
        actual: MircStyleState,
        targetBold: Boolean,
        targetUl: Boolean,
        targetIt: Boolean,
        targetRev: Boolean,
    ) {
        if (actual.bold != targetBold) {
            sb.append(MircFormatter.CTRL_BOLD)
            actual.bold = targetBold
        }
        if (actual.underline != targetUl) {
            sb.append(MircFormatter.CTRL_UNDERLINE)
            actual.underline = targetUl
        }
        if (actual.italic != targetIt) {
            sb.append(MircFormatter.CTRL_ITALIC)
            actual.italic = targetIt
        }
        if (actual.reverse != targetRev) {
            sb.append(MircFormatter.CTRL_REVERSE)
            actual.reverse = targetRev
        }
    }

    private fun emitColorTransition(
        sb: StringBuilder,
        actual: MircStyleState,
        targetFg: Int?,
        targetBg: Int?,
        forceBg: Boolean,
    ) {
        if (!forceBg && actual.fg == targetFg && actual.bg == targetBg) return
        when {
            targetFg == null && targetBg == null -> {
                sb.append("${MircFormatter.CTRL_COLOR}99,99")
            }
            targetFg != null && targetBg == null -> {
                if (actual.bg != null || forceBg) {
                    sb.append("${MircFormatter.CTRL_COLOR}${"%02d".format(targetFg)},99")
                } else {
                    sb.append("${MircFormatter.CTRL_COLOR}${"%02d".format(targetFg)}")
                }
            }
            targetFg == null && targetBg != null -> {
                sb.append("${MircFormatter.CTRL_COLOR}99,${"%02d".format(targetBg)}")
            }
            targetFg != null && targetBg != null -> {
                if (forceBg || actual.bg != targetBg) {
                    sb.append("${MircFormatter.CTRL_COLOR}${"%02d".format(targetFg)},${"%02d".format(targetBg)}")
                } else {
                    sb.append("${MircFormatter.CTRL_COLOR}${"%02d".format(targetFg)}")
                }
            }
        }
        actual.fg = targetFg
        actual.bg = targetBg
    }

    private fun formatColor(fg: Int, bg: Int?, includeBg: Boolean): String =
        if (includeBg && bg != null) {
            "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)},${"%02d".format(bg)}"
        } else {
            "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)}"
        }

    private fun parseStyledChars(raw: String): List<StyledChar> {
        val out = ArrayList<StyledChar>(raw.length)
        var fg: Int? = null
        var bg: Int? = null
        var bold = false
        var ul = false
        var it = false
        var rev = false
        var i = 0
        while (i < raw.length) {
            when (val c = raw[i]) {
                MircFormatter.CTRL_BOLD -> {
                    bold = !bold
                    i++
                }
                MircFormatter.CTRL_UNDERLINE -> {
                    ul = !ul
                    i++
                }
                MircFormatter.CTRL_ITALIC -> {
                    it = !it
                    i++
                }
                MircFormatter.CTRL_REVERSE -> {
                    rev = !rev
                    i++
                }
                MircFormatter.CTRL_RESET -> {
                    fg = null
                    bg = null
                    bold = false
                    ul = false
                    it = false
                    rev = false
                    i++
                }
                MircFormatter.CTRL_COLOR -> {
                    i++
                    val fgDigits = readUpToTwoDigits(raw, i)
                    if (fgDigits == null) {
                        fg = null
                        bg = null
                    } else {
                        i += fgDigits.length
                        val fgVal = fgDigits.toInt()
                        fg = if (fgVal == 99) null else fgVal
                        if (i < raw.length && raw[i] == ',') {
                            val bgDigits = readUpToTwoDigits(raw, i + 1)
                            if (bgDigits != null) {
                                i += 1 + bgDigits.length
                                val bgVal = bgDigits.toInt()
                                bg = if (bgVal == 99) null else bgVal
                            }
                        }
                    }
                }
                else -> {
                    out.add(StyledChar(c, fg, bg, bold, ul, it, rev))
                    i++
                }
            }
        }
        return out
    }

    private fun readUpToTwoDigits(s: String, start: Int): String? {
        if (start >= s.length || !s[start].isDigit()) return null
        return if (start + 1 < s.length && s[start + 1].isDigit()) {
            s.substring(start, start + 2)
        } else {
            s.substring(start, start + 1)
        }
    }

    private fun containsMircControl(s: String): Boolean {
        for (c in s) {
            when (c) {
                MircFormatter.CTRL_BOLD,
                MircFormatter.CTRL_COLOR,
                MircFormatter.CTRL_HEX,
                MircFormatter.CTRL_RESET,
                MircFormatter.CTRL_MONO,
                MircFormatter.CTRL_REVERSE,
                MircFormatter.CTRL_ITALIC,
                MircFormatter.CTRL_STRIKE,
                MircFormatter.CTRL_UNDERLINE,
                -> return true
            }
        }
        return false
    }

    /** T1: Exact port of `alias spoblock` — `[c]` for each character, NBSP for spaces. */
    fun transformBlock(text: String): String = buildString(text.length * 3) {
        for (ch in text) {
            if (ch == ' ') {
                append('\u00A0')
            } else {
                append('[').append(ch).append(']')
            }
        }
    }

    /** T2: Exact port of `alias randcol` — 6-color cycle (06, 07, 02, 12, 03, 04), bypasses if > 232 chars. */
    fun transformRandomColor(text: String): String {
        if (text.length > RANDCOL_MAX_LENGTH) return text
        return buildString(text.length * 4) {
            var colorIndex = 0
            for (ch in text) {
                val color = "%02d".format(RANDCOL_CYCLE[colorIndex])
                colorIndex = (colorIndex + 1) % RANDCOL_CYCLE.size
                if (ch == ' ') {
                    append('\u00A0')
                } else {
                    append(MircFormatter.CTRL_COLOR).append(color).append(ch)
                }
            }
        }
    }

    /** T3: Normalized port of `alias ascii` with 2-digit codes and active foreground restoration. */
    fun transformAscii(text: String, baseFg: Int = ASCII_DEFAULT_FG): String = buildString(text.length * 4 + 12) {
        val fgCode = "%02d".format(baseFg.coerceIn(0, 98))
        append("\u0002\u001F\u000301|\u0002\u001F\u0003").append(fgCode).append(' ')
        for (ch in text) {
            when (ch.lowercaseChar()) {
                'a' -> append("\u000312a\u0003").append(fgCode)
                'b' -> append('\u00DF')
                'd' -> append('\u00D0')
                'e' -> append("\u000301e\u0003").append(fgCode)
                'i' -> append("\u000301i\u0003").append(fgCode)
                'o' -> append("\u000302\u00F0\u0003").append(fgCode)
                'p' -> append('\u00FE')
                'x' -> append('X')
                'y' -> append('Y')
                else -> append(ch)
            }
        }
    }

    /** T4: Normalized port of `alias sublin` (Confusion) with 2-digit codes, paired toggles, and zero mid-line resets. */
    fun transformConfusion(text: String): String = buildString(text.length * 8) {
        for (ch in text) {
            val spec = CONFUSION_MAP[ch.lowercaseChar()]
            when {
                spec != null -> {
                    if (spec.bold) append(MircFormatter.CTRL_BOLD)
                    if (spec.underline) append(MircFormatter.CTRL_UNDERLINE)
                    append(MircFormatter.CTRL_COLOR).append("%02d".format(spec.fg)).append(spec.text)
                    if (spec.underline) append(MircFormatter.CTRL_UNDERLINE)
                    if (spec.bold) append(MircFormatter.CTRL_BOLD)
                }
                ch == '?' -> {
                    append("\u0002\u000312\u00BF\u0002\u000315?")
                }
                else -> append(ch)
            }
        }
    }

    /** T5: Normalized port of `alias bw` — unbroken alternating `(15,01)` and `(00,01)` per character without bare `\u0003`. */
    fun transformBlackWhite(text: String): String = buildString(text.length * 8 + 2) {
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "15" else "00"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",01").append(ch)
        }
    }

    /** T6: Normalized port of `alias matrix` — unbroken alternating `(04,00)` and `(05,00)` per character without bare `\u0003`. */
    fun transformMatrix(text: String): String = buildString(text.length * 8 + 2) {
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "04" else "05"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",00").append(ch)
        }
    }

    /** T6 OLED variant: unbroken alternating `(09,01)` / `(03,01)` per character without bare `\u0003`. */
    fun transformMatrixOled(text: String): String = buildString(text.length * 8 + 2) {
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "09" else "03"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",01").append(ch)
        }
    }
}

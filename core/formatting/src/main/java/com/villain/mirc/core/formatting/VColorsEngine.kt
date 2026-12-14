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
        const val DEFAULT_NICK_PREFIX = "\u0002\u000314[\u000304"
        const val DEFAULT_NICK_SUFFIX = "\u000314]\u000F"
    }
}

/**
 * Native Kotlin port of ViLLaiN's mIRC Auto Color Addon (`docs/reference/V-Colors.mrc`).
 *
 * 3-stage outgoing message pipeline:
 * 1. Channel Nick Auto-Wrapper (`ON *:input:*`)
 * 2. Emotion & BDCHAT Shortcut Expander (`alias emotion`)
 * 3. Normal Color / Algorithmic Transformers (T1-T6) / Static Decorative Frames (`alias col`)
 */
object VColorsEngine {
    const val MAX_SAFE_IRC_BYTES = 400
    const val RANDCOL_MAX_LENGTH = 232

    private const val BW_FRAME_PREFIX =
        "\u00030,0 \u00030,0 \u00031,0\u001F\u0002_\u0002\u001F\u00030,1\u0002\u001F\u00AF\u001F\u0002\u00030 x\u000314\u00B7\u000315\u00B7 \u00031,1 \u00031,1  \u0002\u001F "
    private const val BW_FRAME_SUFFIX =
        " \u00031,1 \u00031,1 \u00031,1 \u000314\u00B7\u000315\u00B7\u00030x \u00030,1\u0002\u001F\u00AF\u001F\u0002\u00031,0\u0002\u001F_\u001F\u0002\u0003"

    private const val MATRIX_FRAME_PREFIX =
        "\u00030,0 \u00030,0 \u00031,0\u001F\u0002_\u0002\u001F\u00030,1\u0002\u001F\u00AF\u001F\u0002\u00030 x\u000314\u00B7\u000315\u00B7 \u00031,1 \u000311,1"
    private const val MATRIX_FRAME_SUFFIX =
        "\u00031,1 \u00031,1 \u00031,1 \u000314\u00B7\u000315\u00B7\u00030x \u00030,1\u0002\u001F\u00AF\u001F\u0002\u00031,0\u0002\u001F_\u001F\u0002\u0003"

    private const val MATRIX_OLED_FRAME_PREFIX =
        "\u000303,01\u0002[\u000309\u00B7\u000303=\u000309\u00B7\u0002 "
    private const val MATRIX_OLED_FRAME_SUFFIX =
        " \u000303,01\u0002\u000309\u00B7\u000303=\u000309\u00B7\u000303]\u000F"

    private val RANDCOL_CYCLE = listOf("06", "07", "02", "12", "03", "04")

    private val TOKEN_REGEX = Regex("\\S+")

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
        // Stage 1: Channel Nick Auto-Wrapper
        val afterNicks = if (config.nickWrapEnabled && bufferName.startsWith("#")) {
            wrapChannelNicks(
                text = rawText,
                bufferName = bufferName,
                channelNicks = channelNicks,
                nickPrefix = config.nickPrefix,
                nickSuffix = config.nickSuffix,
                includeRankPrefix = config.nickIncludeRank,
            )
        } else {
            rawText
        }

        // Stage 2: Emotion & BDCHAT Shortcut Expander
        val afterEmotions = if (
            config.emotionsClassicEnabled ||
            config.emotionsBdchatEnabled ||
            config.customShortcuts.isNotEmpty()
        ) {
            expandEmotions(
                text = afterNicks,
                classicEnabled = config.emotionsClassicEnabled,
                bdchatEnabled = config.emotionsBdchatEnabled,
                customShortcuts = config.customShortcuts,
            )
        } else {
            afterNicks
        }

        // Stage 3: Normal Color or Design/Transformer
        val styled = when (config.mode) {
            VColorsMode.NORMAL -> applyNormalColor(afterEmotions, config)
            VColorsMode.DESIGN -> applyDesignOrTransformer(afterEmotions, config)
        }

        if (!enforceByteLimit || styled.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return styled
        }

        // Safe fallback when a heavy decorative frame + long message exceeds 400 UTF-8 bytes
        val normalFallback = applyNormalColor(afterEmotions, config)
        if (normalFallback.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return normalFallback
        }
        if (afterEmotions.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return afterEmotions
        }
        if (afterNicks.toByteArray(Charsets.UTF_8).size <= MAX_SAFE_IRC_BYTES) {
            return afterNicks
        }
        return rawText
    }

    /**
     * Stage 1: Scans whitespace-delimited tokens against active channel members (case-insensitive whole-nick match)
     * and wraps matches with [nickPrefix] and [nickSuffix], optionally prepending channel status rank (`@`/`+`/`%`).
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

        return TOKEN_REGEX.replace(text) { match ->
            val token = match.value
            val exactHit = lookup[token.lowercase()]
            if (exactHit != null) {
                val (canonicalNick, rank) = exactHit
                val displayNick = if (includeRankPrefix && rank.isNotEmpty()) "$rank$canonicalNick" else canonicalNick
                return@replace "$nickPrefix$displayNick$nickSuffix"
            }
            // RFC 2812 forbids , : ; ! ? . in IRC nicknames; peel trailing punctuation safely
            var end = token.length
            while (end > 0 && token[end - 1] in ",:;!?.") {
                end--
            }
            if (end == 0 || end == token.length) return@replace token
            val core = token.substring(0, end)
            val trailing = token.substring(end)
            val coreHit = lookup[core.lowercase()] ?: return@replace token
            val (canonicalNick, rank) = coreHit
            val displayNick = if (includeRankPrefix && rank.isNotEmpty()) "$rank$canonicalNick" else canonicalNick
            "$nickPrefix$displayNick$nickSuffix$trailing"
        }
    }

    /**
     * Stage 2: Expands whole-token triggers from Classic IRC (34), BDCHAT/Banglish (46),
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
     * Bold, Underline, Italic, and custom prefix/suffix.
     */
    fun applyNormalColor(text: String, config: VColorsConfig): String {
        if (text.isEmpty()) return text
        val colorCode = buildNormalColorCode(config.fg, config.bg)
        val openStyle = buildString {
            append(colorCode)
            if (config.bold) append(MircFormatter.CTRL_BOLD)
            if (config.underline) append(MircFormatter.CTRL_UNDERLINE)
            if (config.italic) append(MircFormatter.CTRL_ITALIC)
        }
        val closeStyle = buildString {
            if (colorCode.isNotEmpty()) append(MircFormatter.CTRL_COLOR)
            if (config.italic) append(MircFormatter.CTRL_ITALIC)
            if (config.underline) append(MircFormatter.CTRL_UNDERLINE)
            if (config.bold) append(MircFormatter.CTRL_BOLD)
        }
        if (openStyle.isEmpty() && config.textPrefix.isEmpty() && config.textSuffix.isEmpty()) {
            return text
        }
        return "${config.textPrefix}$openStyle$text$closeStyle${config.textSuffix}"
    }

    private fun buildNormalColorCode(fg: Int, bg: Int?): String {
        val validFg = fg in 0..98
        val validBg = bg != null && bg in 0..98
        return when {
            validFg && validBg -> "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)},${"%02d".format(bg)}"
            validFg -> "${MircFormatter.CTRL_COLOR}${"%02d".format(fg)}"
            validBg -> "${MircFormatter.CTRL_COLOR}99,${"%02d".format(bg)}"
            else -> ""
        }
    }

    fun applyDesignOrTransformer(text: String, config: VColorsConfig): String {
        val preset = VColorsPresets.byId(config.selectedPresetId) ?: return applyNormalColor(text, config)
        return when (preset) {
            is VColorsPreset.Transformer -> applyTransformer(preset.transformerId, text, config)
            is VColorsPreset.StaticFrame -> applyStaticFrame(preset, text, config.bold)
        }
    }

    fun applyStaticFrame(
        preset: VColorsPreset.StaticFrame,
        text: String,
        boldEnabled: Boolean = false,
    ): String {
        val boldWrap = if (preset.honorsBoldToggle && boldEnabled) MircFormatter.CTRL_BOLD.toString() else ""
        return "$boldWrap${preset.prefix}$text${preset.suffix}$boldWrap"
    }

    fun applyTransformer(
        transformerId: VColorsTransformerId,
        text: String,
        config: VColorsConfig = VColorsConfig(),
    ): String = when (transformerId) {
        VColorsTransformerId.BLOCK -> {
            val blocked = transformBlock(text)
            applyNormalColor(blocked, config)
        }
        VColorsTransformerId.RANDOM_COLOR -> {
            val colored = transformRandomColor(text)
            wrapToggleStyles(colored, bold = config.bold, underline = config.underline, trailingColorReset = true)
        }
        VColorsTransformerId.ASCII -> {
            val transformed = transformAscii(text)
            applyNormalColor(transformed, config)
        }
        VColorsTransformerId.CONFUSION -> {
            val transformed = transformConfusion(text)
            wrapToggleStyles(transformed, bold = config.bold, underline = config.underline, trailingColorReset = true)
        }
        VColorsTransformerId.BLACK_WHITE -> {
            "$BW_FRAME_PREFIX${transformBlackWhite(text)}$BW_FRAME_SUFFIX"
        }
        VColorsTransformerId.MATRIX -> {
            if (config.matrixOledVariant) {
                "$MATRIX_OLED_FRAME_PREFIX${transformMatrixOled(text)}$MATRIX_OLED_FRAME_SUFFIX"
            } else {
                val u = if (config.underline) MircFormatter.CTRL_UNDERLINE.toString() else ""
                val b = if (config.bold) MircFormatter.CTRL_BOLD.toString() else ""
                "$MATRIX_FRAME_PREFIX$u${transformMatrix(text)}${MircFormatter.CTRL_COLOR}$u$b$MATRIX_FRAME_SUFFIX"
            }
        }
    }

    private fun wrapToggleStyles(
        body: String,
        bold: Boolean,
        underline: Boolean,
        trailingColorReset: Boolean,
    ): String {
        val open = buildString {
            if (bold) append(MircFormatter.CTRL_BOLD)
            if (underline) append(MircFormatter.CTRL_UNDERLINE)
        }
        val close = buildString {
            if (trailingColorReset) append(MircFormatter.CTRL_COLOR)
            if (underline) append(MircFormatter.CTRL_UNDERLINE)
            if (bold) append(MircFormatter.CTRL_BOLD)
        }
        return "$open$body$close"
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
                val color = RANDCOL_CYCLE[colorIndex]
                colorIndex = (colorIndex + 1) % RANDCOL_CYCLE.size
                if (ch == ' ') {
                    append('\u00A0')
                } else {
                    append(MircFormatter.CTRL_COLOR).append(color).append(ch)
                }
            }
        }
    }

    /** T3: Exact port of `alias ascii`. */
    fun transformAscii(text: String): String = buildString(text.length * 3 + 6) {
        append("\u0002\u001F\u00031| ")
        for (ch in text) {
            when (ch.lowercaseChar()) {
                'a' -> append("\u000312a")
                'b' -> append('\u00DF')
                'd' -> append('\u00D0')
                'e' -> append("\u00031e")
                'i' -> append("\u00031i")
                'o' -> append("\u00032\u00F0")
                'p' -> append('\u00FE')
                'x' -> append('X')
                'y' -> append('Y')
                else -> append(ch)
            }
        }
    }

    /** T4: Exact port of `alias sublin` (Confusion). */
    fun transformConfusion(text: String): String = buildString(text.length * 6) {
        for (ch in text) {
            when (ch.lowercaseChar()) {
                'a' -> append("\u00034a\u000F")
                'b' -> append("\u00033B\u000F")
                'c' -> append("\u00036c\u000F")
                'd' -> append("\u00037D\u000F")
                'e' -> append("\u00034e\u000F")
                'f' -> append("\u000312F\u000F")
                'g' -> append("\u000313G\u000F")
                'h' -> append("\u0002\u00036H\u000F")
                'i' -> append("\u001F\u00034i\u000F")
                'j' -> append("\u0002J\u000F")
                'k' -> append("\u001F\u00033K\u000F")
                'l' -> append("\u0002L\u000F")
                'm' -> append("\u0002\u00034M\u000F")
                'n' -> append("\u0002\u001F\u00036N\u000F")
                'o' -> append("\u0002\u00034O\u000F")
                'p' -> append("\u0002\u000312P\u000F")
                'q' -> append("\u001FQ\u000F")
                'r' -> append("\u0002\u000313R\u000F")
                's' -> append("\u001F\u00037S\u000F")
                't' -> append("\u0002t\u000F")
                'u' -> append("\u00034u\u000F")
                'v' -> append("\u001F\u0002V\u000F")
                'w' -> append("\u000312\u001FW\u000F")
                'x' -> append("\u0002\u00037X\u000F")
                'y' -> append("\u001FY\u000F")
                'z' -> append("\u00036z\u000F")
                '?' -> append("\u000312\u0002\u00BF\u000315?\u000F")
                else -> append(ch)
            }
        }
    }

    /** T5: Exact port of `alias bw` — alternating (15,1) and (0,1) per character. */
    fun transformBlackWhite(text: String): String = buildString(text.length * 8 + 2) {
        append("\u001F\u0002")
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "15" else "0"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",1").append(ch).append(MircFormatter.CTRL_COLOR)
        }
    }

    /** T6: Exact port of `alias matrix` — alternating (4,0) and (5,0) per character. */
    fun transformMatrix(text: String): String = buildString(text.length * 8 + 2) {
        append("\u0002\u001F")
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "4" else "5"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",0").append(ch).append(MircFormatter.CTRL_COLOR)
        }
    }

    /** T6 OLED variant: Emerald (09) / DarkGreen (03) alternating on Black (01). */
    fun transformMatrixOled(text: String): String = buildString(text.length * 8 + 2) {
        append("\u0002")
        var alt = false
        for (ch in text) {
            val fg = if (!alt) "09" else "03"
            alt = !alt
            append(MircFormatter.CTRL_COLOR).append(fg).append(",01").append(ch).append(MircFormatter.CTRL_COLOR)
        }
    }
}

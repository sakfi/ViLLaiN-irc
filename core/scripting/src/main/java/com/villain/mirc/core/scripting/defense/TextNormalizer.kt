package com.villain.mirc.core.scripting.defense

/**
 * Normalizes IRC text for profanity/evasion detection:
 * 1. Strips mIRC color/control codes.
 * 2. Lowercases and maps common leetspeak digits/symbols to letters.
 * 3. Collapses repeated consecutive characters (e.g. "chhh00da" -> "choda").
 */
object TextNormalizer {
    private val controlCodeRegex = Regex(
        "\\u0003\\d{1,2}(?:,\\d{1,2})?|\\u0004[0-9A-Fa-f]{6}(?:,[0-9A-Fa-f]{6})?|[\\u0002\\u0003\\u0004\\u000F\\u0011\\u0016\\u001D\\u001E\\u001F]"
    )

    fun stripMircCodes(input: String): String = controlCodeRegex.replace(input, "")

    fun normalizeForProfanity(input: String): String {
        val stripped = stripMircCodes(input).lowercase()
        val sb = StringBuilder(stripped.length)
        var prev = '\u0000'
        for (ch in stripped) {
            val mapped = when (ch) {
                '0' -> 'o'
                '1' -> 'i'
                '3' -> 'e'
                '4', '@' -> 'a'
                '5', '$' -> 's'
                '7' -> 't'
                '8' -> 'b'
                else -> ch
            }
            if (mapped.isLetterOrDigit() || mapped.isWhitespace()) {
                if (mapped != prev) {
                    sb.append(mapped)
                    prev = mapped
                }
            }
        }
        return sb.toString().trim()
    }
}

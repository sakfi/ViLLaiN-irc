package com.villain.mirc.core.scripting.defense

/**
 * IRC wildcard mask matcher (* and ?) + BDChat 8-hex host token extractor.
 */
object HostmaskMatcher {
    private val hex8Regex = Regex("\\b([0-9A-Fa-f]{8})\\b")

    fun matchesWildcard(value: String, wildcardMask: String): Boolean {
        var p = 0
        var t = 0
        var starIdx = -1
        var matchIdx = 0

        while (t < value.length) {
            if (p < wildcardMask.length &&
                (wildcardMask[p] == '?' || wildcardMask[p].equals(value[t], ignoreCase = true))
            ) {
                p++
                t++
            } else if (p < wildcardMask.length && wildcardMask[p] == '*') {
                starIdx = p
                matchIdx = t
                p++
            } else if (starIdx != -1) {
                p = starIdx + 1
                matchIdx++
                t = matchIdx
            } else {
                return false
            }
        }

        while (p < wildcardMask.length && wildcardMask[p] == '*') {
            p++
        }

        return p == wildcardMask.length
    }

    /**
     * Extracts 8-character hex tokens from BDChat cloaked hosts
     * (e.g. "C19F03E3.45ABEA06.7CA8E599.IP" -> ["C19F03E3", "45ABEA06", "7CA8E599"]).
     */
    fun extractHex8Tokens(hostOrMask: String): Set<String> =
        hex8Regex.findAll(hostOrMask).map { it.groupValues[1].uppercase() }.toSet()

    fun isWhitelisted(
        nick: String,
        hostmask: String,
        whitelistEntries: Collection<String>,
    ): Boolean {
        val hostTokens = extractHex8Tokens(hostmask)
        return whitelistEntries.any { entry ->
            val trimmed = entry.trim()
            if (trimmed.isEmpty()) return@any false
            when {
                trimmed.equals(nick, ignoreCase = true) -> true
                trimmed.length == 8 && trimmed.uppercase() in hostTokens -> true
                trimmed.contains("*") || trimmed.contains("?") -> matchesWildcard(hostmask, trimmed)
                trimmed.contains("!") || trimmed.contains("@") -> hostmask.equals(trimmed, ignoreCase = true)
                else -> false
            }
        }
    }
}

package com.villain.mirc.core.scripting.defense

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin port of Ultimate_bad_nick_kicker (UBNK) & Ultimate_Pm_Ban.
 */
@Singleton
class BadNickAndPmBanEngine @Inject constructor() {

    fun checkBadNick(
        nick: String,
        hostmask: String,
        patterns: List<Pair<String, Boolean>>,
        whitelist: Collection<String>,
    ): String? {
        if (HostmaskMatcher.isWhitelisted(nick, hostmask, whitelist)) return null
        val normalizedNick = TextNormalizer.normalizeForProfanity(nick)
        for ((pattern, isRegex) in patterns) {
            if (pattern.isBlank()) continue
            val hit = if (isRegex) {
                runCatching { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(nick) }.getOrDefault(false)
            } else {
                nick.contains(pattern, ignoreCase = true) || normalizedNick.contains(pattern.lowercase())
            }
            if (hit) return "Bad nick matched: $pattern"
        }
        return null
    }

    fun checkPmAbuse(
        nick: String,
        hostmask: String,
        rawMessage: String,
        badWords: Set<String>,
        whitelist: Collection<String>,
    ): String? {
        if (HostmaskMatcher.isWhitelisted(nick, hostmask, whitelist)) return null
        val normalized = TextNormalizer.normalizeForProfanity(rawMessage)
        val matched = badWords.firstOrNull { w ->
            w.isNotBlank() && Regex("\\b${Regex.escape(TextNormalizer.normalizeForProfanity(w))}\\b").containsMatchIn(normalized)
        }
        return matched?.let { "PM abuse word matched" }
    }
}

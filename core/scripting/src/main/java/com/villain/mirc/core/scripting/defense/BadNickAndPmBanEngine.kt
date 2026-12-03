package com.villain.mirc.core.scripting.defense

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin port of Ultimate_bad_nick_kicker (UBNK) & Ultimate_Pm_Ban.
 * Pre-compiles and LRU-caches regex patterns to avoid per-message Regex recompilation.
 */
@Singleton
class BadNickAndPmBanEngine @Inject constructor() {

    private class CompiledRegexEntry(val regex: Regex?)

    private val badNickRegexLock = Any()
    private val badNickRegexCache = object : LinkedHashMap<String, CompiledRegexEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CompiledRegexEntry>?): Boolean =
            size > MAX_REGEX_CACHE_ENTRIES
    }

    private val pmWordRegexLock = Any()
    private val pmWordRegexCache = object : LinkedHashMap<String, Regex>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>?): Boolean =
            size > MAX_REGEX_CACHE_ENTRIES
    }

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
                getOrCompileBadNickRegex(pattern)?.containsMatchIn(nick) ?: false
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
            if (w.isBlank()) return@firstOrNull false
            val normalizedWord = TextNormalizer.normalizeForProfanity(w)
            normalizedWord.isNotBlank() && getOrCompilePmWordRegex(normalizedWord).containsMatchIn(normalized)
        }
        return matched?.let { "PM abuse word matched" }
    }

    internal fun cachedBadNickPatternCount(): Int = synchronized(badNickRegexLock) { badNickRegexCache.size }

    internal fun cachedPmWordPatternCount(): Int = synchronized(pmWordRegexLock) { pmWordRegexCache.size }

    private fun getOrCompileBadNickRegex(pattern: String): Regex? =
        synchronized(badNickRegexLock) {
            badNickRegexCache.getOrPut(pattern) {
                CompiledRegexEntry(runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull())
            }.regex
        }

    private fun getOrCompilePmWordRegex(normalizedWord: String): Regex =
        synchronized(pmWordRegexLock) {
            pmWordRegexCache.getOrPut(normalizedWord) {
                Regex("\\b${Regex.escape(normalizedWord)}\\b")
            }
        }

    companion object {
        private const val MAX_REGEX_CACHE_ENTRIES = 512
    }
}

package com.villain.mirc.core.scripting.defense

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class UdsConfig(
    val masterEnabled: Boolean = true,
    val floodEnabled: Boolean = true,
    val inviteEnabled: Boolean = true,
    val profanityEnabled: Boolean = true,
    val badNickEnabled: Boolean = true,
    val pmBanEnabled: Boolean = false,
    val autoOpEnabled: Boolean = true,
    val floodMaxLines: Int = 4,
    val floodWindowMs: Long = 3_000L,
    val repeatThreshold: Int = 3,
    val ctcpThreshold: Int = 3,
    val cycleThreshold: Int = 3,
    val threatActionThreshold: Int = 70,
    val banDurationSec: Long = 1_800L,
)

data class ThreatRadarEntry(
    val key: String,
    val nick: String,
    val hostmask: String,
    val channel: String,
    val score: Int,
    val lastReason: String,
    val updatedAtMillis: Long,
)

data class DefenseVerdict(
    val shouldPunish: Boolean,
    val reason: String,
    val addedScore: Int,
    val totalScore: Int,
)

/**
 * Pure-Kotlin port of Ultimate Defense Suite (UDS).
 * Deterministic sliding-window flood, repeat, CTCP, join/part cycle, invite/ad,
 * and leetspeak Bangla/English profanity engine with 0-100 heuristic threat radar (@UDS_Radar).
 * Zero AI / LLM calls.
 */
@Singleton
class UltimateDefenseEngine @Inject constructor() {

    private val _config = MutableStateFlow(UdsConfig())
    val config: StateFlow<UdsConfig> = _config.asStateFlow()

    private val _radar = MutableStateFlow<List<ThreatRadarEntry>>(emptyList())
    val radar: StateFlow<List<ThreatRadarEntry>> = _radar.asStateFlow()

    private val lineTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val lastMessages = ConcurrentHashMap<String, Pair<String, Int>>()
    private val ctcpTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val cycleTimestamps = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val scores = ConcurrentHashMap<String, ThreatRadarEntry>()

    private val inviteRegex = Regex(
        "(?i)(discord\\.gg/|discord\\.com/invite/|t\\.me/|telegram\\.me/|chat\\.whatsapp\\.com/|irc://|join\\s+#[a-z0-9_\\-]+)"
    )

    fun updateConfig(transform: (UdsConfig) -> UdsConfig) {
        _config.update(transform)
    }

    fun evaluateChannelMessage(
        channel: String,
        nick: String,
        hostmask: String,
        rawMessage: String,
        nowMs: Long = System.currentTimeMillis(),
        customBadWords: Set<String> = emptySet(),
        whitelist: Collection<String> = emptyList(),
        isOp: Boolean = false,
    ): DefenseVerdict {
        val cfg = _config.value
        if (!cfg.masterEnabled || isOp || isServiceNick(nick) ||
            HostmaskMatcher.isWhitelisted(nick, hostmask, whitelist)
        ) {
            return DefenseVerdict(false, "", 0, 0)
        }

        val key = "${channel.lowercase()}:${nick.lowercase()}"
        val cleanText = TextNormalizer.stripMircCodes(rawMessage)
        val reasons = mutableListOf<String>()
        var delta = 0

        // 1. Sliding-window line flood
        if (cfg.floodEnabled) {
            val deque = lineTimestamps.getOrPut(key) { ArrayDeque() }
            synchronized(deque) {
                deque.addLast(nowMs)
                while (deque.isNotEmpty() && nowMs - deque.first() > cfg.floodWindowMs) {
                    deque.removeFirst()
                }
                if (deque.size >= cfg.floodMaxLines) {
                    reasons.add("Line flood (${deque.size}/${cfg.floodWindowMs / 1000}s)")
                    delta += 45
                    deque.clear()
                }
            }

            // 2. Repeat message spam (atomic per-key update)
            val norm = cleanText.trim().lowercase()
            if (norm.isNotEmpty()) {
                var repeatTriggered = 0
                lastMessages.compute(key) { _, prev ->
                    val count = if (prev != null && prev.first == norm) prev.second + 1 else 1
                    if (count >= cfg.repeatThreshold) {
                        repeatTriggered = count
                        null
                    } else {
                        norm to count
                    }
                }
                if (repeatTriggered > 0) {
                    reasons.add("Repeat spam (${repeatTriggered}x)")
                    delta += 40
                }
            }
        }

        // 3. Invite & Advertising defense
        if (cfg.inviteEnabled && inviteRegex.containsMatchIn(cleanText)) {
            reasons.add("Unauthorized invite/ad link")
            delta += 75
        }

        // 4. Leetspeak-normalized Bangla & English profanity
        if (cfg.profanityEnabled) {
            val normalized = TextNormalizer.normalizeForProfanity(rawMessage)
            val matchedDefault = DEFAULT_BAD_WORD_REGEXES.any { it.containsMatchIn(normalized) }
            val matchedCustom = !matchedDefault && customBadWords.any { rawWord ->
                val w = TextNormalizer.normalizeForProfanity(rawWord)
                w.isNotBlank() && Regex("\\b${Regex.escape(w)}\\b").containsMatchIn(normalized)
            }
            if (matchedDefault || matchedCustom) {
                reasons.add("Banned word detected")
                delta += 80
            }
        }

        if (delta == 0) return DefenseVerdict(false, "", 0, scores[key]?.score ?: 0)
        return recordThreat(key, nick, hostmask, channel, delta, reasons.joinToString("; "), nowMs, cfg.threatActionThreshold)
    }

    fun evaluateCtcp(
        channel: String,
        nick: String,
        hostmask: String,
        nowMs: Long = System.currentTimeMillis(),
        whitelist: Collection<String> = emptyList(),
        isOp: Boolean = false,
    ): DefenseVerdict {
        val cfg = _config.value
        if (!cfg.masterEnabled || !cfg.floodEnabled || isOp || isServiceNick(nick) ||
            HostmaskMatcher.isWhitelisted(nick, hostmask, whitelist)
        ) {
            return DefenseVerdict(false, "", 0, 0)
        }
        val key = "${channel.lowercase()}:${nick.lowercase()}"
        val deque = ctcpTimestamps.getOrPut(key) { ArrayDeque() }
        val triggered = synchronized(deque) {
            deque.addLast(nowMs)
            while (deque.isNotEmpty() && nowMs - deque.first() > 5_000L) deque.removeFirst()
            if (deque.size >= cfg.ctcpThreshold) {
                deque.clear()
                true
            } else {
                false
            }
        }
        return if (triggered) {
            recordThreat(key, nick, hostmask, channel, 75, "CTCP flood", nowMs, cfg.threatActionThreshold)
        } else {
            DefenseVerdict(false, "", 0, scores[key]?.score ?: 0)
        }
    }

    fun evaluateJoinCycle(
        channel: String,
        nick: String,
        hostmask: String,
        nowMs: Long = System.currentTimeMillis(),
        whitelist: Collection<String> = emptyList(),
    ): DefenseVerdict {
        val cfg = _config.value
        if (!cfg.masterEnabled || !cfg.floodEnabled || isServiceNick(nick) ||
            HostmaskMatcher.isWhitelisted(nick, hostmask, whitelist)
        ) {
            return DefenseVerdict(false, "", 0, 0)
        }
        val key = "${channel.lowercase()}:${nick.lowercase()}"
        val deque = cycleTimestamps.getOrPut(key) { ArrayDeque() }
        val triggered = synchronized(deque) {
            deque.addLast(nowMs)
            while (deque.isNotEmpty() && nowMs - deque.first() > 15_000L) deque.removeFirst()
            if (deque.size >= cfg.cycleThreshold) {
                deque.clear()
                true
            } else {
                false
            }
        }
        return if (triggered) {
            recordThreat(key, nick, hostmask, channel, 70, "Join/Part flood cycle", nowMs, cfg.threatActionThreshold)
        } else {
            DefenseVerdict(false, "", 0, scores[key]?.score ?: 0)
        }
    }

    fun recordExternalThreat(
        channel: String,
        nick: String,
        hostmask: String,
        delta: Int,
        reason: String,
        nowMs: Long = System.currentTimeMillis(),
    ): DefenseVerdict {
        val key = "${channel.lowercase()}:${nick.lowercase()}"
        return recordThreat(key, nick, hostmask, channel, delta, reason, nowMs, _config.value.threatActionThreshold)
    }

    fun clearRadarEntry(key: String) {
        scores.remove(key)
        publishRadar()
    }

    fun clearAllRadar() {
        scores.clear()
        publishRadar()
    }

    private fun recordThreat(
        key: String,
        nick: String,
        hostmask: String,
        channel: String,
        delta: Int,
        reason: String,
        nowMs: Long,
        threshold: Int,
    ): DefenseVerdict {
        val updated = scores.compute(key) { _, prev ->
            val newScore = ((prev?.score ?: 0) + delta).coerceIn(0, 100)
            ThreatRadarEntry(
                key = key,
                nick = nick,
                hostmask = hostmask,
                channel = channel,
                score = newScore,
                lastReason = reason,
                updatedAtMillis = nowMs,
            )
        }!!
        publishRadar()
        return DefenseVerdict(
            shouldPunish = updated.score >= threshold,
            reason = reason,
            addedScore = delta,
            totalScore = updated.score,
        )
    }

    private fun publishRadar() {
        _radar.value = scores.values.sortedByDescending { it.score }
    }

    private fun isServiceNick(nick: String): Boolean =
        nick.lowercase() in SERVICE_NICKS

    companion object {
        val DEFAULT_BAD_WORDS: Set<String> = setOf(
            "shuyorer", "maagi", "nengta", "shuyor", "maagir", "jaroz",
            "choda", "chod", "chudbi", "magi", "magir", "charal", "zaroz",
        )

        private val DEFAULT_BAD_WORD_REGEXES: List<Regex> = DEFAULT_BAD_WORDS.map { word ->
            Regex("\\b${Regex.escape(word)}\\b")
        }

        private val SERVICE_NICKS: Set<String> = setOf(
            "nickserv", "chanserv", "memoserv", "operserv", "botserv", "hostserv", "global",
        )
    }
}

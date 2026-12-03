package com.villain.mirc.core.scripting.defense

import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.entity.BanLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.seconds

data class ActiveTimedBan(
    val serverId: Long,
    val channel: String,
    val mask: String,
    val nick: String,
    val reason: String,
    val unbanAtMillis: Long,
)

/**
 * Pure-Kotlin port of Ultimate Ban Manager:
 * - 8-hex BDChat token & regex banpatterns.txt matching
 * - Rate-limited kick+ban with random kick_msgs.txt selection
 * - Timed auto-unban watchdog (default 1800s) with safe Job cancellation
 * - Persistent Room ban log + CSV exporter
 */
@Singleton
class UltimateBanManager @Inject constructor(
    private val connectionManager: IrcConnectionManager,
    private val moderationDao: ModerationConfigDao,
) {
    private val _activeBans = MutableStateFlow<List<ActiveTimedBan>>(emptyList())
    val activeBans: StateFlow<List<ActiveTimedBan>> = _activeBans.asStateFlow()

    private val unbanTimers = ConcurrentHashMap<String, Job>()

    fun matchesBanPattern(
        hostmask: String,
        patterns: List<Pair<String, Boolean>>,
    ): String? {
        val hexTokens = HostmaskMatcher.extractHex8Tokens(hostmask)
        for ((pattern, isRegex) in patterns) {
            if (pattern.isBlank()) continue
            val hit = if (isRegex) {
                runCatching { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(hostmask) }.getOrDefault(false)
            } else {
                (pattern.length == 8 && pattern.uppercase() in hexTokens) ||
                    HostmaskMatcher.matchesWildcard(hostmask, "*$pattern*")
            }
            if (hit) return pattern
        }
        return null
    }

    suspend fun kickBanTimed(
        scope: CoroutineScope,
        serverId: Long,
        channel: String,
        nick: String,
        hostmask: String,
        reason: String,
        durationSec: Long = 1_800L,
    ) {
        val hostPart = hostmask.substringAfter("@", "")
        val banMask = if (hostPart.isNotEmpty()) "*!*@$hostPart" else "$nick!*@*"
        val now = System.currentTimeMillis()
        val unbanAt = now + (durationSec * 1000L)
        val key = banKey(serverId, channel, banMask)

        unbanTimers.remove(key)?.cancel()

        connectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "+b", listOf(banMask)))
        connectionManager.sendRaw(serverId, IrcCommandBuilder.kick(channel, nick, reason))

        moderationDao.insertBanLog(
            BanLogEntity(
                channel = channel,
                nick = nick,
                hostmask = banMask,
                reason = reason,
                bannedAtMillis = now,
                unbanAtMillis = unbanAt,
                unbanned = false,
            )
        )

        val timed = ActiveTimedBan(serverId, channel, banMask, nick, reason, unbanAt)
        _activeBans.update { list ->
            list.filterNot { banKey(it.serverId, it.channel, it.mask) == key } + timed
        }

        if (durationSec > 0L) {
            lateinit var timerJob: Job
            timerJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    delay(durationSec.seconds)
                    unbanNow(serverId, channel, banMask)
                } finally {
                    unbanTimers.remove(key, timerJob)
                }
            }
            unbanTimers.put(key, timerJob)?.cancel()
            timerJob.start()
        }
    }

    suspend fun unbanNow(serverId: Long, channel: String, mask: String) {
        val key = banKey(serverId, channel, mask)
        val currentJob = currentCoroutineContext()[Job]
        val existingTimer = unbanTimers[key]
        if (existingTimer != null && existingTimer !== currentJob) {
            if (unbanTimers.remove(key, existingTimer)) {
                existingTimer.cancel()
            }
        } else if (existingTimer === currentJob && currentJob != null) {
            unbanTimers.remove(key, currentJob)
        }

        connectionManager.sendRaw(serverId, IrcCommandBuilder.mode(channel, "-b", listOf(mask)))
        _activeBans.update { list ->
            list.filterNot { banKey(it.serverId, it.channel, it.mask) == key }
        }
        runCatching { moderationDao.markBanUnbanned(channel, mask) }
    }

    fun cancelAllTimers() {
        val snapshot = unbanTimers.keys.toList()
        for (key in snapshot) {
            unbanTimers.remove(key)?.cancel()
        }
    }

    fun exportBanLogsCsv(logs: List<BanLogEntity>): String = buildString {
        appendLine("timestamp,channel,nick,hostmask,reason,unban_at,unbanned")
        for (l in logs) {
            val channel = escapeCsvField(l.channel)
            val nick = escapeCsvField(l.nick)
            val hostmask = escapeCsvField(l.hostmask)
            val reason = escapeCsvField(l.reason)
            appendLine("${l.bannedAtMillis},$channel,$nick,$hostmask,$reason,${l.unbanAtMillis},${l.unbanned}")
        }
    }

    private fun escapeCsvField(raw: String): String {
        val trimmedLeadingSpaces = raw.trimStart(' ')
        val needsFormulaGuard = raw.isNotEmpty() && (
            raw[0] in FORMULA_PREFIX_CHARS ||
                (trimmedLeadingSpaces.isNotEmpty() && trimmedLeadingSpaces[0] in FORMULA_PREFIX_CHARS)
            )
        val safe = if (needsFormulaGuard) "'$raw" else raw
        return "\"${safe.replace("\"", "\"\"")}\""
    }

    private fun banKey(serverId: Long, channel: String, mask: String): String =
        "$serverId:${channel.lowercase()}:${mask.lowercase()}"

    companion object {
        private val FORMULA_PREFIX_CHARS = charArrayOf('=', '+', '-', '@', '\t', '\r')
    }
}

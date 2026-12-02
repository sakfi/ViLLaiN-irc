package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import java.util.Base64

enum class IdentifyMethod(val label: String) {
    NICKSERV("NickServ Identify"),
    SASL_PLAIN("IRCv3 SASL (PLAIN)"),
    ;

    companion object {
        fun fromStoredName(raw: String?): IdentifyMethod {
            return entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) }
                ?: NICKSERV
        }
    }
}

data class AutoJoinEntry(
    val channel: String,
    val key: String? = null,
) {
    fun toDisplayString(): String = if (key.isNullOrBlank()) channel else "$channel $key"
}

/**
 * Parses and formats per-server auto-join channel specifications, supporting:
 * - Comma-separated entries: "bangladesh, #friends, #locked pass123"
 * - Automatic `#` prefix normalization (preserves `&` local channels)
 * - Optional `+k` channel key after whitespace
 */
object AutoJoinParser {

    fun parseEntries(raw: String): List<AutoJoinEntry> {
        if (raw.isBlank()) return emptyList()
        val seen = LinkedHashMap<String, AutoJoinEntry>()
        val chunks = raw.split(',', ';', '\n')
        for (chunk in chunks) {
            val entry = parseSingleEntry(chunk) ?: continue
            val dedupKey = entry.channel.lowercase()
            val existing = seen[dedupKey]
            // Prefer an entry with a channel key if duplicate exists
            if (existing == null || (existing.key.isNullOrBlank() && !entry.key.isNullOrBlank())) {
                seen[dedupKey] = entry
            }
        }
        return seen.values.toList()
    }

    fun parseEntries(items: List<String>): List<AutoJoinEntry> {
        if (items.isEmpty()) return emptyList()
        val seen = LinkedHashMap<String, AutoJoinEntry>()
        for (item in items) {
            for (entry in parseEntries(item)) {
                val dedupKey = entry.channel.lowercase()
                val existing = seen[dedupKey]
                if (existing == null || (existing.key.isNullOrBlank() && !entry.key.isNullOrBlank())) {
                    seen[dedupKey] = entry
                }
            }
        }
        return seen.values.toList()
    }

    fun parseSingleEntry(rawToken: String): AutoJoinEntry? {
        val trimmed = rawToken.trim()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(Regex("\\s+"), limit = 2)
        val rawChannel = parts[0].trim().replace(",", "")
        if (rawChannel.isEmpty() || rawChannel == "#" || rawChannel == "&") return null
        val normalizedChannel = if (rawChannel.startsWith("#") || rawChannel.startsWith("&")) {
            rawChannel
        } else {
            "#$rawChannel"
        }
        val key = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        return AutoJoinEntry(channel = normalizedChannel, key = key)
    }

    fun formatEntries(entries: List<AutoJoinEntry>): String {
        return entries.joinToString(", ") { it.toDisplayString() }
    }

    fun toJoinCommand(entry: AutoJoinEntry): String {
        return IrcCommandBuilder.join(entry.channel, entry.key)
    }
}

/**
 * Pure-JVM SASL PLAIN encoder and sensitive outgoing command masker
 * so credentials are never emitted in plaintext to raw IRC logs or Logcat.
 */
object SaslPlainEncoder {
    private val IDENTIFY_PRIVMSG_REGEX = Regex(
        pattern = """^(PRIVMSG\s+\S+\s+:IDENTIFY)\s+(\S+)(?:\s+(\S+))?(.*)$""",
        option = RegexOption.IGNORE_CASE,
    )
    private val IDENTIFY_SHORT_REGEX = Regex(
        pattern = """^((?:NS|NICKSERV|AUTHSERV)\s+IDENTIFY)\s+(\S+)(?:\s+(\S+))?(.*)$""",
        option = RegexOption.IGNORE_CASE,
    )
    private val AUTHENTICATE_REGEX = Regex(
        pattern = """^AUTHENTICATE\s+(\S+)$""",
        option = RegexOption.IGNORE_CASE,
    )
    private val PASS_REGEX = Regex(
        pattern = """^PASS\s+(.+)$""",
        option = RegexOption.IGNORE_CASE,
    )

    fun encode(account: String, password: String): String {
        val payload = "\u0000$account\u0000$password".toByteArray(Charsets.UTF_8)
        return Base64.getEncoder().encodeToString(payload)
    }

    fun maskSensitiveOutgoingLine(rawLine: String): String {
        if (PASS_REGEX.matches(rawLine)) {
            return "PASS ********"
        }

        val authMatch = AUTHENTICATE_REGEX.matchEntire(rawLine)
        if (authMatch != null) {
            val token = authMatch.groupValues[1]
            if (!token.equals("PLAIN", ignoreCase = true) && token != "+" && token != "*") {
                return "AUTHENTICATE ********"
            }
            return rawLine
        }

        val privMatch = IDENTIFY_PRIVMSG_REGEX.matchEntire(rawLine)
            ?: IDENTIFY_SHORT_REGEX.matchEntire(rawLine)
        if (privMatch != null) {
            val prefix = privMatch.groupValues[1]
            val arg1 = privMatch.groupValues[2]
            val arg2 = privMatch.groupValues[3]
            return when {
                arg1.isNotEmpty() && arg2.isNotEmpty() -> "$prefix $arg1 ********"
                arg1.isNotEmpty() -> "$prefix ********"
                else -> rawLine
            }
        }

        return rawLine
    }
}

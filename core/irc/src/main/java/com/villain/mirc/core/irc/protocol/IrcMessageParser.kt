package com.villain.mirc.core.irc.protocol

import com.villain.mirc.core.irc.Hostmask

data class ParsedIrcMessage(
    val tags: Map<String, String> = emptyMap(),
    val prefix: String? = null,
    val command: String,
    val params: List<String> = emptyList(),
) {
    val hostmask: Hostmask? by lazy { prefix?.let(Hostmask::parse) }
    val numeric: Int? get() = command.toIntOrNull()
    val trailing: String get() = params.lastOrNull().orEmpty()
}

data class ParsedCtcp(
    val command: String,
    val args: String,
)

/**
 * Pure-Kotlin RFC 1459 / IRCv3 message parser and command builder.
 */
object IrcMessageParser {

    fun parse(rawLine: String): ParsedIrcMessage? {
        var line = rawLine.trimEnd('\r', '\n')
        if (line.isBlank()) return null

        var idx = 0
        val tags = linkedMapOf<String, String>()

        // 1. Optional IRCv3 @tags
        if (line.startsWith("@")) {
            val spaceIdx = line.indexOf(' ')
            if (spaceIdx < 0) return null
            val rawTags = line.substring(1, spaceIdx)
            for (tagEntry in rawTags.split(';')) {
                if (tagEntry.isEmpty()) continue
                val eq = tagEntry.indexOf('=')
                if (eq > 0) {
                    val key = tagEntry.substring(0, eq)
                    val value = unescapeTagValue(tagEntry.substring(eq + 1))
                    tags[key] = value
                } else {
                    tags[tagEntry] = ""
                }
            }
            idx = skipSpaces(line, spaceIdx + 1)
        }

        // 2. Optional :prefix
        var prefix: String? = null
        if (idx < line.length && line[idx] == ':') {
            val spaceIdx = line.indexOf(' ', idx + 1)
            if (spaceIdx < 0) return null
            prefix = line.substring(idx + 1, spaceIdx)
            idx = skipSpaces(line, spaceIdx + 1)
        }

        if (idx >= line.length) return null

        // 3. Command
        val cmdEnd = line.indexOf(' ', idx).let { if (it < 0) line.length else it }
        val command = line.substring(idx, cmdEnd).uppercase()
        idx = skipSpaces(line, cmdEnd)

        // 4. Params + optional :trailing
        val params = mutableListOf<String>()
        while (idx < line.length) {
            if (line[idx] == ':') {
                params.add(line.substring(idx + 1))
                break
            }
            val nextSpace = line.indexOf(' ', idx)
            if (nextSpace < 0) {
                params.add(line.substring(idx))
                break
            }
            params.add(line.substring(idx, nextSpace))
            idx = skipSpaces(line, nextSpace + 1)
        }

        return ParsedIrcMessage(
            tags = tags,
            prefix = prefix,
            command = command,
            params = params,
        )
    }

    fun parseCtcp(message: String): ParsedCtcp? {
        if (message.length < 2 || message.first() != '\u0001') return null
        val stripped = if (message.last() == '\u0001') {
            message.substring(1, message.length - 1)
        } else {
            message.substring(1)
        }
        val space = stripped.indexOf(' ')
        return if (space < 0) {
            ParsedCtcp(command = stripped.uppercase(), args = "")
        } else {
            ParsedCtcp(
                command = stripped.substring(0, space).uppercase(),
                args = stripped.substring(space + 1),
            )
        }
    }

    private fun skipSpaces(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i] == ' ') i++
        return i
    }

    private fun unescapeTagValue(raw: String): String {
        if (!raw.contains('\\')) return raw
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    ':' -> sb.append(';')
                    's' -> sb.append(' ')
                    '\\' -> sb.append('\\')
                    'r' -> sb.append('\r')
                    'n' -> sb.append('\n')
                    else -> sb.append(raw[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }
}

object IrcCommandBuilder {
    fun capLs302() = "CAP LS 302"
    fun capReq(caps: Collection<String>) = "CAP REQ :${caps.joinToString(" ")}"
    fun capEnd() = "CAP END"
    fun pass(password: String): String {
        val safe = sanitize(password)
        return if (safe.contains(' ') || safe.startsWith(':')) "PASS :$safe" else "PASS $safe"
    }
    fun authenticate(payload: String) = "AUTHENTICATE $payload"
    fun nick(nick: String) = "NICK ${sanitize(nick)}"
    fun user(ident: String, realName: String): String {
        val safeIdent = sanitize(ident).trim().replace(Regex("\\s+"), "_").ifBlank { "ViLLaiN_Irc" }
        val safeRealName = sanitize(realName).trim().ifBlank { "ViLLaiN Irc Android" }
        return "USER $safeIdent 0 * :$safeRealName"
    }
    fun pong(token: String): String {
        val safe = sanitize(token)
        return when {
            safe.isEmpty() -> "PONG"
            safe.contains(' ') || safe.startsWith(':') -> "PONG :$safe"
            else -> "PONG $safe"
        }
    }
    fun ping(token: String) = "PING :${sanitize(token)}"
    fun join(channel: String, key: String? = null) =
        if (key.isNullOrBlank()) "JOIN ${sanitize(channel)}" else "JOIN ${sanitize(channel)} ${sanitize(key)}"
    fun part(channel: String, reason: String = "") =
        if (reason.isBlank()) "PART ${sanitize(channel)}" else "PART ${sanitize(channel)} :${sanitize(reason)}"
    fun privMsg(target: String, text: String) = "PRIVMSG ${sanitize(target)} :${sanitize(text)}"
    fun notice(target: String, text: String) = "NOTICE ${sanitize(target)} :${sanitize(text)}"
    fun action(target: String, text: String) = "PRIVMSG ${sanitize(target)} :\u0001ACTION ${sanitize(text)}\u0001"
    fun ctcp(target: String, command: String, args: String = ""): String {
        val cleanCmd = sanitize(command).uppercase()
        val payload = if (args.isBlank()) cleanCmd else "$cleanCmd ${sanitize(args)}"
        return "PRIVMSG ${sanitize(target)} :\u0001$payload\u0001"
    }
    fun topic(channel: String, topic: String? = null): String =
        if (topic == null) "TOPIC ${sanitize(channel)}" else "TOPIC ${sanitize(channel)} :${sanitize(topic)}"
    fun whois(nick: String) = "WHOIS ${sanitize(nick)}"
    fun whowas(nick: String) = "WHOWAS ${sanitize(nick)}"
    fun monitor(add: Boolean, nick: String) = "MONITOR ${if (add) "+" else "-"} ${sanitize(nick)}"
    fun who(target: String) = "WHO ${sanitize(target)}"
    fun mode(target: String, modes: String = "", args: List<String> = emptyList()): String = buildString {
        append("MODE ").append(sanitize(target))
        if (modes.isNotBlank()) append(' ').append(sanitize(modes))
        if (args.isNotEmpty()) append(' ').append(args.joinToString(" ") { sanitize(it) })
    }
    fun kick(channel: String, nick: String, reason: String = "") =
        if (reason.isBlank()) "KICK ${sanitize(channel)} ${sanitize(nick)}"
        else "KICK ${sanitize(channel)} ${sanitize(nick)} :${sanitize(reason)}"
    fun kill(nick: String, reason: String = "Killed by operator") =
        "KILL ${sanitize(nick)} :${sanitize(reason.ifBlank { "Killed by operator" })}"
    fun gline(mask: String, duration: String = "1d", reason: String = "Global network ban") =
        "GLINE ${sanitize(mask)} ${sanitize(duration.ifBlank { "1d" })} :${sanitize(reason.ifBlank { "Global network ban" })}"
    fun kline(mask: String, duration: String = "1d", reason: String = "Local server ban") =
        "KLINE ${sanitize(mask)} ${sanitize(duration.ifBlank { "1d" })} :${sanitize(reason.ifBlank { "Local server ban" })}"
    fun zline(ip: String, duration: String = "1d", reason: String = "Global IP ban") =
        "ZLINE ${sanitize(ip)} ${sanitize(duration.ifBlank { "1d" })} :${sanitize(reason.ifBlank { "Global IP ban" })}"
    fun shun(mask: String, duration: String = "1h", reason: String = "Shunned") =
        "SHUN ${sanitize(mask)} ${sanitize(duration.ifBlank { "1h" })} :${sanitize(reason.ifBlank { "Shunned" })}"
    fun sajoin(nick: String, channel: String) =
        "SAJOIN ${sanitize(nick)} ${sanitize(channel)}"
    fun sapart(nick: String, channel: String, reason: String = "") =
        if (reason.isBlank()) "SAPART ${sanitize(nick)} ${sanitize(channel)}"
        else "SAPART ${sanitize(nick)} ${sanitize(channel)} :${sanitize(reason)}"
    fun samode(channel: String, modes: String, args: List<String> = emptyList()): String = buildString {
        append("SAMODE ").append(sanitize(channel))
        if (modes.isNotBlank()) append(' ').append(sanitize(modes))
        if (args.isNotEmpty()) append(' ').append(args.joinToString(" ") { sanitize(it) })
    }
    fun chghost(nick: String, newHost: String) =
        "CHGHOST ${sanitize(nick)} ${sanitize(newHost)}"
    fun chgident(nick: String, newIdent: String) =
        "CHGIDENT ${sanitize(nick)} ${sanitize(newIdent)}"
    fun away(reason: String = "") =
        if (reason.isBlank()) "AWAY" else "AWAY :${sanitize(reason)}"
    fun quit(reason: String = "ViLLaiN mIRC Android") = "QUIT :${sanitize(reason)}"

    private fun sanitize(value: String): String =
        value.replace("\r", "").replace("\n", "")
}

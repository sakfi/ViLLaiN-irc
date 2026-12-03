package com.villain.mirc.core.irc.protocol

import com.villain.mirc.core.irc.Hostmask
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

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
 * Buffered raw-byte IRC line reader that decodes valid UTF-8 strictly and falls back to
 * Windows-1252 / ISO-8859-1 when legacy IRCds or clients emit non-UTF-8 bytes, preventing
 * CharacterCodingException crashes in the socket read loop.
 */
class IrcLineReader(
    private val channel: ByteReadChannel,
    private val maxLineBytes: Int = DEFAULT_MAX_LINE_BYTES,
) {
    private val chunkBuffer = ByteArray(4096)
    private var chunkPos = 0
    private var chunkLimit = 0
    private var eofReached = false

    suspend fun readLine(): String? {
        if (eofReached && chunkPos >= chunkLimit) return null

        val lineOut = ByteArrayOutputStream(256)
        var sawAnyByte = false
        var overflowed = false

        while (true) {
            if (chunkPos >= chunkLimit) {
                val read = channel.readAvailable(chunkBuffer, 0, chunkBuffer.size)
                if (read <= 0) {
                    eofReached = true
                    break
                }
                chunkPos = 0
                chunkLimit = read
            }

            while (chunkPos < chunkLimit) {
                val b = chunkBuffer[chunkPos++]
                sawAnyByte = true
                if (b == LF_BYTE) {
                    return decodeTrimmedBytes(lineOut.toByteArray())
                }
                if (!overflowed) {
                    if (lineOut.size() < maxLineBytes) {
                        lineOut.write(b.toInt() and 0xFF)
                    } else {
                        overflowed = true
                    }
                }
            }
        }

        if (!sawAnyByte) return null
        return decodeTrimmedBytes(lineOut.toByteArray())
    }

    private fun decodeTrimmedBytes(raw: ByteArray): String {
        var end = raw.size
        while (end > 0 && raw[end - 1] == CR_BYTE) {
            end--
        }
        val trimmed = if (end == raw.size) raw else raw.copyOf(end)
        return IrcMessageParser.decodeLineBytes(trimmed)
    }

    companion object {
        const val DEFAULT_MAX_LINE_BYTES = 32_768
        private const val LF_BYTE: Byte = '\n'.code.toByte()
        private const val CR_BYTE: Byte = '\r'.code.toByte()
    }
}

/**
 * Pure-Kotlin RFC 1459 / IRCv3 message parser and command builder.
 */
object IrcMessageParser {

    private val FALLBACK_LEGACY_CHARSET: Charset = runCatching {
        Charset.forName("windows-1252")
    }.getOrDefault(Charsets.ISO_8859_1)

    /**
     * Decodes a raw IRC wire line as strict UTF-8, falling back to Windows-1252 (superset of
     * ISO-8859-1) when invalid UTF-8 sequences are encountered, and strips NUL (`\u0000`) bytes.
     */
    fun decodeLineBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val decoded = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, FALLBACK_LEGACY_CHARSET)
        }
        return decoded.replace("\u0000", "")
    }

    fun parse(rawLine: String): ParsedIrcMessage? {
        val line = rawLine.trimEnd('\r', '\n').replace("\u0000", "")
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
    const val MAX_IRC_LINE_BYTES = 512
    const val SASL_CHUNK_SIZE = 400
    private const val CRLF_BYTES = 2

    fun capLs302() = "CAP LS 302"
    fun capReq(caps: Collection<String>) = "CAP REQ :${caps.joinToString(" ")}"
    fun capEnd() = "CAP END"
    fun pass(password: String): String {
        val safe = sanitize(password)
        return if (safe.contains(' ') || safe.startsWith(':')) "PASS :$safe" else "PASS $safe"
    }
    fun authenticate(payload: String) = "AUTHENTICATE ${sanitize(payload)}"

    /**
     * Splits an IRCv3 SASL Base64 payload into 400-byte `AUTHENTICATE` frames, appending a
     * trailing `AUTHENTICATE +` whenever the payload is empty or an exact multiple of 400 bytes.
     */
    fun authenticateChunks(payload: String): List<String> {
        val safe = sanitize(payload)
        if (safe.isEmpty()) return listOf("AUTHENTICATE +")
        val lines = mutableListOf<String>()
        var offset = 0
        while (offset < safe.length) {
            val end = (offset + SASL_CHUNK_SIZE).coerceAtMost(safe.length)
            lines.add("AUTHENTICATE ${safe.substring(offset, end)}")
            offset = end
        }
        if (safe.length % SASL_CHUNK_SIZE == 0) {
            lines.add("AUTHENTICATE +")
        }
        return lines
    }

    fun nick(nick: String) = "NICK ${sanitize(nick)}"
    fun user(ident: String, realName: String): String {
        val safeIdent = sanitize(ident).trim().replace(Regex("\\s+"), "_").ifBlank { "Vill_User" }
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

    /**
     * Splits an outgoing `PRIVMSG` across RFC 1459 512-byte wire frames (including `\r\n`),
     * preserving UTF-8 codepoint boundaries and CTCP ACTION framing if present.
     */
    fun splitPrivMsg(
        target: String,
        text: String,
        maxLineBytes: Int = MAX_IRC_LINE_BYTES,
    ): List<String> = splitOutgoingLine(privMsg(target, text), maxLineBytes)

    /**
     * Splits an outgoing `TOPIC` across RFC 1459 512-byte wire frames (including `\r\n`).
     */
    fun splitTopic(
        channel: String,
        topic: String?,
        maxLineBytes: Int = MAX_IRC_LINE_BYTES,
    ): List<String> = splitOutgoingLine(topic(channel, topic), maxLineBytes)

    /**
     * Sanitizes an outgoing raw IRC line (stripping `\r`, `\n`, `\u0000`) and splits oversized
     * `PRIVMSG` / `TOPIC` lines so every emitted wire frame fits within [maxLineBytes] bytes
     * including the trailing `\r\n`.
     */
    fun splitOutgoingLine(
        rawLine: String,
        maxLineBytes: Int = MAX_IRC_LINE_BYTES,
    ): List<String> {
        val sanitized = sanitize(rawLine)
        if (sanitized.isEmpty()) return emptyList()
        val maxContentBytes = (maxLineBytes - CRLF_BYTES).coerceAtLeast(16)
        if (sanitized.toByteArray(Charsets.UTF_8).size <= maxContentBytes) {
            return listOf(sanitized)
        }

        val firstSpace = sanitized.indexOf(' ')
        if (firstSpace <= 0) return listOf(sanitized)
        val cmd = sanitized.substring(0, firstSpace)
        if (!cmd.equals("PRIVMSG", ignoreCase = true) && !cmd.equals("TOPIC", ignoreCase = true)) {
            return listOf(sanitized)
        }

        val afterCmd = sanitized.substring(firstSpace + 1).trimStart(' ')
        val colonIdx = afterCmd.indexOf(" :")
        if (colonIdx <= 0) return listOf(sanitized)

        val target = afterCmd.substring(0, colonIdx)
        val payload = afterCmd.substring(colonIdx + 2)
        val isAction = cmd.equals("PRIVMSG", ignoreCase = true) &&
            payload.startsWith("\u0001ACTION ") &&
            payload.endsWith("\u0001") &&
            payload.length >= 9

        val prefix = if (isAction) "$cmd $target :\u0001ACTION " else "$cmd $target :"
        val suffix = if (isAction) "\u0001" else ""
        val body = if (isAction) payload.substring(8, payload.length - 1) else payload

        val overheadBytes = prefix.toByteArray(Charsets.UTF_8).size + suffix.toByteArray(Charsets.UTF_8).size
        val chunkBudget = (maxContentBytes - overheadBytes).coerceAtLeast(1)

        return splitUtf8ByBytes(body, chunkBudget).map { chunk -> "$prefix$chunk$suffix" }
    }

    internal fun splitUtf8ByBytes(text: String, maxBytes: Int): List<String> {
        if (text.isEmpty()) return listOf("")
        val effectiveMax = maxBytes.coerceAtLeast(1)
        val result = mutableListOf<String>()
        var start = 0
        val length = text.length

        while (start < length) {
            var idx = start
            var bytesUsed = 0
            var lastSpaceBreak = -1

            while (idx < length) {
                val cp = text.codePointAt(idx)
                val charCount = Character.charCount(cp)
                val cpBytes = utf8ByteLength(cp)

                if (bytesUsed + cpBytes > effectiveMax) {
                    if (idx == start) {
                        // Even a single multi-byte code point exceeds budget; advance by one code point to avoid infinite loop.
                        idx += charCount
                    }
                    break
                }

                bytesUsed += cpBytes
                if (cp == ' '.code && bytesUsed > (effectiveMax * 3) / 4) {
                    lastSpaceBreak = idx
                }
                idx += charCount
            }

            if (idx < length && lastSpaceBreak > start) {
                result.add(text.substring(start, lastSpaceBreak))
                start = lastSpaceBreak + 1
            } else {
                result.add(text.substring(start, idx))
                start = idx
            }
        }
        return result
    }

    private fun utf8ByteLength(codePoint: Int): Int = when {
        codePoint <= 0x7F -> 1
        codePoint <= 0x7FF -> 2
        codePoint <= 0xFFFF -> 3
        else -> 4
    }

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

    internal fun sanitize(value: String): String =
        value.replace("\r", "").replace("\n", "").replace("\u0000", "")
}

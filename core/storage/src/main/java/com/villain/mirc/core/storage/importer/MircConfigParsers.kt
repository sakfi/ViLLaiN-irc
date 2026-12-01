package com.villain.mirc.core.storage.importer

import com.villain.mirc.core.storage.db.entity.BadNickEntity
import com.villain.mirc.core.storage.db.entity.BanPatternEntity
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.KickMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.UserLevelEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity

data class ParsedMircIni(
    val nick: String?,
    val altNick: String?,
    val ident: String?,
    val darkMode: Boolean,
    val themeName: String?,
    val darkThemeName: String?,
    val timestampFormat: String?,
    val palettesArgb: List<List<Int>>,
    val dccIgnoreExtensions: List<String>,
)

object MircConfigParsers {

    /**
     * Parses non-sensitive display, identity, palette, and DCC ignore settings from mirc.ini.
     * Explicitly ignores [user] license/auth blocks and never extracts passwords.
     */
    fun parseMircIni(content: String): ParsedMircIni {
        val sections = IniSectionParser.parse(content)
        val mirc = sections["mirc"].orEmpty().toMap()
        val text = sections["text"].orEmpty().toMap()
        val ident = sections["ident"].orEmpty().toMap()

        val palettes = sections["palettes"].orEmpty().mapNotNull { (_, value) ->
            val ints = value.split(",")
                .mapNotNull { it.trim().toIntOrNull() }
                .map { bgrToArgb(it) }
            if (ints.size >= 16) ints.take(16) else null
        }

        val dccIgnore = text["ignore"]
            ?.split(",")
            ?.map { it.trim().lowercase() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()

        return ParsedMircIni(
            nick = mirc["nick"]?.takeIf { it.isNotBlank() },
            altNick = mirc["anick"]?.takeIf { it.isNotBlank() },
            ident = ident["userid"]?.takeIf { it.isNotBlank() },
            darkMode = text["darkmode"] == "1",
            themeName = text["theme"]?.takeIf { it.isNotBlank() },
            darkThemeName = text["themedm"]?.takeIf { it.isNotBlank() },
            timestampFormat = text["timestamp"]?.replace("nn", "mm")?.takeIf { it.isNotBlank() },
            palettesArgb = palettes,
            dccIgnoreExtensions = dccIgnore,
        )
    }

    /**
     * Parses mIRC servers.ini [servers] and [recent] entries.
     * Supports both standard `LabelSERVER:host:portGROUP:Net` and `:port` TLS `+6697` syntax.
     * Strips any server password suffix so zero legacy credentials are ever imported.
     */
    fun parseServersIni(content: String): List<ServerEntity> {
        val sections = IniSectionParser.parse(content)
        val rawEntries = (sections["servers"].orEmpty() + sections["recent"].orEmpty())
            .map { it.second }

        val seen = linkedSetOf<String>()
        val result = mutableListOf<ServerEntity>()

        for (entry in rawEntries) {
            val serverMarker = "SERVER:"
            val sIdx = entry.indexOf(serverMarker)
            if (sIdx < 0) continue

            val label = entry.substring(0, sIdx).trim().ifEmpty { "IRC Server" }
            val afterServer = entry.substring(sIdx + serverMarker.length)

            val groupMarker = "GROUP:"
            val gIdx = afterServer.indexOf(groupMarker)
            val hostPortPart = (if (gIdx >= 0) afterServer.substring(0, gIdx) else afterServer)
                .trimEnd(':')
            val network = if (gIdx >= 0) {
                afterServer.substring(gIdx + groupMarker.length).trim().ifEmpty { label }
            } else {
                label
            }

            val parts = hostPortPart.split(":")
            val host = parts.getOrNull(0)?.trim().orEmpty()
            if (host.isEmpty()) continue

            val rawPort = parts.getOrNull(1)?.trim()?.split(",")?.firstOrNull().orEmpty()
            val useTls = rawPort.startsWith("+")
            val port = rawPort.removePrefix("+").toIntOrNull() ?: if (useTls) 6697 else 6667

            val dedupKey = "${host.lowercase()}:$port:$useTls"
            if (seen.add(dedupKey)) {
                result.add(
                    ServerEntity(
                        name = label,
                        network = network,
                        host = host,
                        port = port,
                        useTls = useTls,
                        isDefault = result.isEmpty(),
                    )
                )
            }
        }
        return result
    }

    /**
     * Parses control.ini [ignore] rules:
     * `n0=Nick!*@*,private,channel,notice,...,"BDCHAT"`
     */
    fun parseControlIni(content: String): List<IgnoreRuleEntity> {
        val sections = IniSectionParser.parse(content)
        return sections["ignore"].orEmpty().mapNotNull { (_, value) ->
            val tokens = value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return@mapNotNull null
            val hostmask = tokens.first()
            val lastToken = tokens.last()
            val (network, flagTokens) = if (lastToken.startsWith("\"") && lastToken.endsWith("\"") && tokens.size > 1) {
                lastToken.trim('"') to tokens.subList(1, tokens.size - 1)
            } else {
                "*" to tokens.drop(1)
            }
            IgnoreRuleEntity(
                hostmask = hostmask,
                network = network.ifEmpty { "*" },
                flags = flagTokens.joinToString(","),
            )
        }
    }

    /**
     * Parses scripts/users.ini [users] entries:
     * `n0=cloneprotect:*!*@*.vps.ovh.us`
     */
    fun parseUsersIni(content: String): List<UserLevelEntity> {
        val sections = IniSectionParser.parse(content)
        return sections["users"].orEmpty().mapNotNull { (_, value) ->
            val colon = value.indexOf(':')
            if (colon <= 0 || colon >= value.lastIndex) return@mapNotNull null
            UserLevelEntity(
                levelName = value.substring(0, colon).trim(),
                hostmask = value.substring(colon + 1).trim(),
            )
        }
    }

    fun parseWhitelist(content: String): List<WhitelistEntity> =
        cleanLines(content).map { line ->
            val type = when {
                line.contains("!") || line.contains("@") -> "HOSTMASK"
                line.matches(Regex("^[0-9A-Fa-f]{8}$")) -> "HEX_TOKEN"
                else -> "NICK"
            }
            WhitelistEntity(entry = line, entryType = type)
        }

    fun parseBadNicks(content: String): List<BadNickEntity> =
        cleanLines(content).map { line ->
            val isRegex = line.startsWith("/") && line.endsWith("/") && line.length > 2
            BadNickEntity(
                pattern = if (isRegex) line.substring(1, line.length - 1) else line,
                isRegex = isRegex,
            )
        }

    fun parseBanPatterns(content: String): List<BanPatternEntity> =
        cleanLines(content).map { line ->
            val isRegex = line.startsWith("/") && line.endsWith("/") && line.length > 2
            BanPatternEntity(
                pattern = if (isRegex) line.substring(1, line.length - 1) else line,
                isRegex = isRegex,
            )
        }

    fun parseKickMessages(content: String): List<KickMessageEntity> =
        cleanLines(content).map { KickMessageEntity(message = it) }

    private fun cleanLines(content: String): List<String> =
        content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith(";") && !it.startsWith("#") }
            .distinct()
            .toList()

    /**
     * mIRC stores palette colors as 24-bit Windows COLORREF (0x00BBGGRR).
     * Converts to standard Android ARGB (0xFFRRGGBB).
     */
    internal fun bgrToArgb(bgr: Int): Int {
        val r = bgr and 0xFF
        val g = (bgr shr 8) and 0xFF
        val b = (bgr shr 16) and 0xFF
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

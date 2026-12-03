package com.villain.mirc.core.irc.dcc

import java.net.InetAddress

data class DccSendOffer(
    val rawFileName: String,
    val safeFileName: String,
    val ipAddress: String,
    val port: Int,
    val fileSize: Long,
    val passiveToken: String? = null,
) {
    val isPassive: Boolean get() = (port == 0) && !passiveToken.isNullOrBlank()
}

/**
 * Enforces mirc.ini `[text]` ignore= dangerous-extension blocklist plus Android .apk/.sh safety.
 */
object DccExtensionBlocklist {
    private val blockedExtensions = setOf(
        "ade", "adp", "apk", "app", "asp", "bas", "bat", "cer", "chm", "cmd", "com", "cpl",
        "crl", "crt", "csh", "der", "dex", "dll", "exe", "fxp", "gadget", "hlp", "hta",
        "htm", "html", "inf", "ini", "ins", "isp", "its", "jar", "js", "jse", "ksh", "lib",
        "lnk", "mad", "maf", "mag", "mam", "maq", "mar", "mas", "mat", "mau", "mav", "maw",
        "mda", "mdb", "mde", "mdt", "mdw", "mdz", "mht", "mhtm", "mhtml", "mrc", "msc",
        "msh", "msh1", "msh2", "msi", "msp", "mst", "ocx", "ops", "pcd", "pif", "plg",
        "prf", "prg", "ps1", "ps2", "psc1", "psc2", "pst", "reg", "scf", "scr", "sct",
        "sh", "shb", "shs", "so", "sys", "tmp", "url", "vb", "vbe", "vbs", "vsmacros",
        "vsw", "vxd", "website", "ws", "wsc", "wsf", "wsh", "xnk",
    )

    fun isBlocked(fileName: String, extraBlocked: Set<String> = emptySet()): Boolean {
        val normalized = fileName.trim().trim('"').trimEnd('.', ' ')
        val ext = normalized.substringAfterLast('.', "").lowercase().trim()
        return ext.isNotEmpty() && (
            ext in blockedExtensions ||
                extraBlocked.any { it.equals(ext, ignoreCase = true) || it.equals("*.$ext", ignoreCase = true) }
            )
    }

    fun sanitizeFileName(raw: String): String {
        val unquoted = raw.trim().trim('"')
        val base = unquoted.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = base
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .trimStart('.')
            .trimEnd('.', ' ')
        return cleaned.ifBlank { "dcc_file.bin" }
    }
}

object DccProtocol {

    /**
     * Parses CTCP DCC args: `SEND <filename|"file name"> <ip_uint32> <port> <size> [token]`.
     */
    fun parseDccSend(ctcpArgs: String): DccSendOffer? {
        val trimmed = ctcpArgs.trim()
        if (!trimmed.startsWith("SEND ", ignoreCase = true)) return null
        val rest = trimmed.substring(5).trim()

        val rawName: String
        val afterName: String
        if (rest.startsWith("\"")) {
            val endQuote = rest.indexOf('"', 1)
            if (endQuote <= 1) return null
            rawName = rest.substring(1, endQuote)
            afterName = rest.substring(endQuote + 1).trim()
        } else {
            val space = rest.indexOf(' ')
            if (space <= 0) return null
            rawName = rest.substring(0, space)
            afterName = rest.substring(space + 1).trim()
        }

        val tokens = afterName.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.size < 3) return null

        val rawIpToken = tokens[0].trim().removePrefix("[").removeSuffix("]")
        val ipAddress = if (rawIpToken.contains(':')) {
            if (!isValidIpv6Literal(rawIpToken)) return null
            rawIpToken
        } else {
            val ipInt = rawIpToken.toLongOrNull() ?: return null
            if (ipInt !in 0L..0xFFFFFFFFL) return null
            uint32ToIpv4(ipInt)
        }
        val port = tokens[1].toIntOrNull() ?: return null
        val size = tokens[2].toLongOrNull() ?: return null
        val passiveToken = tokens.getOrNull(3)

        if (port !in 0..65535 || size < 0L) return null

        return DccSendOffer(
            rawFileName = rawName,
            safeFileName = DccExtensionBlocklist.sanitizeFileName(rawName),
            ipAddress = ipAddress,
            port = port,
            fileSize = size,
            passiveToken = passiveToken,
        )
    }

    private fun isValidIpv6Literal(candidate: String): Boolean {
        if (candidate.isEmpty() || candidate.length > 64) return false
        val withoutZone = candidate.substringBefore('%')
        if (!withoutZone.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
            return false
        }
        return runCatching { InetAddress.getByName(withoutZone).address.size == 16 }.getOrDefault(false)
    }

    /**
     * Builds an outgoing Passive/Reverse DCC SEND CTCP payload (port=0 + token)
     * so mobile clients behind CGNAT do not require inbound port forwarding.
     */
    fun buildPassiveSendCtcp(fileName: String, fileSize: Long, token: String): String {
        val safe = DccExtensionBlocklist.sanitizeFileName(fileName)
        val quoted = if (safe.contains(' ')) "\"$safe\"" else safe
        return "\u0001DCC SEND $quoted 0 0 $fileSize $token\u0001"
    }

    fun uint32ToIpv4(ip: Long): String {
        val a = (ip shr 24) and 0xFF
        val b = (ip shr 16) and 0xFF
        val c = (ip shr 8) and 0xFF
        val d = ip and 0xFF
        return "$a.$b.$c.$d"
    }

    fun ipv4ToUint32(ip: String): Long {
        val bytes = InetAddress.getByName(ip).address
        if (bytes.size != 4) return 0L
        return ((bytes[0].toLong() and 0xFF) shl 24) or
            ((bytes[1].toLong() and 0xFF) shl 16) or
            ((bytes[2].toLong() and 0xFF) shl 8) or
            (bytes[3].toLong() and 0xFF)
    }
}

package com.villain.mirc.core.storage.db

import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot

/**
 * Built-in default IRC server presets for ViLLaiN Irc.
 *
 * BDCHAT (`irc.bdchat.com`) serves plaintext IRC with sequential port fallback
 * (`6667` -> `7000` -> `9000`) and automatically joins `#bangladesh` upon registration
 * (`001` / `RPL_WELCOME`). TLS port 6697 is closed on `irc.bdchat.com`, so TLS defaults to `false`.
 */
object DefaultServerPresets {
    const val BDCHAT_NAME = "BDCHAT"
    const val BDCHAT_NETWORK = "BDCHAT"
    const val BDCHAT_HOST = "irc.bdchat.com"
    const val BDCHAT_PRIMARY_PORT = 6667
    const val BDCHAT_ALT_PLAINTEXT_PORT = 7000
    const val BDCHAT_TERTIARY_PORT = 9000
    const val BDCHAT_USE_TLS = false
    const val BDCHAT_DEFAULT_AUTO_JOIN = "#bangladesh"
    const val BDCHAT_FALLBACK_PORTS_CSV = "6667,7000,9000"

    val BDCHAT_FALLBACK_PORTS: List<Int> = listOf(
        BDCHAT_PRIMARY_PORT,
        BDCHAT_ALT_PLAINTEXT_PORT,
        BDCHAT_TERTIARY_PORT,
    )
    val BDCHAT_PLAINTEXT_PORTS: List<Int> = BDCHAT_FALLBACK_PORTS
    val BDCHAT_DEFAULT_AUTO_JOIN_CHANNELS: List<String> = listOf(BDCHAT_DEFAULT_AUTO_JOIN)

    private const val LEGACY_BDCHAT_NAME = "BdC Primary"
    private const val LEGACY_BDCHAT_PORT = 9000
    private const val CLOSED_TLS_PORT = 6697

    fun bdchatPrimary(
        nick: String = UserPreferencesSnapshot.DEFAULT_NICK,
        altNick: String = UserPreferencesSnapshot.DEFAULT_ALT_NICK,
        ident: String = UserPreferencesSnapshot.DEFAULT_IDENT,
        realName: String = UserPreferencesSnapshot.DEFAULT_REAL_NAME,
        autoJoinChannels: String = BDCHAT_DEFAULT_AUTO_JOIN,
    ): ServerEntity = ServerEntity(
        name = BDCHAT_NAME,
        network = BDCHAT_NETWORK,
        host = BDCHAT_HOST,
        port = BDCHAT_PRIMARY_PORT,
        useTls = BDCHAT_USE_TLS,
        isDefault = true,
        autoConnect = false,
        nick = nick,
        altNick = altNick,
        ident = ident,
        realName = realName,
        autoJoinChannels = autoJoinChannels,
        fallbackPorts = BDCHAT_FALLBACK_PORTS_CSV,
    )

    fun bdchatAlternate(
        nick: String = UserPreferencesSnapshot.DEFAULT_NICK,
        altNick: String = UserPreferencesSnapshot.DEFAULT_ALT_NICK,
        ident: String = UserPreferencesSnapshot.DEFAULT_IDENT,
        realName: String = UserPreferencesSnapshot.DEFAULT_REAL_NAME,
        autoJoinChannels: String = BDCHAT_DEFAULT_AUTO_JOIN,
    ): ServerEntity = ServerEntity(
        name = "$BDCHAT_NAME (Alt $BDCHAT_ALT_PLAINTEXT_PORT)",
        network = BDCHAT_NETWORK,
        host = BDCHAT_HOST,
        port = BDCHAT_ALT_PLAINTEXT_PORT,
        useTls = BDCHAT_USE_TLS,
        isDefault = false,
        autoConnect = false,
        nick = nick,
        altNick = altNick,
        ident = ident,
        realName = realName,
        autoJoinChannels = autoJoinChannels,
        fallbackPorts = BDCHAT_FALLBACK_PORTS_CSV,
    )

    /**
     * Upgrades legacy pre-seeded BDCHAT rows (`BdC Primary`, port `9000`, closed TLS port `6697`,
     * `useTls = true`, missing `6667,7000,9000` fallback ports, or—when [fillEmptyAutoJoin] is
     * `true`—an empty auto-join list) to the working default `BDCHAT` (`irc.bdchat.com:6667`,
     * plaintext, fallback ports `6667 -> 7000 -> 9000`, auto-joining `#bangladesh`).
     *
     * Preserves user-selected alternate plaintext port `7000`, any existing custom auto-join
     * channels, and unrelated servers.
     */
    fun normalizeLegacyBdchatPreset(
        server: ServerEntity,
        fillEmptyAutoJoin: Boolean = true,
    ): ServerEntity? {
        if (!server.host.equals(BDCHAT_HOST, ignoreCase = true)) return null
        val hasLegacyName = server.name.equals(LEGACY_BDCHAT_NAME, ignoreCase = true)
        val hasLegacyOrBrokenPort = server.port == LEGACY_BDCHAT_PORT || server.port == CLOSED_TLS_PORT
        val hasBrokenTls = server.useTls
        val needsFallbackPorts = server.fallbackPorts.isBlank()
        val needsDefaultAutoJoin = fillEmptyAutoJoin && server.autoJoinChannels.isBlank()
        if (!hasLegacyName && !hasLegacyOrBrokenPort && !hasBrokenTls && !needsFallbackPorts && !needsDefaultAutoJoin) {
            return null
        }
        return server.copy(
            name = if (hasLegacyName || server.name.isBlank()) BDCHAT_NAME else server.name,
            network = BDCHAT_NETWORK,
            port = if (hasLegacyOrBrokenPort || hasBrokenTls) BDCHAT_PRIMARY_PORT else server.port,
            useTls = BDCHAT_USE_TLS,
            isDefault = true,
            autoJoinChannels = server.autoJoinChannels.ifBlank {
                if (fillEmptyAutoJoin || hasLegacyName || hasLegacyOrBrokenPort || hasBrokenTls) {
                    BDCHAT_DEFAULT_AUTO_JOIN
                } else {
                    server.autoJoinChannels
                }
            },
            fallbackPorts = server.fallbackPorts.ifBlank { BDCHAT_FALLBACK_PORTS_CSV },
        )
    }
}

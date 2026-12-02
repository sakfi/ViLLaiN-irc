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
     * Migrates legacy default identity fields (`ViLLaiN` / `FeaR` / `V-irc_User` / `V-irc_User2` /
     * `ViLLaiN_Irc` / `ViLLaiN mIRC Android`) to `Vill_User` / `Vill_user2` / `Vill_User`, while
     * preserving any custom nickname, altNick, ident, or realName set by the user.
     */
    fun migrateLegacyIdentity(server: ServerEntity): ServerEntity? {
        val newNick = if (
            server.nick.isBlank() ||
            server.nick == "ViLLaiN" ||
            server.nick.equals("V-irc_User", ignoreCase = true)
        ) {
            UserPreferencesSnapshot.DEFAULT_NICK
        } else {
            server.nick
        }
        val newAlt = if (
            server.altNick.isBlank() ||
            server.altNick == "FeaR" ||
            server.altNick.equals("V-irc_User2", ignoreCase = true)
        ) {
            UserPreferencesSnapshot.DEFAULT_ALT_NICK
        } else {
            server.altNick
        }
        val newIdent = if (
            server.ident.isBlank() ||
            server.ident == "ViLLaiN" ||
            server.ident.equals("ViLLaiN_Irc", ignoreCase = true) ||
            server.ident.equals("V-irc_User", ignoreCase = true)
        ) {
            UserPreferencesSnapshot.DEFAULT_IDENT
        } else {
            server.ident
        }
        val newReal = if (
            server.realName.isBlank() ||
            server.realName == "ViLLaiN mIRC Android"
        ) {
            UserPreferencesSnapshot.DEFAULT_REAL_NAME
        } else {
            server.realName
        }
        return if (
            newNick != server.nick ||
            newAlt != server.altNick ||
            newIdent != server.ident ||
            newReal != server.realName
        ) {
            server.copy(
                nick = newNick,
                altNick = newAlt,
                ident = newIdent,
                realName = newReal,
            )
        } else {
            null
        }
    }

    /**
     * Upgrades legacy pre-seeded BDCHAT rows (`BdC Primary`, port `9000`, closed TLS port `6697`,
     * `useTls = true`, hyphenated legacy nick `V-irc_User`, missing `6667,7000,9000` fallback
     * ports, or—when [fillEmptyAutoJoin] is `true`—an empty auto-join list) to the working default
     * `BDCHAT` (`irc.bdchat.com:6667`, plaintext, fallback ports `6667 -> 7000 -> 9000`,
     * auto-joining `#bangladesh`, identity `Vill_User` / `Vill_user2`).
     *
     * Preserves user-selected alternate plaintext port `7000`, any existing custom auto-join
     * channels, any custom user nicknames, and unrelated servers.
     */
    fun normalizeLegacyBdchatPreset(
        server: ServerEntity,
        fillEmptyAutoJoin: Boolean = true,
    ): ServerEntity? {
        if (!server.host.equals(BDCHAT_HOST, ignoreCase = true)) return null
        val identityMigrated = migrateLegacyIdentity(server)
        val working = identityMigrated ?: server
        val hasLegacyName = working.name.equals(LEGACY_BDCHAT_NAME, ignoreCase = true)
        val hasLegacyOrBrokenPort = working.port == LEGACY_BDCHAT_PORT || working.port == CLOSED_TLS_PORT
        val hasBrokenTls = working.useTls
        val needsFallbackPorts = working.fallbackPorts.isBlank()
        val needsDefaultAutoJoin = fillEmptyAutoJoin && working.autoJoinChannels.isBlank()
        if (
            identityMigrated == null &&
            !hasLegacyName &&
            !hasLegacyOrBrokenPort &&
            !hasBrokenTls &&
            !needsFallbackPorts &&
            !needsDefaultAutoJoin
        ) {
            return null
        }
        return working.copy(
            name = if (hasLegacyName || working.name.isBlank()) BDCHAT_NAME else working.name,
            network = BDCHAT_NETWORK,
            port = if (hasLegacyOrBrokenPort || hasBrokenTls) BDCHAT_PRIMARY_PORT else working.port,
            useTls = BDCHAT_USE_TLS,
            isDefault = true,
            autoJoinChannels = working.autoJoinChannels.ifBlank {
                if (fillEmptyAutoJoin || hasLegacyName || hasLegacyOrBrokenPort || hasBrokenTls) {
                    BDCHAT_DEFAULT_AUTO_JOIN
                } else {
                    working.autoJoinChannels
                }
            },
            fallbackPorts = working.fallbackPorts.ifBlank { BDCHAT_FALLBACK_PORTS_CSV },
        )
    }
}

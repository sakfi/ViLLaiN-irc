package com.villain.mirc.core.storage.db

import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultServerPresetsTest {

    @Test
    fun `bdchatPrimary uses plaintext port 6667, 6667-7000-9000 fallback ports, Vill_User identity, and #bangladesh auto-join`() {
        val server = DefaultServerPresets.bdchatPrimary()

        assertEquals("BDCHAT", server.name)
        assertEquals("BDCHAT", server.network)
        assertEquals("irc.bdchat.com", server.host)
        assertEquals(6667, server.port)
        assertFalse(server.useTls)
        assertTrue(server.isDefault)
        assertEquals("#bangladesh", server.autoJoinChannels)
        assertEquals("6667,7000,9000", server.fallbackPorts)
        assertEquals(listOf(6667, 7000, 9000), server.resolvedFallbackPorts())
        assertEquals(listOf(6667, 7000, 9000), DefaultServerPresets.BDCHAT_FALLBACK_PORTS)
        assertEquals(listOf("#bangladesh"), DefaultServerPresets.BDCHAT_DEFAULT_AUTO_JOIN_CHANNELS)
        assertEquals("Vill_User", server.nick)
        assertEquals("Vill_user2", server.altNick)
        assertEquals("Vill_User", server.ident)
        assertEquals(UserPreferencesSnapshot.DEFAULT_NICK, server.nick)
        assertEquals(UserPreferencesSnapshot.DEFAULT_ALT_NICK, server.altNick)
        assertEquals(UserPreferencesSnapshot.DEFAULT_IDENT, server.ident)
        assertEquals(UserPreferencesSnapshot.DEFAULT_REAL_NAME, server.realName)
    }

    @Test
    fun `bdchatAlternate uses alternate plaintext port 7000 and #bangladesh auto-join`() {
        val alt = DefaultServerPresets.bdchatAlternate()

        assertEquals("BDCHAT", alt.network)
        assertEquals("irc.bdchat.com", alt.host)
        assertEquals(7000, alt.port)
        assertFalse(alt.useTls)
        assertFalse(alt.isDefault)
        assertEquals("#bangladesh", alt.autoJoinChannels)
        assertEquals(listOf(7000, 6667, 9000), alt.resolvedFallbackPorts())
        assertEquals(listOf(6667, 7000, 9000), DefaultServerPresets.BDCHAT_PLAINTEXT_PORTS)
    }

    @Test
    fun `normalizeLegacyBdchatPreset upgrades legacy BdC Primary port 9000 and preserves custom channels`() {
        val legacy = ServerEntity(
            id = 1L,
            name = "BdC Primary",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 9000,
            useTls = false,
            isDefault = true,
            autoJoinChannels = "#bangladesh, #friends",
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(legacy)

        assertNotNull(migrated)
        assertEquals(1L, migrated!!.id)
        assertEquals("BDCHAT", migrated.name)
        assertEquals("BDCHAT", migrated.network)
        assertEquals(6667, migrated.port)
        assertFalse(migrated.useTls)
        assertTrue(migrated.isDefault)
        assertEquals("#bangladesh, #friends", migrated.autoJoinChannels)
        assertEquals("6667,7000,9000", migrated.fallbackPorts)
    }

    @Test
    fun `normalizeLegacyBdchatPreset migrates legacy hyphenated V-irc_User while preserving custom nicks`() {
        val legacyHyphenNick = ServerEntity(
            id = 10L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            isDefault = true,
            nick = "V-irc_User",
            altNick = "V-irc_User2",
            ident = "ViLLaiN_Irc",
            autoJoinChannels = "#bangladesh",
            fallbackPorts = "6667,7000,9000",
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(legacyHyphenNick, fillEmptyAutoJoin = false)
        assertNotNull(migrated)
        assertEquals("Vill_User", migrated!!.nick)
        assertEquals("Vill_user2", migrated.altNick)
        assertEquals("Vill_User", migrated.ident)

        val customNickServer = legacyHyphenNick.copy(
            nick = "SakFi",
            altNick = "SakFi2",
            ident = "sakfi",
        )
        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(customNickServer, fillEmptyAutoJoin = false))
        assertNull(DefaultServerPresets.migrateLegacyIdentity(customNickServer))
    }

    @Test
    fun `normalizeLegacyBdchatPreset fixes closed TLS 6697 BDCHAT entry and populates #bangladesh`() {
        val brokenTls = ServerEntity(
            id = 2L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "IRC.BDCHAT.COM",
            port = 6697,
            useTls = true,
            isDefault = false,
            autoJoinChannels = "",
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(brokenTls)

        assertNotNull(migrated)
        assertEquals(6667, migrated!!.port)
        assertFalse(migrated.useTls)
        assertTrue(migrated.isDefault)
        assertEquals("#bangladesh", migrated.autoJoinChannels)
        assertEquals("6667,7000,9000", migrated.fallbackPorts)
    }

    @Test
    fun `normalizeLegacyBdchatPreset populates #bangladesh when empty on existing BDCHAT preset`() {
        val existingEmpty = ServerEntity(
            id = 3L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            isDefault = true,
            autoJoinChannels = "",
            fallbackPorts = "6667,7000,9000",
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(existingEmpty, fillEmptyAutoJoin = true)

        assertNotNull(migrated)
        assertEquals(6667, migrated!!.port)
        assertFalse(migrated.useTls)
        assertEquals("#bangladesh", migrated.autoJoinChannels)

        // Once one-time migration has run, respect user-cleared auto-join list on valid BDCHAT entry
        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(existingEmpty, fillEmptyAutoJoin = false))
    }

    @Test
    fun `normalizeLegacyBdchatPreset preserves user-selected plaintext port 7000 and other networks`() {
        val alt7000 = ServerEntity(
            id = 4L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 7000,
            useTls = false,
            isDefault = true,
            autoJoinChannels = "#bangladesh",
            fallbackPorts = "6667,7000,9000",
        )
        val alt7000Empty = alt7000.copy(autoJoinChannels = "", fallbackPorts = "")
        val otherServer = ServerEntity(
            id = 5L,
            name = "Libera",
            network = "Libera.Chat",
            host = "irc.libera.chat",
            port = 6697,
            useTls = true,
            isDefault = false,
        )

        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(alt7000))
        val altMigrated = DefaultServerPresets.normalizeLegacyBdchatPreset(alt7000Empty, fillEmptyAutoJoin = true)
        assertNotNull(altMigrated)
        assertEquals(7000, altMigrated!!.port)
        assertEquals("#bangladesh", altMigrated.autoJoinChannels)
        assertEquals("6667,7000,9000", altMigrated.fallbackPorts)
        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(otherServer))
    }
}

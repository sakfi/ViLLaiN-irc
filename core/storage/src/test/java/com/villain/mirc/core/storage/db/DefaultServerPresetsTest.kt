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
    fun `bdchatPrimary uses plaintext port 6667 and default V-irc_User identity`() {
        val server = DefaultServerPresets.bdchatPrimary()

        assertEquals("BDCHAT", server.name)
        assertEquals("BDCHAT", server.network)
        assertEquals("irc.bdchat.com", server.host)
        assertEquals(6667, server.port)
        assertFalse(server.useTls)
        assertTrue(server.isDefault)
        assertEquals(UserPreferencesSnapshot.DEFAULT_NICK, server.nick)
        assertEquals(UserPreferencesSnapshot.DEFAULT_ALT_NICK, server.altNick)
        assertEquals(UserPreferencesSnapshot.DEFAULT_IDENT, server.ident)
        assertEquals(UserPreferencesSnapshot.DEFAULT_REAL_NAME, server.realName)
    }

    @Test
    fun `bdchatAlternate uses alternate plaintext port 7000`() {
        val alt = DefaultServerPresets.bdchatAlternate()

        assertEquals("BDCHAT", alt.network)
        assertEquals("irc.bdchat.com", alt.host)
        assertEquals(7000, alt.port)
        assertFalse(alt.useTls)
        assertFalse(alt.isDefault)
        assertEquals(listOf(6667, 7000), DefaultServerPresets.BDCHAT_PLAINTEXT_PORTS)
    }

    @Test
    fun `normalizeLegacyBdchatPreset upgrades legacy BdC Primary port 9000`() {
        val legacy = ServerEntity(
            id = 1L,
            name = "BdC Primary",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 9000,
            useTls = false,
            isDefault = true,
            autoJoinChannels = "#bangladesh",
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(legacy)

        assertNotNull(migrated)
        assertEquals(1L, migrated!!.id)
        assertEquals("BDCHAT", migrated.name)
        assertEquals("BDCHAT", migrated.network)
        assertEquals(6667, migrated.port)
        assertFalse(migrated.useTls)
        assertTrue(migrated.isDefault)
        assertEquals("#bangladesh", migrated.autoJoinChannels)
    }

    @Test
    fun `normalizeLegacyBdchatPreset fixes closed TLS 6697 BDCHAT entry`() {
        val brokenTls = ServerEntity(
            id = 2L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "IRC.BDCHAT.COM",
            port = 6697,
            useTls = true,
            isDefault = false,
        )

        val migrated = DefaultServerPresets.normalizeLegacyBdchatPreset(brokenTls)

        assertNotNull(migrated)
        assertEquals(6667, migrated!!.port)
        assertFalse(migrated.useTls)
        assertTrue(migrated.isDefault)
    }

    @Test
    fun `normalizeLegacyBdchatPreset preserves user-selected plaintext port 7000 and other networks`() {
        val alt7000 = ServerEntity(
            id = 3L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 7000,
            useTls = false,
            isDefault = true,
        )
        val otherServer = ServerEntity(
            id = 4L,
            name = "Libera",
            network = "Libera.Chat",
            host = "irc.libera.chat",
            port = 6697,
            useTls = true,
            isDefault = false,
        )

        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(alt7000))
        assertNull(DefaultServerPresets.normalizeLegacyBdchatPreset(otherServer))
    }
}

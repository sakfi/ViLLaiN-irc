package com.villain.mirc.core.storage.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MircConfigParsersTest {

    @Test
    fun parseMircIni_extractsThemeIdentityPalettesAndDccIgnoreList() {
        val sample = """
            [palettes]
            n0=16777215,0,8323072,37632,255,127,10223772,32764,65535,64512,9671424,16776960,16515072,16711935,8355711,13816530
            [text]
            timestamp=[HH:nn]
            theme=mIRC Classic
            themedm=Monochrome State
            darkmode=1
            ignore=*.exe,*.bat,*.dll,*.ps1
            [mirc]
            nick=ViLLaiN
            anick=FeaR
            [ident]
            userid=ViLLaiN
        """.trimIndent()

        val parsed = MircConfigParsers.parseMircIni(sample)

        assertEquals("ViLLaiN", parsed.nick)
        assertEquals("FeaR", parsed.altNick)
        assertEquals("ViLLaiN", parsed.ident)
        assertTrue(parsed.darkMode)
        assertEquals("Monochrome State", parsed.darkThemeName)
        assertEquals("[HH:mm]", parsed.timestampFormat)
        assertEquals(1, parsed.palettesArgb.size)
        assertEquals(16, parsed.palettesArgb[0].size)
        // Red in mIRC BGR is 255 (0x0000FF) -> Android ARGB 0xFFFF0000
        assertEquals(0xFFFF0000.toInt(), parsed.palettesArgb[0][4])
        assertTrue(parsed.dccIgnoreExtensions.contains("*.exe"))
        assertTrue(parsed.dccIgnoreExtensions.contains("*.ps1"))
    }

    @Test
    fun parseServersIni_parsesPlaintextAndTlsPortsAndDeduplicates() {
        val sample = """
            [servers]
            n0=BdCSERVER:irc.bdchat.com:9000GROUP:BDCHAT
            n1=BdCSERVER:irc.bdchat.com:6667
            [recent]
            n0=BdCSERVER:irc.bdchat.com:9000:GROUP:BDCHAT
            n1=irc.libera.chatSERVER:irc.libera.chat:+6697:GROUP:Libera
        """.trimIndent()

        val servers = MircConfigParsers.parseServersIni(sample)

        assertEquals(3, servers.size)
        assertEquals("irc.bdchat.com", servers[0].host)
        assertEquals(9000, servers[0].port)
        assertFalse(servers[0].useTls)
        assertEquals("BDCHAT", servers[0].network)
        assertTrue(servers[0].isDefault)

        val libera = servers.first { it.host == "irc.libera.chat" }
        assertEquals(6697, libera.port)
        assertTrue(libera.useTls)
        assertEquals("Libera", libera.network)
    }

    @Test
    fun parseControlIni_parsesHostmasksFlagsAndQuotedNetwork() {
        val sample = """
            [ignore]
            n0=LondonGuy_!*@*,private,channel,notice,ctcp,dcc,"BDCHAT"
            n1=*!*web@C19F03E3.IP,private,channel
        """.trimIndent()

        val rules = MircConfigParsers.parseControlIni(sample)

        assertEquals(2, rules.size)
        assertEquals("LondonGuy_!*@*", rules[0].hostmask)
        assertEquals("BDCHAT", rules[0].network)
        assertEquals("private,channel,notice,ctcp,dcc", rules[0].flags)
        assertEquals("*", rules[1].network)
    }

    @Test
    fun parseUsersIni_parsesNamedLevels() {
        val sample = """
            [users]
            n0=cloneprotect:*!*@*.vps.ovh.us
            n1=banner:*!*@Root.Admin.BDChat.Com
        """.trimIndent()

        val levels = MircConfigParsers.parseUsersIni(sample)

        assertEquals(2, levels.size)
        assertEquals("cloneprotect", levels[0].levelName)
        assertEquals("*!*@*.vps.ovh.us", levels[0].hostmask)
    }

    @Test
    fun parseWordlists_stripsCommentsAndDetectsTypes() {
        val wl = MircConfigParsers.parseWhitelist(
            """
            ; comment line
            ViLLaiN
            81CEDE8E
            user!ident@host.net
            """.trimIndent()
        )
        assertEquals(3, wl.size)
        assertEquals("NICK", wl[0].entryType)
        assertEquals("HEX_TOKEN", wl[1].entryType)
        assertEquals("HOSTMASK", wl[2].entryType)

        val nicks = MircConfigParsers.parseBadNicks(
            """
            ; header
            badword
            /^spam\d+$/
            """.trimIndent()
        )
        assertEquals(2, nicks.size)
        assertFalse(nicks[0].isRegex)
        assertTrue(nicks[1].isRegex)
        assertEquals("^spam\\d+$", nicks[1].pattern)

        val kicks = MircConfigParsers.parseKickMessages("Reason 1\n\n; skip\nReason 2")
        assertEquals(2, kicks.size)
    }
}

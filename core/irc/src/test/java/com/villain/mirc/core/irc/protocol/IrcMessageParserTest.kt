package com.villain.mirc.core.irc.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IrcMessageParserTest {

    @Test
    fun parsesIrcv3TagsPrefixCommandAndTrailing() {
        val raw = "@time=2026-11-30T12:00:00Z;msg=hello\\sworld\\:ok :ViLLaiN!ident@bdchat.host PRIVMSG #bangladesh :hello everyone"
        val msg = IrcMessageParser.parse(raw)

        assertNotNull(msg)
        msg!!
        assertEquals("2026-11-30T12:00:00Z", msg.tags["time"])
        assertEquals("hello world;ok", msg.tags["msg"])
        assertEquals("ViLLaiN", msg.hostmask?.nick)
        assertEquals("ident", msg.hostmask?.user)
        assertEquals("bdchat.host", msg.hostmask?.host)
        assertEquals("PRIVMSG", msg.command)
        assertEquals(listOf("#bangladesh", "hello everyone"), msg.params)
        assertEquals("hello everyone", msg.trailing)
    }

    @Test
    fun parsesNumericAndCtcpAction() {
        val who = IrcMessageParser.parse(":irc.bdchat.com 352 ViLLaiN #bangladesh uid host.ip irc.bdchat.com TargetNick H@ :0 Real")
        assertNotNull(who)
        assertEquals(352, who!!.numeric)
        assertEquals("TargetNick", who.params[5])

        val ctcp = IrcMessageParser.parseCtcp("\u0001ACTION waves hello\u0001")
        assertNotNull(ctcp)
        assertEquals("ACTION", ctcp!!.command)
        assertEquals("waves hello", ctcp.args)

        assertNull(IrcMessageParser.parseCtcp("normal text"))
    }

    @Test
    fun commandBuilderStripsCrlfInjection() {
        val built = IrcCommandBuilder.privMsg("#bangladesh", "line1\r\nQUIT :injected")
        assertEquals("PRIVMSG #bangladesh :line1QUIT :injected", built)
    }

    @Test
    fun commandBuilderFormatsCtcpTopicWhowasAndMonitor() {
        assertEquals("PRIVMSG Target :\u0001VERSION\u0001", IrcCommandBuilder.ctcp("Target", "version"))
        assertEquals("PRIVMSG Target :\u0001PING 12345\u0001", IrcCommandBuilder.ctcp("Target", "ping", "12345"))
        assertEquals("TOPIC #bangladesh", IrcCommandBuilder.topic("#bangladesh"))
        assertEquals("TOPIC #bangladesh :Welcome", IrcCommandBuilder.topic("#bangladesh", "Welcome"))
        assertEquals("WHOIS Target", IrcCommandBuilder.whois("Target"))
        assertEquals("WHOWAS Target", IrcCommandBuilder.whowas("Target"))
        assertEquals("MONITOR + Target", IrcCommandBuilder.monitor(add = true, nick = "Target"))
        assertEquals("MONITOR - Target", IrcCommandBuilder.monitor(add = false, nick = "Target"))
    }

    @Test
    fun commandBuilderFormatsIrcOpCommands() {
        assertEquals("KILL BadUser :Flooding", IrcCommandBuilder.kill("BadUser", "Flooding"))
        assertEquals("GLINE u@bad.host 1d :Spam", IrcCommandBuilder.gline("u@bad.host", "1d", "Spam"))
        assertEquals("KLINE u@bad.host 1d :Local ban", IrcCommandBuilder.kline("u@bad.host", "1d", "Local ban"))
        assertEquals("ZLINE 1.2.3.4 7d :Abuse", IrcCommandBuilder.zline("1.2.3.4", "7d", "Abuse"))
        assertEquals("SHUN u@bad.host 1h :Muted", IrcCommandBuilder.shun("u@bad.host", "1h", "Muted"))
        assertEquals("SAJOIN Target #help", IrcCommandBuilder.sajoin("Target", "#help"))
        assertEquals("SAPART Target #help", IrcCommandBuilder.sapart("Target", "#help"))
        assertEquals("SAPART Target #help :Removed", IrcCommandBuilder.sapart("Target", "#help", "Removed"))
        assertEquals("SAMODE #help +o Target", IrcCommandBuilder.samode("#help", "+o", listOf("Target")))
        assertEquals("CHGHOST Target staff.bdchat.com", IrcCommandBuilder.chghost("Target", "staff.bdchat.com"))
        assertEquals("CHGIDENT Target newident", IrcCommandBuilder.chgident("Target", "newident"))
    }

    @Test
    fun commandBuilderSanitizesSpacesInUserIdent() {
        assertEquals("USER ViLLaiN_Irc 0 * :ViLLaiN Irc Android", IrcCommandBuilder.user("ViLLaiN Irc", "ViLLaiN Irc Android"))
        assertEquals("USER ViLLaiN_Irc 0 * :ViLLaiN Irc Android", IrcCommandBuilder.user("ViLLaiN_Irc", "ViLLaiN Irc Android"))
        assertEquals("USER ViLLaiN_Irc 0 * :ViLLaiN Irc Android", IrcCommandBuilder.user("   ", ""))
    }
}

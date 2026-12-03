package com.villain.mirc.core.irc.protocol

import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun commandBuilderStripsCrlfAndNulInjection() {
        val built = IrcCommandBuilder.privMsg("#bangladesh", "line1\u0000\r\nQUIT :injected")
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
        assertEquals("USER Vill_User 0 * :ViLLaiN Irc Android", IrcCommandBuilder.user("Vill_User", "ViLLaiN Irc Android"))
        assertEquals("USER Vill_User 0 * :ViLLaiN Irc Android", IrcCommandBuilder.user("   ", ""))
    }

    @Test
    fun decodesNonUtf8LegacyLinesWithWindows1252FallbackWithoutCrashing() = runTest {
        // Windows-1252 bytes: 0x80 = €, 0xE9 = é, 0x93/0x94 = “/”, 0xFF = ÿ (invalid UTF-8)
        val legacyLine = byteArrayOf(
            ':'.code.toByte(), 'A'.code.toByte(), '!'.code.toByte(), 'u'.code.toByte(), '@'.code.toByte(), 'h'.code.toByte(),
            ' '.code.toByte(), 'P'.code.toByte(), 'R'.code.toByte(), 'I'.code.toByte(), 'V'.code.toByte(),
            'M'.code.toByte(), 'S'.code.toByte(), 'G'.code.toByte(), ' '.code.toByte(),
            '#'.code.toByte(), 'b'.code.toByte(), 'd'.code.toByte(), ' '.code.toByte(), ':'.code.toByte(),
            'C'.code.toByte(), 'a'.code.toByte(), 'f'.code.toByte(), 0xE9.toByte(), ' '.code.toByte(),
            0x80.toByte(), '5'.code.toByte(), ' '.code.toByte(), 0x93.toByte(), 'h'.code.toByte(), 'i'.code.toByte(),
            0x94.toByte(), 0x00, 0xFF.toByte(),
            '\r'.code.toByte(), '\n'.code.toByte(),
        )
        val utf8Line = ":B!u@h PRIVMSG #bd :বাংলা UTF-8 😀\r\n".toByteArray(Charsets.UTF_8)

        val reader = IrcLineReader(ByteReadChannel(legacyLine + utf8Line))
        val first = reader.readLine()
        val second = reader.readLine()
        val eof = reader.readLine()

        assertNotNull(first)
        assertFalse(first!!.contains('\u0000'))
        val parsedFirst = IrcMessageParser.parse(first)
        assertNotNull(parsedFirst)
        assertEquals("PRIVMSG", parsedFirst!!.command)
        assertEquals("Café €5 “hi”ÿ", parsedFirst.trailing)

        assertEquals(":B!u@h PRIVMSG #bd :বাংলা UTF-8 😀", second)
        assertNull(eof)
    }

    @Test
    fun splitsOversizedPrivMsgActionAndTopicWithin512ByteRfcLimit() {
        val longText = "Hello বাংলাদেশ 😀 ".repeat(60)
        val privFrames = IrcCommandBuilder.splitPrivMsg("#bangladesh", longText)
        assertTrue("Expected multiple PRIVMSG frames", privFrames.size > 1)
        for (frame in privFrames) {
            assertTrue(frame.startsWith("PRIVMSG #bangladesh :"))
            assertTrue(
                "Frame exceeded 512 bytes: ${frame.toByteArray(Charsets.UTF_8).size + 2}",
                frame.toByteArray(Charsets.UTF_8).size + 2 <= IrcCommandBuilder.MAX_IRC_LINE_BYTES,
            )
        }
        // Reassembling payloads should preserve valid UTF-8 with no replacement chars
        val reassembled = privFrames.joinToString("") { it.substringAfter("PRIVMSG #bangladesh :") }
        assertFalse(reassembled.contains('\uFFFD'))

        val topicFrames = IrcCommandBuilder.splitTopic("#bangladesh", "T".repeat(1_000))
        assertTrue("Expected multiple TOPIC frames", topicFrames.size >= 2)
        for (frame in topicFrames) {
            assertTrue(frame.startsWith("TOPIC #bangladesh :"))
            assertTrue(frame.toByteArray(Charsets.UTF_8).size + 2 <= IrcCommandBuilder.MAX_IRC_LINE_BYTES)
        }

        val actionFrames = IrcCommandBuilder.splitOutgoingLine(IrcCommandBuilder.action("#bangladesh", "A".repeat(700)))
        assertTrue("Expected multiple ACTION frames", actionFrames.size >= 2)
        for (frame in actionFrames) {
            assertTrue(frame.startsWith("PRIVMSG #bangladesh :\u0001ACTION "))
            assertTrue(frame.endsWith("\u0001"))
            assertTrue(frame.toByteArray(Charsets.UTF_8).size + 2 <= IrcCommandBuilder.MAX_IRC_LINE_BYTES)
        }
    }

    @Test
    fun chunksSaslAuthenticatePayloadInto400ByteFramesWithTrailingPlusOnExactMultiple() {
        assertEquals(listOf("AUTHENTICATE +"), IrcCommandBuilder.authenticateChunks(""))
        assertEquals(listOf("AUTHENTICATE short"), IrcCommandBuilder.authenticateChunks("short"))

        val exact400 = "A".repeat(400)
        assertEquals(
            listOf("AUTHENTICATE $exact400", "AUTHENTICATE +"),
            IrcCommandBuilder.authenticateChunks(exact400),
        )

        val payload850 = "B".repeat(400) + "C".repeat(400) + "D".repeat(50)
        assertEquals(
            listOf(
                "AUTHENTICATE ${"B".repeat(400)}",
                "AUTHENTICATE ${"C".repeat(400)}",
                "AUTHENTICATE ${"D".repeat(50)}",
            ),
            IrcCommandBuilder.authenticateChunks(payload850),
        )
    }
}

package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

@OptIn(ExperimentalCoroutinesApi::class)
class ServerAutomationTest {

    @Test
    fun autoJoinParser_normalizesPrefixesKeysAndDeduplicates() {
        val parsed = AutoJoinParser.parseEntries("bangladesh, #friends, #locked pass123, &local, #BANGLADESH")
        assertEquals(4, parsed.size)
        assertEquals(
            listOf(
                "JOIN #bangladesh",
                "JOIN #friends",
                "JOIN #locked pass123",
                "JOIN &local",
            ),
            parsed.map { AutoJoinParser.toJoinCommand(it) },
        )
        assertEquals(
            "#bangladesh, #friends, #locked pass123, &local",
            AutoJoinParser.formatEntries(parsed),
        )
    }

    @Test
    fun saslPlainEncoder_encodesBase64AndMasksSensitiveCommands() {
        val encoded = SaslPlainEncoder.encode("SakFi", "TopSecret!99")
        val decoded = String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        assertEquals("\u0000SakFi\u0000TopSecret!99", decoded)

        assertEquals(
            "AUTHENTICATE ********",
            SaslPlainEncoder.maskSensitiveOutgoingLine("AUTHENTICATE $encoded"),
        )
        assertEquals(
            "AUTHENTICATE PLAIN",
            SaslPlainEncoder.maskSensitiveOutgoingLine("AUTHENTICATE PLAIN"),
        )
        assertEquals(
            "PRIVMSG NickServ :IDENTIFY ********",
            SaslPlainEncoder.maskSensitiveOutgoingLine("PRIVMSG NickServ :IDENTIFY MyPass123"),
        )
        assertEquals(
            "PRIVMSG NickServ :IDENTIFY SakFi ********",
            SaslPlainEncoder.maskSensitiveOutgoingLine("PRIVMSG NickServ :IDENTIFY SakFi MyPass123"),
        )
        assertEquals(
            "JOIN #bangladesh",
            SaslPlainEncoder.maskSensitiveOutgoingLine("JOIN #bangladesh"),
        )
    }

    @Test
    fun rplWelcome_triggersNickServIdentifyWithMaskedLogAndAutoJoinChannels() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()
        val rawOutLogs = mutableListOf<String>()

        val rawCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            eventBus.events.collect { evt ->
                if (evt is IrcEvent.RawLine && evt.direction == IrcEvent.RawLine.Direction.OUT) {
                    rawOutLogs.add(evt.line)
                }
            }
        }

        val config = IrcServerConfig(
            serverId = 7L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 9000,
            useTls = false,
            nick = "ViLLaiN",
            altNick = "ViLLaiN_",
            ident = "ViLLaiN_Irc",
            realName = "ViLLaiN Irc Android",
            autoJoinChannels = listOf("bangladesh, #friends, #locked pass123"),
            autoIdentifyEnabled = true,
            identifyMethod = IdentifyMethod.NICKSERV,
            identifyAccount = "",
            nickServService = "NickServ",
            identifyDelayMs = 1_200L,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String? =
                if (serverId == 7L) "SuperSecretPass!" else null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        client.handleIncomingLineForTest(
            ":irc.bdchat.com 001 ViLLaiN :Welcome to BDCHAT",
            sessionScope = this,
        )

        // Immediately after 001: NickServ IDENTIFY is sent, auto-joins wait for confirmation/delay
        assertEquals(listOf("PRIVMSG NickServ :IDENTIFY SuperSecretPass!"), sentLines)

        // Advance past identifyDelayMs so +R channels auto-join cleanly
        advanceTimeBy(1_300L)
        advanceUntilIdle()
        rawCollector.cancel()

        assertEquals(
            listOf(
                "PRIVMSG NickServ :IDENTIFY SuperSecretPass!",
                "JOIN #bangladesh",
                "JOIN #friends",
                "JOIN #locked pass123",
            ),
            sentLines,
        )
        // Verify password was NEVER emitted in plaintext to raw IRC logs
        assertTrue(rawOutLogs.any { it == "PRIVMSG NickServ :IDENTIFY ********" })
        assertFalse(rawOutLogs.any { it.contains("SuperSecretPass!") })
    }

    @Test
    fun nickServConfirmationNotice_immediatelyUnlocksAutoJoinWithoutFullDelay() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()

        val config = IrcServerConfig(
            serverId = 8L,
            name = "TestNet",
            network = "TestNet",
            host = "irc.example.org",
            port = 6697,
            useTls = true,
            nick = "SakFi",
            altNick = "SakFi_",
            ident = "ViLLaiN_Irc",
            realName = "ViLLaiN Irc Android",
            autoJoinChannels = listOf("#vip secretkey"),
            autoIdentifyEnabled = true,
            identifyMethod = IdentifyMethod.NICKSERV,
            identifyAccount = "SakFiAcct",
            nickServService = "NS",
            identifyDelayMs = 5_000L,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String? = "MyPass!"
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        client.handleIncomingLineForTest(
            ":irc.example.org 001 SakFi :Welcome",
            sessionScope = this,
        )
        assertEquals(listOf("PRIVMSG NS :IDENTIFY SakFiAcct MyPass!"), sentLines)

        // Confirmation notice from NS arrives immediately
        client.handleIncomingLineForTest(
            ":NS!services@example.org NOTICE SakFi :You are now identified for SakFiAcct.",
            sessionScope = this,
        )
        advanceTimeBy(100L)

        assertEquals(
            listOf(
                "PRIVMSG NS :IDENTIFY SakFiAcct MyPass!",
                "JOIN #vip secretkey",
            ),
            sentLines,
        )
    }

    @Test
    fun saslPlainFlow_negotiatesCapAuthenticatesBase64AndEndsCap() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()
        val rawOutLogs = mutableListOf<String>()

        val rawCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            eventBus.events.collect { evt ->
                if (evt is IrcEvent.RawLine && evt.direction == IrcEvent.RawLine.Direction.OUT) {
                    rawOutLogs.add(evt.line)
                }
            }
        }

        val config = IrcServerConfig(
            serverId = 9L,
            name = "Libera",
            network = "Libera.Chat",
            host = "irc.libera.chat",
            port = 6697,
            useTls = true,
            nick = "SakFi",
            altNick = "SakFi_",
            ident = "ViLLaiN_Irc",
            realName = "ViLLaiN Irc Android",
            autoIdentifyEnabled = true,
            identifyMethod = IdentifyMethod.SASL_PLAIN,
            identifyAccount = "SakFiAccount",
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String? = "SaslPass#42"
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * LS :multi-prefix sasl=PLAIN,EXTERNAL server-time",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * ACK :multi-prefix sasl server-time",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            "AUTHENTICATE +",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.libera.chat 903 SakFi :SASL authentication successful",
            sessionScope = this,
        )

        advanceUntilIdle()
        rawCollector.cancel()

        val expectedB64 = SaslPlainEncoder.encode("SakFiAccount", "SaslPass#42")
        assertEquals(
            listOf(
                "CAP REQ :multi-prefix sasl server-time",
                "AUTHENTICATE PLAIN",
                "AUTHENTICATE $expectedB64",
                "CAP END",
            ),
            sentLines,
        )
        // Base64 credential payload must be masked in outgoing raw log events
        assertTrue(rawOutLogs.contains("AUTHENTICATE ********"))
        assertFalse(rawOutLogs.any { it.contains(expectedB64) })
    }

    @Test
    fun midSessionNickServNotice_retriggersAutoIdentifyAfterNickReclaim() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()

        val config = IrcServerConfig(
            serverId = 10L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 9000,
            useTls = false,
            nick = "ViLLaiN",
            altNick = "ViLLaiN_",
            ident = "ViLLaiN_Irc",
            realName = "ViLLaiN Irc Android",
            autoIdentifyEnabled = true,
            identifyMethod = IdentifyMethod.NICKSERV,
            nickServService = "NickServ",
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String = "ReclaimPass99"
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        // User reclaims primary nick mid-session
        client.handleIncomingLineForTest(
            ":ViLLaiN!u@host NICK :ViLLaiN_Main",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":NickServ!services@bdchat.com NOTICE ViLLaiN_Main :This nickname is registered. Please choose a different nick, or type /msg NickServ IDENTIFY <password>.",
            sessionScope = this,
        )

        assertEquals(listOf("PRIVMSG NickServ :IDENTIFY ReclaimPass99"), sentLines)
    }

    @Test
    fun bdchatDefaultPreset_rplWelcomeDispatchesJoinBangladeshImmediately() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()

        val config = IrcServerConfig(
            serverId = 1L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "V-irc_User",
            altNick = "V-irc_User2",
            ident = "ViLLaiN_Irc",
            realName = "ViLLaiN Irc Android",
            autoJoinChannels = listOf("#bangladesh"),
            autoIdentifyEnabled = false,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String? = null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        client.handleIncomingLineForTest(
            ":irc.bdchat.com 001 V-irc_User :Welcome to BDCHAT IRC Network",
            sessionScope = this,
        )

        assertEquals(listOf("JOIN #bangladesh"), sentLines)
    }
}

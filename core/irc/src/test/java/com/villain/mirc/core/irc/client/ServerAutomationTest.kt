package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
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
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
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
            ":irc.bdchat.com 001 Vill_User :Welcome to BDCHAT IRC Network",
            sessionScope = this,
        )
        runCurrent()

        assertEquals(listOf("JOIN #bangladesh"), sentLines)
    }

    @Test
    fun sequentialPortFallback_6667To7000To9000ThenBackoffAndCycleTo6667() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val attemptedPorts = mutableListOf<Int>()
        val recordedDelays = mutableListOf<Long>()
        val notices = mutableListOf<String>()

        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            eventBus.events.collect { ev ->
                if (ev is IrcEvent.SystemNotice) notices.add(ev.text)
            }
        }

        val config = IrcServerConfig(
            serverId = 20L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            fallbackPorts = listOf(6667, 7000, 9000),
            autoReconnect = true,
            reconnectInitialDelayMs = 2_000L,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        lateinit var client: IrcConnectionClient
        client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            customLineSender = {},
            customSessionRunner = { port, _ ->
                attemptedPorts.add(port)
                if (attemptedPorts.size >= 4) {
                    // Stop loop after cycling back to 6667 on 4th attempt
                    client.disconnect("test complete")
                    IrcConnectionClient.SessionAttemptOutcome(registered = false)
                } else {
                    IrcConnectionClient.SessionAttemptOutcome(
                        registered = false,
                        error = java.io.IOException("Connection refused on $port"),
                    )
                }
            },
            delayFn = { ms -> recordedDelays.add(ms) },
        )

        client.connect(this)
        advanceUntilIdle()
        collectorJob.cancel()

        assertEquals(listOf(6667, 7000, 9000, 6667), attemptedPorts)
        // Zero backoff between 6667->7000 and 7000->9000; exponential backoff applied only after 9000 fails
        assertEquals(listOf(2_000L), recordedDelays)
        assertTrue(notices.contains("Port 6667 failed, falling back to port 7000..."))
        assertTrue(notices.contains("Port 7000 failed, falling back to port 9000..."))
    }

    @Test
    fun registrationHandshake_sendsImmediateCapPassNickUser_handlesPre001Ping433ErrorAndCapTimeout() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()
        val rawOutLogs = mutableListOf<String>()
        val systemNotices = mutableListOf<String>()
        val randomDigitSequence = ArrayDeque(listOf(12, 84))

        val collectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            eventBus.events.collect { ev ->
                when (ev) {
                    is IrcEvent.RawLine -> if (ev.direction == IrcEvent.RawLine.Direction.OUT) rawOutLogs.add(ev.line)
                    is IrcEvent.SystemNotice -> systemNotices.add(ev.text)
                    else -> Unit
                }
            }
        }

        val config = IrcServerConfig(
            serverId = 21L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            fallbackPorts = listOf(6667, 7000, 9000),
            serverPassword = "TopSecretServerPass",
            autoJoinChannels = listOf("#bangladesh"),
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            customLineSender = { line -> sentLines.add(line) },
            randomDigitsProvider = { randomDigitSequence.removeFirst() },
        )

        // 1. Immediate CAP LS 302, PASS, NICK, USER without waiting for CAP response
        client.sendInitialRegistration(this)
        assertEquals(
            listOf(
                "CAP LS 302",
                "PASS TopSecretServerPass",
                "NICK Vill_User",
                "USER Vill_User 0 * :ViLLaiN Irc Android",
            ),
            sentLines,
        )
        assertTrue(rawOutLogs.contains("PASS ********"))
        assertFalse(rawOutLogs.any { it.contains("TopSecretServerPass") })

        // 2. Pre-001 PING from happy.bdchat.com receives immediate PONG <payload>
        client.handleIncomingLineForTest("PING :9A8B7C6D", sessionScope = this)
        assertEquals("PONG 9A8B7C6D", sentLines.last())

        // 3. Pre-001 433 Nickname in use: Vill_User -> Vill_user2 -> Vill_User<random digits>
        client.handleIncomingLineForTest(":happy.bdchat.com 433 * Vill_User :Nickname is already in use.", sessionScope = this)
        assertEquals("NICK Vill_user2", sentLines.last())
        client.handleIncomingLineForTest(":happy.bdchat.com 433 * Vill_user2 :Nickname is already in use.", sessionScope = this)
        assertEquals("NICK Vill_User12", sentLines.last())
        client.handleIncomingLineForTest(":happy.bdchat.com 433 * Vill_User12 :Nickname is already in use.", sessionScope = this)
        assertEquals("NICK Vill_User84", sentLines.last())

        // 4. Legacy IRCd ignoring CAP LS triggers CAP END after 2-second timeout
        advanceTimeBy(IrcConnectionClient.CAP_TIMEOUT_MS + 50L)
        runCurrent()
        assertEquals("CAP END", sentLines.last())

        // 5. ERROR :Closing Link is printed to the status window
        client.handleIncomingLineForTest(
            "ERROR :Closing Link: Vill_User84[1.2.3.4] (Ping timeout)",
            sessionScope = this,
        )
        assertTrue(systemNotices.any { it.contains("Closing Link: Vill_User84[1.2.3.4] (Ping timeout)") })

        // 6. 001 RPL_WELCOME marks REGISTERED, resets fallback port pointer, and dispatches JOIN #bangladesh
        client.handleIncomingLineForTest(
            ":happy.bdchat.com 001 Vill_User84 :Welcome to the BDCHAT IRC Network",
            sessionScope = this,
        )
        runCurrent()
        assertEquals(0, client.currentPortIndexForTest)
        assertEquals("JOIN #bangladesh", sentLines.last())

        collectorJob.cancel()
    }

    @Test
    fun multilineCapLs302_accumulatesAllLinesAndWaitsForAllAckedCapsIncludingSaslBeforeCapEnd() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()

        val config = IrcServerConfig(
            serverId = 30L,
            name = "Libera",
            network = "Libera.Chat",
            host = "irc.libera.chat",
            port = 6697,
            useTls = true,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            autoIdentifyEnabled = true,
            identifyMethod = IdentifyMethod.SASL_PLAIN,
            identifyAccount = "VillAcct",
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
            override fun getServerIdentifyPassword(serverId: Long): String = "LongSecretPassword123!"
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            customLineSender = { line -> sentLines.add(line) },
        )

        // Continuation line 1 & 2 MUST NOT emit CAP REQ or CAP END yet
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * LS * :multi-prefix extended-join batch",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * LS * :away-notify account-notify",
            sessionScope = this,
        )
        assertTrue("Must not send CAP REQ before final LS line", sentLines.isEmpty())

        // Final LS line (no `*`) emits a single combined CAP REQ
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * LS :sasl=PLAIN,EXTERNAL server-time",
            sessionScope = this,
        )
        assertEquals(
            listOf("CAP REQ :multi-prefix extended-join away-notify account-notify sasl server-time"),
            sentLines,
        )

        // Split/partial ACK must NOT send CAP END or AUTHENTICATE prematurely
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * ACK :multi-prefix extended-join away-notify",
            sessionScope = this,
        )
        assertEquals(1, sentLines.size)

        // Remaining ACK includes sasl -> starts SASL PLAIN, still no CAP END
        client.handleIncomingLineForTest(
            ":irc.libera.chat CAP * ACK :account-notify sasl server-time",
            sessionScope = this,
        )
        assertEquals("AUTHENTICATE PLAIN", sentLines.last())
        assertFalse(sentLines.contains("CAP END"))

        // Server responds with AUTHENTICATE + -> client sends Base64 payload
        client.handleIncomingLineForTest("AUTHENTICATE +", sessionScope = this)
        assertFalse(sentLines.contains("CAP END"))

        // 903 SASL success -> finally sends CAP END
        client.handleIncomingLineForTest(":irc.libera.chat 903 Vill_User :SASL authentication successful", sessionScope = this)
        assertEquals("CAP END", sentLines.last())
    }

    @Test
    fun postJoinQueriesAndKickRejoinRunOffReadLoopWithoutBlockingPing() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()

        val config = IrcServerConfig(
            serverId = 31L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            autoRejoinOnKick = true,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            customLineSender = { line -> sentLines.add(line) },
        )

        // Self-JOIN schedules WHO/MODE/MODE+b asynchronously, so an immediate PING replies first
        client.handleIncomingLineForTest(":Vill_User!u@h JOIN :#bangladesh", sessionScope = this)
        client.handleIncomingLineForTest("PING :keepalive-token", sessionScope = this)
        assertEquals("PONG keepalive-token", sentLines.first())

        // Self-KICK schedules delayed JOIN asynchronously, so another immediate PING still replies immediately
        client.handleIncomingLineForTest(":Op!u@h KICK #bangladesh Vill_User :bye", sessionScope = this)
        client.handleIncomingLineForTest("PING :after-kick-token", sessionScope = this)
        assertTrue(sentLines.contains("PONG after-kick-token"))

        advanceTimeBy(1_600L)
        advanceUntilIdle()
        assertTrue(sentLines.contains("WHO #bangladesh"))
        assertTrue(sentLines.contains("MODE #bangladesh"))
        assertTrue(sentLines.contains("MODE #bangladesh +b"))
        assertTrue(sentLines.contains("JOIN #bangladesh"))
    }

    @Test
    fun forceReconnectNow_immediatelyInterruptsBackoffDelay() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val attempts = mutableListOf<Int>()
        val backoffStarted = kotlinx.coroutines.CompletableDeferred<Unit>()

        val config = IrcServerConfig(
            serverId = 32L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            autoReconnect = true,
            reconnectInitialDelayMs = 30_000L,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        lateinit var client: IrcConnectionClient
        client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            customLineSender = {},
            customSessionRunner = { port, _ ->
                attempts.add(port)
                if (attempts.size >= 2) {
                    client.disconnect("done")
                    IrcConnectionClient.SessionAttemptOutcome(registered = false)
                } else {
                    IrcConnectionClient.SessionAttemptOutcome(
                        registered = false,
                        error = java.io.IOException("network down"),
                    )
                }
            },
            delayFn = { ms ->
                backoffStarted.complete(Unit)
                kotlinx.coroutines.delay(ms)
            },
        )

        client.connect(this)
        runCurrent()
        backoffStarted.await()
        assertEquals(1, attempts.size)

        // Advance only 100ms (nowhere near 30_000ms) and trigger forceReconnectNow()
        advanceTimeBy(100L)
        client.forceReconnectNow()
        runCurrent()

        assertEquals(2, attempts.size)
        assertTrue("Expected reconnect far before 30s backoff", testScheduler.currentTime < 5_000L)
    }

    @Test
    fun autoJoin_runsOffReadLoopWithoutIdentifyAndSwallowsIoExceptionWithoutKillingSessionScope() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()
        var failJoin = false

        val config = IrcServerConfig(
            serverId = 41L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
            autoJoinChannels = listOf("#bangladesh", "#tech"),
            autoIdentifyEnabled = false,
            identifyDelayMs = 0L,
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            customLineSender = { line ->
                if (failJoin && line.startsWith("JOIN ")) {
                    throw java.io.IOException("Simulated socket reset during JOIN")
                }
                sentLines.add(line)
            },
        )

        // 1. Even with !identifySent and delayMs == 0L, JOIN is dispatched asynchronously off the read loop
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 001 Vill_User :Welcome to BDCHAT",
            sessionScope = this,
        )
        assertTrue("JOIN should not block synchronously on socket read loop", sentLines.isEmpty())

        runCurrent()
        assertEquals(listOf("JOIN #bangladesh", "JOIN #tech"), sentLines)

        // 2. If JOIN throws IOException, autoJoinJob absorbs it without cancelling sessionScope
        failJoin = true
        val childJob = kotlinx.coroutines.Job()
        val childScope = kotlinx.coroutines.CoroutineScope(coroutineContext + childJob)
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 001 Vill_User :Welcome again",
            sessionScope = childScope,
        )
        runCurrent()
        assertTrue("IOException in autoJoinJob must not cancel sessionScope", childJob.isActive)
        childJob.cancel()
    }

    @Test
    fun banListSync_silentOnAutomaticPostJoin_andDisplaysNoticesOnlyOnManualModeQuery() = runTest {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val sentLines = mutableListOf<String>()
        val collectedEvents = mutableListOf<IrcEvent>()

        val collectorJob = backgroundScope.launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            eventBus.events.collect { collectedEvents.add(it) }
        }

        val config = IrcServerConfig(
            serverId = 42L,
            name = "BDCHAT",
            network = "BDCHAT",
            host = "irc.bdchat.com",
            port = 6667,
            useTls = false,
            nick = "Vill_User",
            altNick = "Vill_user2",
            ident = "Vill_User",
            realName = "ViLLaiN Irc Android",
        )
        val creds = object : IrcCredentialsProvider {
            override fun getSaslCredentials(network: String): Pair<String, String>? = null
            override fun getNickServPassword(network: String, nick: String): String? = null
        }

        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = creds,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            customLineSender = { line -> sentLines.add(line) },
        )

        // 1. Automatic post-JOIN sync sends MODE #bangladesh +b silently
        client.handleIncomingLineForTest(":Vill_User!u@h JOIN :#bangladesh", sessionScope = this)
        advanceUntilIdle()
        assertTrue(sentLines.contains("MODE #bangladesh +b"))

        // Incoming 367/368 must populate IrcStateTracker + BanListEntry without emitting [BAN +b] SystemNotice
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 367 Vill_User #bangladesh *!*@spammer.ip OpNick 1700000000",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 368 Vill_User #bangladesh :End of Channel Ban List",
            sessionScope = this,
        )

        assertEquals(listOf("*!*@spammer.ip"), stateTracker.getBans(42L, "#bangladesh").map { it.mask })
        assertTrue(
            "BanListEntry event must still be emitted for defense/IBL consumers",
            collectedEvents.any { it is IrcEvent.BanListEntry && it.mask == "*!*@spammer.ip" },
        )
        assertTrue(
            "Automatic post-JOIN 367/368 must not emit [BAN +b] chat notices",
            collectedEvents.none { it is IrcEvent.SystemNotice && it.text.contains("[BAN +b]") },
        )

        // 2. Setting a ban (MODE #bangladesh +b <mask>) is NOT a ban-list query
        client.sendRaw("MODE #bangladesh +b *!*@troll.ip")
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 367 Vill_User #bangladesh *!*@troll.ip Vill_User 1700000001",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 368 Vill_User #bangladesh :End of Channel Ban List",
            sessionScope = this,
        )
        assertTrue(
            "MODE +b <mask> must not arm explicit ban list chat dump",
            collectedEvents.none { it is IrcEvent.SystemNotice && it.text.contains("[BAN +b]") },
        )

        // 3. Explicit manual `/mode #bangladesh +b` displays 367 and 368 notices in chat
        collectedEvents.clear()
        client.sendRaw("MODE #bangladesh +b")
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 367 Vill_User #bangladesh *!*@spammer.ip OpNick 1700000000",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 368 Vill_User #bangladesh :End of Channel Ban List",
            sessionScope = this,
        )

        val banNoticesPlusB = collectedEvents
            .filterIsInstance<IrcEvent.SystemNotice>()
            .map { it.text }
            .filter { it.startsWith("[BAN +b]") }
        assertEquals(
            listOf(
                "[BAN +b] #bangladesh: *!*@spammer.ip (by OpNick)",
                "[BAN +b] End of ban list for #bangladesh",
            ),
            banNoticesPlusB,
        )

        // 4. Subsequent unsolicited 367/368 after 368 completed is silent again
        collectedEvents.clear()
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 367 Vill_User #bangladesh *!*@after.ip OpNick 1700000002",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 368 Vill_User #bangladesh :End of Channel Ban List",
            sessionScope = this,
        )
        assertTrue(
            collectedEvents.none { it is IrcEvent.SystemNotice && it.text.contains("[BAN +b]") },
        )

        // 5. Explicit manual `/mode #bangladesh b` (without '+') also displays 367 and 368 notices
        collectedEvents.clear()
        client.sendRaw("MODE #bangladesh b")
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 367 Vill_User #bangladesh *!*@spammer.ip OpNick 1700000000",
            sessionScope = this,
        )
        client.handleIncomingLineForTest(
            ":irc.bdchat.com 368 Vill_User #bangladesh :End of Channel Ban List",
            sessionScope = this,
        )
        val banNoticesPlainB = collectedEvents
            .filterIsInstance<IrcEvent.SystemNotice>()
            .map { it.text }
            .filter { it.startsWith("[BAN +b]") }
        assertEquals(2, banNoticesPlainB.size)

        collectorJob.cancel()
    }
}

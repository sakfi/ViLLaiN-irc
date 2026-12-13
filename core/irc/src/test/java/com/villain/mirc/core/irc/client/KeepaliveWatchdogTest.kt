package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class KeepaliveWatchdogTest {

    private val emptyCreds = object : IrcCredentialsProvider {
        override fun getSaslCredentials(network: String): Pair<String, String>? = null
        override fun getNickServPassword(network: String, nick: String): String? = null
    }

    private fun testConfig(serverId: Long = 10L, autoReconnect: Boolean = true) = IrcServerConfig(
        serverId = serverId,
        name = "BDCHAT",
        network = "BDCHAT",
        host = "irc.bdchat.invalid",
        port = 6697,
        useTls = true,
        nick = "Vill_User",
        altNick = "Vill_User_",
        ident = "villain",
        realName = "ViLLaiN",
        autoReconnect = autoReconnect,
    )

    @Test
    fun keepaliveWatchdog_sendsPingKeepaliveAfter45sIdle_andTriggersStalledReconnectAfter20sWithoutResponse() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val virtualClock = AtomicLong(1_000_000L)
        val recordedDelays = CopyOnWriteArrayList<Long>()
        val sentLines = CopyOnWriteArrayList<String>()
        val stalledTriggered = AtomicBoolean(false)

        val notices = CopyOnWriteArrayList<IrcEvent.SystemNotice>()
        val collectJob = launch(Dispatchers.Unconfined) {
            eventBus.events.collect { ev ->
                if (ev is IrcEvent.SystemNotice) notices.add(ev)
            }
        }

        val client = IrcConnectionClient(
            config = testConfig(),
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = emptyCreds,
            ioDispatcher = Dispatchers.Unconfined,
            customLineSender = { line -> sentLines.add(line) },
            delayFn = { ms ->
                recordedDelays.add(ms)
                virtualClock.addAndGet(ms)
            },
            clockMs = { virtualClock.get() },
        )

        try {
            // Mark initial socket open / inbound timestamp
            client.recordInboundActivity()

            client.runKeepaliveWatchdog(
                onStalled = { stalledTriggered.set(true) },
            )

            assertEquals(listOf(45_000L, 20_000L), recordedDelays)
            assertEquals(listOf("PING :keepalive"), sentLines)
            assertTrue("Stalled reconnect callback must fire after 20s without PONG/data", stalledTriggered.get())
            assertTrue(
                "Watchdog should emit a keepalive timeout SystemNotice",
                notices.any { it.text.contains("PING :keepalive") && it.text.contains("20s") },
            )
        } finally {
            collectJob.cancel()
        }
    }

    @Test
    fun keepaliveWatchdog_staysAliveWhenPongArrivesWithin20s_andUpdatesLag() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val virtualClock = AtomicLong(2_000_000L)
        val recordedDelays = CopyOnWriteArrayList<Long>()
        val sentLines = CopyOnWriteArrayList<String>()
        val stalledTriggered = AtomicBoolean(false)
        val probesSeen = AtomicInteger(0)
        var measuredLagAfterPong: Long? = null

        lateinit var client: IrcConnectionClient
        client = IrcConnectionClient(
            config = testConfig(serverId = 11L),
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = emptyCreds,
            ioDispatcher = Dispatchers.Unconfined,
            customLineSender = { line ->
                sentLines.add(line)
                if (line == "PING :keepalive") {
                    probesSeen.incrementAndGet()
                }
            },
            delayFn = { ms ->
                recordedDelays.add(ms)
                if (ms == IrcConnectionClient.PING_RESPONSE_TIMEOUT_MS && probesSeen.get() == 1) {
                    // Simulate server PONG arriving 125ms after the first PING :keepalive probe
                    virtualClock.addAndGet(125L)
                    client.handleIncomingLineForTest(
                        ":irc.bdchat.invalid PONG irc.bdchat.invalid :keepalive",
                        this@runBlocking,
                    )
                    measuredLagAfterPong = stateTracker.servers.value[11L]?.lagMs
                    virtualClock.addAndGet(ms - 125L)
                } else if (ms == IrcConnectionClient.PING_RESPONSE_TIMEOUT_MS && probesSeen.get() == 2) {
                    // Simulate a regular inbound PRIVMSG arriving within 20s after the 2nd probe
                    virtualClock.addAndGet(500L)
                    client.handleIncomingLineForTest(
                        ":Rahim!rahim@bd.net PRIVMSG #bangladesh :still alive",
                        this@runBlocking,
                    )
                    virtualClock.addAndGet(ms - 500L)
                } else {
                    // Stop loop cleanly on the 3rd idle wait so test terminates without stalling
                    if (probesSeen.get() >= 2 && ms > 0L) {
                        client.disconnect("test complete")
                    } else {
                        virtualClock.addAndGet(ms)
                    }
                }
            },
            clockMs = { virtualClock.get() },
        )

        client.recordInboundActivity()
        client.runKeepaliveWatchdog(
            onStalled = { stalledTriggered.set(true) },
        )

        assertFalse("Watchdog must NOT treat socket as stalled when PONG/inbound data arrives within 20s", stalledTriggered.get())
        assertEquals(listOf("PING :keepalive", "PING :keepalive"), sentLines.filter { it.startsWith("PING") })
        assertEquals(125L, measuredLagAfterPong)
    }

    @Test
    fun keepaliveWatchdog_stalledSocketTriggersImmediateReconnectInConnectLoop() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val virtualClock = AtomicLong(3_000_000L)
        val sentLines = CopyOnWriteArrayList<String>()
        val backoffDelaysObserved = CopyOnWriteArrayList<Long>()
        val sessionAttempts = AtomicInteger(0)
        val secondAttemptStarted = CompletableDeferred<Unit>()
        val holdSecondSession = CompletableDeferred<Unit>()

        lateinit var client: IrcConnectionClient
        client = IrcConnectionClient(
            config = testConfig(serverId = 12L, autoReconnect = true),
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = emptyCreds,
            ioDispatcher = Dispatchers.Default,
            customLineSender = { line -> sentLines.add(line) },
            customSessionRunner = { _, _ ->
                val attempt = sessionAttempts.incrementAndGet()
                if (attempt == 1) {
                    client.recordInboundActivity()
                    // Run real keepalive watchdog against silent/stalled socket -> calls forceReconnectNow()
                    client.runKeepaliveWatchdog()
                    IrcConnectionClient.SessionAttemptOutcome(registered = true)
                } else {
                    secondAttemptStarted.complete(Unit)
                    holdSecondSession.await()
                    IrcConnectionClient.SessionAttemptOutcome(registered = true)
                }
            },
            delayFn = { ms ->
                if (ms != IrcConnectionClient.IDLE_PING_THRESHOLD_MS && ms != IrcConnectionClient.PING_RESPONSE_TIMEOUT_MS) {
                    backoffDelaysObserved.add(ms)
                }
                virtualClock.addAndGet(ms)
            },
            clockMs = { virtualClock.get() },
        )

        try {
            client.connect(this)
            secondAttemptStarted.await()

            assertEquals(2, sessionAttempts.get())
            assertTrue("Expected PING :keepalive probe before reconnect", sentLines.contains("PING :keepalive"))
            assertTrue(
                "Stalled keepalive timeout must trigger immediate auto-reconnect without backoff delay",
                backoffDelaysObserved.isEmpty(),
            )
        } finally {
            holdSecondSession.complete(Unit)
            client.disconnect("cleanup")
        }
    }
}

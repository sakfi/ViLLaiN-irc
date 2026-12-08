package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class IrcConnectionManagerTest {

    private val emptyCreds = object : IrcCredentialsProvider {
        override fun getSaslCredentials(network: String): Pair<String, String>? = null
        override fun getNickServPassword(network: String, nick: String): String? = null
    }

    private fun testConfig(serverId: Long, autoReconnect: Boolean = true) = IrcServerConfig(
        serverId = serverId,
        name = "TestNet",
        network = "TestNet",
        host = "irc.example.org",
        port = 6667,
        useTls = false,
        nick = "Vill_User",
        altNick = "Vill_user2",
        ident = "Vill_User",
        realName = "ViLLaiN Irc Android",
        autoReconnect = autoReconnect,
    )

    @Test
    fun concurrentConnectCallsCreateExactlyOneClientInstance() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val manager = IrcConnectionManager(eventBus, stateTracker)

        val createdCount = AtomicInteger(0)
        val holdSession = CompletableDeferred<Unit>()

        manager.clientFactory = { cfg, creds ->
            createdCount.incrementAndGet()
            IrcConnectionClient(
                config = cfg,
                eventBus = eventBus,
                stateTracker = stateTracker,
                credentialsProvider = creds,
                ioDispatcher = Dispatchers.IO,
                customLineSender = {},
                customSessionRunner = { _, _ ->
                    holdSession.await()
                    IrcConnectionClient.SessionAttemptOutcome(registered = true)
                },
            )
        }

        val config = testConfig(serverId = 42L, autoReconnect = true)
        try {
            val jobs = (1..16).map {
                async(Dispatchers.Default) {
                    manager.connect(this@runBlocking, config, emptyCreds)
                }
            }
            jobs.awaitAll()

            assertEquals(1, createdCount.get())
            assertEquals(1, manager.activeClientCountForTest())
            assertTrue(manager.hasActiveClients())
        } finally {
            holdSession.complete(Unit)
            manager.disconnectAll("test finished")
        }
    }

    @Test
    fun prunesFinishedClientWhenAutoReconnectIsFalse() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val manager = IrcConnectionManager(eventBus, stateTracker)

        val sessionDone = CompletableDeferred<Unit>()
        val createdCount = AtomicInteger(0)

        manager.clientFactory = { cfg, creds ->
            createdCount.incrementAndGet()
            IrcConnectionClient(
                config = cfg,
                eventBus = eventBus,
                stateTracker = stateTracker,
                credentialsProvider = creds,
                ioDispatcher = Dispatchers.IO,
                customLineSender = {},
                customSessionRunner = { _, _ ->
                    sessionDone.complete(Unit)
                    IrcConnectionClient.SessionAttemptOutcome(
                        registered = false,
                        error = IOException("Connection refused"),
                    )
                },
            )
        }

        val config = testConfig(serverId = 99L, autoReconnect = false)
        manager.connect(this, config, emptyCreds)
        sessionDone.await()

        val deadline = System.currentTimeMillis() + 3_000L
        while (manager.hasActiveClients() && System.currentTimeMillis() < deadline) {
            delay(kotlin.time.Duration.parse("20ms"))
        }

        assertFalse("Finished non-reconnecting client should be pruned", manager.hasActiveClients())
        assertEquals(0, manager.activeClientCountForTest())
        assertEquals(1, createdCount.get())
    }

    @Test
    fun disconnectEmitsUserInitiatedTrueWhileUnexpectedDropEmitsUserInitiatedFalse() = runBlocking {
        val eventBus = IrcEventBus()
        val stateTracker = IrcStateTracker()
        val manager = IrcConnectionManager(eventBus, stateTracker)

        val disconnects = java.util.Collections.synchronizedList(mutableListOf<com.villain.mirc.core.irc.IrcEvent.Disconnected>())
        val collectJob = launch(Dispatchers.Default) {
            eventBus.events.collect { ev ->
                if (ev is com.villain.mirc.core.irc.IrcEvent.Disconnected) {
                    disconnects.add(ev)
                }
            }
        }

        val attempt = AtomicInteger(0)
        val firstDropDone = CompletableDeferred<Unit>()
        val holdSecondSession = CompletableDeferred<Unit>()

        manager.clientFactory = { cfg, creds ->
            IrcConnectionClient(
                config = cfg,
                eventBus = eventBus,
                stateTracker = stateTracker,
                credentialsProvider = creds,
                ioDispatcher = Dispatchers.IO,
                customLineSender = {},
                customSessionRunner = { _, _ ->
                    if (attempt.incrementAndGet() == 1) {
                        firstDropDone.complete(Unit)
                        IrcConnectionClient.SessionAttemptOutcome(
                            registered = true,
                            error = IOException("Socket reset"),
                        )
                    } else {
                        holdSecondSession.await()
                        IrcConnectionClient.SessionAttemptOutcome(registered = true)
                    }
                },
            )
        }

        try {
            val config = testConfig(serverId = 77L, autoReconnect = true)
            manager.connect(this, config, emptyCreds)
            firstDropDone.await()

            val deadline1 = System.currentTimeMillis() + 3_000L
            while (disconnects.isEmpty() && System.currentTimeMillis() < deadline1) {
                delay(kotlin.time.Duration.parse("20ms"))
            }
            assertTrue("Expected unexpected disconnect event", disconnects.isNotEmpty())
            val unexpected = disconnects.first()
            assertFalse("Unexpected drop must have userInitiated=false", unexpected.userInitiated)
            assertTrue("Auto-reconnect drop must have willReconnect=true", unexpected.willReconnect)

            // Now perform an intentional user disconnect
            manager.disconnect(serverId = 77L, reason = "Bye")
            val deadline2 = System.currentTimeMillis() + 3_000L
            while (disconnects.none { it.userInitiated } && System.currentTimeMillis() < deadline2) {
                delay(kotlin.time.Duration.parse("20ms"))
            }
            val intentional = disconnects.last { it.userInitiated }
            assertTrue("Intentional disconnect must have userInitiated=true", intentional.userInitiated)
            assertFalse("Intentional disconnect must have willReconnect=false", intentional.willReconnect)
        } finally {
            holdSecondSession.complete(Unit)
            manager.disconnectAll("cleanup")
            collectJob.cancel()
        }
    }
}

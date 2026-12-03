package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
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
}

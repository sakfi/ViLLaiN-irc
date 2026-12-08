package com.villain.mirc.service

import android.app.NotificationManager
import android.app.Service
import android.os.Looper
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.storage.db.entity.ServerEntity
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IrcConnectionServiceLifecycleTest {

    private fun waitUntil(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(25L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition was not satisfied within ${timeoutMs}ms", predicate())
    }

    @Test
    fun nullIntentRestart_withNoAutoConnectTargets_stopsCleanlyWithoutZombieNotification() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()
        try {
            runBlocking {
                service.connectionManager.disconnectAll()
                service.appPreferences.setKeepConnectionAlive(true)
                service.appPreferences.setAutoReconnect(enabled = true)
                service.appPreferences.setAutoConnectOnStartup(false)
                service.serverDao.getAll().forEach { service.serverDao.deleteById(it.id) }
            }

            val startResult = service.onStartCommand(null, 0, 101)
            assertEquals(Service.START_STICKY, startResult)

            val shadowService = Shadows.shadowOf(service)
            waitUntil { shadowService.isStoppedBySelf }

            val nm = service.getSystemService(NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            assertTrue(
                "No zombie foreground notification should remain after idle self-stop",
                shadowNm.allNotifications.isEmpty(),
            )
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            controller.destroy()
        }
    }

    @Test
    fun nullIntentRestart_withAutoConnectServer_restoresConnectionAndReturnsStartSticky() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()
        val attemptedServerIds = CopyOnWriteArrayList<Long>()

        try {
            service.connectionManager.setSessionRunnerForTesting { config, _, _ ->
                attemptedServerIds.add(config.serverId)
                awaitCancellation()
            }

            val insertedId = runBlocking {
                service.connectionManager.disconnectAll()
                service.appPreferences.setKeepConnectionAlive(true)
                service.appPreferences.setAutoReconnect(enabled = true)
                service.serverDao.getAll().forEach { service.serverDao.deleteById(it.id) }
                service.serverDao.insert(
                    ServerEntity(
                        name = "AutoTestNet",
                        network = "AutoTestNet",
                        host = "irc.example.invalid",
                        port = 6697,
                        useTls = true,
                        nick = "TestNick",
                        altNick = "TestNick_",
                        ident = "tester",
                        realName = "Tester",
                        autoConnect = true,
                    )
                )
            }

            val startResult = service.onStartCommand(null, 0, 202)
            assertEquals(Service.START_STICKY, startResult)

            waitUntil {
                attemptedServerIds.contains(insertedId) && service.connectionManager.hasActiveClients()
            }
            assertTrue(
                "Service should stay running while restored connection is active",
                !Shadows.shadowOf(service).isStoppedBySelf,
            )
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            controller.destroy()
        }
    }

    @Test
    fun observeStateForNotification_deduplicatesUnchangedSummary_duringChannelAndIalChurn() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()

        try {
            val serverId = 9001L
            // Wait for initial Disconnected emission from observeStateForNotification
            waitUntil { service.foregroundNotificationPosts.get() >= 1 }

            // Transition to REGISTERED -> triggers exactly one notification update
            val postsBeforeRegister = service.foregroundNotificationPosts.get()
            service.stateTracker.updateStatus(
                serverId = serverId,
                status = ConnectionStatus.REGISTERED,
                networkName = "BDCHAT",
                nick = "ViLLaiN",
            )
            waitUntil { service.foregroundNotificationPosts.get() == postsBeforeRegister + 1 }

            val postsAfterRegister = service.foregroundNotificationPosts.get()

            // Emit heavy JOIN, IAL, MODE, PART, and PRIVMSG churn without changing connection summary or lag
            service.stateTracker.onJoin(
                serverId = serverId,
                channel = "#bdchat",
                nick = "Alice",
                user = "alice",
                host = "chat.example.org",
            )
            service.stateTracker.updateIal(
                serverId = serverId,
                nick = "Alice",
                user = "alice",
                host = "chat.example.org",
            )
            service.stateTracker.onChannelMode(
                serverId = serverId,
                channel = "#bdchat",
                modeString = "+o",
                args = listOf("Alice"),
                setter = "ChanServ",
            )
            service.stateTracker.onPartOrKick(
                serverId = serverId,
                channel = "#bdchat",
                nick = "Alice",
                isSelf = false,
            )
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bdchat",
                        senderNick = "Bob",
                        senderHost = "bob@host.net",
                        message = "Hello channel",
                    )
                )
            }

            // Give the IO collector time to process all state/event churn
            Thread.sleep(200L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals(
                "JOIN/IAL/MODE/PART/PRIVMSG churn must not re-post foreground notification",
                postsAfterRegister,
                service.foregroundNotificationPosts.get(),
            )

            // Now change lag -> summary actually changes, so exactly one update is posted
            service.stateTracker.updateLag(
                serverId = serverId,
                lagMs = 42L,
            )
            waitUntil { service.foregroundNotificationPosts.get() == postsAfterRegister + 1 }
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            controller.destroy()
        }
    }
}

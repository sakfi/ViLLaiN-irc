package com.villain.mirc.service

import android.Manifest
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.net.ConnectivityManager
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

    @Test
    fun backgroundLocks_heldAcrossConnectedAndReconnectBackoff_andReleasedOnIntentionalDisconnect() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()
        val serverId = 9002L

        try {
            waitUntil { service.isObservingEvents.get() }
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Connecting(
                        serverId = serverId,
                        host = "irc.bdchat.example",
                        port = 6697,
                        useTls = true,
                    )
                )
            }
            waitUntil { service.isConnectionWakeLockHeld() && service.isConnectionWifiLockHeld() }

            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Registered(
                        serverId = serverId,
                        networkName = "BDCHAT",
                        currentNick = "Vill_User",
                    )
                )
            }
            Thread.sleep(100L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue("WakeLock must remain held while connected", service.isConnectionWakeLockHeld())
            assertTrue("WifiLock must remain held while connected", service.isConnectionWifiLockHeld())

            // Unexpected disconnect with auto-reconnect pending keeps both locks held across backoff
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Disconnected(
                        serverId = serverId,
                        reason = "Socket timeout",
                        willReconnect = true,
                        userInitiated = false,
                    )
                )
            }
            Thread.sleep(100L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue("WakeLock must remain held during reconnect backoff", service.isConnectionWakeLockHeld())
            assertTrue("WifiLock must remain held during reconnect backoff", service.isConnectionWifiLockHeld())

            // Intentional disconnect (willReconnect = false) releases both locks cleanly
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Disconnected(
                        serverId = serverId,
                        reason = "User requested quit",
                        willReconnect = false,
                        userInitiated = true,
                    )
                )
            }
            waitUntil { !service.isConnectionWakeLockHeld() && !service.isConnectionWifiLockHeld() }
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            controller.destroy()
        }
    }

    @Test
    fun backgroundService_accumulatesBangladeshMessages_andNotificationCarriesTargetExtras() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()
        val serverId = 9003L

        try {
            waitUntil { service.isObservingEvents.get() }
            Shadows.shadowOf(service.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            runBlocking {
                service.appPreferences.setNotificationsEnabled(true)
                service.appPreferences.setNotifyOnPrivateMessages(true)
                service.appPreferences.setDoNotDisturb(false)
            }
            service.stateTracker.updateStatus(
                serverId = serverId,
                status = ConnectionStatus.REGISTERED,
                networkName = "BDCHAT",
                nick = "Vill_User",
            )
            Thread.sleep(100L)

            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Join(
                        serverId = serverId,
                        channel = "#bangladesh",
                        nick = "Vill_User",
                        host = "villain@bd.net",
                    )
                )
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Rahim",
                        senderHost = "rahim@bd.net",
                        message = "Message while app is backgrounded",
                    )
                )
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "Vill_User",
                        senderNick = "DhakaBoy",
                        senderHost = "dhaka@bd.net",
                        message = "Hey check PM",
                    )
                )
            }

            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "#bangladesh")
                    .any { it.content == "Message while app is backgrounded" }
            }

            val nm = service.getSystemService(NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            waitUntil {
                shadowNm.allNotifications.any { notif ->
                    val pi = notif.contentIntent ?: return@any false
                    val savedIntent = Shadows.shadowOf(pi).savedIntent
                    savedIntent.action == IrcConnectionService.ACTION_OPEN_BUFFER &&
                        savedIntent.getLongExtra(IrcConnectionService.EXTRA_SERVER_ID, -1L) == serverId &&
                        savedIntent.getStringExtra(IrcConnectionService.EXTRA_TARGET_BUFFER) == "DhakaBoy"
                }
            }
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            controller.destroy()
        }
    }

    @Test
    fun networkCallback_onLostFollowedByOnAvailable_triggersImmediateForceReconnect() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()
        val attempts = java.util.concurrent.atomic.AtomicInteger(0)

        try {
            service.connectionManager.setSessionRunnerForTesting { _, _, _ ->
                val attempt = attempts.incrementAndGet()
                if (attempt == 1) {
                    // Simulate a dropped connection so the client enters a long 60s reconnect backoff
                    com.villain.mirc.core.irc.client.IrcConnectionClient.SessionAttemptOutcome(
                        registered = false,
                        error = java.io.IOException("Simulated network drop"),
                    )
                } else {
                    awaitCancellation()
                }
            }

            val serverId = runBlocking {
                service.connectionManager.disconnectAll()
                service.appPreferences.setReconnectOnNetworkHandoff(true)
                service.appPreferences.setAutoReconnect(enabled = true, delaySec = 60)
                service.serverDao.insert(
                    ServerEntity(
                        name = "HandoffNet",
                        network = "HandoffNet",
                        host = "irc.handoff.invalid",
                        port = 6697,
                        useTls = true,
                        nick = "Vill_User",
                        altNick = "Vill_User_",
                        ident = "villain",
                        realName = "ViLLaiN",
                    )
                )
            }

            val connectIntent = Intent(service, IrcConnectionService::class.java).apply {
                action = IrcConnectionService.ACTION_CONNECT
                putExtra(IrcConnectionService.EXTRA_SERVER_ID, serverId)
            }
            service.onStartCommand(connectIntent, 0, 401)
            waitUntil { attempts.get() == 1 && service.getNetworkCallbackForTest() != null }
            // Give the client a moment to settle into its 60s reconnect backoff
            Thread.sleep(150L)
            assertEquals(1, attempts.get())

            val cb = service.getNetworkCallbackForTest()!!
            val cm = service.getSystemService(ConnectivityManager::class.java)
            val activeNetwork = cm?.activeNetwork
            if (activeNetwork != null) {
                // Initial bind should not spuriously wake reconnect
                cb.onAvailable(activeNetwork)
                Thread.sleep(100L)
                assertEquals(1, attempts.get())

                // Simulate network loss followed by recovery (e.g. Wi-Fi <-> cellular handover)
                cb.onLost(activeNetwork)
                cb.onAvailable(activeNetwork)

                // Client must wake from 60s backoff immediately and start attempt #2
                waitUntil(timeoutMs = 3_000L) { attempts.get() >= 2 }
                assertTrue(service.connectionManager.hasActiveClients())
            }

            // Intentional disconnect unregisters the active-server NetworkCallback cleanly
            val disconnectIntent = Intent(service, IrcConnectionService::class.java).apply {
                action = IrcConnectionService.ACTION_DISCONNECT
                putExtra(IrcConnectionService.EXTRA_SERVER_ID, serverId)
            }
            service.onStartCommand(disconnectIntent, 0, 402)
            waitUntil { service.getNetworkCallbackForTest() == null }
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            runBlocking { service.connectionManager.disconnectAll() }
            controller.destroy()
        }
    }

    @Test
    fun actionShutdown_disconnectsServers_releasesLocks_stopsSelfAndCancelsAllNotifications() {
        val controller = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = controller.get()

        try {
            waitUntil { service.isObservingEvents.get() }
            Shadows.shadowOf(service.application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            service.connectionManager.setSessionRunnerForTesting { _, _, _ ->
                awaitCancellation()
            }

            val serverId = runBlocking {
                service.connectionManager.disconnectAll()
                service.appPreferences.setNotificationsEnabled(true)
                service.appPreferences.setNotifyOnPrivateMessages(true)
                service.appPreferences.setDoNotDisturb(false)
                service.serverDao.insert(
                    ServerEntity(
                        name = "ExitTestNet",
                        network = "ExitTestNet",
                        host = "irc.exittest.invalid",
                        port = 6697,
                        useTls = true,
                        nick = "Vill_User",
                        altNick = "Vill_User_",
                        ident = "villain",
                        realName = "ViLLaiN",
                    )
                )
            }

            val connectIntent = Intent(service, IrcConnectionService::class.java).apply {
                action = IrcConnectionService.ACTION_CONNECT
                putExtra(IrcConnectionService.EXTRA_SERVER_ID, serverId)
            }
            service.onStartCommand(connectIntent, 0, 501)
            waitUntil {
                service.connectionManager.hasActiveClients() &&
                    service.isConnectionWakeLockHeld() &&
                    service.isConnectionWifiLockHeld()
            }

            service.stateTracker.updateStatus(
                serverId = serverId,
                status = ConnectionStatus.REGISTERED,
                networkName = "ExitTestNet",
                nick = "Vill_User",
            )
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "Vill_User",
                        senderNick = "DhakaBoy",
                        senderHost = "dhaka@bd.net",
                        message = "Lingering PM alert before exit",
                    )
                )
            }

            val nm = service.getSystemService(NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            waitUntil { shadowNm.allNotifications.size >= 2 }

            // Trigger explicit full shutdown
            val shutdownIntent = Intent(service, IrcConnectionService::class.java).apply {
                action = IrcConnectionService.ACTION_SHUTDOWN
            }
            val startMode = service.onStartCommand(shutdownIntent, 0, 502)
            assertEquals(Service.START_NOT_STICKY, startMode)

            waitUntil {
                !service.connectionManager.hasActiveClients() &&
                    !service.isConnectionWakeLockHeld() &&
                    !service.isConnectionWifiLockHeld() &&
                    Shadows.shadowOf(service).isStoppedBySelf &&
                    shadowNm.allNotifications.isEmpty()
            }
        } finally {
            service.connectionManager.setSessionRunnerForTesting(null)
            runBlocking { service.connectionManager.disconnectAll() }
            runCatching { controller.destroy() }
        }
    }
}

package com.villain.mirc

import android.content.Intent
import android.os.Looper
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.service.IrcConnectionService
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivityNotificationRoutingTest {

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
    fun onNewIntent_fromPmNotification_switchesToPmTab_whilePreservingBangladeshMessages() {
        val serviceController = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = serviceController.get()
        val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = activityController.get()

        try {
            val serverId = runBlocking {
                service.serverDao.insert(
                    ServerEntity(
                        name = "BDCHAT",
                        network = "BDCHAT",
                        host = "irc.bdchat.invalid",
                        port = 6697,
                        useTls = true,
                        nick = "Vill_User",
                        altNick = "Vill_User_",
                        ident = "villain",
                        realName = "ViLLaiN",
                        isDefault = true,
                    )
                )
            }

            service.stateTracker.updateStatus(
                serverId = serverId,
                status = ConnectionStatus.REGISTERED,
                networkName = "BDCHAT",
                nick = "Vill_User",
            )
            activity.mainViewModel.selectServer(serverId)

            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Join(serverId = serverId, channel = "#bangladesh", nick = "Vill_User", host = "villain@bd.net")
                )
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Rahim",
                        senderHost = "rahim@bd.net",
                        message = "Assalamu alaikum #bangladesh",
                        timestampMillis = 100_000L,
                    )
                )
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Karim",
                        senderHost = "karim@bd.net",
                        message = "Still chatting in #bangladesh",
                        timestampMillis = 101_000L,
                    )
                )
            }

            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "#bangladesh")
                    .any { it.content == "Still chatting in #bangladesh" }
            }
            activity.mainViewModel.selectBuffer("#bangladesh", serverId)
            waitUntil { service.liveBufferStore.activeBufferFor(serverId) == "#bangladesh" }

            // Incoming PM from DhakaBoy while user is on #bangladesh
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "Vill_User",
                        senderNick = "DhakaBoy",
                        senderHost = "dhaka@bd.net",
                        message = "Bro check PM",
                        timestampMillis = 102_000L,
                    )
                )
            }
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "DhakaBoy")
                    .any { it.content == "Bro check PM" }
            }

            // Simulate tapping the PM notification from Android notification shade -> delivered via onNewIntent
            val pmNotificationIntent = Intent(activity, MainActivity::class.java).apply {
                action = IrcConnectionService.ACTION_OPEN_BUFFER
                putExtra(IrcConnectionService.EXTRA_SERVER_ID, serverId)
                putExtra(IrcConnectionService.EXTRA_TARGET_BUFFER, "DhakaBoy")
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            activityController.newIntent(pmNotificationIntent)

            // Active buffer switches to DhakaBoy
            waitUntil { service.liveBufferStore.activeBufferFor(serverId) == "DhakaBoy" }
            assertEquals("DhakaBoy", service.liveBufferStore.activeBufferFor(serverId))

            // #bangladesh messages remain completely intact AND continue receiving new messages
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Nadia",
                        senderHost = "nadia@bd.net",
                        message = "Arrived while viewing PM",
                        timestampMillis = 103_000L,
                    )
                )
            }
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "#bangladesh")
                    .any { it.content == "Arrived while viewing PM" }
            }

            // Switching back to #bangladesh shows all messages intact
            activity.mainViewModel.selectBuffer("#bangladesh", serverId)
            waitUntil { service.liveBufferStore.activeBufferFor(serverId) == "#bangladesh" }
            val bangladeshTexts = service.liveBufferStore.messagesFor(serverId, "#bangladesh").map { it.content }
            assertTrue(bangladeshTexts.contains("Assalamu alaikum #bangladesh"))
            assertTrue(bangladeshTexts.contains("Still chatting in #bangladesh"))
            assertTrue(bangladeshTexts.contains("Arrived while viewing PM"))
        } finally {
            activityController.destroy()
            service.connectionManager.setSessionRunnerForTesting(null)
            serviceController.destroy()
        }
    }

    @Test
    fun activityStopAndRecreation_retainsActiveServiceConnection_preservesLiveBangladeshAndBackfillsPmOnly() {
        val serviceController = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = serviceController.get()
        val firstActivityController = Robolectric.buildActivity(MainActivity::class.java).setup()
        var secondActivityController: org.robolectric.android.controller.ActivityController<MainActivity>? = null

        try {
            service.connectionManager.setSessionRunnerForTesting { _, _, _ ->
                awaitCancellation()
            }

            val serverId = runBlocking {
                service.connectionManager.disconnectAll()
                service.appPreferences.setKeepConnectionAlive(true)
                val id = service.serverDao.insert(
                    ServerEntity(
                        name = "BDCHAT-BG",
                        network = "BDCHAT",
                        host = "irc.bdchat.invalid",
                        port = 6697,
                        useTls = true,
                        nick = "Vill_User",
                        altNick = "Vill_User_",
                        ident = "villain",
                        realName = "ViLLaiN",
                        isDefault = true,
                    )
                )
                // Seed earlier persisted Room messages for BOTH #bangladesh and PM DhakaBoy
                service.liveBufferStore.chatMessageDao.insertAll(
                    listOf(
                        ChatMessageEntity(
                            serverId = id,
                            bufferName = "#bangladesh",
                            senderNick = "HistoryBot",
                            content = "Persisted channel Room message from earlier session",
                            messageType = "PRIVMSG",
                            timestampMillis = 50_000L,
                        ),
                        ChatMessageEntity(
                            serverId = id,
                            bufferName = "DhakaBoy",
                            senderNick = "DhakaBoy",
                            content = "Persisted PM log from earlier session",
                            messageType = "PRIVMSG",
                            timestampMillis = 51_000L,
                        ),
                    )
                )
                id
            }

            // Start an active connection via IrcConnectionService
            val connectIntent = Intent(service, IrcConnectionService::class.java).apply {
                action = IrcConnectionService.ACTION_CONNECT
                putExtra(IrcConnectionService.EXTRA_SERVER_ID, serverId)
            }
            service.onStartCommand(connectIntent, 0, 301)
            waitUntil { service.connectionManager.hasActiveClients() }

            service.stateTracker.updateStatus(
                serverId = serverId,
                status = ConnectionStatus.REGISTERED,
                networkName = "BDCHAT",
                nick = "Vill_User",
            )
            firstActivityController.get().mainViewModel.selectServer(serverId)

            runBlocking {
                service.eventBus.emit(
                    IrcEvent.Join(serverId = serverId, channel = "#bangladesh", nick = "Vill_User", host = "villain@bd.net")
                )
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Rahim",
                        senderHost = "rahim@bd.net",
                        message = "Before switching apps",
                        timestampMillis = 60_000L,
                    )
                )
            }
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "#bangladesh")
                    .any { it.content == "Before switching apps" }
            }

            // Background the Activity (switching to another app/window)
            firstActivityController.pause().stop()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Active IRC connection and service MUST stay alive across Activity onStop()
            assertTrue(
                "IrcConnectionService must retain active connections when Activity stops",
                service.connectionManager.hasActiveClients(),
            )
            assertFalse(
                "IrcConnectionService must not self-stop while connections are active",
                Shadows.shadowOf(service).isStoppedBySelf,
            )

            // Message arrives in #bangladesh while Activity is stopped/backgrounded
            runBlocking {
                service.eventBus.emit(
                    IrcEvent.PrivMsg(
                        serverId = serverId,
                        target = "#bangladesh",
                        senderNick = "Karim",
                        senderHost = "karim@bd.net",
                        message = "Arrived while app was in background",
                        timestampMillis = 70_000L,
                    )
                )
            }
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "#bangladesh")
                    .any { it.content == "Arrived while app was in background" }
            }

            // Simulate full Activity + ViewModel destruction and recreation on return
            firstActivityController.destroy()
            assertTrue(
                "IrcConnectionService must still retain active connections after Activity destroy",
                service.connectionManager.hasActiveClients(),
            )

            secondActivityController = Robolectric.buildActivity(MainActivity::class.java).setup()
            val recreatedVm = secondActivityController.get().mainViewModel
            recreatedVm.selectServer(serverId)
            recreatedVm.selectBuffer("#bangladesh", serverId)

            // Active-session channel messages remain intact WITHOUT backfilling stale Room history
            waitUntil {
                val texts = service.liveBufferStore.messagesFor(serverId, "#bangladesh").map { it.content }
                texts.contains("Before switching apps") &&
                    texts.contains("Arrived while app was in background")
            }
            val channelTexts = service.liveBufferStore.messagesFor(serverId, "#bangladesh").map { it.content }
            assertFalse(
                "Channels must NOT backfill old Room history",
                channelTexts.contains("Persisted channel Room message from earlier session"),
            )

            // Opening PM buffer DOES hydrate persisted Room PM history
            recreatedVm.selectBuffer("DhakaBoy", serverId)
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "DhakaBoy")
                    .any { it.content == "Persisted PM log from earlier session" }
            }

            // Explicit quit/disconnect clears #bangladesh so rejoining opens completely fresh
            recreatedVm.disconnectServer(serverId)
            waitUntil { service.liveBufferStore.messagesFor(serverId, "#bangladesh").isEmpty() }
            recreatedVm.selectBuffer("#bangladesh", serverId)
            Thread.sleep(100L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(
                "#bangladesh must stay completely fresh after quit/rejoin",
                service.liveBufferStore.messagesFor(serverId, "#bangladesh").isEmpty(),
            )

            // Reopening PM DhakaBoy STILL reloads its persisted Room history after quit
            recreatedVm.selectBuffer("DhakaBoy", serverId)
            waitUntil {
                service.liveBufferStore.messagesFor(serverId, "DhakaBoy")
                    .any { it.content == "Persisted PM log from earlier session" }
            }
        } finally {
            runCatching { secondActivityController?.destroy() }
            runCatching { firstActivityController.destroy() }
            service.connectionManager.setSessionRunnerForTesting(null)
            runBlocking { service.connectionManager.disconnectAll() }
            serviceController.destroy()
        }
    }

    @Test
    fun nicklistOpenState_persistsInChatBufferStateHolder_acrossToggles() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val vm = controller.get().mainViewModel
            assertFalse(vm.isNicklistOpen.value)
            vm.setNicklistOpen(true)
            assertTrue(vm.isNicklistOpen.value)
            assertTrue(vm.chatBuffers.isNicklistOpen.value)
            vm.toggleNicklist()
            assertFalse(vm.isNicklistOpen.value)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun nicklistPanel_autoClosesWhenOpeningPmFromNickActionOrSwitchingToNonChannel() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val vm = controller.get().mainViewModel
            val serverId = vm.chatBuffers.activeServerId()
            vm.selectServer(serverId)

            vm.selectBuffer("#bangladesh", serverId)
            vm.setNicklistOpen(true)
            assertTrue(vm.isNicklistOpen.value)

            // Opening a PM via NickAction.QUERY immediately dismisses the right-side nicklist
            vm.handleNickAction(
                nick = "@Woods_",
                channel = "#bangladesh",
                payload = com.villain.mirc.feature.chat.NickActionPayload(
                    com.villain.mirc.feature.chat.NickAction.QUERY,
                ),
            )
            assertFalse(
                "Nicklist must immediately close when opening a PM via NickAction.QUERY",
                vm.isNicklistOpen.value,
            )
            waitUntil { vm.chatBuffers.targetBufferFor(serverId).equals("Woods_", ignoreCase = true) }
            assertFalse(vm.isNicklistOpen.value)

            // Switching from a channel to Status Window also dismisses the nicklist automatically
            vm.selectBuffer("#bangladesh", serverId)
            vm.setNicklistOpen(true)
            assertTrue(vm.isNicklistOpen.value)

            vm.selectBuffer("", serverId)
            assertFalse(
                "Nicklist must close when switching to Status Window",
                vm.isNicklistOpen.value,
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun shutdownAndExit_disconnectsServers_resetsLiveBuffers_andCancelsAllNotifications() {
        val serviceController = Robolectric.buildService(IrcConnectionService::class.java).create()
        val service = serviceController.get()
        val activityController = Robolectric.buildActivity(MainActivity::class.java).setup()

        try {
            service.connectionManager.setSessionRunnerForTesting { _, _, _ ->
                awaitCancellation()
            }
            val activity = activityController.get()
            val vm = activity.mainViewModel
            val serverId = vm.chatBuffers.activeServerId()

            // Post an extra PM alert notification alongside the foreground service notification
            val nm = activity.getSystemService(android.app.NotificationManager::class.java)
            val shadowNm = Shadows.shadowOf(nm)
            val alertNotif = androidx.core.app.NotificationCompat.Builder(activity, "irc_alerts_channel")
                .setSmallIcon(R.drawable.ic_stat_villain)
                .setContentTitle("PM from DhakaBoy")
                .setContentText("Hello!")
                .build()
            nm.notify(2099, alertNotif)
            assertTrue(shadowNm.allNotifications.isNotEmpty())

            service.liveBufferStore.appendLine(serverId, "#bangladesh", "Rahim", "Active chat line", "PRIVMSG")
            vm.setNicklistOpen(true)

            val exited = java.util.concurrent.atomic.AtomicBoolean(false)
            vm.shutdownAndExit { exited.set(true) }

            waitUntil { exited.get() }
            assertFalse("Nicklist must close on exit", vm.isNicklistOpen.value)
            assertFalse("All IRC connections must be disconnected on exit", service.connectionManager.hasActiveClients())
            assertTrue(
                "In-memory channel messages must be cleared on exit",
                service.liveBufferStore.messagesFor(serverId, "#bangladesh").isEmpty(),
            )
            assertTrue(
                "All app notifications (foreground + PM alerts) must be cancelled on exit",
                shadowNm.allNotifications.isEmpty(),
            )
        } finally {
            runCatching { activityController.destroy() }
            service.connectionManager.setSessionRunnerForTesting(null)
            runCatching { serviceController.destroy() }
        }
    }
}

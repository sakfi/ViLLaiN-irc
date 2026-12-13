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
    fun activityStopAndRecreation_retainsActiveServiceConnection_andPreservesPlusBackfillsBangladeshHistory() {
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
                // Seed an earlier persisted Room message for #bangladesh to verify channel backfill
                service.liveBufferStore.chatMessageDao.insertAll(
                    listOf(
                        ChatMessageEntity(
                            serverId = id,
                            bufferName = "#bangladesh",
                            senderNick = "HistoryBot",
                            content = "Persisted Room message from earlier session",
                            messageType = "PRIVMSG",
                            timestampMillis = 50_000L,
                        )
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

            // Verify BOTH persisted Room history AND all live/background messages are present!
            waitUntil {
                val texts = service.liveBufferStore.messagesFor(serverId, "#bangladesh").map { it.content }
                texts.contains("Persisted Room message from earlier session") &&
                    texts.contains("Before switching apps") &&
                    texts.contains("Arrived while app was in background")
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
}

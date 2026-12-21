package com.villain.mirc

import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferBehaviorTest {

    @Test
    fun intentionalDisconnect_closesAllPmTabsAndSwitchesActiveToStatus() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.selectBuffer(serverId, "#bangladesh")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Salam bro",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "Alice",
            message = "Hey!",
            isAction = false,
            timestampMillis = 11_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )

        // Focus one of the PM tabs before intentional disconnect
        coordinator.selectBuffer(serverId, "DhakaBoy")
        assertEquals("DhakaBoy", coordinator.activeBufferFor(serverId))
        assertEquals(3, coordinator.tabsFor(serverId).size)

        // Intentional user-initiated disconnect
        coordinator.onDisconnected(serverId = serverId, willReconnect = false, userInitiated = true)

        assertTrue("All channels and PM tabs should be closed on intentional disconnect", coordinator.tabsFor(serverId).isEmpty())
        assertEquals(BufferKey.STATUS_BUFFER, coordinator.activeBufferFor(serverId))
        assertEquals(0, coordinator.unreadCountFor(serverId, "Alice"))
        assertTrue(coordinator.messagesFor(serverId, "DhakaBoy").isEmpty())
    }

    @Test
    fun unexpectedDropWithAutoReconnect_preservesPmTabsAndHistory() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.selectBuffer(serverId, "#bangladesh")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Still here?",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.selectBuffer(serverId, "DhakaBoy")

        // Unexpected socket drop that triggers auto-reconnect
        coordinator.onDisconnected(serverId = serverId, willReconnect = true, userInitiated = false)

        val tabs = coordinator.tabsFor(serverId).map { it.name }
        assertTrue("PM tab must stay open during auto-reconnect", "DhakaBoy" in tabs)
        assertTrue("Channel tab must stay open during auto-reconnect", "#bangladesh" in tabs)
        assertEquals("DhakaBoy", coordinator.activeBufferFor(serverId))
        assertEquals(1, coordinator.messagesFor(serverId, "DhakaBoy").size)
        assertEquals("Still here?", coordinator.messagesFor(serverId, "DhakaBoy").single().content)
    }

    @Test
    fun unexpectedDropWithoutReconnect_clearsChannelsButPreservesPmTabs() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Don't lose this",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.selectBuffer(serverId, "DhakaBoy")

        coordinator.onDisconnected(serverId = serverId, willReconnect = false, userInitiated = false)

        val tabs = coordinator.tabsFor(serverId).map { it.name }
        assertFalse("#bangladesh" in tabs)
        assertTrue("Non-user disconnect must preserve PM tabs", "DhakaBoy" in tabs)
        assertEquals("DhakaBoy", coordinator.activeBufferFor(serverId))
        assertEquals(1, coordinator.messagesFor(serverId, "DhakaBoy").size)
    }

    @Test
    fun caseInsensitivePmRoutingAndRoomBackfill_mergesAndDeduplicatesHistory() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.selectBuffer(serverId, "#bangladesh")

        // Incoming PM arrives under mixed case "DhakaBoy" while user is in #bangladesh
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Latest live ping",
            isAction = false,
            timestampMillis = 30_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )

        // User opens query using different casing ("dhakaboy")
        val canonical = coordinator.selectBuffer(serverId, "dhakaboy")
        assertEquals("DhakaBoy", canonical)
        assertEquals(1, coordinator.tabsFor(serverId).count { it.name.equals("DhakaBoy", ignoreCase = true) })
        assertTrue("First switch to PM should request Room backfill", coordinator.shouldHydratePm(serverId, canonical))

        // Simulated Room DAO response (newest-first, includes older messages + already-logged live message)
        val persistedNewestFirst = listOf(
            ChatMessageEntity(
                id = 3L,
                serverId = serverId,
                bufferName = "dhakaboy",
                senderNick = "DhakaBoy",
                content = "Latest live ping",
                messageType = "PRIVMSG",
                timestampMillis = 30_000L,
            ),
            ChatMessageEntity(
                id = 2L,
                serverId = serverId,
                bufferName = "DhakaBoy",
                senderNick = "Vill_User",
                content = "Sure, tell me",
                messageType = "PRIVMSG",
                timestampMillis = 20_000L,
            ),
            ChatMessageEntity(
                id = 1L,
                serverId = serverId,
                bufferName = "DhakaBoy",
                senderNick = "DhakaBoy",
                content = "Earlier message from yesterday",
                messageType = "PRIVMSG",
                timestampMillis = 10_000L,
            ),
        )

        coordinator.mergePersistedHistory(
            serverId = serverId,
            bufferName = canonical,
            persistedNewestFirst = persistedNewestFirst,
            maxLines = 500,
        )

        assertFalse("Hydrated PM should not re-query Room redundantly", coordinator.shouldHydratePm(serverId, canonical))
        val merged = coordinator.messagesFor(serverId, "DHAKABOY")
        assertEquals(3, merged.size)
        assertEquals(
            listOf("Earlier message from yesterday", "Sure, tell me", "Latest live ping"),
            merged.map { it.content },
        )
    }

    @Test
    fun unreadPmBadgeAndOneTimeInChannelNotice_throttlesUntilPmOpenedAndReTriggersAfter() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.selectBuffer(serverId, "#bangladesh")

        // 1st PM from DhakaBoy while viewing #bangladesh -> unread becomes 1, notice emitted ONCE
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Msg 1",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        assertEquals(1, coordinator.unreadCountFor(serverId, "DhakaBoy"))
        val noticesAfterFirst = coordinator.messagesFor(serverId, "#bangladesh").filter { it.messageType == "PM_NOTICE" }
        assertEquals(1, noticesAfterFirst.size)
        assertEquals("* DhakaBoy sent you a new message", noticesAfterFirst[0].content)
        assertEquals("DhakaBoy", noticesAfterFirst[0].actionBufferTarget)

        // 2nd and 3rd PMs from same sender (different case) while still unread -> badge increments, NO duplicate channel notice
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "dhakaboy",
            message = "Msg 2",
            isAction = false,
            timestampMillis = 11_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Msg 3",
            isAction = false,
            timestampMillis = 12_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        assertEquals(3, coordinator.unreadCountFor(serverId, "DhakaBoy"))
        assertEquals(3, coordinator.tabsFor(serverId).first { it.name == "DhakaBoy" }.unreadCount)
        assertEquals(
            1,
            coordinator.messagesFor(serverId, "#bangladesh").count { it.messageType == "PM_NOTICE" },
        )

        // Opening DhakaBoy's PM resets unread counter to 0 immediately
        coordinator.selectBuffer(serverId, "DhakaBoy")
        assertEquals(0, coordinator.unreadCountFor(serverId, "DhakaBoy"))
        assertEquals(0, coordinator.tabsFor(serverId).first { it.name == "DhakaBoy" }.unreadCount)

        // Return to #bangladesh -> next PM from DhakaBoy triggers notice once again!
        coordinator.selectBuffer(serverId, "#bangladesh")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Msg 4 after reading",
            isAction = false,
            timestampMillis = 20_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        assertEquals(1, coordinator.unreadCountFor(serverId, "DhakaBoy"))
        assertEquals(
            2,
            coordinator.messagesFor(serverId, "#bangladesh").count { it.messageType == "PM_NOTICE" },
        )
    }

    @Test
    fun formatUnreadBadge_formatsCountsAndCapsAtNinePlus() {
        assertNull(BufferKey.formatUnreadBadge(0))
        assertNull(BufferKey.formatUnreadBadge(-1))
        assertEquals("1", BufferKey.formatUnreadBadge(1))
        assertEquals("9", BufferKey.formatUnreadBadge(9))
        assertEquals("9+", BufferKey.formatUnreadBadge(10))
        assertEquals("9+", BufferKey.formatUnreadBadge(42))
    }

    @Test
    fun drawerActions_closePmAndClearBufferLogsWorkCorrectly() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 1_000L)
        val serverId = 1L

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.selectBuffer(serverId, "#bangladesh")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "DhakaBoy",
            message = "Hello",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.selectBuffer(serverId, "DhakaBoy")
        assertEquals("DhakaBoy", coordinator.activeBufferFor(serverId))

        // Clear buffer logs keeps the tab open but empties messages and marks PM hydrated
        coordinator.clearBufferLogs(serverId, "DhakaBoy")
        assertTrue(coordinator.messagesFor(serverId, "DhakaBoy").isEmpty())
        assertFalse(coordinator.shouldHydratePm(serverId, "DhakaBoy"))

        // Close PM removes tab and falls back to active channel #bangladesh
        coordinator.closePmBuffer(serverId, "DhakaBoy")
        assertEquals("#bangladesh", coordinator.activeBufferFor(serverId))
        assertFalse(coordinator.tabsFor(serverId).any { it.name.equals("DhakaBoy", ignoreCase = true) })
        assertTrue(coordinator.shouldHydratePm(serverId, "DhakaBoy"))
    }

    @Test
    fun formatModeCommand_handlesExplicitChannelTargetsAndInChannelShorthand() {
        assertEquals(
            "MODE #bangladesh +b",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("", "#bangladesh +b"),
        )
        assertEquals(
            "MODE #bangladesh +b",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#bangladesh", "#bangladesh +b"),
        )
        assertEquals(
            "MODE #bangladesh b",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#other", "#bangladesh b"),
        )
        assertEquals(
            "MODE #bangladesh +b",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#bangladesh", "+b"),
        )
        assertEquals(
            "MODE #bangladesh b",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#bangladesh", "b"),
        )
        assertEquals(
            "MODE #bangladesh +o Alice",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#bangladesh", "+o Alice"),
        )
        assertEquals(
            "MODE Vill_User +i",
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("#bangladesh", "Vill_User +i"),
        )
        assertNull(
            com.villain.mirc.state.ChatBufferStateHolder.formatModeCommand("", "+b"),
        )
    }

    @Test
    fun channelBuffers_neverBackfillRoomHistory_andClearInMemoryLogsOnPartOrDisconnect_whilePreservingActiveSession() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 2_000L)
        val serverId = 1L
        val channel = "#bangladesh"

        coordinator.ensureBuffer(serverId, channel)
        assertFalse(
            "Channels must never request Room history backfill",
            coordinator.shouldHydrateBuffer(serverId, channel),
        )

        val persistedChannelRows = listOf(
            ChatMessageEntity(
                id = 51L,
                serverId = serverId,
                bufferName = "#Bangladesh",
                senderNick = "Karim",
                content = "Stale Room message from previous session",
                messageType = "PRIVMSG",
                timestampMillis = 10_000L,
            ),
        )

        coordinator.mergePersistedHistory(
            serverId = serverId,
            bufferName = channel,
            persistedNewestFirst = persistedChannelRows,
            maxLines = 500,
        )
        assertTrue(
            "Persisted Room rows must never be merged into a channel buffer",
            coordinator.messagesFor(serverId, channel).isEmpty(),
        )

        // Live message arrives during active session
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = channel,
            senderNick = "Rahim",
            message = "Live message in #bangladesh",
            isAction = false,
            timestampMillis = 20_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        assertEquals(1, coordinator.messagesFor(serverId, channel).size)

        // Temporary drop with auto-reconnect (active session) keeps live channel lines intact
        coordinator.onDisconnected(serverId, willReconnect = true, userInitiated = false)
        assertEquals(1, coordinator.messagesFor(serverId, channel).size)

        // Parting/leaving channel clears both tab and in-memory messages so rejoin opens fresh
        coordinator.removeBuffer(serverId, channel)
        assertFalse(coordinator.hasOpenBuffer(serverId, channel))
        assertTrue(coordinator.messagesFor(serverId, channel).isEmpty())

        // Rejoining channel opens completely fresh
        coordinator.ensureBuffer(serverId, channel)
        assertTrue(coordinator.messagesFor(serverId, channel).isEmpty())
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = channel,
            senderNick = "Nadia",
            message = "Second session message",
            isAction = false,
            timestampMillis = 30_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        assertEquals(1, coordinator.messagesFor(serverId, channel).size)

        // Explicit quit/disconnect clears channel tabs AND in-memory channel messages
        coordinator.onDisconnected(serverId, willReconnect = false, userInitiated = true)
        assertFalse(coordinator.hasOpenBuffer(serverId, channel))
        assertTrue(coordinator.messagesFor(serverId, channel).isEmpty())
    }

    @Test
    fun pmHistoryBackfill_mergesPersistedRoomHistoryWithLiveLinesWithoutDuplicatesAndRespectsClearCutoff() {
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 2_500L)
        val serverId = 1L
        val pmNick = "DhakaBoy"

        coordinator.ensureBuffer(serverId, pmNick)
        assertTrue(coordinator.shouldHydrateBuffer(serverId, pmNick))
        assertTrue(coordinator.shouldHydratePm(serverId, pmNick))

        // Live PM arrives in memory while connected
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = pmNick,
            message = "Live PM message",
            isAction = false,
            timestampMillis = 20_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )

        // Room returns newest-first persisted rows including an older row and a duplicate of the live row
        val persistedNewestFirst = listOf(
            ChatMessageEntity(
                id = 52L,
                serverId = serverId,
                bufferName = pmNick,
                senderNick = pmNick,
                content = "Live PM message",
                messageType = "PRIVMSG",
                timestampMillis = 20_000L,
            ),
            ChatMessageEntity(
                id = 51L,
                serverId = serverId,
                bufferName = "dhakaboy",
                senderNick = pmNick,
                content = "Earlier Room PM message",
                messageType = "PRIVMSG",
                timestampMillis = 10_000L,
            ),
        )

        coordinator.mergePersistedHistory(
            serverId = serverId,
            bufferName = pmNick,
            persistedNewestFirst = persistedNewestFirst,
            maxLines = 500,
        )

        assertFalse(coordinator.shouldHydratePm(serverId, pmNick))
        val merged = coordinator.messagesFor(serverId, pmNick)
        assertEquals(2, merged.size)
        assertEquals("Earlier Room PM message", merged[0].content)
        assertEquals("Live PM message", merged[1].content)

        // Clearing PM logs records cutoff so stale Room rows do not resurrect
        coordinator.clearBufferLogs(serverId, pmNick)
        assertTrue(coordinator.isExplicitlyCleared(serverId, pmNick))
        assertTrue(coordinator.messagesFor(serverId, pmNick).isEmpty())

        coordinator.mergePersistedHistory(
            serverId = serverId,
            bufferName = pmNick,
            persistedNewestFirst = persistedNewestFirst,
            maxLines = 500,
        )
        assertTrue(coordinator.messagesFor(serverId, pmNick).isEmpty())

        // After full app exit, reopening the PM allows hydrating Room logs again while channels stay fresh
        coordinator.clearAllBuffersOnExit()
        assertTrue(coordinator.shouldHydratePm(serverId, pmNick))
        assertFalse(coordinator.shouldHydrateBuffer(serverId, "#bangladesh"))
    }

    @Test
    fun thirdPartyQuit_appearsInMemberChannelOnlyAndNeverLeaksIntoPmBuffer() {
        val tracker = IrcStateTracker()
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 3_000L)
        val serverId = 1L

        // Join #bangladesh and #tech; DecentM_UK is only in #bangladesh
        tracker.onJoin(serverId, "#bangladesh", "Vill_User")
        tracker.onJoin(serverId, "#bangladesh", "DecentM_UK")
        tracker.onJoin(serverId, "#bangladesh", "OzGal")
        tracker.onJoin(serverId, "#tech", "Vill_User")
        tracker.onJoin(serverId, "#tech", "Salman-USA")

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.ensureBuffer(serverId, "#tech")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "OzGal",
            message = "Hey there!",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        // Focus OzGal PM so active buffer is the PM window
        coordinator.selectBuffer(serverId, "OzGal")
        assertEquals("OzGal", coordinator.activeBufferFor(serverId))

        // Third-party DecentM_UK quits
        val affected = tracker.onQuit(serverId, "DecentM_UK")
        assertEquals(listOf("#bangladesh"), affected)
        coordinator.onUserQuit(
            serverId = serverId,
            nick = "DecentM_UK",
            reason = "Ping timeout",
            affectedChannels = affected,
            timestampMillis = 11_000L,
        )

        // Third-party Salman-USA quits (only in #tech)
        val salmanAffected = tracker.onQuit(serverId, "Salman-USA")
        coordinator.onUserQuit(
            serverId = serverId,
            nick = "Salman-USA",
            reason = "Quit: leaving",
            affectedChannels = salmanAffected,
            timestampMillis = 12_000L,
        )

        // DecentM_UK quit appears ONLY in #bangladesh
        val bdLines = coordinator.messagesFor(serverId, "#bangladesh")
        assertEquals(1, bdLines.size)
        assertEquals("QUIT", bdLines[0].messageType)
        assertEquals("*** DecentM_UK quit (Ping timeout)", bdLines[0].content)

        // Salman-USA quit appears ONLY in #tech
        val techLines = coordinator.messagesFor(serverId, "#tech")
        assertEquals(1, techLines.size)
        assertEquals("*** Salman-USA quit (Quit: leaving)", techLines[0].content)

        // OzGal PM buffer must NEVER contain third-party quit events
        val pmLines = coordinator.messagesFor(serverId, "OzGal")
        assertEquals(1, pmLines.size)
        assertEquals("Hey there!", pmLines[0].content)
    }

    @Test
    fun pmPeerQuit_notifiesMatchingPmBufferAndMemberChannels() {
        val tracker = IrcStateTracker()
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 4_000L)
        val serverId = 1L

        tracker.onJoin(serverId, "#bangladesh", "Vill_User")
        tracker.onJoin(serverId, "#bangladesh", "OzGal")
        tracker.onJoin(serverId, "#other", "Vill_User")

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.ensureBuffer(serverId, "#other")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "OzGal",
            message = "Talk soon!",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.selectBuffer(serverId, "OzGal")

        // OzGal itself quits (different casing to verify case-insensitive PM match)
        val affected = tracker.onQuit(serverId, "ozgal")
        assertEquals(listOf("#bangladesh"), affected)
        coordinator.onUserQuit(
            serverId = serverId,
            nick = "ozgal",
            reason = "Client exited",
            affectedChannels = affected,
            timestampMillis = 15_000L,
        )

        // OzGal PM buffer receives the quit notice
        val pmLines = coordinator.messagesFor(serverId, "OzGal")
        assertEquals(2, pmLines.size)
        assertEquals("QUIT", pmLines[1].messageType)
        assertEquals("*** ozgal quit (Client exited)", pmLines[1].content)

        // #bangladesh (where OzGal was a member) also receives the quit notice
        val bdLines = coordinator.messagesFor(serverId, "#bangladesh")
        assertEquals(1, bdLines.size)
        assertEquals("*** ozgal quit (Client exited)", bdLines[0].content)

        // #other (where OzGal was NOT a member) receives nothing
        assertTrue(coordinator.messagesFor(serverId, "#other").isEmpty())
    }

    @Test
    fun nickChange_isolatesThirdPartyFromPmAndMigratesMatchingPmTarget() {
        val tracker = IrcStateTracker()
        val coordinator = BufferStateCoordinator(initialLocalMsgId = 5_000L)
        val serverId = 1L

        tracker.onJoin(serverId, "#bangladesh", "Vill_User")
        tracker.onJoin(serverId, "#bangladesh", "WebUser519")
        tracker.onJoin(serverId, "#bangladesh", "OzGal")
        tracker.onJoin(serverId, "#other", "Vill_User")

        coordinator.ensureBuffer(serverId, "#bangladesh")
        coordinator.ensureBuffer(serverId, "#other")
        coordinator.onIncomingPrivMsg(
            serverId = serverId,
            target = "Vill_User",
            senderNick = "OzGal",
            message = "BRB changing nick",
            isAction = false,
            timestampMillis = 10_000L,
            currentNick = "Vill_User",
            maxLines = 500,
        )
        coordinator.selectBuffer(serverId, "OzGal")

        // Third-party nick change must NOT leak into OzGal PM or #other
        val webAffected = tracker.onNickChange(serverId, "WebUser519", "CoolGuest", isSelf = false)
        assertEquals(listOf("#bangladesh"), webAffected)
        coordinator.onNickChanged(
            serverId = serverId,
            oldNick = "WebUser519",
            newNick = "CoolGuest",
            affectedChannels = webAffected,
            timestampMillis = 11_000L,
        )
        assertEquals(1, coordinator.messagesFor(serverId, "OzGal").size)
        assertEquals(1, coordinator.messagesFor(serverId, "#bangladesh").size)
        assertEquals("*** WebUser519 is now known as CoolGuest", coordinator.messagesFor(serverId, "#bangladesh")[0].content)
        assertTrue(coordinator.messagesFor(serverId, "#other").isEmpty())

        // PM peer OzGal changes nick -> PM buffer seamlessly migrates to OzGal_Away
        val peerAffected = tracker.onNickChange(serverId, "OzGal", "OzGal_Away", isSelf = false)
        coordinator.onNickChanged(
            serverId = serverId,
            oldNick = "OzGal",
            newNick = "OzGal_Away",
            affectedChannels = peerAffected,
            timestampMillis = 12_000L,
        )

        assertEquals("OzGal_Away", coordinator.activeBufferFor(serverId))
        assertTrue(coordinator.tabsFor(serverId).any { it.name == "OzGal_Away" })
        assertFalse(coordinator.tabsFor(serverId).any { it.name.equals("OzGal", ignoreCase = true) })
        val migratedLines = coordinator.messagesFor(serverId, "OzGal_Away")
        assertEquals(2, migratedLines.size)
        assertEquals("BRB changing nick", migratedLines[0].content)
        assertEquals("*** OzGal is now known as OzGal_Away", migratedLines[1].content)
        assertEquals(2, coordinator.messagesFor(serverId, "#bangladesh").size)
        assertEquals("*** OzGal is now known as OzGal_Away", coordinator.messagesFor(serverId, "#bangladesh")[1].content)
    }
}

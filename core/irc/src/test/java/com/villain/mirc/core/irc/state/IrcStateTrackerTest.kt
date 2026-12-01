package com.villain.mirc.core.irc.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrcStateTrackerTest {

    @Test
    fun tracksIalClonesModesNickChangesAndIblBans() {
        val tracker = IrcStateTracker()
        val srv = 1L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, networkName = "BDCHAT", nick = "ViLLaiN")
        tracker.onJoin(srv, "#bangladesh", "ViLLaiN", "v", "host.admin")
        tracker.onJoin(srv, "#bangladesh", "CloneA", "u1", "shared.clone.ip")
        tracker.onJoin(srv, "#bangladesh", "CloneB", "u2", "shared.clone.ip")
        tracker.onNamesReply(srv, "#bangladesh", listOf("@ViLLaiN", "+CloneA", "CloneB"))

        // Clone detection via IAL
        val clones = tracker.findClones(srv, "#bangladesh")
        assertEquals(1, clones.size)
        assertEquals(setOf("CloneA", "CloneB"), clones["shared.clone.ip"]?.toSet())

        // Mode changes (+o and +b)
        tracker.onChannelMode(srv, "#bangladesh", "+ob", listOf("CloneB", "*!*@shared.clone.ip"), setter = "ViLLaiN")
        val chanState = tracker.servers.value[srv]!!.channels["#bangladesh"]!!
        assertEquals('@', chanState.users["cloneb"]?.highestPrefix)
        assertEquals(1, tracker.getBans(srv, "#bangladesh").size)

        // Nick change propagates to IAL and channel nicklist
        tracker.onNickChange(srv, "CloneB", "CloneRenamed", isSelf = false)
        assertEquals("shared.clone.ip", tracker.getIalEntry(srv, "CloneRenamed")?.host)
        assertTrue(tracker.servers.value[srv]!!.channels["#bangladesh"]!!.users.containsKey("clonerenamed"))

        // Unban removes from IBL
        tracker.onChannelMode(srv, "#bangladesh", "-b", listOf("*!*@shared.clone.ip"), setter = "ViLLaiN")
        assertTrue(tracker.getBans(srv, "#bangladesh").isEmpty())
    }

    @Test
    fun tracksChannelModesAndOperatorPrivileges() {
        val tracker = IrcStateTracker()
        val srv = 2L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, networkName = "BDCHAT", nick = "ViLLaiN")
        tracker.onJoin(srv, "#ops", "ViLLaiN", "v", "host.user")
        tracker.onNamesReply(srv, "#ops", listOf("+ViLLaiN"))
        assertEquals(false, tracker.isCurrentUserOp(srv, "#ops"))

        // Grant +o to current user -> operator enabled
        tracker.onChannelMode(srv, "#ops", "+o", listOf("ViLLaiN"), setter = "ChanServ")
        assertTrue(tracker.isCurrentUserOp(srv, "#ops"))

        // Remove +o, then enable IRCop status -> operator enabled
        tracker.onChannelMode(srv, "#ops", "-o", listOf("ViLLaiN"), setter = "ChanServ")
        assertEquals(false, tracker.isCurrentUserOp(srv, "#ops"))
        tracker.setIrcOp(srv, true)
        assertTrue(tracker.isCurrentUserOp(srv, "#ops"))

        // Channel mode flags +m, +n, +t, +k, +l
        tracker.onChannelMode(srv, "#ops", "+mntkl", listOf("secret", "42"), setter = "ViLLaiN")
        val chan = tracker.servers.value[srv]!!.channels["#ops"]!!
        assertEquals(setOf('m', 'n', 't', 'k', 'l'), chan.modes)
        assertEquals("secret", chan.channelKey)
        assertEquals(42, chan.userLimit)
        assertEquals("+klmnt secret 42", chan.formattedModes)

        // Removing -k and -l clears key and limit
        tracker.onChannelMode(srv, "#ops", "-kl", listOf("secret"), setter = "ViLLaiN")
        val updated = tracker.servers.value[srv]!!.channels["#ops"]!!
        assertEquals(setOf('m', 'n', 't'), updated.modes)
        assertEquals(null, updated.channelKey)
        assertEquals(null, updated.userLimit)
        assertEquals("+mnt", updated.formattedModes)
    }

    @Test
    fun tracksPerChannelRankAndIsolationBetweenChannels() {
        val tracker = IrcStateTracker()
        val srv = 3L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, networkName = "BDCHAT", nick = "ViLLaiN")
        tracker.onJoin(srv, "#chanA", "ViLLaiN", "v", "host.user")
        tracker.onJoin(srv, "#chanB", "ViLLaiN", "v", "host.user")
        tracker.onNamesReply(srv, "#chanA", listOf("ViLLaiN", "@OtherOp"))
        tracker.onNamesReply(srv, "#chanB", listOf("+ViLLaiN", "@OtherOp"))

        // Regular & voiced users do NOT get Tier 2 OP status
        assertEquals(ChannelRank.NONE, tracker.getCurrentUserChannelRank(srv, "#chanA"))
        assertEquals(ChannelRank.VOICE, tracker.getCurrentUserChannelRank(srv, "#chanB"))
        assertEquals(false, tracker.isCurrentUserOp(srv, "#chanA"))
        assertEquals(false, tracker.isCurrentUserOp(srv, "#chanB"))
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))

        // Granting +h (Halfop) on #chanA unlocks Tier 2 for #chanA ONLY
        tracker.onChannelMode(srv, "#chanA", "+h", listOf("ViLLaiN"), setter = "OtherOp")
        assertEquals(ChannelRank.HALFOP, tracker.getCurrentUserChannelRank(srv, "#chanA"))
        assertTrue(tracker.isCurrentUserOp(srv, "#chanA"))
        assertEquals(false, tracker.getCurrentUserChannelRank(srv, "#chanA").canManageHigherRanks)
        assertEquals(false, tracker.isCurrentUserOp(srv, "#chanB"))

        // Escalating to +o, +a, +q updates rank accurately
        tracker.onChannelMode(srv, "#chanA", "+o", listOf("ViLLaiN"), setter = "ChanServ")
        assertEquals(ChannelRank.OP, tracker.getCurrentUserChannelRank(srv, "#chanA"))
        assertEquals(false, tracker.getCurrentUserChannelRank(srv, "#chanA").canManageHigherRanks)

        tracker.onChannelMode(srv, "#chanA", "+a", listOf("ViLLaiN"), setter = "ChanServ")
        assertEquals(ChannelRank.ADMIN, tracker.getCurrentUserChannelRank(srv, "#chanA"))
        assertTrue(tracker.getCurrentUserChannelRank(srv, "#chanA").canManageHigherRanks)

        tracker.onChannelMode(srv, "#chanA", "+q", listOf("ViLLaiN"), setter = "ChanServ")
        assertEquals(ChannelRank.OWNER, tracker.getCurrentUserChannelRank(srv, "#chanA"))
        assertTrue(tracker.getCurrentUserChannelRank(srv, "#chanA").canManageHigherRanks)

        // #chanB remains unaffected (still VOICE only)
        assertEquals(ChannelRank.VOICE, tracker.getCurrentUserChannelRank(srv, "#chanB"))
        assertEquals(false, tracker.isCurrentUserOp(srv, "#chanB"))
    }

    @Test
    fun tracksIrcOpDetectionVia381_313_UserModeAndDisconnectReset() {
        val tracker = IrcStateTracker()
        val srv = 4L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, networkName = "BDCHAT", nick = "ViLLaiN")
        tracker.onJoin(srv, "#lobby", "ViLLaiN", "v", "host.user")
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))

        // Numeric 313 for a DIFFERENT nick must NOT grant IRCop to us
        tracker.onWhoisOperator(srv, "SomeAdmin")
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))

        // Numeric 313 for OUR nick grants IRCop globally
        tracker.onWhoisOperator(srv, "villain")
        assertTrue(tracker.isCurrentUserIrcOp(srv))
        assertTrue(tracker.isCurrentUserOp(srv, "#lobby"))

        // User MODE -o removes IRCop
        tracker.onUserMode(srv, "ViLLaiN", "-o")
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))
        assertEquals(false, tracker.isCurrentUserOp(srv, "#lobby"))

        // User MODE +O / +a / +A / +N on our nick grants IRCop
        for (flag in listOf("+o", "+O", "+a", "+A", "+N")) {
            tracker.onUserMode(srv, "ViLLaiN", flag)
            assertTrue("Expected $flag to enable IRCop", tracker.isCurrentUserIrcOp(srv))
            tracker.onUserMode(srv, "ViLLaiN", "-O")
            assertEquals(false, tracker.isCurrentUserIrcOp(srv))
        }

        // User MODE targeting another nick must be ignored
        tracker.onUserMode(srv, "OtherNick", "+o")
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))

        // Numeric 381 (RPL_YOUREOPER) grants IRCop, and disconnect resets it
        tracker.setIrcOp(srv, true)
        assertTrue(tracker.isCurrentUserIrcOp(srv))
        tracker.updateStatus(srv, ConnectionStatus.DISCONNECTED)
        assertEquals(false, tracker.isCurrentUserIrcOp(srv))
    }
}

package com.villain.mirc.core.scripting.aliases

import com.villain.mirc.core.irc.state.BanEntry
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlashAliasEngineTest {

    @Test
    fun resolvesLockchanUnbanallClonescanAndClonekill() {
        val tracker = IrcStateTracker()
        val uds = UltimateDefenseEngine()
        val auto = AutomationModules()
        val engine = SlashAliasEngine(tracker, uds, auto)
        val srv = 1L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, "BDCHAT", "ViLLaiN")
        tracker.onJoin(srv, "#bangladesh", "ViLLaiN", "v", "admin.host")
        tracker.onJoin(srv, "#bangladesh", "Clone1", "u1", "bad.clone.ip")
        tracker.onJoin(srv, "#bangladesh", "Clone2", "u2", "bad.clone.ip")
        tracker.onBanListEntry(srv, "#bangladesh", BanEntry("*!*@ban1.ip", "ViLLaiN", 100L))
        tracker.onBanListEntry(srv, "#bangladesh", BanEntry("*!*@ban2.ip", "ViLLaiN", 101L))

        val lock = engine.resolve(srv, "#bangladesh", "/lockchan")
        assertTrue(lock.handled)
        assertEquals(listOf("MODE #bangladesh +mMiRcC"), lock.rawIrcCommands)

        val unban = engine.resolve(srv, "#bangladesh", "/unbanall")
        assertTrue(unban.handled)
        assertEquals(listOf("MODE #bangladesh -bb *!*@ban1.ip *!*@ban2.ip"), unban.rawIrcCommands)

        val scan = engine.resolve(srv, "#bangladesh", "/clonescan")
        assertTrue(scan.handled)
        assertTrue(scan.localFeedback.any { it.contains("bad.clone.ip") })

        val kill = engine.resolve(srv, "#bangladesh", "/clonekill Clone1")
        assertTrue(kill.handled)
        assertEquals("MODE #bangladesh +b *!*@bad.clone.ip", kill.rawIrcCommands[0])
        assertEquals(3, kill.rawIrcCommands.size) // +b + 2 kicks
    }

    @Test
    fun resolvesOpDeopKbUnlockMimicAutoOpUdsAndSingleCloneKill() {
        val tracker = IrcStateTracker()
        val uds = UltimateDefenseEngine()
        val auto = AutomationModules()
        val engine = SlashAliasEngine(tracker, uds, auto)
        val srv = 1L

        tracker.updateStatus(srv, ConnectionStatus.REGISTERED, "BDCHAT", "ViLLaiN")
        tracker.onJoin(srv, "#bangladesh", "ViLLaiN", "v", "admin.host")
        tracker.onJoin(srv, "#bangladesh", "SoloTroll", "t", "solo.troll.ip")

        // /op chunks across modesPerLine (default 4)
        val opRes = engine.resolve(srv, "#bangladesh", "/op a b c d e")
        assertTrue(opRes.handled)
        assertEquals(
            listOf("MODE #bangladesh +oooo a b c d", "MODE #bangladesh +o e"),
            opRes.rawIrcCommands,
        )

        val deopRes = engine.resolve(srv, "#bangladesh", "/deop a b")
        assertTrue(deopRes.handled)
        assertEquals(listOf("MODE #bangladesh -oo a b"), deopRes.rawIrcCommands)

        // /kb resolves hostmask and builds TimedBanRequest
        val kbRes = engine.resolve(srv, "#bangladesh", "/kb SoloTroll Spamming")
        assertTrue(kbRes.handled)
        assertEquals(
            listOf(
                "MODE #bangladesh +b *!*@solo.troll.ip",
                "KICK #bangladesh SoloTroll :Spamming",
            ),
            kbRes.rawIrcCommands,
        )
        assertEquals("SoloTroll", kbRes.timedBanRequest?.nick)
        assertEquals("SoloTroll!t@solo.troll.ip", kbRes.timedBanRequest?.hostmask)

        // /unlockchan
        val unlock = engine.resolve(srv, "#bangladesh", "/unlockchan")
        assertEquals(listOf("MODE #bangladesh -mMiRcC"), unlock.rawIrcCommands)

        // /clonekill falls back to kicking single target when not multi-clone
        val soloKill = engine.resolve(srv, "#bangladesh", "/clonekill SoloTroll")
        assertEquals(
            listOf(
                "MODE #bangladesh +b *!*@solo.troll.ip",
                "KICK #bangladesh SoloTroll :Clone Wipeout (solo.troll.ip)",
            ),
            soloKill.rawIrcCommands,
        )

        // /mimic, /autoop, /uds
        engine.resolve(srv, "#bangladesh", "/mimic SoloTroll")
        assertTrue(auto.shouldMimic("SoloTroll"))
        engine.resolve(srv, "#bangladesh", "/mimic off")
        assertTrue(!auto.shouldMimic("SoloTroll"))

        engine.resolve(srv, "#bangladesh", "/autoop add Friend1")
        assertTrue(auto.shouldAutoOp("Friend1"))
        val autoStatus = engine.resolve(srv, "#bangladesh", "/autoop")
        assertTrue(autoStatus.localFeedback.any { it.contains("friend1") })
        engine.resolve(srv, "#bangladesh", "/autoop del Friend1")
        assertTrue(!auto.shouldAutoOp("Friend1"))

        engine.resolve(srv, "#bangladesh", "/uds off")
        assertTrue(!uds.config.value.masterEnabled)
        val udsStatus = engine.resolve(srv, "#bangladesh", "/uds")
        assertTrue(udsStatus.localFeedback.any { it.contains("DISABLED") })
        engine.resolve(srv, "#bangladesh", "/uds on")
        assertTrue(uds.config.value.masterEnabled)
    }
}

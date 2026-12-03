package com.villain.mirc.core.scripting.defense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UltimateDefenseEngineTest {

    @Test
    fun detectsFloodInviteLeetspeakAndRespectsWhitelist() {
        val uds = UltimateDefenseEngine()

        // 1. Invite link triggers immediate punish (>=70)
        val inviteVerdict = uds.evaluateChannelMessage(
            channel = "#bangladesh",
            nick = "Advertiser",
            hostmask = "Advertiser!u@spam.ip",
            rawMessage = "Join our server https://discord.gg/xyz123",
            nowMs = 1000L,
        )
        assertTrue(inviteVerdict.shouldPunish)
        assertTrue(inviteVerdict.totalScore >= 70)

        // 2. Leetspeak profanity triggers punish
        val badWordVerdict = uds.evaluateChannelMessage(
            channel = "#bangladesh",
            nick = "Troll1",
            hostmask = "Troll1!u@troll.ip",
            rawMessage = "chhh00da",
            nowMs = 2000L,
        )
        assertTrue(badWordVerdict.shouldPunish)

        // 3. Whitelisted user is immune
        val immune = uds.evaluateChannelMessage(
            channel = "#bangladesh",
            nick = "TrustedUser",
            hostmask = "TrustedUser!u@C19F03E3.IP",
            rawMessage = "https://discord.gg/xyz123",
            nowMs = 3000L,
            whitelist = listOf("C19F03E3"),
        )
        assertFalse(immune.shouldPunish)

        // 4. Sliding-window flood + repeat escalates past threshold
        var floodPunished = false
        for (i in 0 until 4) {
            val v = uds.evaluateChannelMessage(
                channel = "#bangladesh",
                nick = "Flooder",
                hostmask = "Flooder!u@flood.ip",
                rawMessage = "spam line",
                nowMs = 5000L + (i * 200L),
            )
            if (v.shouldPunish) floodPunished = true
        }
        assertTrue(floodPunished)
        assertTrue(uds.radar.value.any { it.nick == "Flooder" })
    }

    @Test
    fun evictsExpiredEntriesByTtlAcrossAllTrackingMapsAndRadar() {
        val uds = UltimateDefenseEngine(
            maxTrackedKeys = 100,
            maxRadarEntries = 50,
            entryTtlMs = 10_000L,
            pruneIntervalMs = 5_000L,
        )

        // Populate all 5 internal maps at t = 1_000
        uds.evaluateChannelMessage("#chan", "OldUser", "OldUser!u@h", "hello", nowMs = 1_000L)
        uds.evaluateCtcp("#chan", "OldUser", "OldUser!u@h", nowMs = 1_000L)
        uds.evaluateJoinCycle("#chan", "OldUser", "OldUser!u@h", nowMs = 1_000L)
        uds.recordExternalThreat("#chan", "OldThreat", "OldThreat!u@h", delta = 50, reason = "test", nowMs = 1_000L)

        val before = uds.trackedMapSizes()
        assertEquals(1, before.lineTimestamps)
        assertEquals(1, before.lastMessages)
        assertEquals(1, before.ctcpTimestamps)
        assertEquals(1, before.cycleTimestamps)
        assertEquals(1, before.scores)
        assertEquals(1, uds.radar.value.size)

        // Advance beyond TTL (1_000 + 10_000 = 11_000 -> at 20_000 old entries expire)
        uds.evaluateChannelMessage("#chan", "FreshUser", "FreshUser!u@h", "hi", nowMs = 20_000L)

        val after = uds.trackedMapSizes()
        assertEquals(1, after.lineTimestamps)
        assertEquals(1, after.lastMessages)
        assertEquals(0, after.ctcpTimestamps)
        assertEquals(0, after.cycleTimestamps)
        assertEquals(0, after.scores)
        assertTrue(uds.radar.value.isEmpty())
    }

    @Test
    fun enforcesHardCapacityCapsUnderUniqueNickFlood() {
        val uds = UltimateDefenseEngine(
            maxTrackedKeys = 20,
            maxRadarEntries = 10,
            entryTtlMs = 600_000L,
            pruneIntervalMs = 600_000L,
        )

        for (i in 1..60) {
            val t = 1_000L + i * 10L
            uds.evaluateChannelMessage("#chan", "User$i", "User$i!u@h", "msg $i", nowMs = t)
            uds.evaluateCtcp("#chan", "Ctcp$i", "Ctcp$i!u@h", nowMs = t)
            uds.evaluateJoinCycle("#chan", "Cyc$i", "Cyc$i!u@h", nowMs = t)
            uds.recordExternalThreat("#chan", "Threat$i", "Threat$i!u@h", delta = 25, reason = "r$i", nowMs = t)
        }

        val sizes = uds.trackedMapSizes()
        assertTrue("lineTimestamps exceeded cap: ${sizes.lineTimestamps}", sizes.lineTimestamps <= 20)
        assertTrue("lastMessages exceeded cap: ${sizes.lastMessages}", sizes.lastMessages <= 20)
        assertTrue("ctcpTimestamps exceeded cap: ${sizes.ctcpTimestamps}", sizes.ctcpTimestamps <= 20)
        assertTrue("cycleTimestamps exceeded cap: ${sizes.cycleTimestamps}", sizes.cycleTimestamps <= 20)
        assertTrue("scores exceeded cap: ${sizes.scores}", sizes.scores <= 10)
        assertTrue("radar exceeded cap: ${uds.radar.value.size}", uds.radar.value.size <= 10)
        // Newest radar entry should be retained over oldest
        assertTrue(uds.radar.value.any { it.nick == "Threat60" })
        assertFalse(uds.radar.value.any { it.nick == "Threat1" })
    }

    @Test
    fun badNickAndPmBanEngineCachesRegexesAndHandlesInvalidPatternsGracefully() {
        val engine = BadNickAndPmBanEngine()
        val patterns = listOf(
            "^spam_[0-9]+$" to true,
            "[unclosed-regex" to true,
            "badword" to false,
        )

        assertNotNull(engine.checkBadNick("spam_42", "spam_42!u@h", patterns, emptyList()))
        assertNull(engine.checkBadNick("cleanUser", "cleanUser!u@h", patterns, emptyList()))
        assertNotNull(engine.checkBadNick("xBadWordx", "x!u@h", patterns, emptyList()))
        // Both valid and invalid regex patterns cached once without throwing
        assertEquals(2, engine.cachedBadNickPatternCount())

        // Repeated calls reuse cached regex entries
        assertNotNull(engine.checkBadNick("spam_99", "spam_99!u@h", patterns, emptyList()))
        assertEquals(2, engine.cachedBadNickPatternCount())

        val badWords = setOf("scamlink", "phish")
        assertNotNull(engine.checkPmAbuse("Anon", "Anon!u@h", "click this scamlink now", badWords, emptyList()))
        assertNull(engine.checkPmAbuse("Anon", "Anon!u@h", "hello friend", badWords, emptyList()))
        assertEquals(2, engine.cachedPmWordPatternCount())
    }
}

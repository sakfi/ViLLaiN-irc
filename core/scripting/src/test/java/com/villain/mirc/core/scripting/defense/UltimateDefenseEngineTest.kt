package com.villain.mirc.core.scripting.defense

import org.junit.Assert.assertFalse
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
}

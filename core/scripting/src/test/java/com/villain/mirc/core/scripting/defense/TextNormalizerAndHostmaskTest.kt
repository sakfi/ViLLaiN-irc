package com.villain.mirc.core.scripting.defense

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextNormalizerAndHostmaskTest {

    @Test
    fun normalizesLeetspeakAndRepeatedChars() {
        val raw = "\u000304chhh000d@!!\u000F"
        assertEquals("choda", TextNormalizer.normalizeForProfanity(raw))
    }

    @Test
    fun extractsHex8TokensAndMatchesWhitelists() {
        val host = "user!web@C19F03E3.45ABEA06.7CA8E599.IP"
        val tokens = HostmaskMatcher.extractHex8Tokens(host)
        assertEquals(setOf("C19F03E3", "45ABEA06", "7CA8E599"), tokens)

        assertTrue(HostmaskMatcher.isWhitelisted("SomeNick", host, listOf("45ABEA06")))
        assertTrue(HostmaskMatcher.isWhitelisted("ViLLaiN", host, listOf("villain")))
        assertTrue(HostmaskMatcher.matchesWildcard(host, "*!*web@*.7CA8E599.IP"))
        assertFalse(HostmaskMatcher.isWhitelisted("Spammer", host, listOf("00000000", "OtherNick")))
    }
}

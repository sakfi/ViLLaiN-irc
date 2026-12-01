package com.villain.mirc.core.irc.protocol

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenBucketFloodPacerTest {

    @Test
    fun allowsBurstThenThrottlesAndBypassesPriority() = runTest {
        var now = 0L
        val sleeps = mutableListOf<Long>()
        val pacer = TokenBucketFloodPacer(
            maxBurst = 4,
            refillIntervalMs = 900L,
            clockMs = { now },
            sleeper = { ms ->
                sleeps.add(ms)
                now += ms
            },
        )

        // First 4 lines fit in burst -> zero sleep
        repeat(4) { pacer.acquire(priority = false) }
        assertTrue(sleeps.isEmpty())

        // Priority PONG bypasses bucket even when empty
        pacer.acquire(priority = true)
        assertTrue(sleeps.isEmpty())

        // 5th normal line waits 900ms for token refill
        pacer.acquire(priority = false)
        assertEquals(listOf(900L), sleeps)
    }
}

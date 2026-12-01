package com.villain.mirc.core.irc.protocol

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Token-bucket outbound anti-flood pacer preventing server "Excess Flood" disconnects.
 * Default burst = 4 lines, refill = 1 token per 900ms (matching ViLLaiN Ultimate Ban safety).
 * Priority lines (PONG / AUTHENTICATE) bypass pacing immediately.
 */
class TokenBucketFloodPacer(
    private val maxBurst: Int = 4,
    private val refillIntervalMs: Long = 900L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val mutex = Mutex()
    private var tokens: Double = maxBurst.toDouble()
    private var lastRefillMs: Long = clockMs()

    suspend fun acquire(priority: Boolean = false) {
        if (priority) return
        while (true) {
            val waitMs = mutex.withLock {
                refillLocked()
                if (tokens >= 1.0) {
                    tokens -= 1.0
                    0L
                } else {
                    val missing = 1.0 - tokens
                    (missing * refillIntervalMs).toLong().coerceAtLeast(1L)
                }
            }
            if (waitMs == 0L) return
            sleeper(waitMs)
        }
    }

    private fun refillLocked() {
        val now = clockMs()
        val elapsed = (now - lastRefillMs).coerceAtLeast(0L)
        if (elapsed > 0L) {
            val added = elapsed.toDouble() / refillIntervalMs.toDouble()
            tokens = (tokens + added).coerceAtMost(maxBurst.toDouble())
            lastRefillMs = now
        }
    }
}

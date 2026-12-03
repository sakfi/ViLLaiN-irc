package com.villain.mirc.core.storage.logging

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import com.villain.mirc.core.storage.db.MircControlCodeStripper
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Event-driven, zero-idle-wakeup chat logger that buffers incoming parsed IRC messages
 * into a Kotlin [Channel] and flushes batches into Room SQLite within [flushIntervalMs]
 * (default 300ms) or immediately when [maxBatchSize] (default 50) messages accumulate,
 * strictly on [ioDispatcher].
 *
 * Also performs periodic retention pruning (by max age and max stored row cap) so local
 * SQLite storage never grows unboundedly.
 */
@Singleton
class BatchedMessageLogger @Inject constructor(
    private val chatMessageDao: ChatMessageDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        private const val TAG = "BatchedMessageLogger"
        const val DEFAULT_FLUSH_INTERVAL_MS = 300L
        const val DEFAULT_MAX_BATCH_SIZE = 50
        const val DEFAULT_MAX_RETENTION_AGE_MS = 30L * 24L * 60L * 60L * 1000L // 30 days
        const val DEFAULT_MAX_STORED_ROWS = 50_000
        const val DEFAULT_PRUNE_INTERVAL_MS = 6L * 60L * 60L * 1000L // 6 hours
        const val DEFAULT_INITIAL_PRUNE_DELAY_MS = 60_000L // 1 minute after start
        private const val MAX_INSERT_RETRIES = 2
        private const val RETRY_BACKOFF_MS = 50L
    }

    private val incoming = Channel<ChatMessageEntity>(capacity = Channel.UNLIMITED)
    private val inFlightLock = Any()
    private val inFlightBuffer = ArrayList<ChatMessageEntity>()
    private val flushMutex = Mutex()
    private val workerLock = Any()
    @Volatile
    private var workerJob: Job? = null

    @Volatile
    private var retentionAgeMs: Long = DEFAULT_MAX_RETENTION_AGE_MS
    @Volatile
    private var maxStoredRows: Int = DEFAULT_MAX_STORED_ROWS
    @Volatile
    private var pruneIntervalMs: Long = DEFAULT_PRUNE_INTERVAL_MS
    @Volatile
    private var nextPruneAtMs: Long = Long.MAX_VALUE
    @Volatile
    private var clock: () -> Long = System::currentTimeMillis

    fun start(
        scope: CoroutineScope,
        flushIntervalMs: Long = DEFAULT_FLUSH_INTERVAL_MS,
        maxBatchSize: Int = DEFAULT_MAX_BATCH_SIZE,
        maxRetentionAgeMs: Long = DEFAULT_MAX_RETENTION_AGE_MS,
        maxStoredRows: Int = DEFAULT_MAX_STORED_ROWS,
        pruneIntervalMs: Long = DEFAULT_PRUNE_INTERVAL_MS,
        initialPruneDelayMs: Long = DEFAULT_INITIAL_PRUNE_DELAY_MS,
        nowMsProvider: () -> Long = System::currentTimeMillis,
    ) {
        val effectiveBatchSize = maxBatchSize.coerceAtLeast(1)
        val effectiveIntervalMs = flushIntervalMs.coerceAtLeast(1L)

        synchronized(workerLock) {
            if (workerJob?.isActive == true) return
            this.retentionAgeMs = maxRetentionAgeMs
            this.maxStoredRows = maxStoredRows
            this.pruneIntervalMs = pruneIntervalMs.coerceAtLeast(1L)
            this.clock = nowMsProvider
            this.nextPruneAtMs = nowMsProvider() + initialPruneDelayMs.coerceAtLeast(0L)

            workerJob = scope.launch(ioDispatcher) {
                try {
                    while (isActive) {
                        // Suspend completely with zero CPU wakeups when idle.
                        val first = try {
                            incoming.receive()
                        } catch (_: ClosedReceiveChannelException) {
                            break
                        }

                        addInFlight(first)

                        // Greedily collect items already queued without suspending.
                        while (inFlightSize() < effectiveBatchSize) {
                            val next = incoming.tryReceive().getOrNull() ?: break
                            addInFlight(next)
                        }

                        // Wait up to flushIntervalMs for additional items before flushing.
                        if (inFlightSize() < effectiveBatchSize) {
                            withTimeoutOrNull(effectiveIntervalMs) {
                                while (inFlightSize() < effectiveBatchSize) {
                                    val next = try {
                                        incoming.receive()
                                    } catch (_: ClosedReceiveChannelException) {
                                        break
                                    }
                                    addInFlight(next)
                                }
                            }
                        }

                        flushDrainedBatch(limit = effectiveBatchSize)
                        maybePruneRetention()
                    }
                } finally {
                    // Ensure items already drained into inFlightBuffer are flushed on cancellation/stop.
                    withContext(NonCancellable) {
                        flushAllPending()
                    }
                }
            }
        }
    }

    fun enqueue(message: ChatMessageEntity) {
        val sanitized = if (
            (message.plainContent.isEmpty() && message.content.isNotEmpty()) ||
            MircControlCodeStripper.containsControlCodes(message.plainContent)
        ) {
            message.copy(plainContent = MircControlCodeStripper.strip(message.content))
        } else {
            message
        }
        incoming.trySend(sanitized)
    }

    suspend fun flushNow() {
        withContext(ioDispatcher) {
            flushAllPending()
        }
    }

    /**
     * Immediately runs retention pruning by age and/or row cap.
     * Returns total number of pruned rows.
     */
    suspend fun pruneRetentionNow(
        nowMs: Long = clock(),
        maxRetentionAgeMs: Long = retentionAgeMs,
        maxRows: Int = maxStoredRows,
    ): Int = withContext(ioDispatcher) {
        flushMutex.withLock {
            runRetentionPruningLocked(nowMs, maxRetentionAgeMs, maxRows)
        }
    }

    suspend fun stop() {
        val job = synchronized(workerLock) {
            val current = workerJob
            workerJob = null
            current
        }
        job?.cancelAndJoin()
        withContext(NonCancellable + ioDispatcher) {
            flushAllPending()
        }
    }

    private fun addInFlight(item: ChatMessageEntity) {
        synchronized(inFlightLock) {
            inFlightBuffer.add(item)
        }
    }

    private fun inFlightSize(): Int = synchronized(inFlightLock) { inFlightBuffer.size }

    private suspend fun flushDrainedBatch(limit: Int) {
        flushMutex.withLock {
            val batch = synchronized(inFlightLock) {
                if (inFlightBuffer.isEmpty()) {
                    emptyList()
                } else {
                    val count = minOf(inFlightBuffer.size, limit)
                    val out = ArrayList<ChatMessageEntity>(count)
                    for (i in 0 until count) {
                        out.add(inFlightBuffer[i])
                    }
                    inFlightBuffer.subList(0, count).clear()
                    out
                }
            }
            persistBatch(batch)
        }
    }

    private suspend fun flushAllPending() {
        flushMutex.withLock {
            val remaining = synchronized(inFlightLock) {
                val out = ArrayList<ChatMessageEntity>(inFlightBuffer)
                inFlightBuffer.clear()
                while (true) {
                    val next = incoming.tryReceive().getOrNull() ?: break
                    out.add(next)
                }
                out
            }
            persistBatch(remaining)
        }
    }

    private suspend fun maybePruneRetention() {
        val now = clock()
        if (now < nextPruneAtMs) return
        nextPruneAtMs = now + pruneIntervalMs
        flushMutex.withLock {
            runRetentionPruningLocked(now, retentionAgeMs, maxStoredRows)
        }
    }

    private suspend fun runRetentionPruningLocked(
        nowMs: Long,
        maxAgeMs: Long,
        maxRows: Int,
    ): Int {
        var deleted = 0
        try {
            if (maxAgeMs > 0L) {
                val cutoff = (nowMs - maxAgeMs).coerceAtLeast(0L)
                deleted += chatMessageDao.deleteOlderThan(cutoff)
            }
            if (maxRows > 0) {
                deleted += chatMessageDao.pruneToMaxRows(maxRows)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            logWarn("Retention pruning failed", e)
        }
        return deleted
    }

    private fun restoreToFront(items: List<ChatMessageEntity>) {
        if (items.isEmpty()) return
        synchronized(inFlightLock) {
            inFlightBuffer.addAll(0, items)
        }
    }

    private suspend fun persistBatch(batch: List<ChatMessageEntity>) {
        if (batch.isEmpty()) return
        var remaining = batch
        var attempt = 0
        while (remaining.isNotEmpty()) {
            try {
                chatMessageDao.insertAll(remaining)
                return
            } catch (ce: CancellationException) {
                // Restore unsaved items so shutdown flush persists them before exiting.
                restoreToFront(remaining)
                throw ce
            } catch (fk: SQLiteConstraintException) {
                // A server may have been deleted while messages were in-flight; salvage valid rows individually
                // without duplicating already-inserted rows if a transient failure or cancellation occurs mid-loop.
                logWarn("Foreign-key constraint failed for batch of ${remaining.size}; inserting valid rows individually", fk)
                var retryTail: List<ChatMessageEntity>? = null
                for (index in remaining.indices) {
                    val item = remaining[index]
                    try {
                        chatMessageDao.insertAll(listOf(item))
                    } catch (ce: CancellationException) {
                        restoreToFront(remaining.subList(index, remaining.size))
                        throw ce
                    } catch (_: SQLiteConstraintException) {
                        // Drop orphaned message whose parent server no longer exists.
                    } catch (e: Exception) {
                        attempt++
                        val unsavedTail = remaining.subList(index, remaining.size)
                        logWarn("Failed to salvage ${unsavedTail.size} remaining messages (attempt $attempt)", e)
                        if (attempt >= MAX_INSERT_RETRIES) {
                            logWarn("Dropping ${unsavedTail.size} remaining messages after $attempt attempts", e)
                            return
                        }
                        retryTail = unsavedTail
                        break
                    }
                }
                if (retryTail == null) {
                    return
                }
                remaining = retryTail
                try {
                    delay(RETRY_BACKOFF_MS * attempt)
                } catch (ce: CancellationException) {
                    restoreToFront(remaining)
                    throw ce
                }
            } catch (e: Exception) {
                attempt++
                logWarn("Failed to insert batch of ${remaining.size} messages (attempt $attempt)", e)
                if (attempt >= MAX_INSERT_RETRIES) {
                    logWarn("Dropping batch of ${remaining.size} messages after $attempt attempts", e)
                    return
                }
                try {
                    delay(RETRY_BACKOFF_MS * attempt)
                } catch (ce: CancellationException) {
                    restoreToFront(remaining)
                    throw ce
                }
            }
        }
    }

    private fun logWarn(message: String, throwable: Throwable?) {
        runCatching { Log.w(TAG, message, throwable) }
    }
}

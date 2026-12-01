package com.villain.mirc.core.storage.logging

import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Zero-lag chat logger that buffers incoming parsed IRC messages into a Kotlin [Channel]
 * and flushes batches into Room SQLite every [flushIntervalMs] (default 300ms) or when
 * [maxBatchSize] (default 50) messages accumulate, strictly on [ioDispatcher].
 */
@Singleton
class BatchedMessageLogger @Inject constructor(
    private val chatMessageDao: ChatMessageDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    companion object {
        const val DEFAULT_FLUSH_INTERVAL_MS = 300L
        const val DEFAULT_MAX_BATCH_SIZE = 50
    }

    private val incoming = Channel<ChatMessageEntity>(capacity = Channel.UNLIMITED)
    private var workerJob: Job? = null

    fun start(
        scope: CoroutineScope,
        flushIntervalMs: Long = DEFAULT_FLUSH_INTERVAL_MS,
        maxBatchSize: Int = DEFAULT_MAX_BATCH_SIZE,
    ) {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch(ioDispatcher) {
            val buffer = ArrayList<ChatMessageEntity>(maxBatchSize)
            while (isActive) {
                while (buffer.size < maxBatchSize) {
                    val next = incoming.tryReceive().getOrNull() ?: break
                    buffer.add(next)
                }
                if (buffer.isNotEmpty()) {
                    chatMessageDao.insertAll(buffer.toList())
                    buffer.clear()
                }
                delay(flushIntervalMs)
            }
        }
    }

    fun enqueue(message: ChatMessageEntity) {
        incoming.trySend(message)
    }

    suspend fun flushNow() {
        val remaining = mutableListOf<ChatMessageEntity>()
        while (true) {
            val next = incoming.tryReceive().getOrNull() ?: break
            remaining.add(next)
        }
        if (remaining.isNotEmpty()) {
            chatMessageDao.insertAll(remaining)
        }
    }

    fun stop() {
        workerJob?.cancel()
        workerJob = null
    }
}

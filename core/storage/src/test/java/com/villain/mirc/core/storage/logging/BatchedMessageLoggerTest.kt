package com.villain.mirc.core.storage.logging

import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BatchedMessageLoggerTest {

    private class FakeChatMessageDao : ChatMessageDao {
        val insertedBatches = mutableListOf<List<ChatMessageEntity>>()
        val allMessages = mutableListOf<ChatMessageEntity>()

        override suspend fun insertAll(messages: List<ChatMessageEntity>) {
            insertedBatches.add(messages)
            allMessages.addAll(messages)
        }

        override fun observeRecent(serverId: Long, bufferName: String, limit: Int): Flow<List<ChatMessageEntity>> =
            flowOf(allMessages.takeLast(limit))

        override suspend fun searchFullText(query: String, limit: Int): List<ChatMessageEntity> =
            allMessages.filter { it.content.contains(query, ignoreCase = true) }

        override suspend fun getMessagesInRange(startMillis: Long, endMillis: Long): List<ChatMessageEntity> =
            allMessages.filter { it.timestampMillis in startMillis..endMillis }

        override suspend fun countAll(): Int = allMessages.size

        override suspend fun clearAll() {
            allMessages.clear()
        }
    }

    @Test
    fun batchesMessagesAndFlushesWithinInterval() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao()
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 300L, maxBatchSize = 50)

        repeat(65) { i ->
            logger.enqueue(
                ChatMessageEntity(
                    serverId = 1L,
                    bufferName = "#bangladesh",
                    senderNick = "User$i",
                    content = "Hello $i",
                    timestampMillis = 1000L + i,
                )
            )
        }

        runCurrent()
        // First batch flushes up to maxBatchSize (50) immediately
        assertEquals(50, fakeDao.allMessages.size)

        advanceTimeBy(350L)
        runCurrent()
        // Remaining 15 flush on the 300ms interval
        assertEquals(65, fakeDao.allMessages.size)
        assertTrue(fakeDao.insertedBatches.size == 2)

        logger.stop()
    }
}

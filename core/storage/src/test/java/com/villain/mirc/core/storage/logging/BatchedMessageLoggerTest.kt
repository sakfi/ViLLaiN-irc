package com.villain.mirc.core.storage.logging

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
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

    private class FakeChatMessageDao(
        var failRemainingAttempts: Int = 0,
        var validServerIds: Set<Long>? = null,
    ) : ChatMessageDao {
        val insertedBatches = mutableListOf<List<ChatMessageEntity>>()
        val allMessages = mutableListOf<ChatMessageEntity>()
        var insertCalls = 0
        var nextId = 1L
        var deleteOlderThanCalls = 0
        var pruneToMaxRowsCalls = 0

        override suspend fun insertAll(messages: List<ChatMessageEntity>) {
            insertCalls++
            if (failRemainingAttempts > 0) {
                failRemainingAttempts--
                throw SQLiteException("Simulated transient database lock")
            }
            val allowedServers = validServerIds
            if (allowedServers != null && messages.any { it.serverId !in allowedServers }) {
                throw SQLiteConstraintException("FOREIGN KEY constraint failed")
            }
            val assigned = messages.map { msg ->
                if (msg.id == 0L) msg.copy(id = nextId++) else msg
            }
            insertedBatches.add(assigned)
            allMessages.addAll(assigned)
        }

        override fun observeRecent(serverId: Long, bufferName: String, limit: Int): Flow<List<ChatMessageEntity>> =
            flowOf(allMessages.takeLast(limit))

        override suspend fun getRecentForBuffer(serverId: Long, bufferName: String, limit: Int): List<ChatMessageEntity> =
            allMessages
                .filter { it.serverId == serverId && it.bufferName.equals(bufferName, ignoreCase = true) }
                .sortedWith(compareByDescending<ChatMessageEntity> { it.timestampMillis }.thenByDescending { it.id })
                .take(limit)

        override suspend fun searchFullText(query: String, limit: Int): List<ChatMessageEntity> =
            allMessages.filter { it.plainContent.contains(query, ignoreCase = true) }

        override suspend fun getMessagesInRange(startMillis: Long, endMillis: Long): List<ChatMessageEntity> =
            allMessages.filter { it.timestampMillis in startMillis..endMillis }

        override suspend fun countAll(): Int = allMessages.size

        override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
            deleteOlderThanCalls++
            val before = allMessages.size
            allMessages.removeAll { it.timestampMillis < cutoffMillis }
            return before - allMessages.size
        }

        override suspend fun pruneToMaxRows(maxRows: Int): Int {
            pruneToMaxRowsCalls++
            if (allMessages.size <= maxRows) return 0
            val keepIds = allMessages
                .sortedWith(compareByDescending<ChatMessageEntity> { it.timestampMillis }.thenByDescending { it.id })
                .take(maxRows)
                .map { it.id }
                .toSet()
            val before = allMessages.size
            allMessages.removeAll { it.id !in keepIds }
            return before - allMessages.size
        }

        override suspend fun clearAll() {
            allMessages.clear()
        }
    }

    private fun sampleMessage(
        index: Int,
        serverId: Long = 1L,
        content: String = "Hello $index",
        timestampMillis: Long = 1000L + index,
    ) = ChatMessageEntity(
        serverId = serverId,
        bufferName = "#bangladesh",
        senderNick = "User$index",
        content = content,
        timestampMillis = timestampMillis,
    )

    @Test
    fun batchesMessagesAndFlushesWithinInterval() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao()
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 300L, maxBatchSize = 50)

        repeat(65) { i ->
            logger.enqueue(sampleMessage(i))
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

    @Test
    fun survivesTransientSqliteFailureAndContinuesLoggingFutureBatches() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        // First attempt throws SQLiteException; retry succeeds without killing the worker.
        val fakeDao = FakeChatMessageDao(failRemainingAttempts = 1)
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 300L, maxBatchSize = 10)

        repeat(5) { i -> logger.enqueue(sampleMessage(i)) }
        advanceTimeBy(350L)
        runCurrent()
        // Allow retry backoff (50ms) to complete
        advanceTimeBy(100L)
        runCurrent()

        assertEquals(5, fakeDao.allMessages.size)
        assertEquals(2, fakeDao.insertCalls)

        // Simulate persistent failure exceeding retry count on batch 2 — worker must stay alive for batch 3
        fakeDao.failRemainingAttempts = 2
        repeat(3) { i -> logger.enqueue(sampleMessage(100 + i)) }
        advanceTimeBy(600L)
        runCurrent()
        assertEquals(5, fakeDao.allMessages.size)

        // Subsequent batch still succeeds because workerJob did not die
        repeat(4) { i -> logger.enqueue(sampleMessage(200 + i)) }
        advanceTimeBy(350L)
        runCurrent()
        assertEquals(9, fakeDao.allMessages.size)

        logger.stop()
    }

    @Test
    fun stopFlushesItemsAlreadyDrainedIntoLocalBatchBeforeTimeout() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao()
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 5_000L, maxBatchSize = 50)

        // Enqueue fewer than maxBatchSize so worker drains them and suspends waiting for flushIntervalMs
        repeat(7) { i -> logger.enqueue(sampleMessage(i)) }
        runCurrent()
        assertEquals(0, fakeDao.allMessages.size)

        // Stopping before the 5s timeout must flush all 7 already-drained items before returning
        logger.stop()
        assertEquals(7, fakeDao.allMessages.size)
    }

    @Test
    fun stripsMircControlCodesIntoPlainContentForFtsIndexing() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao()
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 100L, maxBatchSize = 10)
        // Explicitly pass raw colored content AND test fallback when plainContent is erroneously blank or colored
        val colored = "\u000304word \u0002bold\u0002 \u0004FF00AAhex\u000F"
        logger.enqueue(sampleMessage(1, content = colored).copy(plainContent = ""))
        logger.enqueue(sampleMessage(2, content = colored).copy(plainContent = colored))

        advanceTimeBy(150L)
        runCurrent()

        assertEquals(2, fakeDao.allMessages.size)
        assertEquals(colored, fakeDao.allMessages[0].content)
        assertEquals("word bold hex", fakeDao.allMessages[0].plainContent)
        assertEquals("word bold hex", fakeDao.allMessages[1].plainContent)

        logger.stop()
    }

    @Test
    fun periodicRetentionPruningDropsOldMessagesAndCapsMaxRows() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao()
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        var fakeNowMs = 100_000L
        logger.start(
            scope = this,
            flushIntervalMs = 100L,
            maxBatchSize = 10,
            maxRetentionAgeMs = 10_000L,
            maxStoredRows = 5,
            pruneIntervalMs = 5_000L,
            initialPruneDelayMs = 0L,
            nowMsProvider = { fakeNowMs },
        )

        // Enqueue 3 expired messages (< 90_000) and 7 fresh messages (95_000..95_006)
        repeat(3) { i -> logger.enqueue(sampleMessage(i, timestampMillis = 50_000L + i)) }
        repeat(7) { i -> logger.enqueue(sampleMessage(10 + i, timestampMillis = 95_000L + i)) }

        runCurrent()
        // Batch of 10 flushes immediately and triggers retention pruning:
        // 3 old rows removed by age, then 2 oldest fresh rows removed to cap at maxStoredRows = 5
        assertEquals(1, fakeDao.deleteOlderThanCalls)
        assertEquals(1, fakeDao.pruneToMaxRowsCalls)
        assertEquals(5, fakeDao.allMessages.size)
        assertEquals(listOf(95_002L, 95_003L, 95_004L, 95_005L, 95_006L), fakeDao.allMessages.map { it.timestampMillis }.sorted())

        // Calling pruneRetentionNow directly also honors overrides
        fakeNowMs = 200_000L
        val pruned = logger.pruneRetentionNow(nowMs = fakeNowMs, maxRetentionAgeMs = 10_000L, maxRows = 5)
        assertEquals(5, pruned)
        assertEquals(0, fakeDao.allMessages.size)

        logger.stop()
    }

    @Test
    fun salvagesValidMessagesWhenBatchContainsOrphanedServerId() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fakeDao = FakeChatMessageDao(validServerIds = setOf(1L))
        val logger = BatchedMessageLogger(fakeDao, dispatcher)

        logger.start(this, flushIntervalMs = 100L, maxBatchSize = 10)
        logger.enqueue(sampleMessage(1, serverId = 1L))
        logger.enqueue(sampleMessage(2, serverId = 999L)) // deleted server
        logger.enqueue(sampleMessage(3, serverId = 1L))

        advanceTimeBy(150L)
        runCurrent()

        assertEquals(2, fakeDao.allMessages.size)
        assertTrue(fakeDao.allMessages.all { it.serverId == 1L })

        logger.stop()
    }

    @Test
    fun salvageRetryDoesNotDuplicateAlreadyInsertedRowsAfterTransientFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var transientFailureInjected = false
        val savedContents = mutableListOf<String>()

        val dao = object : ChatMessageDao {
            override suspend fun insertAll(messages: List<ChatMessageEntity>) {
                // Multi-row batch fails with FK constraint because serverId=999L is missing
                if (messages.any { it.serverId == 999L }) {
                    throw SQLiteConstraintException("FOREIGN KEY constraint failed")
                }
                // Inject one transient SQLiteException on the third message ("Hello 3") during salvage
                if (messages.size == 1 && messages[0].content == "Hello 3" && !transientFailureInjected) {
                    transientFailureInjected = true
                    throw SQLiteException("Database temporarily locked")
                }
                savedContents.addAll(messages.map { it.content })
            }

            override fun observeRecent(serverId: Long, bufferName: String, limit: Int): Flow<List<ChatMessageEntity>> =
                flowOf(emptyList())

            override suspend fun getRecentForBuffer(serverId: Long, bufferName: String, limit: Int): List<ChatMessageEntity> =
                emptyList()

            override suspend fun searchFullText(query: String, limit: Int): List<ChatMessageEntity> = emptyList()
            override suspend fun getMessagesInRange(startMillis: Long, endMillis: Long): List<ChatMessageEntity> = emptyList()
            override suspend fun countAll(): Int = savedContents.size
            override suspend fun deleteOlderThan(cutoffMillis: Long): Int = 0
            override suspend fun pruneToMaxRows(maxRows: Int): Int = 0
            override suspend fun clearAll() { savedContents.clear() }
        }

        val logger = BatchedMessageLogger(dao, dispatcher)
        logger.start(this, flushIntervalMs = 100L, maxBatchSize = 10)
        logger.enqueue(sampleMessage(1, serverId = 1L))
        logger.enqueue(sampleMessage(2, serverId = 999L)) // orphan -> dropped
        logger.enqueue(sampleMessage(3, serverId = 1L))   // transient lock once, then succeeds
        logger.enqueue(sampleMessage(4, serverId = 1L))

        advanceTimeBy(300L)
        runCurrent()

        // Every valid message saved exactly once — "Hello 1" was NOT duplicated on retry
        assertEquals(listOf("Hello 1", "Hello 3", "Hello 4"), savedContents)

        logger.stop()
    }
}

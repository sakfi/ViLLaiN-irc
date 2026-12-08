package com.villain.mirc.core.storage.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.villain.mirc.core.storage.db.entity.ChannelEntity
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VillainMircDatabaseRoomTest {

    private lateinit var db: VillainMircDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, VillainMircDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun upsertingServerPreservesChannelsAndMessagesWhileDeleteByIdCascadesAndFtsMatchesColoredText() = runBlocking {
        val serverDao = db.serverDao()
        val channelDao = db.channelDao()
        val messageDao = db.chatMessageDao()

        // 1. Insert server + child channel + colored messages
        val serverId = serverDao.insert(
            ServerEntity(
                name = "BDCHAT",
                network = "BDCHAT",
                host = "irc.bdchat.com",
                port = 6667,
                useTls = false,
                isDefault = true,
                nick = "Vill_User",
                altNick = "Vill_user2",
                autoJoinChannels = "#bangladesh",
            )
        )
        assertTrue(serverId > 0L)

        channelDao.insertAll(
            listOf(
                ChannelEntity(serverId = serverId, name = "#bangladesh", topic = "Welcome", autoJoin = true),
                ChannelEntity(serverId = serverId, name = "#support", topic = "Help", autoJoin = false),
            )
        )
        val colored1 = "\u000304urgent \u0002alert\u000F from bdchat"
        val colored2 = "\u0004FF00AA,001122secret\u0004 token"
        messageDao.insertAll(
            listOf(
                ChatMessageEntity(
                    serverId = serverId,
                    bufferName = "#bangladesh",
                    senderNick = "Alice",
                    content = colored1,
                    timestampMillis = 10_000L,
                ),
                ChatMessageEntity(
                    serverId = serverId,
                    bufferName = "#bangladesh",
                    senderNick = "Bob",
                    content = colored2,
                    timestampMillis = 20_000L,
                ),
            )
        )

        // 2. Edit/upsert existing server via both insert() and insertAll() — must NOT trigger ON DELETE CASCADE
        val existing = serverDao.getAll().single { it.id == serverId }
        serverDao.insert(existing.copy(nick = "Vill_Edited", autoJoinChannels = "#bangladesh, #support"))
        serverDao.insertAll(listOf(existing.copy(nick = "Vill_UpsertAll", port = 7000)))

        val updatedServer = serverDao.getAll().single { it.id == serverId }
        assertEquals("Vill_UpsertAll", updatedServer.nick)
        assertEquals(7000, updatedServer.port)

        // Channels and messages MUST still be intact!
        val channelsAfterEdit = channelDao.observeByServer(serverId).first()
        assertEquals(2, channelsAfterEdit.size)
        assertEquals(2, messageDao.countAll())

        // 3. FTS4 MATCH works end-to-end on mIRC-colored messages via stripped plainContent
        val urgentHits = messageDao.searchFullText("urgent*")
        assertEquals(1, urgentHits.size)
        assertEquals(colored1, urgentHits.first().content)
        assertEquals("urgent alert from bdchat", urgentHits.first().plainContent)

        val hexHits = messageDao.searchFullText("secret*")
        assertEquals(1, hexHits.size)
        assertEquals(colored2, hexHits.first().content)
        assertEquals("secret token", hexHits.first().plainContent)

        // 4. Retention pruning queries work end-to-end in real SQLite
        val deletedOld = messageDao.deleteOlderThan(15_000L)
        assertEquals(1, deletedOld)
        assertEquals(1, messageDao.countAll())

        // 5. Explicit server deletion DOES cascade-delete remaining child channels and messages
        serverDao.deleteById(serverId)
        assertTrue(channelDao.observeByServer(serverId).first().isEmpty())
        assertEquals(0, messageDao.countAll())
        assertTrue(messageDao.searchFullText("secret*").isEmpty())
    }

    @Test
    fun getRecentForBuffer_retrievesPmHistoryCaseInsensitively() = runBlocking {
        val serverDao = db.serverDao()
        val messageDao = db.chatMessageDao()

        val serverId = serverDao.insert(
            ServerEntity(
                name = "BDCHAT",
                network = "BDCHAT",
                host = "irc.bdchat.com",
                port = 6667,
                useTls = false,
                isDefault = true,
                nick = "Vill_User",
                altNick = "Vill_user2",
            )
        )

        messageDao.insertAll(
            listOf(
                ChatMessageEntity(
                    serverId = serverId,
                    bufferName = "DhakaBoy",
                    senderNick = "DhakaBoy",
                    content = "First PM",
                    timestampMillis = 1_000L,
                ),
                ChatMessageEntity(
                    serverId = serverId,
                    bufferName = "dhakaboy",
                    senderNick = "Vill_User",
                    content = "Reply PM",
                    timestampMillis = 2_000L,
                ),
                ChatMessageEntity(
                    serverId = serverId,
                    bufferName = "#bangladesh",
                    senderNick = "Other",
                    content = "Channel chatter",
                    timestampMillis = 3_000L,
                ),
            )
        )

        val recent = messageDao.getRecentForBuffer(serverId, "DHAKABOY", limit = 100)
        assertEquals(2, recent.size)
        // Returned newest-first
        assertEquals(listOf("Reply PM", "First PM"), recent.map { it.content })
    }
}

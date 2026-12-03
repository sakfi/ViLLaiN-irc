package com.villain.mirc.core.storage.db

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.di.StorageModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

class Migration3To4Test {

    @Test
    fun stripsAllMircControlCodesForCleanFtsIndexing() {
        assertEquals("word", MircControlCodeStripper.strip("\u000304word"))
        assertEquals("word", MircControlCodeStripper.strip("\u00034,12word\u0003"))
        assertEquals("neon text", MircControlCodeStripper.strip("\u0004FF00AA,001122neon\u0004 text"))
        assertEquals(
            "bold italic under strike mono rev reset",
            MircControlCodeStripper.strip(
                "\u0002bold\u0002 \u001Ditalic\u001D \u001Funder\u001F \u001Estrike\u001E \u0011mono\u0011 \u0016rev\u0016 \u000Freset"
            ),
        )
        assertEquals("clean", MircControlCodeStripper.strip("clean\u0000"))

        val entity = ChatMessageEntity(
            serverId = 1L,
            bufferName = "#bangladesh",
            senderNick = "Vill_User",
            content = "\u000304Hello \u0002BDCHAT\u000F!",
            timestampMillis = 123456L,
        )
        assertEquals("\u000304Hello \u0002BDCHAT\u000F!", entity.content)
        assertEquals("Hello BDCHAT!", entity.plainContent)
    }

    @Test
    fun migration3To4RebuildsForeignKeysIndicesFtsAndStripsExistingColoredRows() {
        val executedSql = mutableListOf<String>()
        val parameterizedUpdates = mutableListOf<Pair<String, List<Any?>>>()

        // Existing rows simulated in `chat_messages` during v3 -> v4 upgrade
        val existingRows = listOf(
            1L to "\u000304word",
            2L to "\u0004FF00AA,001122hello\u0004 \u0002world\u000F",
            3L to "already clean text",
        )
        var cursorIndex = -1
        val fakeCursor = Proxy.newProxyInstance(
            Cursor::class.java.classLoader,
            arrayOf(Cursor::class.java),
        ) { _, method, args ->
            when (method.name) {
                "moveToNext" -> {
                    cursorIndex++
                    cursorIndex < existingRows.size
                }
                "getLong" -> {
                    val col = args[0] as Int
                    if (col == 0) existingRows[cursorIndex].first else 0L
                }
                "getString" -> {
                    val col = args[0] as Int
                    if (col == 1) existingRows[cursorIndex].second else ""
                }
                "close" -> Unit
                else -> null
            }
        } as Cursor

        val fakeDb = Proxy.newProxyInstance(
            SupportSQLiteDatabase::class.java.classLoader,
            arrayOf(SupportSQLiteDatabase::class.java),
        ) { _, method, args ->
            when (method.name) {
                "execSQL" -> {
                    val sql = args[0] as String
                    if (args.size == 1) {
                        executedSql.add(sql)
                    } else {
                        @Suppress("UNCHECKED_CAST")
                        val bindArgs = (args[1] as Array<Any?>).toList()
                        parameterizedUpdates.add(sql to bindArgs)
                    }
                    Unit
                }
                "query" -> fakeCursor
                else -> null
            }
        } as SupportSQLiteDatabase

        assertEquals(3, StorageModule.MIGRATION_3_4.startVersion)
        assertEquals(4, StorageModule.MIGRATION_3_4.endVersion)

        StorageModule.MIGRATION_3_4.migrate(fakeDb)

        // 1. Orphan-safe copy + ON DELETE CASCADE foreign keys for channels and chat_messages
        assertTrue(
            "channels rebuild must declare ON DELETE CASCADE FK",
            executedSql.any {
                it.contains("CREATE TABLE IF NOT EXISTS `channels_new`") &&
                    it.contains("FOREIGN KEY(`serverId`) REFERENCES `servers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE")
            },
        )
        assertTrue(
            "channels copy must filter orphaned serverId rows",
            executedSql.any {
                it.contains("INSERT INTO `channels_new`") &&
                    it.contains("WHERE `serverId` IN (SELECT `id` FROM `servers`)")
            },
        )
        assertTrue(
            "chat_messages rebuild must declare plainContent and ON DELETE CASCADE FK",
            executedSql.any {
                it.contains("CREATE TABLE IF NOT EXISTS `chat_messages_new`") &&
                    it.contains("`plainContent` TEXT NOT NULL DEFAULT ''") &&
                    it.contains("FOREIGN KEY(`serverId`) REFERENCES `servers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE")
            },
        )
        assertTrue(
            "chat_messages copy must filter orphaned serverId rows",
            executedSql.any {
                it.contains("INSERT INTO `chat_messages_new`") &&
                    it.contains("WHERE `serverId` IN (SELECT `id` FROM `servers`)")
            },
        )

        // 2. Existing colored rows are stripped into plainContent; clean rows are not needlessly updated
        assertEquals(2, parameterizedUpdates.size)
        assertEquals(listOf("word", 1L), parameterizedUpdates[0].second)
        assertEquals(listOf("hello world", 2L), parameterizedUpdates[1].second)

        // 3. FTS4 virtual table rebuilt over plainContent with sync triggers and 'rebuild'
        assertTrue(
            "chat_messages_fts must index plainContent",
            executedSql.any {
                it.contains("CREATE VIRTUAL TABLE IF NOT EXISTS `chat_messages_fts` USING FTS4") &&
                    it.contains("`plainContent` TEXT NOT NULL")
            },
        )
        assertEquals(
            4,
            executedSql.count { it.startsWith("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_") },
        )
        assertTrue(
            "chat_messages_fts must be rebuilt after plainContent backfill",
            executedSql.any { it.contains("INSERT INTO `chat_messages_fts`(`chat_messages_fts`) VALUES('rebuild')") },
        )

        // 4. All new and preserved indices created
        assertTrue(executedSql.any { it.contains("index_channels_serverId_name") })
        assertTrue(executedSql.any { it.contains("index_chat_messages_serverId_bufferName_timestampMillis") })
        assertTrue(executedSql.any { it.contains("index_chat_messages_timestampMillis") })
        assertTrue(executedSql.any { it.contains("index_ban_logs_bannedAtMillis") })
        assertTrue(executedSql.any { it.contains("index_threat_scores_score") })
    }

    @Test
    fun exportedSchemaV4MatchesExpectedForeignKeysIndicesAndFtsColumns() {
        val schemaFile = File("schemas/com.villain.mirc.core.storage.db.VillainMircDatabase/4.json")
        assertTrue("Expected Room schema 4.json at ${schemaFile.absolutePath}", schemaFile.isFile)
        val json = schemaFile.readText(Charsets.UTF_8)

        assertTrue(json.contains("\"version\": 4"))
        assertTrue(json.contains("\"onDelete\": \"CASCADE\""))
        assertTrue(json.contains("\"name\": \"index_chat_messages_timestampMillis\""))
        assertTrue(json.contains("\"name\": \"index_ban_logs_bannedAtMillis\""))
        assertTrue(json.contains("\"name\": \"index_threat_scores_score\""))
        assertTrue(json.contains("USING FTS4(`bufferName` TEXT NOT NULL, `senderNick` TEXT NOT NULL, `plainContent` TEXT NOT NULL, content=`chat_messages`)"))
        assertFalse(json.contains("USING FTS4(`bufferName` TEXT NOT NULL, `senderNick` TEXT NOT NULL, `content` TEXT NOT NULL"))
    }
}

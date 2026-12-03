package com.villain.mirc.core.storage.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.villain.mirc.core.storage.db.DefaultServerPresets
import com.villain.mirc.core.storage.db.MircControlCodeStripper
import com.villain.mirc.core.storage.db.VillainMircDatabase
import com.villain.mirc.core.storage.db.dao.ChannelDao
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.prefs.UserPreferencesSnapshot
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE servers ADD COLUMN autoJoinChannels TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE servers ADD COLUMN autoIdentifyEnabled INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE servers ADD COLUMN identifyMethod TEXT NOT NULL DEFAULT 'NICKSERV'")
            db.execSQL("ALTER TABLE servers ADD COLUMN identifyAccount TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE servers ADD COLUMN nickServService TEXT NOT NULL DEFAULT 'NickServ'")
            db.execSQL("ALTER TABLE servers ADD COLUMN identifyDelayMs INTEGER NOT NULL DEFAULT 1200")
            db.execSQL(
                """
                UPDATE servers
                SET name = CASE WHEN name = 'BdC Primary' OR name = '' THEN '${DefaultServerPresets.BDCHAT_NAME}' ELSE name END,
                    network = '${DefaultServerPresets.BDCHAT_NETWORK}',
                    port = CASE WHEN port IN (9000, 6697) OR useTls = 1 THEN ${DefaultServerPresets.BDCHAT_PRIMARY_PORT} ELSE port END,
                    useTls = 0,
                    isDefault = 1,
                    autoJoinChannels = CASE WHEN TRIM(autoJoinChannels) = '' THEN '${DefaultServerPresets.BDCHAT_DEFAULT_AUTO_JOIN}' ELSE autoJoinChannels END
                WHERE LOWER(host) = '${DefaultServerPresets.BDCHAT_HOST}'
                  AND (name = 'BdC Primary' OR port IN (9000, 6697) OR useTls = 1 OR TRIM(autoJoinChannels) = '')
                """.trimIndent()
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE servers ADD COLUMN fallbackPorts TEXT NOT NULL DEFAULT ''")
            db.execSQL(
                """
                UPDATE servers
                SET name = CASE WHEN name = 'BdC Primary' OR name = '' THEN '${DefaultServerPresets.BDCHAT_NAME}' ELSE name END,
                    network = '${DefaultServerPresets.BDCHAT_NETWORK}',
                    port = CASE WHEN port IN (9000, 6697) OR useTls = 1 THEN ${DefaultServerPresets.BDCHAT_PRIMARY_PORT} ELSE port END,
                    useTls = 0,
                    isDefault = 1,
                    nick = CASE WHEN TRIM(nick) = '' OR LOWER(nick) = 'v-irc_user' OR nick = 'ViLLaiN' THEN '${UserPreferencesSnapshot.DEFAULT_NICK}' ELSE nick END,
                    altNick = CASE WHEN TRIM(altNick) = '' OR LOWER(altNick) = 'v-irc_user2' OR altNick = 'FeaR' THEN '${UserPreferencesSnapshot.DEFAULT_ALT_NICK}' ELSE altNick END,
                    ident = CASE WHEN TRIM(ident) = '' OR LOWER(ident) IN ('villain_irc', 'v-irc_user') OR ident = 'ViLLaiN' THEN '${UserPreferencesSnapshot.DEFAULT_IDENT}' ELSE ident END,
                    autoJoinChannels = CASE WHEN TRIM(autoJoinChannels) = '' THEN '${DefaultServerPresets.BDCHAT_DEFAULT_AUTO_JOIN}' ELSE autoJoinChannels END,
                    fallbackPorts = CASE WHEN TRIM(fallbackPorts) = '' THEN '${DefaultServerPresets.BDCHAT_FALLBACK_PORTS_CSV}' ELSE fallbackPorts END
                WHERE LOWER(host) = '${DefaultServerPresets.BDCHAT_HOST}'
                """.trimIndent()
            )
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // 1. Drop legacy FTS4 triggers and table before rebuilding chat_messages
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_chat_messages_fts_BEFORE_UPDATE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_chat_messages_fts_BEFORE_DELETE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_chat_messages_fts_AFTER_UPDATE`")
            db.execSQL("DROP TRIGGER IF EXISTS `room_fts_content_sync_chat_messages_fts_AFTER_INSERT`")
            db.execSQL("DROP TABLE IF EXISTS `chat_messages_fts`")

            // 2. Rebuild `channels` with ON DELETE CASCADE FK to `servers(id)` (dropping orphaned rows safely)
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `channels_new` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`serverId` INTEGER NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`topic` TEXT NOT NULL, " +
                    "`autoJoin` INTEGER NOT NULL, " +
                    "`unreadCount` INTEGER NOT NULL, " +
                    "`lastReadMessageId` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`serverId`) REFERENCES `servers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            db.execSQL(
                """
                INSERT INTO `channels_new` (`id`, `serverId`, `name`, `topic`, `autoJoin`, `unreadCount`, `lastReadMessageId`)
                SELECT `id`, `serverId`, `name`, `topic`, `autoJoin`, `unreadCount`, `lastReadMessageId`
                FROM `channels`
                WHERE `serverId` IN (SELECT `id` FROM `servers`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `channels`")
            db.execSQL("ALTER TABLE `channels_new` RENAME TO `channels`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_channels_serverId_name` ON `channels` (`serverId`, `name`)")

            // 3. Rebuild `chat_messages` with ON DELETE CASCADE FK, `plainContent` column, and timestamp index
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `chat_messages_new` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`serverId` INTEGER NOT NULL, " +
                    "`bufferName` TEXT NOT NULL, " +
                    "`senderNick` TEXT NOT NULL, " +
                    "`senderHost` TEXT NOT NULL, " +
                    "`content` TEXT NOT NULL, " +
                    "`plainContent` TEXT NOT NULL DEFAULT '', " +
                    "`messageType` TEXT NOT NULL, " +
                    "`timestampMillis` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`serverId`) REFERENCES `servers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            db.execSQL(
                """
                INSERT INTO `chat_messages_new` (`id`, `serverId`, `bufferName`, `senderNick`, `senderHost`, `content`, `plainContent`, `messageType`, `timestampMillis`)
                SELECT `id`, `serverId`, `bufferName`, `senderNick`, `senderHost`, `content`, `content`, `messageType`, `timestampMillis`
                FROM `chat_messages`
                WHERE `serverId` IN (SELECT `id` FROM `servers`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `chat_messages`")
            db.execSQL("ALTER TABLE `chat_messages_new` RENAME TO `chat_messages`")

            // Strip mIRC formatting codes in `plainContent` for existing rows so FTS searches match cleanly
            val updates = ArrayList<Pair<Long, String>>()
            db.query("SELECT `id`, `content` FROM `chat_messages`").use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val content = cursor.getString(1) ?: ""
                    val stripped = MircControlCodeStripper.strip(content)
                    if (stripped != content) {
                        updates.add(id to stripped)
                    }
                }
            }
            for ((id, stripped) in updates) {
                db.execSQL(
                    "UPDATE `chat_messages` SET `plainContent` = ? WHERE `id` = ?",
                    arrayOf<Any>(stripped, id),
                )
            }

            db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_serverId_bufferName_timestampMillis` ON `chat_messages` (`serverId`, `bufferName`, `timestampMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_timestampMillis` ON `chat_messages` (`timestampMillis`)")

            // 4. Recreate `chat_messages_fts` indexing stripped `plainContent` and Room content-sync triggers
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `chat_messages_fts` USING FTS4(" +
                    "`bufferName` TEXT NOT NULL, `senderNick` TEXT NOT NULL, `plainContent` TEXT NOT NULL, content=`chat_messages`)"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_BEFORE_UPDATE " +
                    "BEFORE UPDATE ON `chat_messages` BEGIN DELETE FROM `chat_messages_fts` WHERE `docid`=OLD.`rowid`; END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_BEFORE_DELETE " +
                    "BEFORE DELETE ON `chat_messages` BEGIN DELETE FROM `chat_messages_fts` WHERE `docid`=OLD.`rowid`; END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_AFTER_UPDATE " +
                    "AFTER UPDATE ON `chat_messages` BEGIN INSERT INTO `chat_messages_fts`(`docid`, `bufferName`, `senderNick`, `plainContent`) " +
                    "VALUES (NEW.`rowid`, NEW.`bufferName`, NEW.`senderNick`, NEW.`plainContent`); END"
            )
            db.execSQL(
                "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_chat_messages_fts_AFTER_INSERT " +
                    "AFTER INSERT ON `chat_messages` BEGIN INSERT INTO `chat_messages_fts`(`docid`, `bufferName`, `senderNick`, `plainContent`) " +
                    "VALUES (NEW.`rowid`, NEW.`bufferName`, NEW.`senderNick`, NEW.`plainContent`); END"
            )
            db.execSQL("INSERT INTO `chat_messages_fts`(`chat_messages_fts`) VALUES('rebuild')")

            // 5. Add new performance indices on `ban_logs(bannedAtMillis)` and `threat_scores(score)`
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_ban_logs_bannedAtMillis` ON `ban_logs` (`bannedAtMillis`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_threat_scores_score` ON `threat_scores` (`score`)")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VillainMircDatabase {
        return Room.databaseBuilder(
            context,
            VillainMircDatabase::class.java,
            "villain_mirc.db",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    // Pre-seed default non-sensitive BDCHAT server entry (plaintext 6667->7000->9000, #bangladesh auto-join, zero credentials)
                    db.execSQL(
                        """
                        INSERT INTO servers (name, network, host, port, useTls, isDefault, autoConnect, nick, altNick, ident, realName, autoJoinChannels, fallbackPorts)
                        VALUES ('${DefaultServerPresets.BDCHAT_NAME}', '${DefaultServerPresets.BDCHAT_NETWORK}', '${DefaultServerPresets.BDCHAT_HOST}', ${DefaultServerPresets.BDCHAT_PRIMARY_PORT}, 0, 1, 0, '${UserPreferencesSnapshot.DEFAULT_NICK}', '${UserPreferencesSnapshot.DEFAULT_ALT_NICK}', '${UserPreferencesSnapshot.DEFAULT_IDENT}', '${UserPreferencesSnapshot.DEFAULT_REAL_NAME}', '${DefaultServerPresets.BDCHAT_DEFAULT_AUTO_JOIN}', '${DefaultServerPresets.BDCHAT_FALLBACK_PORTS_CSV}')
                        """.trimIndent()
                    )
                }
            })
            .build()
    }

    @Provides
    fun provideServerDao(db: VillainMircDatabase): ServerDao = db.serverDao()

    @Provides
    fun provideChannelDao(db: VillainMircDatabase): ChannelDao = db.channelDao()

    @Provides
    fun provideChatMessageDao(db: VillainMircDatabase): ChatMessageDao = db.chatMessageDao()

    @Provides
    fun provideModerationConfigDao(db: VillainMircDatabase): ModerationConfigDao = db.moderationConfigDao()

    @Provides
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

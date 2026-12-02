package com.villain.mirc.core.storage.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.villain.mirc.core.storage.db.DefaultServerPresets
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

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VillainMircDatabase {
        return Room.databaseBuilder(
            context,
            VillainMircDatabase::class.java,
            "villain_mirc.db",
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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

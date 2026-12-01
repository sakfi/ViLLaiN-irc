package com.villain.mirc.core.storage.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.villain.mirc.core.storage.db.VillainMircDatabase
import com.villain.mirc.core.storage.db.dao.ChannelDao
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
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

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VillainMircDatabase {
        return Room.databaseBuilder(
            context,
            VillainMircDatabase::class.java,
            "villain_mirc.db",
        )
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    // Pre-seed default non-sensitive BDCHAT server entry (zero credentials)
                    db.execSQL(
                        """
                        INSERT INTO servers (name, network, host, port, useTls, isDefault, autoConnect, nick, altNick, ident, realName)
                        VALUES ('BdC Primary', 'BDCHAT', 'irc.bdchat.com', 9000, 0, 1, 0, 'V-irc_User', 'V-irc_User2', 'ViLLaiN_Irc', 'ViLLaiN Irc Android')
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

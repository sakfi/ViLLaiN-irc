package com.villain.mirc.core.storage.db

import androidx.room.Database
import androidx.room.RoomDatabase
import com.villain.mirc.core.storage.db.dao.ChannelDao
import com.villain.mirc.core.storage.db.dao.ChatMessageDao
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.dao.ServerDao
import com.villain.mirc.core.storage.db.entity.BadNickEntity
import com.villain.mirc.core.storage.db.entity.BanLogEntity
import com.villain.mirc.core.storage.db.entity.BanPatternEntity
import com.villain.mirc.core.storage.db.entity.ChannelEntity
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.ChatMessageFtsEntity
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.KickMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.ThreatScoreEntity
import com.villain.mirc.core.storage.db.entity.UserLevelEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity

@Database(
    entities = [
        ServerEntity::class,
        ChannelEntity::class,
        ChatMessageEntity::class,
        ChatMessageFtsEntity::class,
        IgnoreRuleEntity::class,
        UserLevelEntity::class,
        WhitelistEntity::class,
        BadNickEntity::class,
        BanPatternEntity::class,
        KickMessageEntity::class,
        BanLogEntity::class,
        ThreatScoreEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class VillainMircDatabase : RoomDatabase() {
    abstract fun serverDao(): ServerDao
    abstract fun channelDao(): ChannelDao
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun moderationConfigDao(): ModerationConfigDao
}

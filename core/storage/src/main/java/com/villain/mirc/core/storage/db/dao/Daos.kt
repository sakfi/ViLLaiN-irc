package com.villain.mirc.core.storage.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.villain.mirc.core.storage.db.entity.BadNickEntity
import com.villain.mirc.core.storage.db.entity.BanLogEntity
import com.villain.mirc.core.storage.db.entity.BanPatternEntity
import com.villain.mirc.core.storage.db.entity.ChannelEntity
import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.KickMessageEntity
import com.villain.mirc.core.storage.db.entity.ServerEntity
import com.villain.mirc.core.storage.db.entity.ThreatScoreEntity
import com.villain.mirc.core.storage.db.entity.UserLevelEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerDao {
    @Query("SELECT * FROM servers ORDER BY isDefault DESC, network ASC, name ASC")
    fun observeAll(): Flow<List<ServerEntity>>

    @Query("SELECT * FROM servers")
    suspend fun getAll(): List<ServerEntity>

    @Upsert
    suspend fun insertAll(servers: List<ServerEntity>)

    @Upsert
    suspend fun insert(server: ServerEntity): Long

    @Query("DELETE FROM servers WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels WHERE serverId = :serverId ORDER BY name ASC")
    fun observeByServer(serverId: Long): Flow<List<ChannelEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(channels: List<ChannelEntity>)
}

@Dao
interface ChatMessageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<ChatMessageEntity>)

    @Query(
        "SELECT * FROM chat_messages WHERE serverId = :serverId AND LOWER(bufferName) = LOWER(:bufferName) " +
            "ORDER BY timestampMillis DESC, id DESC LIMIT :limit"
    )
    fun observeRecent(serverId: Long, bufferName: String, limit: Int = 500): Flow<List<ChatMessageEntity>>

    @Query(
        "SELECT * FROM chat_messages WHERE serverId = :serverId AND LOWER(bufferName) = LOWER(:bufferName) " +
            "ORDER BY timestampMillis DESC, id DESC LIMIT :limit"
    )
    suspend fun getRecentForBuffer(serverId: Long, bufferName: String, limit: Int = 500): List<ChatMessageEntity>

    @Query(
        "SELECT chat_messages.* FROM chat_messages " +
            "JOIN chat_messages_fts ON chat_messages.id = chat_messages_fts.rowid " +
            "WHERE chat_messages_fts MATCH :query ORDER BY chat_messages.timestampMillis DESC LIMIT :limit"
    )
    suspend fun searchFullText(query: String, limit: Int = 200): List<ChatMessageEntity>

    @Query(
        "SELECT * FROM chat_messages WHERE timestampMillis BETWEEN :startMillis AND :endMillis " +
            "ORDER BY bufferName ASC, timestampMillis ASC"
    )
    suspend fun getMessagesInRange(startMillis: Long, endMillis: Long): List<ChatMessageEntity>

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun countAll(): Int

    @Query("DELETE FROM chat_messages WHERE timestampMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query(
        "DELETE FROM chat_messages WHERE id NOT IN (" +
            "SELECT id FROM chat_messages ORDER BY timestampMillis DESC, id DESC LIMIT :maxRows" +
            ")"
    )
    suspend fun pruneToMaxRows(maxRows: Int): Int

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ModerationConfigDao {
    @Query("SELECT * FROM ignore_rules ORDER BY network ASC, hostmask ASC")
    fun observeIgnores(): Flow<List<IgnoreRuleEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIgnores(rules: List<IgnoreRuleEntity>)

    @Query("DELETE FROM ignore_rules WHERE id = :id")
    suspend fun deleteIgnoreById(id: Long)

    @Query("SELECT * FROM user_levels ORDER BY levelName ASC")
    fun observeUserLevels(): Flow<List<UserLevelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUserLevels(levels: List<UserLevelEntity>)

    @Query("SELECT * FROM whitelist_entries ORDER BY entry ASC")
    fun observeWhitelist(): Flow<List<WhitelistEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWhitelist(entries: List<WhitelistEntity>)

    @Query("DELETE FROM whitelist_entries WHERE id = :id")
    suspend fun deleteWhitelistById(id: Long)

    @Query("SELECT * FROM bad_nicks ORDER BY pattern ASC")
    fun observeBadNicks(): Flow<List<BadNickEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBadNicks(patterns: List<BadNickEntity>)

    @Query("SELECT * FROM ban_patterns ORDER BY pattern ASC")
    fun observeBanPatterns(): Flow<List<BanPatternEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBanPatterns(patterns: List<BanPatternEntity>)

    @Query("SELECT * FROM kick_messages")
    fun observeKickMessages(): Flow<List<KickMessageEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertKickMessages(messages: List<KickMessageEntity>)

    @Query("SELECT * FROM ban_logs ORDER BY bannedAtMillis DESC LIMIT 500")
    fun observeBanLogs(): Flow<List<BanLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBanLog(log: BanLogEntity): Long

    @Query("UPDATE ban_logs SET unbanned = 1 WHERE LOWER(channel) = LOWER(:channel) AND LOWER(hostmask) = LOWER(:hostmask) AND unbanned = 0")
    suspend fun markBanUnbanned(channel: String, hostmask: String)

    @Query("SELECT * FROM threat_scores ORDER BY score DESC")
    fun observeThreatScores(): Flow<List<ThreatScoreEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertThreatScore(score: ThreatScoreEntity)
}

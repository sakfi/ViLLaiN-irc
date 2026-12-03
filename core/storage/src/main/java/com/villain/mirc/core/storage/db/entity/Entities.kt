package com.villain.mirc.core.storage.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import com.villain.mirc.core.storage.db.MircControlCodeStripper

@Entity(tableName = "servers")
data class ServerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val network: String,
    val host: String,
    val port: Int,
    val useTls: Boolean = false,
    val isDefault: Boolean = false,
    val autoConnect: Boolean = false,
    val nick: String = "Vill_User",
    val altNick: String = "Vill_user2",
    val ident: String = "Vill_User",
    val realName: String = "ViLLaiN Irc Android",
    @ColumnInfo(defaultValue = "") val autoJoinChannels: String = "",
    @ColumnInfo(defaultValue = "0") val autoIdentifyEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "NICKSERV") val identifyMethod: String = "NICKSERV",
    @ColumnInfo(defaultValue = "") val identifyAccount: String = "",
    @ColumnInfo(defaultValue = "NickServ") val nickServService: String = "NickServ",
    @ColumnInfo(defaultValue = "1200") val identifyDelayMs: Long = 1_200L,
    @ColumnInfo(defaultValue = "") val fallbackPorts: String = "",
) {
    fun resolvedFallbackPorts(): List<Int> {
        val ports = LinkedHashSet<Int>()
        if (port in 1..65535) ports.add(port)
        fallbackPorts.split(',', ';', ' ')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..65535 }
            .forEach { ports.add(it) }
        return ports.toList()
    }
}

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = ServerEntity::class,
            parentColumns = ["id"],
            childColumns = ["serverId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["serverId", "name"], unique = true)],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: Long,
    val name: String,
    val topic: String = "",
    val autoJoin: Boolean = false,
    val unreadCount: Int = 0,
    val lastReadMessageId: Long = 0,
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [
        ForeignKey(
            entity = ServerEntity::class,
            parentColumns = ["id"],
            childColumns = ["serverId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["serverId", "bufferName", "timestampMillis"]),
        Index(value = ["timestampMillis"]),
    ],
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val serverId: Long,
    val bufferName: String,
    val senderNick: String,
    val senderHost: String = "",
    val content: String,
    @ColumnInfo(defaultValue = "")
    val plainContent: String = MircControlCodeStripper.strip(content),
    val messageType: String = "PRIVMSG",
    val timestampMillis: Long,
)

@Fts4(contentEntity = ChatMessageEntity::class)
@Entity(tableName = "chat_messages_fts")
data class ChatMessageFtsEntity(
    @ColumnInfo(name = "bufferName") val bufferName: String,
    @ColumnInfo(name = "senderNick") val senderNick: String,
    @ColumnInfo(name = "plainContent") val plainContent: String,
)

@Entity(
    tableName = "ignore_rules",
    indices = [Index(value = ["hostmask", "network"], unique = true)],
)
data class IgnoreRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hostmask: String,
    val network: String,
    val flags: String,
)

@Entity(
    tableName = "user_levels",
    indices = [Index(value = ["levelName", "hostmask"], unique = true)],
)
data class UserLevelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val levelName: String,
    val hostmask: String,
)

@Entity(
    tableName = "whitelist_entries",
    indices = [Index(value = ["entry"], unique = true)],
)
data class WhitelistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entry: String,
    val entryType: String = "NICK_OR_TOKEN",
)

@Entity(
    tableName = "bad_nicks",
    indices = [Index(value = ["pattern"], unique = true)],
)
data class BadNickEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val isRegex: Boolean = false,
)

@Entity(
    tableName = "ban_patterns",
    indices = [Index(value = ["pattern"], unique = true)],
)
data class BanPatternEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val isRegex: Boolean = false,
)

@Entity(
    tableName = "kick_messages",
    indices = [Index(value = ["message"], unique = true)],
)
data class KickMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val message: String,
)

@Entity(
    tableName = "ban_logs",
    indices = [
        Index(value = ["channel", "bannedAtMillis"]),
        Index(value = ["bannedAtMillis"]),
    ],
)
data class BanLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channel: String,
    val nick: String,
    val hostmask: String,
    val reason: String,
    val bannedAtMillis: Long,
    val unbanAtMillis: Long,
    val unbanned: Boolean = false,
)

@Entity(
    tableName = "threat_scores",
    indices = [Index(value = ["score"])],
)
data class ThreatScoreEntity(
    @PrimaryKey val hostOrNick: String,
    val score: Int,
    val lastUpdatedMillis: Long,
    val reasons: String,
)

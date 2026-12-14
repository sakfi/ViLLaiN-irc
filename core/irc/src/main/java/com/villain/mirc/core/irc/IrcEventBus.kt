package com.villain.mirc.core.irc

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class Hostmask(
    val nick: String,
    val user: String = "",
    val host: String = "",
) {
    val full: String
        get() = if (user.isNotEmpty() || host.isNotEmpty()) "$nick!$user@$host" else nick

    companion object {
        fun parse(prefix: String): Hostmask {
            val bang = prefix.indexOf('!')
            val at = prefix.indexOf('@')
            return when {
                bang > 0 && at > bang -> Hostmask(
                    nick = prefix.substring(0, bang),
                    user = prefix.substring(bang + 1, at),
                    host = prefix.substring(at + 1),
                )
                at > 0 -> Hostmask(
                    nick = prefix.substring(0, at),
                    host = prefix.substring(at + 1),
                )
                else -> Hostmask(nick = prefix)
            }
        }
    }
}

sealed interface IrcEvent {
    val serverId: Long
    val timestampMillis: Long

    data class Connecting(
        override val serverId: Long,
        val host: String,
        val port: Int,
        val useTls: Boolean,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Connected(
        override val serverId: Long,
        val serverName: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Registered(
        override val serverId: Long,
        val currentNick: String,
        val networkName: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Disconnected(
        override val serverId: Long,
        val reason: String,
        val willReconnect: Boolean = false,
        val userInitiated: Boolean = false,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class RawLine(
        override val serverId: Long,
        val direction: Direction,
        val line: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent {
        enum class Direction { IN, OUT }
    }

    data class PrivMsg(
        override val serverId: Long,
        val target: String,
        val senderNick: String,
        val senderHost: String,
        val message: String,
        val isAction: Boolean = false,
        val tags: Map<String, String> = emptyMap(),
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Notice(
        override val serverId: Long,
        val target: String,
        val senderNick: String,
        val senderHost: String,
        val message: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Ctcp(
        override val serverId: Long,
        val target: String,
        val senderNick: String,
        val senderHost: String,
        val command: String,
        val args: String,
        val isReply: Boolean = false,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Join(
        override val serverId: Long,
        val channel: String,
        val nick: String,
        val host: String,
        val account: String? = null,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Part(
        override val serverId: Long,
        val channel: String,
        val nick: String,
        val reason: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Quit(
        override val serverId: Long,
        val nick: String,
        val reason: String,
        val channels: List<String> = emptyList(),
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class Kick(
        override val serverId: Long,
        val channel: String,
        val kickerNick: String,
        val targetNick: String,
        val reason: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class NickChange(
        override val serverId: Long,
        val oldNick: String,
        val newNick: String,
        val channels: List<String> = emptyList(),
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class ModeChange(
        override val serverId: Long,
        val target: String,
        val setterNick: String,
        val modes: String,
        val args: List<String>,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class TopicChange(
        override val serverId: Long,
        val channel: String,
        val topic: String,
        val setter: String? = null,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class WhoReply(
        override val serverId: Long,
        val channel: String,
        val nick: String,
        val user: String,
        val host: String,
        val flags: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class BanListEntry(
        override val serverId: Long,
        val channel: String,
        val mask: String,
        val setBy: String,
        val setAtEpochSec: Long,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class LagUpdate(
        override val serverId: Long,
        val lagMs: Long,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent

    data class SystemNotice(
        override val serverId: Long,
        val text: String,
        override val timestampMillis: Long = System.currentTimeMillis(),
    ) : IrcEvent
}

@Singleton
class IrcEventBus @Inject constructor() {
    private val _events = MutableSharedFlow<IrcEvent>(extraBufferCapacity = 512)
    val events: SharedFlow<IrcEvent> = _events.asSharedFlow()

    fun emit(event: IrcEvent) {
        _events.tryEmit(event)
    }
}

package com.villain.mirc.core.irc.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    REGISTERED,
}

data class IalEntry(
    val nick: String,
    val user: String = "",
    val host: String = "",
    val account: String? = null,
) {
    val identAtHost: String
        get() = if (user.isNotEmpty() && host.isNotEmpty()) "$user@$host" else host
}

enum class ChannelRank(val prefix: Char?, val modeChar: Char?) {
    NONE(null, null),
    VOICE('+', 'v'),
    HALFOP('%', 'h'),
    OP('@', 'o'),
    ADMIN('&', 'a'),
    OWNER('~', 'q');

    val isChannelOp: Boolean
        get() = ordinal >= HALFOP.ordinal

    val canManageHigherRanks: Boolean
        get() = ordinal >= ADMIN.ordinal
}

data class ChannelUser(
    val nick: String,
    val modes: Set<Char> = emptySet(), // e.g. 'o', 'h', 'v', 'a', 'q'
) {
    val rank: ChannelRank
        get() = when {
            'q' in modes -> ChannelRank.OWNER
            'a' in modes -> ChannelRank.ADMIN
            'o' in modes -> ChannelRank.OP
            'h' in modes -> ChannelRank.HALFOP
            'v' in modes -> ChannelRank.VOICE
            else -> ChannelRank.NONE
        }

    val highestPrefix: Char?
        get() = rank.prefix

    val displayName: String
        get() = highestPrefix?.let { "$it$nick" } ?: nick
}

data class BanEntry(
    val mask: String,
    val setBy: String = "",
    val setAtEpochSec: Long = 0L,
)

data class ChannelRuntimeState(
    val name: String,
    val topic: String = "",
    val modes: Set<Char> = emptySet(),
    val channelKey: String? = null,
    val userLimit: Int? = null,
    val users: Map<String, ChannelUser> = emptyMap(), // key: lowercase nick
    val bans: List<BanEntry> = emptyList(),
) {
    val formattedModes: String
        get() {
            if (modes.isEmpty()) return ""
            val ordered = modes.sortedBy { it }
            val flagStr = "+${ordered.joinToString("")}"
            val extras = buildList {
                if ('k' in modes && !channelKey.isNullOrBlank()) add(channelKey)
                if ('l' in modes && userLimit != null) add(userLimit.toString())
            }
            return if (extras.isEmpty()) flagStr else "$flagStr ${extras.joinToString(" ")}"
        }
}

data class ServerRuntimeState(
    val serverId: Long,
    val networkName: String = "",
    val currentNick: String = "",
    val status: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val activePort: Int? = null,
    val lagMs: Long? = null,
    val modesPerLine: Int = 4,
    val isIrcOp: Boolean = false,
    val ial: Map<String, IalEntry> = emptyMap(), // key: lowercase nick
    val channels: Map<String, ChannelRuntimeState> = emptyMap(), // key: lowercase channel
)

/**
 * Thread-safe, immutable-snapshot IAL (Internal Address List), IBL (Internal Ban List),
 * and channel nicklist/mode state tracker.
 */
@Singleton
class IrcStateTracker @Inject constructor() {

    private val _servers = MutableStateFlow<Map<Long, ServerRuntimeState>>(emptyMap())
    val servers: StateFlow<Map<Long, ServerRuntimeState>> = _servers.asStateFlow()

    fun updateStatus(
        serverId: Long,
        status: ConnectionStatus,
        networkName: String? = null,
        nick: String? = null,
        activePort: Int? = null,
    ) {
        updateServer(serverId) { cur ->
            val reset = status == ConnectionStatus.DISCONNECTED
            cur.copy(
                status = status,
                networkName = networkName ?: cur.networkName,
                currentNick = nick ?: cur.currentNick,
                activePort = if (reset) null else (activePort ?: cur.activePort),
                channels = if (reset) emptyMap() else cur.channels,
                lagMs = if (reset) null else cur.lagMs,
                isIrcOp = if (reset) false else cur.isIrcOp,
            )
        }
    }

    fun setIrcOp(serverId: Long, isOp: Boolean) {
        updateServer(serverId) { it.copy(isIrcOp = isOp) }
    }

    /**
     * Handles RPL_WHOISOPERATOR (313): grants network-wide IRCop status when the WHOIS target
     * matches our own active nickname.
     */
    fun onWhoisOperator(serverId: Long, nick: String) {
        if (nick.isBlank()) return
        updateServer(serverId) { cur ->
            if (cur.currentNick.isNotBlank() && nick.equals(cur.currentNick, ignoreCase = true)) {
                cur.copy(isIrcOp = true)
            } else {
                cur
            }
        }
    }

    /**
     * Handles user MODE lines (e.g. `:nick MODE nick :+oO` or `-o`).
     * Grants IRCop on `+o`, `+O`, `+a`, `+A`, or `+N` for our own nick; resets to `false` on `-o`/`-O`.
     */
    fun onUserMode(serverId: Long, targetNick: String, modeString: String) {
        if (targetNick.isBlank() || modeString.isBlank()) return
        updateServer(serverId) { cur ->
            if (cur.currentNick.isBlank() || !targetNick.equals(cur.currentNick, ignoreCase = true)) {
                return@updateServer cur
            }
            var ircOp = cur.isIrcOp
            var adding = true
            for (ch in modeString) {
                when (ch) {
                    '+' -> adding = true
                    '-' -> adding = false
                    'o', 'O' -> ircOp = adding
                    'a', 'A', 'N' -> if (adding) ircOp = true
                }
            }
            if (ircOp == cur.isIrcOp) cur else cur.copy(isIrcOp = ircOp)
        }
    }

    fun updateLag(serverId: Long, lagMs: Long) {
        updateServer(serverId) { it.copy(lagMs = lagMs) }
    }

    fun updateModesPerLine(serverId: Long, modesPerLine: Int) {
        updateServer(serverId) { it.copy(modesPerLine = modesPerLine.coerceIn(1, 12)) }
    }

    fun updateIal(serverId: Long, nick: String, user: String = "", host: String = "", account: String? = null) {
        val key = nick.lowercase()
        updateServer(serverId) { cur ->
            val existing = cur.ial[key]
            val merged = IalEntry(
                nick = nick,
                user = user.ifEmpty { existing?.user.orEmpty() },
                host = host.ifEmpty { existing?.host.orEmpty() },
                account = account ?: existing?.account,
            )
            cur.copy(ial = cur.ial + (key to merged))
        }
    }

    fun onJoin(serverId: Long, channel: String, nick: String, user: String = "", host: String = "", account: String? = null) {
        val chanKey = channel.lowercase()
        val nickKey = nick.lowercase()
        updateServer(serverId) { cur ->
            val existingChan = cur.channels[chanKey] ?: ChannelRuntimeState(name = channel)
            val existingUser = existingChan.users[nickKey] ?: ChannelUser(nick = nick)
            val updatedChan = existingChan.copy(users = existingChan.users + (nickKey to existingUser))

            val existingIal = cur.ial[nickKey]
            val updatedIal = IalEntry(
                nick = nick,
                user = user.ifEmpty { existingIal?.user.orEmpty() },
                host = host.ifEmpty { existingIal?.host.orEmpty() },
                account = account ?: existingIal?.account,
            )
            cur.copy(
                ial = cur.ial + (nickKey to updatedIal),
                channels = cur.channels + (chanKey to updatedChan),
            )
        }
    }

    fun onPartOrKick(serverId: Long, channel: String, nick: String, isSelf: Boolean) {
        val chanKey = channel.lowercase()
        val nickKey = nick.lowercase()
        updateServer(serverId) { cur ->
            if (isSelf) {
                cur.copy(channels = cur.channels - chanKey)
            } else {
                val chan = cur.channels[chanKey] ?: return@updateServer cur
                cur.copy(channels = cur.channels + (chanKey to chan.copy(users = chan.users - nickKey)))
            }
        }
    }

    fun onQuit(serverId: Long, nick: String): List<String> {
        val nickKey = nick.lowercase()
        var affectedChannels: List<String> = emptyList()
        updateServer(serverId) { cur ->
            val matched = mutableListOf<String>()
            val updatedChannels = cur.channels.mapValues { (_, chan) ->
                if (nickKey in chan.users) {
                    matched.add(chan.name)
                    chan.copy(users = chan.users - nickKey)
                } else {
                    chan
                }
            }
            affectedChannels = matched
            cur.copy(channels = updatedChannels, ial = cur.ial - nickKey)
        }
        return affectedChannels
    }

    fun onNickChange(serverId: Long, oldNick: String, newNick: String, isSelf: Boolean): List<String> {
        val oldKey = oldNick.lowercase()
        val newKey = newNick.lowercase()
        var affectedChannels: List<String> = emptyList()
        updateServer(serverId) { cur ->
            val oldIal = cur.ial[oldKey]
            val newIalMap = if (oldIal != null) {
                (cur.ial - oldKey) + (newKey to oldIal.copy(nick = newNick))
            } else {
                cur.ial
            }
            val matched = mutableListOf<String>()
            val updatedChannels = cur.channels.mapValues { (_, chan) ->
                val user = chan.users[oldKey] ?: return@mapValues chan
                matched.add(chan.name)
                chan.copy(users = (chan.users - oldKey) + (newKey to user.copy(nick = newNick)))
            }
            affectedChannels = matched
            cur.copy(
                currentNick = if (isSelf) newNick else cur.currentNick,
                ial = newIalMap,
                channels = updatedChannels,
            )
        }
        return affectedChannels
    }

    fun onNamesReply(serverId: Long, channel: String, prefixedNicks: List<String>) {
        val chanKey = channel.lowercase()
        updateServer(serverId) { cur ->
            val chan = cur.channels[chanKey] ?: ChannelRuntimeState(name = channel)
            val mutableUsers = chan.users.toMutableMap()
            for (token in prefixedNicks) {
                if (token.isBlank()) continue
                val modes = mutableSetOf<Char>()
                var i = 0
                while (i < token.length) {
                    val modeChar = prefixToMode(token[i]) ?: break
                    modes.add(modeChar)
                    i++
                }
                val cleanNick = token.substring(i)
                if (cleanNick.isNotEmpty()) {
                    val key = cleanNick.lowercase()
                    val existing = mutableUsers[key]
                    mutableUsers[key] = ChannelUser(
                        nick = cleanNick,
                        modes = (existing?.modes.orEmpty()) + modes,
                    )
                }
            }
            cur.copy(channels = cur.channels + (chanKey to chan.copy(users = mutableUsers)))
        }
    }

    fun onTopicChange(serverId: Long, channel: String, topic: String) {
        val chanKey = channel.lowercase()
        updateServer(serverId) { cur ->
            val chan = cur.channels[chanKey] ?: ChannelRuntimeState(name = channel)
            cur.copy(channels = cur.channels + (chanKey to chan.copy(topic = topic)))
        }
    }

    fun onChannelMode(serverId: Long, channel: String, modeString: String, args: List<String>, setter: String = "") {
        val chanKey = channel.lowercase()
        updateServer(serverId) { cur ->
            val chan = cur.channels[chanKey] ?: return@updateServer cur
            val users = chan.users.toMutableMap()
            val bans = chan.bans.toMutableList()
            val chanModes = chan.modes.toMutableSet()
            var channelKey = chan.channelKey
            var userLimit = chan.userLimit
            var adding = true
            var argIdx = 0

            for (ch in modeString) {
                when (ch) {
                    '+' -> adding = true
                    '-' -> adding = false
                    'o', 'h', 'v', 'a', 'q' -> {
                        val targetNick = args.getOrNull(argIdx++) ?: continue
                        val key = targetNick.lowercase()
                        val existing = users[key] ?: ChannelUser(nick = targetNick)
                        val updatedModes = if (adding) existing.modes + ch else existing.modes - ch
                        users[key] = existing.copy(modes = updatedModes)
                    }
                    'b' -> {
                        val mask = args.getOrNull(argIdx++) ?: continue
                        if (adding) {
                            if (bans.none { it.mask.equals(mask, ignoreCase = true) }) {
                                bans.add(BanEntry(mask = mask, setBy = setter, setAtEpochSec = System.currentTimeMillis() / 1000))
                            }
                        } else {
                            bans.removeAll { it.mask.equals(mask, ignoreCase = true) }
                        }
                    }
                    'k' -> {
                        val keyVal = args.getOrNull(argIdx++)
                        if (adding) {
                            chanModes.add('k')
                            if (!keyVal.isNullOrBlank()) channelKey = keyVal
                        } else {
                            chanModes.remove('k')
                            channelKey = null
                        }
                    }
                    'l' -> {
                        if (adding) {
                            val lim = args.getOrNull(argIdx++)?.toIntOrNull()
                            chanModes.add('l')
                            if (lim != null) userLimit = lim
                        } else {
                            chanModes.remove('l')
                            userLimit = null
                        }
                    }
                    'e', 'I' -> {
                        argIdx++
                    }
                    else -> {
                        if (ch.isLetter()) {
                            if (adding) chanModes.add(ch) else chanModes.remove(ch)
                        }
                    }
                }
            }
            cur.copy(
                channels = cur.channels + (
                    chanKey to chan.copy(
                        modes = chanModes,
                        channelKey = channelKey,
                        userLimit = userLimit,
                        users = users,
                        bans = bans,
                    )
                )
            )
        }
    }

    fun onBanListEntry(serverId: Long, channel: String, entry: BanEntry) {
        val chanKey = channel.lowercase()
        updateServer(serverId) { cur ->
            val chan = cur.channels[chanKey] ?: ChannelRuntimeState(name = channel)
            if (chan.bans.any { it.mask.equals(entry.mask, ignoreCase = true) }) {
                cur
            } else {
                cur.copy(channels = cur.channels + (chanKey to chan.copy(bans = chan.bans + entry)))
            }
        }
    }

    /**
     * Groups nicks in [channel] sharing the same IAL host (size > 1) for Clone Scanner.
     */
    fun findClones(serverId: Long, channel: String): Map<String, List<String>> {
        val server = _servers.value[serverId] ?: return emptyMap()
        val chan = server.channels[channel.lowercase()] ?: return emptyMap()
        val byHost = linkedMapOf<String, MutableList<String>>()
        for ((nickKey, user) in chan.users) {
            val host = server.ial[nickKey]?.host?.lowercase().orEmpty()
            if (host.isNotEmpty()) {
                byHost.getOrPut(host) { mutableListOf() }.add(user.nick)
            }
        }
        return byHost.filterValues { it.size > 1 }
    }

    fun getIalEntry(serverId: Long, nick: String): IalEntry? =
        _servers.value[serverId]?.ial?.get(nick.lowercase())

    fun channelsContainingNick(serverId: Long, nick: String): List<String> {
        val nickKey = nick.lowercase()
        if (nickKey.isEmpty()) return emptyList()
        val channels = _servers.value[serverId]?.channels ?: return emptyList()
        return channels.values
            .filter { nickKey in it.users }
            .map { it.name }
    }

    fun getBans(serverId: Long, channel: String): List<BanEntry> =
        _servers.value[serverId]?.channels?.get(channel.lowercase())?.bans.orEmpty()

    fun isCurrentUserIrcOp(serverId: Long): Boolean =
        _servers.value[serverId]?.isIrcOp == true

    fun getCurrentUserChannelRank(serverId: Long, channel: String): ChannelRank {
        val srv = _servers.value[serverId] ?: return ChannelRank.NONE
        val me = srv.currentNick.lowercase()
        if (me.isBlank()) return ChannelRank.NONE
        return srv.channels[channel.lowercase()]?.users?.get(me)?.rank ?: ChannelRank.NONE
    }

    fun isCurrentUserOp(serverId: Long, channel: String): Boolean {
        val srv = _servers.value[serverId] ?: return false
        if (srv.isIrcOp) return true
        return getCurrentUserChannelRank(serverId, channel).isChannelOp
    }

    private fun prefixToMode(prefix: Char): Char? = when (prefix) {
        '~' -> 'q'
        '&' -> 'a'
        '@' -> 'o'
        '%' -> 'h'
        '+' -> 'v'
        else -> null
    }

    private fun updateServer(serverId: Long, transform: (ServerRuntimeState) -> ServerRuntimeState) {
        _servers.update { map ->
            val current = map[serverId] ?: ServerRuntimeState(serverId = serverId)
            map + (serverId to transform(current))
        }
    }
}

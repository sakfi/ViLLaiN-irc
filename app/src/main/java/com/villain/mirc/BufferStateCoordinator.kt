package com.villain.mirc

import com.villain.mirc.core.storage.db.entity.ChatMessageEntity
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChatLineItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Collections
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

data class BufferKey(
    val serverId: Long,
    val normalizedName: String,
) {
    companion object {
        const val STATUS_BUFFER = ""

        fun normalize(name: String): String = name.trim().lowercase()

        fun of(serverId: Long, name: String): BufferKey = BufferKey(serverId, normalize(name))

        fun isChannel(name: String): Boolean = name.startsWith("#") || name.startsWith("&")

        fun isPm(name: String): Boolean = name.isNotBlank() && !isChannel(name)

        fun formatUnreadBadge(count: Int): String? = when {
            count <= 0 -> null
            count > 9 -> "9+"
            else -> count.toString()
        }
    }
}

/**
 * Pure, testable coordinator for per-server buffer tabs, active buffer selection,
 * case-insensitive message history, unread counters, Room PM backfill merging,
 * one-time in-channel PM notices, and intentional-disconnect query cleanup.
 */
internal class BufferStateCoordinator(
    initialLocalMsgId: Long = System.currentTimeMillis() * 1000L,
) {
    private val localMsgId = AtomicLong(initialLocalMsgId)
    private val hydratedBuffers: MutableSet<BufferKey> = Collections.synchronizedSet(mutableSetOf())
    private val clearedAtMillis: MutableMap<BufferKey, Long> = Collections.synchronizedMap(mutableMapOf())

    private val _buffersByServer = MutableStateFlow<Map<Long, List<BufferTabItem>>>(emptyMap())
    val buffersByServer: StateFlow<Map<Long, List<BufferTabItem>>> = _buffersByServer.asStateFlow()

    private val _activeBufferByServer = MutableStateFlow<Map<Long, String>>(emptyMap())
    val activeBufferByServer: StateFlow<Map<Long, String>> = _activeBufferByServer.asStateFlow()

    private val _messagesByServerAndBuffer = MutableStateFlow<Map<Long, Map<String, List<ChatLineItem>>>>(emptyMap())
    val messagesByServerAndBuffer: StateFlow<Map<Long, Map<String, List<ChatLineItem>>>> =
        _messagesByServerAndBuffer.asStateFlow()

    private val _unreadCounts = MutableStateFlow<Map<BufferKey, Int>>(emptyMap())
    val unreadCounts: StateFlow<Map<BufferKey, Int>> = _unreadCounts.asStateFlow()

    fun activeBufferFor(serverId: Long): String = _activeBufferByServer.value[serverId].orEmpty()

    fun unreadCountFor(serverId: Long, bufferName: String): Int =
        _unreadCounts.value[BufferKey.of(serverId, bufferName)] ?: 0

    fun messagesFor(serverId: Long, bufferName: String): List<ChatLineItem> =
        _messagesByServerAndBuffer.value[serverId]?.get(BufferKey.normalize(bufferName)).orEmpty()

    fun tabsFor(serverId: Long): List<BufferTabItem> = _buffersByServer.value[serverId].orEmpty()

    fun isExplicitlyCleared(serverId: Long, bufferName: String): Boolean {
        if (bufferName.isBlank()) return false
        return BufferKey.of(serverId, bufferName) in clearedAtMillis
    }

    /**
     * Returns `true` when any non-status buffer (channel or PM/query) has not yet been hydrated
     * from Room or has an empty in-memory feed without having been explicitly cleared by the user.
     */
    fun shouldHydrateBuffer(serverId: Long, bufferName: String): Boolean {
        if (bufferName.isBlank()) return false
        val key = BufferKey.of(serverId, bufferName)
        if (key in clearedAtMillis) return false
        return key !in hydratedBuffers || messagesFor(serverId, bufferName).isEmpty()
    }

    fun shouldHydratePm(serverId: Long, bufferName: String): Boolean {
        if (!BufferKey.isPm(bufferName)) return false
        return shouldHydrateBuffer(serverId, bufferName)
    }

    fun resolveCanonicalName(serverId: Long, name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return BufferKey.STATUS_BUFFER
        val existing = _buffersByServer.value[serverId]
            ?.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
        return existing?.name ?: trimmed
    }

    fun ensureBuffer(serverId: Long, name: String): String {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || trimmed == "@UDS_Radar") return BufferKey.STATUS_BUFFER
        var canonical = trimmed
        _buffersByServer.update { map ->
            val list = map[serverId].orEmpty()
            val existing = list.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
            if (existing != null) {
                canonical = existing.name
                map
            } else {
                map + (serverId to (list + BufferTabItem(trimmed)))
            }
        }
        return canonical
    }

    /**
     * Selects a buffer (channel, PM/query, or [BufferKey.STATUS_BUFFER] `""`),
     * resets its unread count to 0, records the previous buffer's last-read marker,
     * and returns the canonical buffer name.
     */
    fun selectBuffer(serverId: Long, name: String): String {
        val trimmed = name.trim()
        val previous = _activeBufferByServer.value[serverId].orEmpty()
        val canonical = if (trimmed.isEmpty()) {
            BufferKey.STATUS_BUFFER
        } else {
            ensureBuffer(serverId, trimmed)
        }

        val targetKey = BufferKey.of(serverId, canonical)
        _unreadCounts.update { it - targetKey }

        if (!previous.equals(canonical, ignoreCase = true)) {
            val prevLastId = if (previous.isNotBlank()) {
                _messagesByServerAndBuffer.value[serverId]
                    ?.get(BufferKey.normalize(previous))
                    ?.lastOrNull()
                    ?.id ?: 0L
            } else {
                0L
            }
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                val updated = list.map { tab ->
                    when {
                        previous.isNotBlank() && tab.name.equals(previous, ignoreCase = true) ->
                            tab.copy(lastReadMessageId = prevLastId)
                        canonical.isNotBlank() && tab.name.equals(canonical, ignoreCase = true) ->
                            tab.copy(unreadCount = 0)
                        else -> tab
                    }
                }
                map + (serverId to updated)
            }
        } else if (canonical.isNotBlank()) {
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                val updated = list.map { tab ->
                    if (tab.name.equals(canonical, ignoreCase = true)) tab.copy(unreadCount = 0) else tab
                }
                map + (serverId to updated)
            }
        }

        _activeBufferByServer.update { it + (serverId to canonical) }
        return canonical
    }

    /**
     * Routes an incoming IRC PRIVMSG (channel or PM/query).
     * For PMs received while the user is viewing a channel tab and the sender's PM unread count was 0,
     * appends a one-time tappable local notice `"* <nick> sent you a new message"` to the active channel.
     */
    fun onIncomingPrivMsg(
        serverId: Long,
        target: String,
        senderNick: String,
        message: String,
        isAction: Boolean,
        timestampMillis: Long,
        currentNick: String,
        maxLines: Int,
    ) {
        val isChan = BufferKey.isChannel(target)
        val rawBuf = if (isChan) target else senderNick
        val canonicalBuf = ensureBuffer(serverId, rawBuf)
        val active = _activeBufferByServer.value[serverId].orEmpty()
        val isViewingTarget = active.equals(canonicalBuf, ignoreCase = true)
        val pmKey = BufferKey.of(serverId, canonicalBuf)
        val previousUnread = _unreadCounts.value[pmKey] ?: 0

        appendLine(
            serverId = serverId,
            bufferName = canonicalBuf,
            sender = senderNick,
            content = message,
            type = if (isAction) "ACTION" else "PRIVMSG",
            ts = timestampMillis,
            maxLines = maxLines,
        )

        val isSelf = senderNick.equals(currentNick, ignoreCase = true)
        if (!isChan && !isSelf && !isViewingTarget && BufferKey.isChannel(active) && previousUnread == 0) {
            appendLine(
                serverId = serverId,
                bufferName = active,
                sender = "*",
                content = "* $senderNick sent you a new message",
                type = "PM_NOTICE",
                ts = timestampMillis,
                maxLines = maxLines,
                actionBufferTarget = canonicalBuf,
                incrementUnreadIfInactive = false,
            )
        }
    }

    fun appendLine(
        serverId: Long,
        bufferName: String,
        sender: String,
        content: String,
        type: String,
        ts: Long = System.currentTimeMillis(),
        maxLines: Int = 500,
        actionBufferTarget: String? = null,
        incrementUnreadIfInactive: Boolean = true,
    ) {
        val canonical = if (bufferName.isNotBlank()) {
            ensureBuffer(serverId, bufferName)
        } else {
            BufferKey.STATUS_BUFFER
        }
        val key = BufferKey.normalize(canonical)
        val clampedMax = maxLines.coerceIn(100, 5000)
        val item = ChatLineItem(
            id = localMsgId.incrementAndGet(),
            bufferName = canonical,
            senderNick = sender,
            content = content,
            messageType = type,
            timestampMillis = ts,
            actionBufferTarget = actionBufferTarget,
        )
        _messagesByServerAndBuffer.update { outer ->
            val serverMap = outer[serverId].orEmpty()
            val current = serverMap[key].orEmpty()
            val updated = if (current.size >= clampedMax) {
                current.drop(current.size - (clampedMax - 1)) + item
            } else {
                current + item
            }
            outer + (serverId to (serverMap + (key to updated)))
        }

        val currentActive = _activeBufferByServer.value[serverId].orEmpty()
        if (incrementUnreadIfInactive && canonical.isNotBlank() && !currentActive.equals(canonical, ignoreCase = true)) {
            val unreadKey = BufferKey.of(serverId, canonical)
            val newCount = (_unreadCounts.value[unreadKey] ?: 0) + 1
            _unreadCounts.update { it + (unreadKey to newCount) }
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                val updated = list.map {
                    if (it.name.equals(canonical, ignoreCase = true)) it.copy(unreadCount = newCount) else it
                }
                map + (serverId to updated)
            }
        }
    }

    /**
     * Merges persisted Room messages (returned newest-first from DAO) with live in-memory messages
     * for any buffer (channel or PM/query), deduplicating overlapping entries and preserving
     * chronological order without overwriting live lines.
     */
    fun mergePersistedHistory(
        serverId: Long,
        bufferName: String,
        persistedNewestFirst: List<ChatMessageEntity>,
        maxLines: Int = 500,
    ) {
        val canonical = resolveCanonicalName(serverId, bufferName)
        val normKey = BufferKey.normalize(canonical)
        val bufKey = BufferKey(serverId, normKey)
        hydratedBuffers.add(bufKey)

        if (persistedNewestFirst.isEmpty()) return

        val cutoff = clearedAtMillis[bufKey]
        val eligible = if (cutoff != null) {
            persistedNewestFirst.filter { it.timestampMillis > cutoff }
        } else {
            persistedNewestFirst
        }
        if (eligible.isEmpty()) return

        val clampedMax = maxLines.coerceIn(100, 5000)
        val persistedItems = eligible.asReversed().map { entity ->
            ChatLineItem(
                id = -entity.id,
                bufferName = canonical,
                senderNick = entity.senderNick,
                content = entity.content,
                messageType = entity.messageType,
                timestampMillis = entity.timestampMillis,
            )
        }

        _messagesByServerAndBuffer.update { outer ->
            val serverMap = outer[serverId].orEmpty()
            val live = serverMap[normKey].orEmpty()
            val merged = mergeAndDeduplicate(persistedItems, live, clampedMax)
            outer + (serverId to (serverMap + (normKey to merged)))
        }
    }

    fun updateTopic(serverId: Long, channel: String, topic: String) {
        _buffersByServer.update { map ->
            val list = map[serverId].orEmpty()
            val updated = list.map {
                if (it.name.equals(channel, ignoreCase = true)) it.copy(topic = topic) else it
            }
            map + (serverId to updated)
        }
    }

    fun removeBuffer(serverId: Long, name: String) {
        val normKey = BufferKey.normalize(name)
        val bufKey = BufferKey(serverId, normKey)
        hydratedBuffers.remove(bufKey)
        clearedAtMillis.remove(bufKey)
        _unreadCounts.update { it - bufKey }
        val remaining = _buffersByServer.value[serverId].orEmpty()
            .filterNot { it.name.equals(name, ignoreCase = true) }
        _buffersByServer.update { it + (serverId to remaining) }
        if (_activeBufferByServer.value[serverId].equals(name, ignoreCase = true)) {
            val next = remaining.firstOrNull { BufferKey.isChannel(it.name) }?.name
                ?: remaining.firstOrNull()?.name
                ?: BufferKey.STATUS_BUFFER
            _activeBufferByServer.update { it + (serverId to next) }
        }
    }

    fun closePmBuffer(serverId: Long, nick: String) {
        val normKey = BufferKey.normalize(nick)
        val bufKey = BufferKey(serverId, normKey)
        hydratedBuffers.remove(bufKey)
        clearedAtMillis.remove(bufKey)
        _unreadCounts.update { it - bufKey }
        _messagesByServerAndBuffer.update { outer ->
            val serverMap = outer[serverId].orEmpty()
            outer + (serverId to (serverMap - normKey))
        }
        val remaining = _buffersByServer.value[serverId].orEmpty()
            .filterNot { it.name.equals(nick, ignoreCase = true) }
        _buffersByServer.update { it + (serverId to remaining) }
        if (_activeBufferByServer.value[serverId].equals(nick, ignoreCase = true)) {
            val next = remaining.firstOrNull { BufferKey.isChannel(it.name) }?.name
                ?: BufferKey.STATUS_BUFFER
            _activeBufferByServer.update { it + (serverId to next) }
        }
    }

    fun clearBufferLogs(serverId: Long, bufferName: String) {
        val normKey = BufferKey.normalize(bufferName)
        val bufKey = BufferKey(serverId, normKey)
        if (bufferName.isNotBlank()) {
            hydratedBuffers.add(bufKey)
            clearedAtMillis[bufKey] = System.currentTimeMillis()
        }
        _unreadCounts.update { it - bufKey }
        _messagesByServerAndBuffer.update { outer ->
            val serverMap = outer[serverId].orEmpty()
            outer + (serverId to (serverMap - normKey))
        }
        if (bufferName.isNotBlank()) {
            _buffersByServer.update { map ->
                val list = map[serverId].orEmpty()
                map + (serverId to list.map {
                    if (it.name.equals(bufferName, ignoreCase = true)) it.copy(unreadCount = 0) else it
                })
            }
        }
    }

    fun clearAllMessages() {
        hydratedBuffers.clear()
        clearedAtMillis.clear()
        _messagesByServerAndBuffer.value = emptyMap()
        _unreadCounts.value = emptyMap()
        _buffersByServer.update { map ->
            map.mapValues { (_, list) -> list.map { it.copy(unreadCount = 0) } }
        }
    }

    fun clearChannelBuffers(serverId: Long) {
        val currentList = _buffersByServer.value[serverId].orEmpty()
        val removedChannels = currentList.filter { BufferKey.isChannel(it.name) }
        val remaining = currentList.filterNot { BufferKey.isChannel(it.name) }
        _buffersByServer.update { it + (serverId to remaining) }
        if (removedChannels.isNotEmpty()) {
            val keysToRemove = removedChannels.map { BufferKey.of(serverId, it.name) }.toSet()
            hydratedBuffers.removeAll(keysToRemove)
            keysToRemove.forEach { clearedAtMillis.remove(it) }
            _unreadCounts.update { it - keysToRemove }
        }
        val active = _activeBufferByServer.value[serverId].orEmpty()
        if (BufferKey.isChannel(active)) {
            val next = remaining.firstOrNull()?.name ?: BufferKey.STATUS_BUFFER
            _activeBufferByServer.update { it + (serverId to next) }
        }
    }

    /**
     * Closes and removes all open PM/query buffers for [serverId].
     * Called ONLY on intentional user-initiated disconnects (never during auto-reconnect).
     */
    fun closeQueryBuffers(serverId: Long) {
        val currentList = _buffersByServer.value[serverId].orEmpty()
        val removedPms = currentList.filter { BufferKey.isPm(it.name) }
        val remaining = currentList.filterNot { BufferKey.isPm(it.name) }

        val pmKeys = removedPms.map { BufferKey.of(serverId, it.name) }.toSet()
        val pmNormNames = removedPms.map { BufferKey.normalize(it.name) }.toSet()

        hydratedBuffers.removeAll(pmKeys)
        pmKeys.forEach { clearedAtMillis.remove(it) }
        if (pmKeys.isNotEmpty()) {
            _unreadCounts.update { it - pmKeys }
        }
        if (pmNormNames.isNotEmpty()) {
            _messagesByServerAndBuffer.update { outer ->
                val serverMap = outer[serverId].orEmpty()
                outer + (serverId to (serverMap - pmNormNames))
            }
        }

        _buffersByServer.update { it + (serverId to remaining) }

        val active = _activeBufferByServer.value[serverId].orEmpty()
        if (BufferKey.isPm(active)) {
            _activeBufferByServer.update { it + (serverId to BufferKey.STATUS_BUFFER) }
        }
    }

    /**
     * Handles an IRC disconnect lifecycle event for [serverId]:
     * - Unexpected drop with auto-reconnect (`willReconnect == true`): keeps all channel & PM tabs and history intact.
     * - Intentional disconnect (`userInitiated == true && !willReconnect`): clears channels and auto-closes all PM tabs,
     *   switching focus to [BufferKey.STATUS_BUFFER] (`""`) if a closed PM was active.
     * - Unexpected drop without reconnect (`!userInitiated && !willReconnect`): clears channel tabs, preserves PM tabs.
     */
    fun onDisconnected(serverId: Long, willReconnect: Boolean, userInitiated: Boolean) {
        if (!willReconnect) {
            clearChannelBuffers(serverId)
        }
        if (userInitiated && !willReconnect) {
            closeQueryBuffers(serverId)
        }
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 2_000L

        internal fun mergeAndDeduplicate(
            persistedChronological: List<ChatLineItem>,
            live: List<ChatLineItem>,
            maxLines: Int,
        ): List<ChatLineItem> {
            if (persistedChronological.isEmpty()) return live.takeLast(maxLines)
            if (live.isEmpty()) return persistedChronological.takeLast(maxLines)

            // Keep live items (they have stable local IDs / actionBufferTarget) and add only
            // persisted items not already represented in live (matching multiplicity within 2s window).
            val remainingLiveSlots = live.toMutableList()
            val uniquePersisted = ArrayList<ChatLineItem>(persistedChronological.size)
            for (p in persistedChronological) {
                val matchIdx = remainingLiveSlots.indexOfFirst { l ->
                    l.senderNick.equals(p.senderNick, ignoreCase = true) &&
                        l.messageType == p.messageType &&
                        l.content == p.content &&
                        abs(l.timestampMillis - p.timestampMillis) <= DEDUP_WINDOW_MS
                }
                if (matchIdx >= 0) {
                    remainingLiveSlots.removeAt(matchIdx)
                } else {
                    uniquePersisted.add(p)
                }
            }

            val combined = ArrayList<ChatLineItem>(uniquePersisted.size + live.size)
            combined.addAll(uniquePersisted)
            combined.addAll(live)
            combined.sortBy { it.timestampMillis }
            return if (combined.size > maxLines) {
                combined.subList(combined.size - maxLines, combined.size).toList()
            } else {
                combined
            }
        }
    }
}

package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.IrcStateTracker
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates multiple simultaneous IRC server connections (BDCHAT, Libera.Chat, etc.).
 */
@Singleton
class IrcConnectionManager @Inject constructor(
    private val eventBus: IrcEventBus,
    private val stateTracker: IrcStateTracker,
) {
    private val clients = ConcurrentHashMap<Long, IrcConnectionClient>()

    fun connect(
        scope: CoroutineScope,
        config: IrcServerConfig,
        credentialsProvider: IrcCredentialsProvider,
    ) {
        val existing = clients[config.serverId]
        if (existing != null) {
            existing.connect(scope)
            return
        }
        val client = IrcConnectionClient(
            config = config,
            eventBus = eventBus,
            stateTracker = stateTracker,
            credentialsProvider = credentialsProvider,
        )
        clients[config.serverId] = client
        client.connect(scope)
    }

    suspend fun disconnect(serverId: Long, reason: String = "ViLLaiN mIRC Android") {
        clients.remove(serverId)?.disconnect(reason)
    }

    suspend fun disconnectAll(reason: String = "ViLLaiN mIRC Android") {
        val ids = clients.keys.toList()
        for (id in ids) {
            disconnect(id, reason)
        }
    }

    suspend fun sendRaw(serverId: Long, rawLine: String, priority: Boolean = false) {
        clients[serverId]?.sendRaw(rawLine, priority)
    }

    suspend fun sendMessage(serverId: Long, target: String, text: String) {
        clients[serverId]?.sendRaw(IrcCommandBuilder.privMsg(target, text))
    }

    suspend fun joinChannel(serverId: Long, channel: String, key: String? = null) {
        clients[serverId]?.sendRaw(IrcCommandBuilder.join(channel, key))
    }

    fun onNetworkChanged() {
        clients.values.forEach { it.forceReconnectNow() }
    }

    fun hasActiveClients(): Boolean = clients.isNotEmpty()
}

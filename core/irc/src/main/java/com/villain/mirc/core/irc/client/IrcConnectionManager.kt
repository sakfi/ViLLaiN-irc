package com.villain.mirc.core.irc.client

import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.IrcStateTracker
import io.ktor.network.selector.SelectorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val selectorManager: SelectorManager?,
) {
    /**
     * Convenience constructor for JVM unit/instrumented tests that construct [IrcConnectionManager]
     * without Hilt injection.
     */
    constructor(
        eventBus: IrcEventBus,
        stateTracker: IrcStateTracker,
    ) : this(eventBus, stateTracker, null)

    private val clients = ConcurrentHashMap<Long, IrcConnectionClient>()
    private val lifecycleMutex = Mutex()

    internal var clientFactory: (IrcServerConfig, IrcCredentialsProvider) -> IrcConnectionClient =
        { config, credentialsProvider ->
            IrcConnectionClient(
                config = config,
                eventBus = eventBus,
                stateTracker = stateTracker,
                credentialsProvider = credentialsProvider,
                sharedSelectorManager = selectorManager,
            )
        }

    fun setSessionRunnerForTesting(
        runner: (suspend (config: IrcServerConfig, port: Int, sessionScope: CoroutineScope) -> IrcConnectionClient.SessionAttemptOutcome)?,
    ) {
        clientFactory = if (runner == null) {
            { config, credentialsProvider ->
                IrcConnectionClient(
                    config = config,
                    eventBus = eventBus,
                    stateTracker = stateTracker,
                    credentialsProvider = credentialsProvider,
                    sharedSelectorManager = selectorManager,
                )
            }
        } else {
            { config, credentialsProvider ->
                IrcConnectionClient(
                    config = config,
                    eventBus = eventBus,
                    stateTracker = stateTracker,
                    credentialsProvider = credentialsProvider,
                    customSessionRunner = { port, sessionScope -> runner(config, port, sessionScope) },
                    sharedSelectorManager = selectorManager,
                )
            }
        }
    }

    suspend fun connect(
        scope: CoroutineScope,
        config: IrcServerConfig,
        credentialsProvider: IrcCredentialsProvider,
    ) {
        lifecycleMutex.withLock {
            pruneFinishedClients()
            val existing = clients[config.serverId]
            if (existing != null && existing.isRunning()) {
                return
            }
            val client = clientFactory(config, credentialsProvider)
            clients[config.serverId] = client
            client.connect(scope) {
                // Automatically prune finished client when loop terminates (e.g., autoReconnect == false)
                clients.remove(config.serverId, client)
            }
        }
    }

    suspend fun disconnect(serverId: Long, reason: String = "ViLLaiN mIRC Android") {
        val removed = lifecycleMutex.withLock {
            clients.remove(serverId)
        }
        removed?.disconnect(reason)
    }

    suspend fun disconnectAll(reason: String = "ViLLaiN mIRC Android") {
        val snapshot = lifecycleMutex.withLock {
            val all = clients.values.toList()
            clients.clear()
            all
        }
        for (client in snapshot) {
            client.disconnect(reason)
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

    /**
     * Immediately interrupts backoff delays and resets stalled/open sockets on all active servers
     * (e.g., on Wi-Fi <-> mobile data handover or network recovery).
     */
    fun forceReconnectNow() {
        pruneFinishedClients()
        clients.values.forEach { it.forceReconnectNow() }
    }

    fun onNetworkChanged() {
        forceReconnectNow()
    }

    fun hasActiveClients(): Boolean {
        pruneFinishedClients()
        return clients.isNotEmpty()
    }

    internal fun activeClientCountForTest(): Int {
        pruneFinishedClients()
        return clients.size
    }

    private fun pruneFinishedClients() {
        clients.entries.removeIf { !it.value.isRunning() }
    }
}

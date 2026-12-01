package com.villain.mirc.core.scripting

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.BadNickAndPmBanEngine
import com.villain.mirc.core.scripting.defense.HostmaskMatcher
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin orchestrator subscribing once to [IrcEventBus] and dispatching events
 * across UDS, Ultimate Ban, Bad Nick Kicker, PM Ban, Auto-Op, and Mimic.
 */
@Singleton
class DefenseCoordinator @Inject constructor(
    private val eventBus: IrcEventBus,
    private val stateTracker: IrcStateTracker,
    private val connectionManager: IrcConnectionManager,
    private val moderationDao: ModerationConfigDao,
    private val defenseEngine: UltimateDefenseEngine,
    private val banManager: UltimateBanManager,
    private val badNickAndPmBanEngine: BadNickAndPmBanEngine,
    private val automationModules: AutomationModules,
) {
    private var coordinatorJob: Job? = null

    @Volatile private var whitelistCache: List<String> = emptyList()
    @Volatile private var badNickCache: List<Pair<String, Boolean>> = emptyList()
    @Volatile private var banPatternCache: List<Pair<String, Boolean>> = emptyList()
    @Volatile private var kickMsgCache: List<String> = emptyList()

    fun start(scope: CoroutineScope) {
        if (coordinatorJob?.isActive == true) return
        coordinatorJob = scope.launch {
            launch { moderationDao.observeWhitelist().collect { list -> whitelistCache = list.map { it.entry } } }
            launch { moderationDao.observeBadNicks().collect { list -> badNickCache = list.map { it.pattern to it.isRegex } } }
            launch { moderationDao.observeBanPatterns().collect { list -> banPatternCache = list.map { it.pattern to it.isRegex } } }
            launch { moderationDao.observeKickMessages().collect { list -> kickMsgCache = list.map { it.message } } }

            eventBus.events.collect { event -> handleEvent(scope, event) }
        }
    }

    fun stop() {
        coordinatorJob?.cancel()
        coordinatorJob = null
        banManager.cancelAllTimers()
    }

    private fun handleEvent(scope: CoroutineScope, event: IrcEvent) {
        val cfg = defenseEngine.config.value
        val myNick = stateTracker.servers.value[event.serverId]?.currentNick.orEmpty()

        when (event) {
            is IrcEvent.PrivMsg -> {
                if (event.senderNick.equals(myNick, ignoreCase = true)) return
                val isChannel = event.target.startsWith("#") || event.target.startsWith("&")
                if (isChannel) {
                    val senderIsOp = isChannelOp(event.serverId, event.target, event.senderNick)
                    val verdict = defenseEngine.evaluateChannelMessage(
                        channel = event.target,
                        nick = event.senderNick,
                        hostmask = event.senderHost,
                        rawMessage = event.message,
                        nowMs = event.timestampMillis,
                        whitelist = whitelistCache,
                        isOp = senderIsOp,
                    )
                    if (verdict.shouldPunish) {
                        if (isChannelOp(event.serverId, event.target, myNick)) {
                            scope.launch {
                                banManager.kickBanTimed(
                                    scope = scope,
                                    serverId = event.serverId,
                                    channel = event.target,
                                    nick = event.senderNick,
                                    hostmask = event.senderHost,
                                    reason = pickKickReason(verdict.reason),
                                    durationSec = cfg.banDurationSec,
                                )
                            }
                        }
                    } else if (automationModules.shouldMimic(event.senderNick)) {
                        val line = if (event.isAction) {
                            IrcCommandBuilder.action(event.target, event.message)
                        } else {
                            IrcCommandBuilder.privMsg(event.target, event.message)
                        }
                        scope.launch { connectionManager.sendRaw(event.serverId, line) }
                    }
                } else if (cfg.masterEnabled && cfg.pmBanEnabled) {
                    val pmReason = badNickAndPmBanEngine.checkPmAbuse(
                        nick = event.senderNick,
                        hostmask = event.senderHost,
                        rawMessage = event.message,
                        badWords = UltimateDefenseEngine.DEFAULT_BAD_WORDS,
                        whitelist = whitelistCache,
                    )
                    if (pmReason != null) {
                        defenseEngine.recordExternalThreat(
                            channel = "PM",
                            nick = event.senderNick,
                            hostmask = event.senderHost,
                            delta = 75,
                            reason = pmReason,
                            nowMs = event.timestampMillis,
                        )
                        scope.launch {
                            connectionManager.sendRaw(event.serverId, IrcCommandBuilder.notice(event.senderNick, "Blocked: $pmReason"))
                        }
                    }
                }
            }

            is IrcEvent.Join -> {
                if (event.nick.equals(myNick, ignoreCase = true)) return
                val iAmOp = isChannelOp(event.serverId, event.channel, myNick)

                // 1. Auto-Op trusted nicks
                if (cfg.autoOpEnabled && automationModules.shouldAutoOp(event.nick)) {
                    if (iAmOp) {
                        scope.launch {
                            connectionManager.sendRaw(event.serverId, IrcCommandBuilder.mode(event.channel, "+o", listOf(event.nick)))
                        }
                    }
                    return
                }

                if (!cfg.masterEnabled) return

                // 2. Bad Nick Join Kicker
                if (cfg.badNickEnabled) {
                    val badReason = badNickAndPmBanEngine.checkBadNick(
                        nick = event.nick,
                        hostmask = event.host,
                        patterns = badNickCache,
                        whitelist = whitelistCache,
                    )
                    if (badReason != null) {
                        defenseEngine.recordExternalThreat(
                            channel = event.channel,
                            nick = event.nick,
                            hostmask = event.host,
                            delta = 80,
                            reason = badReason,
                            nowMs = event.timestampMillis,
                        )
                        if (iAmOp) {
                            scope.launch {
                                banManager.kickBanTimed(
                                    scope = scope,
                                    serverId = event.serverId,
                                    channel = event.channel,
                                    nick = event.nick,
                                    hostmask = event.host,
                                    reason = pickKickReason(badReason),
                                    durationSec = cfg.banDurationSec,
                                )
                            }
                        }
                        return
                    }
                }

                // 3. Ultimate Ban 8-hex / regex pattern check (respecting whitelist)
                if (!HostmaskMatcher.isWhitelisted(event.nick, event.host, whitelistCache)) {
                    val matchedPat = banManager.matchesBanPattern(event.host, banPatternCache)
                    if (matchedPat != null) {
                        val reason = "Matched ban pattern: $matchedPat"
                        defenseEngine.recordExternalThreat(
                            channel = event.channel,
                            nick = event.nick,
                            hostmask = event.host,
                            delta = 85,
                            reason = reason,
                            nowMs = event.timestampMillis,
                        )
                        if (iAmOp) {
                            scope.launch {
                                banManager.kickBanTimed(
                                    scope = scope,
                                    serverId = event.serverId,
                                    channel = event.channel,
                                    nick = event.nick,
                                    hostmask = event.host,
                                    reason = pickKickReason(reason),
                                    durationSec = cfg.banDurationSec,
                                )
                            }
                        }
                        return
                    }
                }

                // 4. Join/Part cycle flood check
                val cycleVerdict = defenseEngine.evaluateJoinCycle(
                    channel = event.channel,
                    nick = event.nick,
                    hostmask = event.host,
                    nowMs = event.timestampMillis,
                    whitelist = whitelistCache,
                )
                if (cycleVerdict.shouldPunish && iAmOp) {
                    scope.launch {
                        banManager.kickBanTimed(
                            scope = scope,
                            serverId = event.serverId,
                            channel = event.channel,
                            nick = event.nick,
                            hostmask = event.host,
                            reason = pickKickReason(cycleVerdict.reason),
                            durationSec = cfg.banDurationSec,
                        )
                    }
                }
            }

            is IrcEvent.Ctcp -> {
                if ((event.target.startsWith("#") || event.target.startsWith("&")) &&
                    !event.senderNick.equals(myNick, ignoreCase = true)
                ) {
                    val verdict = defenseEngine.evaluateCtcp(
                        channel = event.target,
                        nick = event.senderNick,
                        hostmask = event.senderHost,
                        nowMs = event.timestampMillis,
                        whitelist = whitelistCache,
                        isOp = isChannelOp(event.serverId, event.target, event.senderNick),
                    )
                    if (verdict.shouldPunish && isChannelOp(event.serverId, event.target, myNick)) {
                        scope.launch {
                            banManager.kickBanTimed(
                                scope = scope,
                                serverId = event.serverId,
                                channel = event.target,
                                nick = event.senderNick,
                                hostmask = event.senderHost,
                                reason = pickKickReason(verdict.reason),
                                durationSec = cfg.banDurationSec,
                            )
                        }
                    }
                }
            }

            else -> Unit
        }
    }

    private fun isChannelOp(serverId: Long, channel: String, nick: String): Boolean {
        if (nick.isBlank()) return false
        val modes = stateTracker.servers.value[serverId]
            ?.channels?.get(channel.lowercase())
            ?.users?.get(nick.lowercase())
            ?.modes
            .orEmpty()
        return 'o' in modes || 'a' in modes || 'q' in modes
    }

    private fun pickKickReason(fallback: String): String {
        val pool = kickMsgCache
        return if (pool.isNotEmpty()) pool.random() else fallback
    }
}

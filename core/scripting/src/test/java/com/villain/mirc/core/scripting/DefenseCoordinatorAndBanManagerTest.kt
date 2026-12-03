package com.villain.mirc.core.scripting

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.IrcEventBus
import com.villain.mirc.core.irc.client.IrcConnectionManager
import com.villain.mirc.core.irc.state.ConnectionStatus
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.BadNickAndPmBanEngine
import com.villain.mirc.core.scripting.defense.UltimateBanManager
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import com.villain.mirc.core.storage.db.dao.ModerationConfigDao
import com.villain.mirc.core.storage.db.entity.BadNickEntity
import com.villain.mirc.core.storage.db.entity.BanLogEntity
import com.villain.mirc.core.storage.db.entity.BanPatternEntity
import com.villain.mirc.core.storage.db.entity.IgnoreRuleEntity
import com.villain.mirc.core.storage.db.entity.KickMessageEntity
import com.villain.mirc.core.storage.db.entity.ThreatScoreEntity
import com.villain.mirc.core.storage.db.entity.UserLevelEntity
import com.villain.mirc.core.storage.db.entity.WhitelistEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class DefenseCoordinatorAndBanManagerTest {

    private class FakeModerationDao : ModerationConfigDao {
        val whitelistFlow = MutableStateFlow<List<WhitelistEntity>>(emptyList())
        val badNicksFlow = MutableStateFlow<List<BadNickEntity>>(emptyList())
        val banPatternsFlow = MutableStateFlow<List<BanPatternEntity>>(emptyList())
        val kickMsgsFlow = MutableStateFlow<List<KickMessageEntity>>(emptyList())
        val banLogs = mutableListOf<BanLogEntity>()

        override fun observeIgnores(): Flow<List<IgnoreRuleEntity>> = MutableStateFlow(emptyList())
        override suspend fun insertIgnores(rules: List<IgnoreRuleEntity>) = Unit
        override suspend fun deleteIgnoreById(id: Long) = Unit
        override fun observeUserLevels(): Flow<List<UserLevelEntity>> = MutableStateFlow(emptyList())
        override suspend fun insertUserLevels(levels: List<UserLevelEntity>) = Unit
        override fun observeWhitelist(): Flow<List<WhitelistEntity>> = whitelistFlow
        override suspend fun insertWhitelist(entries: List<WhitelistEntity>) {
            whitelistFlow.value = whitelistFlow.value + entries
        }
        override suspend fun deleteWhitelistById(id: Long) {
            whitelistFlow.value = whitelistFlow.value.filterNot { it.id == id }
        }
        override fun observeBadNicks(): Flow<List<BadNickEntity>> = badNicksFlow
        override suspend fun insertBadNicks(patterns: List<BadNickEntity>) {
            badNicksFlow.value = badNicksFlow.value + patterns
        }
        override fun observeBanPatterns(): Flow<List<BanPatternEntity>> = banPatternsFlow
        override suspend fun insertBanPatterns(patterns: List<BanPatternEntity>) {
            banPatternsFlow.value = banPatternsFlow.value + patterns
        }
        override fun observeKickMessages(): Flow<List<KickMessageEntity>> = kickMsgsFlow
        override suspend fun insertKickMessages(messages: List<KickMessageEntity>) {
            kickMsgsFlow.value = kickMsgsFlow.value + messages
        }
        override fun observeBanLogs(): Flow<List<BanLogEntity>> = MutableStateFlow(banLogs.toList())
        override suspend fun insertBanLog(log: BanLogEntity): Long {
            val id = (banLogs.size + 1).toLong()
            banLogs.add(log.copy(id = id))
            return id
        }
        override suspend fun markBanUnbanned(channel: String, hostmask: String) {
            for (i in banLogs.indices) {
                val b = banLogs[i]
                if (b.channel.equals(channel, ignoreCase = true) &&
                    b.hostmask.equals(hostmask, ignoreCase = true) &&
                    !b.unbanned
                ) {
                    banLogs[i] = b.copy(unbanned = true)
                }
            }
        }
        override fun observeThreatScores(): Flow<List<ThreatScoreEntity>> = MutableStateFlow(emptyList())
        override suspend fun upsertThreatScore(score: ThreatScoreEntity) = Unit
    }

    @Test
    fun manualUnbanCancelsStaleTimerAndMarksRoomUnbanned() = runTest {
        val bus = IrcEventBus()
        val tracker = IrcStateTracker()
        val connMgr = IrcConnectionManager(bus, tracker)
        val dao = FakeModerationDao()
        val banMgr = UltimateBanManager(connMgr, dao)

        // Ban #1 for 10 seconds
        banMgr.kickBanTimed(
            scope = backgroundScope,
            serverId = 1L,
            channel = "#bangladesh",
            nick = "Troll",
            hostmask = "Troll!u@evil.ip",
            reason = "Flood",
            durationSec = 10L,
        )
        assertEquals(1, banMgr.activeBans.value.size)
        assertFalse(dao.banLogs.last().unbanned)

        // Advance 4s, manually unban
        advanceTimeBy(4.seconds)
        banMgr.unbanNow(1L, "#bangladesh", "*!*@evil.ip")
        assertTrue(banMgr.activeBans.value.isEmpty())
        assertTrue(dao.banLogs.last().unbanned)

        // Re-ban at t=5s for 20s (should expire at t=25s, NOT t=10s from stale timer)
        advanceTimeBy(1.seconds)
        banMgr.kickBanTimed(
            scope = backgroundScope,
            serverId = 1L,
            channel = "#bangladesh",
            nick = "Troll",
            hostmask = "Troll!u@evil.ip",
            reason = "Repeat flood",
            durationSec = 20L,
        )
        assertEquals(1, banMgr.activeBans.value.size)

        // Pass t=11s: stale first timer must NOT have cleared the second ban
        advanceTimeBy(6.seconds)
        assertEquals(1, banMgr.activeBans.value.size)

        // Pass t=26s: second timer expires and clears ban + marks Room unbanned
        advanceTimeBy(15.seconds)
        assertTrue(banMgr.activeBans.value.isEmpty())
        assertTrue(dao.banLogs.last().unbanned)
    }

    @Test
    fun coordinatorRespectsMasterSwitchWhitelistAndSelfOpGuard() = runTest(UnconfinedTestDispatcher()) {
        val bus = IrcEventBus()
        val tracker = IrcStateTracker()
        val connMgr = IrcConnectionManager(bus, tracker)
        val dao = FakeModerationDao()
        val uds = UltimateDefenseEngine()
        val banMgr = UltimateBanManager(connMgr, dao)
        val ubnk = BadNickAndPmBanEngine()
        val auto = AutomationModules()
        val coordinator = DefenseCoordinator(bus, tracker, connMgr, dao, uds, banMgr, ubnk, auto)

        dao.whitelistFlow.value = listOf(WhitelistEntity(entry = "CAFE1234"))
        dao.badNicksFlow.value = listOf(BadNickEntity(pattern = "badnick", isRegex = false))
        dao.banPatternsFlow.value = listOf(BanPatternEntity(pattern = "CAFE1234", isRegex = false))

        tracker.updateStatus(1L, ConnectionStatus.REGISTERED, "BDCHAT", "ViLLaiN")
        tracker.onJoin(1L, "#bangladesh", "ViLLaiN", "v", "admin.ip")
        // Note: ViLLaiN is NOT op yet

        coordinator.start(backgroundScope)
        advanceUntilIdle()

        // 1. Whitelisted user matching ban pattern must NEVER be banned or added to radar
        bus.emit(IrcEvent.Join(1L, "#bangladesh", "Friend", "Friend!u@CAFE1234.IP"))
        advanceUntilIdle()
        assertTrue(banMgr.activeBans.value.isEmpty())
        assertTrue("Expected empty radar for whitelisted user, got ${uds.radar.value}", uds.radar.value.isEmpty())

        // 2. Non-op ViLLaiN records threat on radar, but does NOT create phantom active ban
        bus.emit(IrcEvent.PrivMsg(1L, "#bangladesh", "Spammer", "Spammer!u@spam.ip", "https://discord.gg/abc"))
        advanceUntilIdle()
        assertTrue("Expected Spammer on radar, got ${uds.radar.value}", uds.radar.value.any { it.nick == "Spammer" })
        assertTrue(banMgr.activeBans.value.isEmpty())

        // 3. Grant ViLLaiN +o, disable master switch -> bad nick join must be ignored
        tracker.onChannelMode(1L, "#bangladesh", "+o", listOf("ViLLaiN"), "ChanServ")
        uds.updateConfig { it.copy(masterEnabled = false, pmBanEnabled = true) }
        bus.emit(IrcEvent.Join(1L, "#bangladesh", "badnick99", "badnick99!u@x.ip"))
        bus.emit(IrcEvent.PrivMsg(1L, "ViLLaiN", "PmTroll", "PmTroll!u@pm.ip", "chhh00da"))
        advanceUntilIdle()
        assertTrue(banMgr.activeBans.value.isEmpty())

        // 4. Re-enable master switch -> bad nick join & PM abuse now trigger
        uds.updateConfig { it.copy(masterEnabled = true, pmBanEnabled = true) }
        bus.emit(IrcEvent.Join(1L, "#bangladesh", "badnick99", "badnick99!u@x.ip"))
        bus.emit(IrcEvent.PrivMsg(1L, "ViLLaiN", "PmTroll", "PmTroll!u@pm.ip", "chhh00da"))
        advanceUntilIdle()
        assertEquals(1, banMgr.activeBans.value.size)
        assertEquals("badnick99", banMgr.activeBans.value.first().nick)
        assertTrue(uds.radar.value.any { it.nick == "PmTroll" && it.channel == "PM" })

        coordinator.stop()
    }

    @Test
    fun rebanningAtomicallyReplacesPriorTimerWithoutErasingReplacement() = runTest {
        val bus = IrcEventBus()
        val tracker = IrcStateTracker()
        val connMgr = IrcConnectionManager(bus, tracker)
        val dao = FakeModerationDao()
        val banMgr = UltimateBanManager(connMgr, dao)

        // Ban #1 for 10s
        banMgr.kickBanTimed(
            scope = backgroundScope,
            serverId = 1L,
            channel = "#bangladesh",
            nick = "Spammer",
            hostmask = "Spammer!u@repeat.ip",
            reason = "First ban",
            durationSec = 10L,
        )
        assertEquals(1, banMgr.activeBans.value.size)

        // Advance 5s and re-ban the same hostmask for 30s without manually unbanning first
        advanceTimeBy(5.seconds)
        banMgr.kickBanTimed(
            scope = backgroundScope,
            serverId = 1L,
            channel = "#bangladesh",
            nick = "Spammer",
            hostmask = "Spammer!u@repeat.ip",
            reason = "Extended ban",
            durationSec = 30L,
        )
        assertEquals(1, banMgr.activeBans.value.size)
        assertEquals("Extended ban", banMgr.activeBans.value.first().reason)

        // Pass t=15s (well past original 10s deadline): replacement ban must STILL be active
        advanceTimeBy(10.seconds)
        assertEquals(1, banMgr.activeBans.value.size)

        // Cancel all timers now — proves replacement timer was still tracked (not erased by old job's finally)
        banMgr.cancelAllTimers()
        advanceTimeBy(40.seconds)
        assertEquals(1, banMgr.activeBans.value.size)
    }

    @Test
    fun exportBanLogsCsvEscapesQuotesCommasAndNeutralizesFormulaInjection() {
        val bus = IrcEventBus()
        val tracker = IrcStateTracker()
        val connMgr = IrcConnectionManager(bus, tracker)
        val dao = FakeModerationDao()
        val banMgr = UltimateBanManager(connMgr, dao)

        val logs = listOf(
            BanLogEntity(
                id = 1L,
                channel = "#bangladesh",
                nick = "=CMD|' /C calc'!A0",
                hostmask = "+1+1@evil.host",
                reason = "-2+3, \"quoted\" reason",
                bannedAtMillis = 1_700_000_000_000L,
                unbanAtMillis = 1_700_001_800_000L,
                unbanned = false,
            ),
            BanLogEntity(
                id = 2L,
                channel = "@SUM(A1:A2)",
                nick = " =LeadingSpace",
                hostmask = "*!*@safe.host",
                reason = "Normal ban",
                bannedAtMillis = 1_700_000_000_100L,
                unbanAtMillis = 1_700_001_800_100L,
                unbanned = true,
            ),
        )

        val csv = banMgr.exportBanLogsCsv(logs).trim().lines()
        assertEquals(3, csv.size)
        assertEquals("timestamp,channel,nick,hostmask,reason,unban_at,unbanned", csv[0])
        assertEquals(
            "1700000000000,\"#bangladesh\",\"'=CMD|' /C calc'!A0\",\"'+1+1@evil.host\",\"'-2+3, \"\"quoted\"\" reason\",1700001800000,false",
            csv[1],
        )
        assertEquals(
            "1700000000100,\"'@SUM(A1:A2)\",\"' =LeadingSpace\",\"*!*@safe.host\",\"Normal ban\",1700001800100,true",
            csv[2],
        )
    }
}

package com.villain.mirc.core.scripting.msl

import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.aliases.SlashAliasEngine
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class MslScriptEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun msl(template: String): String = template.trimIndent().replace("§", "$")

    private class FakeHostBridge(
        private val scriptDir: File,
        var activeBuffer: String = "#bangladesh",
        var serverInfo: MslServerInfo = MslServerInfo(
            host = "irc.bdchat.com",
            port = 9000,
            network = "BDCHAT",
            nick = "ViLLaiN",
            altNick = "ViLLaiN_",
        ),
    ) : MslHostBridge {
        val sentRaw = mutableListOf<Pair<Long, String>>()
        val echoes = mutableListOf<Triple<Long, String, String>>()

        override suspend fun sendRawIrc(serverId: Long, rawLine: String) {
            sentRaw.add(serverId to rawLine)
        }

        override fun appendEcho(serverId: Long, targetBuffer: String, text: String) {
            echoes.add(Triple(serverId, targetBuffer, text))
        }

        override fun getActiveBuffer(serverId: Long): String = activeBuffer

        override fun getServerInfo(serverId: Long): MslServerInfo = serverInfo

        override fun getScriptDir(): File = scriptDir
    }

    private fun createHarness(
        timerScope: CoroutineScope? = null,
    ): Triple<MslScriptEngine, FakeHostBridge, SlashAliasEngine> {
        val stateTracker = IrcStateTracker()
        val slashAliasEngine = SlashAliasEngine(
            stateTracker = stateTracker,
            defenseEngine = UltimateDefenseEngine(),
            automationModules = AutomationModules(),
        )
        val engine = MslScriptEngine(stateTracker, slashAliasEngine)
        val scriptDir = tempFolder.newFolder("msl_scripts_${System.nanoTime()}")
        val bridge = FakeHostBridge(scriptDir)
        val store = InMemoryMslVariableStore()
        if (timerScope != null) {
            engine.configure(hostBridge = bridge, variableStore = store, timerScope = timerScope)
        } else {
            engine.configure(hostBridge = bridge, variableStore = store)
        }
        return Triple(engine, bridge, slashAliasEngine)
    }

    @Test
    fun parsesCommentsIniFormatBraceBlocksPipeSeparatorsAndConcat() = runTest {
        val (engine, bridge, _) = createHarness()
        val iniScript = msl(
            """
            [script]
            n0=; Leading line comment
            n1=/* Multi-line
            n2=   block comment */
            n3=alias greet {
            n4=  var %prefix = Hello §+ ,
            n5=  msg #bangladesh %prefix §1- | echo -a Greeted §1
            n6=}
            """
        )

        val summary = engine.loadScript(
            id = "ini1",
            fileName = "classic.ini",
            sourceCode = iniScript,
            enabled = true,
        )
        assertEquals(1, summary.aliasCount)

        val result = engine.executePublicAlias(1L, "#bangladesh", "greet", "DaRk")
        assertTrue(result.handled)
        assertEquals(listOf("PRIVMSG #bangladesh :Hello, DaRk"), result.rawIrcCommands)
        assertTrue(bridge.echoes.any { it.third == "Greeted DaRk" })
    }

    @Test
    fun triggersOnLoadAndOnUnloadLifecycleEvents() = runTest {
        val (engine, bridge, _) = createHarness()
        val src = msl(
            """
            on *:LOAD:{
              set %loaded_flag yes
              echo -a Script Loaded!
            }
            on *:UNLOAD:{
              unset %loaded_flag
              echo -a Script Unloaded!
            }
            """
        )

        engine.loadScript(
            id = "life1",
            fileName = "lifecycle.mrc",
            sourceCode = src,
            enabled = true,
            triggerOnLoad = true,
        )
        assertEquals("yes", engine.getGlobalVariable("%loaded_flag"))
        assertTrue(bridge.echoes.any { it.third == "Script Loaded!" })

        engine.unloadScript("life1")
        assertNull(engine.getGlobalVariable("%loaded_flag"))
        assertTrue(bridge.echoes.any { it.third == "Script Unloaded!" })
    }

    @Test
    fun supportsGroupsEnableAndDisableCommands() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            #autoreply off
            on *:TEXT:!ping:#:{
              msg §chan PONG §nick
            }
            #autoreply end

            alias toggle_on {
              .enable #autoreply
            }
            alias toggle_off {
              .disable #autoreply
            }
            """
        )

        engine.loadScript("grp1", "groups.mrc", src)

        val pingEvent = IrcEvent.PrivMsg(
            serverId = 1L,
            target = "#bangladesh",
            senderNick = "Alice",
            senderHost = "Alice!u@host.org",
            message = "!ping",
        )

        // Initially disabled
        val res1 = engine.dispatchIrcEvent(pingEvent)
        assertFalse(res1.handled)
        assertTrue(res1.rawIrcCommands.isEmpty())

        // Enable via alias
        engine.executePublicAlias(1L, "#bangladesh", "toggle_on", "")
        val res2 = engine.dispatchIrcEvent(pingEvent)
        assertTrue(res2.handled)
        assertEquals(listOf("PRIVMSG #bangladesh :PONG Alice"), res2.rawIrcCommands)

        // Disable via alias
        engine.executePublicAlias(1L, "#bangladesh", "toggle_off", "")
        val res3 = engine.dispatchIrcEvent(pingEvent)
        assertFalse(res3.handled)
    }

    @Test
    fun registersPublicAliasesInSlashEngineAndSupportsLocalCustomIdentifiersWithReturn() = runTest {
        val (engine, _, slashEngine) = createHarness()
        val src = msl(
            """
            alias -l double_num {
              return §calc(§1 * 2)
            }
            alias calc2 {
              var %res = §double_num(§1)
              echo -a Result= §+ %res
            }
            """
        )

        engine.loadScript("al1", "aliases.mrc", src)

        // Public alias registered in SlashAliasEngine
        assertTrue(engine.hasPublicAlias("calc2"))
        assertFalse(engine.hasPublicAlias("double_num"))

        val slashRes = slashEngine.resolve(1L, "#bangladesh", "/calc2 21")
        assertTrue(slashRes.handled)
        assertEquals("calc2", slashRes.mslAliasName)
        assertEquals("21", slashRes.mslAliasArgs)

        val execRes = engine.executePublicAlias(1L, "#bangladesh", "calc2", "21")
        assertTrue(execRes.handled)
        assertTrue(execRes.echoes.any { it.second == "Result=42" })
    }

    @Test
    fun dispatchesOnTextWildcardAndRegexAndOnJoinAutoVoice() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            on *:TEXT:!hello*:#:{
              msg §chan Welcome §nick §+ !
            }
            on §*:TEXT:/^!roll\s+(\d+)$/i:#:{
              msg §chan Rolling for §nick
            }
            on *:JOIN:#:{
              mode §chan +v §nick
              msg §chan Hi §nick
            }
            """
        )

        engine.loadScript("ev1", "events.mrc", src)

        val textRes = engine.dispatchIrcEvent(
            IrcEvent.PrivMsg(1L, "#bangladesh", "Bob", "Bob!b@isp.net", "!hello world")
        )
        assertEquals(listOf("PRIVMSG #bangladesh :Welcome Bob!"), textRes.rawIrcCommands)

        val regexRes = engine.dispatchIrcEvent(
            IrcEvent.PrivMsg(1L, "#bangladesh", "Bob", "Bob!b@isp.net", "!ROLL 20")
        )
        assertEquals(listOf("PRIVMSG #bangladesh :Rolling for Bob"), regexRes.rawIrcCommands)

        val joinRes = engine.dispatchIrcEvent(
            IrcEvent.Join(1L, "#bangladesh", "Charlie", "Charlie!c@host.bd")
        )
        assertEquals(
            listOf(
                "MODE #bangladesh +v Charlie",
                "PRIVMSG #bangladesh :Hi Charlie",
            ),
            joinRes.rawIrcCommands,
        )
    }

    @Test
    fun dispatchesOnInputWithHaltAndHaltdef() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            on *:INPUT:#:{
              if (§1 == !shout) {
                msg §active SHOUT: §2-
                haltdef
              }
            }
            """
        )

        engine.loadScript("in1", "input.mrc", src)

        val intercepted = engine.dispatchInput(1L, "#bangladesh", "!shout hello team")
        assertTrue(intercepted.handled)
        assertTrue(intercepted.haltedDefault)
        assertEquals(listOf("PRIVMSG #bangladesh :SHOUT: hello team"), intercepted.rawIrcCommands)

        val passthrough = engine.dispatchInput(1L, "#bangladesh", "normal chat line")
        assertTrue(passthrough.handled)
        assertFalse(passthrough.halted)
        assertFalse(passthrough.haltedDefault)
        assertTrue(passthrough.rawIrcCommands.isEmpty())
    }

    @Test
    fun dispatchesCtcpAndRawEvents() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            ctcp *:VERSION:*:{
              notice §nick ViLLaiN mIRC Custom
            }
            raw 353:*:{
              echo -a Names raw received: §1-
            }
            """
        )

        engine.loadScript("cr1", "ctcp_raw.mrc", src)

        val ctcpRes = engine.dispatchIrcEvent(
            IrcEvent.Ctcp(1L, "ViLLaiN", "Dave", "Dave!d@net", "VERSION", "")
        )
        assertEquals(listOf("NOTICE Dave :ViLLaiN mIRC Custom"), ctcpRes.rawIrcCommands)

        val rawRes = engine.dispatchIrcEvent(
            IrcEvent.RawLine(1L, IrcEvent.RawLine.Direction.IN, ":irc.bdchat.com 353 ViLLaiN = #bangladesh :@ViLLaiN Alice")
        )
        assertTrue(rawRes.handled)
        assertTrue(rawRes.echoes.any { it.second.contains("Names raw received:") })
    }

    @Test
    fun evaluatesControlFlowVariablesBuiltInIdentifiersAndSandboxedFileIo() = runTest {
        val (engine, bridge, _) = createHarness()
        val src = msl(
            """
            alias test_core {
              set %counter 1
              inc %counter 4
              dec %counter 2
              var %sum = 0
              var %i = 1
              while (%i <= %counter) {
                var %sum = §calc(%sum + %i)
                inc %i
              }
              if (%sum == 6) {
                var %status = ok
              }
              else {
                var %status = bad
              }
              var %tok = §gettok(alpha.beta.gamma,2,46)
              var %num = §numtok(alpha.beta.gamma,46)
              var %added = §addtok(a b,c,32)
              var %check = §iif(§istok(%added,c,32),YES,NO)
              var %str = §replace(§left(abcdef,4),bc,XY)
              write notes.txt First Line
              write notes.txt Second Line
              var %line2 = §read(notes.txt,2)
              writeini prefs.ini general greeting HiThere
              var %iniVal = §readini(prefs.ini,general,greeting)
              remini prefs.ini general greeting
              var %iniGone = §readini(prefs.ini,general,greeting)
              goto done
              echo -a SHOULD_NOT_PRINT
              :done
              echo -a sum=%sum status=%status tok=%tok num=%num check=%check str=%str line2=%line2 ini=%iniVal gone=%iniGone
            }
            """
        )

        engine.loadScript("core1", "core.mrc", src)
        val res = engine.executePublicAlias(1L, "#bangladesh", "test_core", "")
        assertTrue(res.handled)
        assertEquals("3", engine.getGlobalVariable("%counter"))

        val output = res.echoes.last().second
        assertFalse(res.echoes.any { it.second == "SHOULD_NOT_PRINT" })
        assertTrue("Unexpected output: $output", output.contains("sum=6"))
        assertTrue("Unexpected output: $output", output.contains("status=ok"))
        assertTrue("Unexpected output: $output", output.contains("tok=beta"))
        assertTrue("Unexpected output: $output", output.contains("num=3"))
        assertTrue("Unexpected output: $output", output.contains("check=YES"))
        assertTrue("Unexpected output: $output", output.contains("str=aXYd"))
        assertTrue("Unexpected output: $output", output.contains("line2=Second Line"))
        assertTrue("Unexpected output: $output", output.contains("ini=HiThere"))
        assertTrue("Unexpected output: $output", output.endsWith("gone="))

        // Verify files are sandboxed inside $scriptdir
        assertTrue(File(bridge.getScriptDir(), "notes.txt").exists())
        assertTrue(File(bridge.getScriptDir(), "prefs.ini").exists())
    }

    @Test
    fun executesAndCancelsCoroutineBackedTimers() = runTest {
        val stateTracker = IrcStateTracker()
        val slashAliasEngine = SlashAliasEngine(
            stateTracker = stateTracker,
            defenseEngine = UltimateDefenseEngine(),
            automationModules = AutomationModules(),
        )
        val engine = MslScriptEngine(stateTracker, slashAliasEngine)
        val bridge = FakeHostBridge(tempFolder.newFolder("timer_scripts"))
        engine.configure(
            hostBridge = bridge,
            variableStore = InMemoryMslVariableStore(),
            timerScope = this,
        )

        val src = msl(
            """
            alias start_ping {
              .timerping 3 2 msg #bangladesh tick
            }
            alias stop_ping {
              .timerping off
            }
            """
        )

        engine.loadScript("tm1", "timers.mrc", src)
        engine.executePublicAlias(1L, "#bangladesh", "start_ping", "")
        assertTrue("ping" in engine.getActiveTimerNames())

        advanceTimeBy(4_500.milliseconds)
        runCurrent()
        assertEquals(2, bridge.sentRaw.count { it.second == "PRIVMSG #bangladesh :tick" })

        engine.executePublicAlias(1L, "#bangladesh", "stop_ping", "")
        assertFalse("ping" in engine.getActiveTimerNames())

        advanceTimeBy(5_000.milliseconds)
        runCurrent()
        assertEquals(2, bridge.sentRaw.count { it.second == "PRIVMSG #bangladesh :tick" })
    }

    @Test
    fun parsesAndExecutesDynamicPopupMenus() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            menu nicklist {
              Slap User:me slaps §1 around with a trout
              Give Voice:mode §chan +v §1
            }
            menu channel {
              Announce Rules:msg §chan Be respectful!
            }
            """
        )

        engine.loadScript("mn1", "popups.mrc", src)

        val nickMenus = engine.getMenuItemsForScope(MslMenuScope.NICKLIST)
        val chanMenus = engine.getMenuItemsForScope(MslMenuScope.CHANNEL)
        assertEquals(2, nickMenus.size)
        assertEquals(1, chanMenus.size)

        val slapItem = nickMenus.first { it.label == "Slap User" }
        val slapRes = engine.executeMenuItem(slapItem.id, 1L, "#bangladesh", "@TargetNick")
        assertTrue(slapRes.handled)
        assertEquals(
            listOf("PRIVMSG #bangladesh :\u0001ACTION slaps TargetNick around with a trout\u0001"),
            slapRes.rawIrcCommands,
        )

        val rulesRes = engine.executeMenuItem(chanMenus.first().id, 1L, "#bangladesh")
        assertEquals(listOf("PRIVMSG #bangladesh :Be respectful!"), rulesRes.rawIrcCommands)
    }

    @Test
    fun gracefullyWarnsOnWindowsOnlyConstructsWithoutCrashing() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            alias win_test {
              dll mdx.dll SetControlMDX 1 2
              dialog -m test test
              echo -a Still Running: §dll(mdx.dll,GetVersion,0)
            }
            """
        )

        val summary = engine.loadScript("win1", "windows_legacy.mrc", src)
        assertTrue(summary.warningCount > 0)

        val res = engine.executePublicAlias(1L, "#bangladesh", "win_test", "")
        assertTrue(res.handled)
        assertTrue(res.echoes.any { it.second.startsWith("Still Running:") })
        assertTrue(engine.consoleLogs.value.any { it.level == MslLogLevel.WARN && it.message.contains("Windows-only", ignoreCase = true) })
    }

    @Test
    fun blocksSiblingDirectoryTraversalAndStripsRawProtocolInjectionAndHandlesMaxIntRand() = runTest {
        val (engine, bridge, _) = createHarness()
        val scriptDir = bridge.getScriptDir()
        // Create sibling directory whose path starts with scriptDir.path as a raw string prefix
        val siblingDir = File(scriptDir.parentFile, "${scriptDir.name}_other").apply { mkdirs() }
        val secretFile = File(siblingDir, "secret.txt").apply { writeText("TOP_SECRET\n", Charsets.UTF_8) }

        val src = msl(
            """
            alias sec_test {
              write ../${siblingDir.name}/pwned.txt hacked
              var %leaked = §read(../${siblingDir.name}/secret.txt, 1)
              var %exists = §isfile(../${siblingDir.name}/secret.txt)
              var %r = §rand(0, 2147483647)
              raw PRIVMSG #bangladesh :hello $+ §crlf $+ QUIT :injected
              quote NOTICE #bangladesh :ok $+ §chr(13) $+ §chr(10) $+ §chr(0) $+ PART #bangladesh
              echo -a leaked=%leaked exists=%exists rand=%r
            }
            """
        )

        engine.loadScript("sec1", "security.mrc", src)
        val res = engine.executePublicAlias(1L, "#bangladesh", "sec_test", "")
        assertTrue(res.handled)

        // Sibling directory traversal blocked for both read and write
        assertFalse(File(siblingDir, "pwned.txt").exists())
        assertTrue(secretFile.exists())
        val echoLine = res.echoes.last().second
        assertFalse("Secret leaked via sibling traversal: $echoLine", echoLine.contains("TOP_SECRET"))
        assertTrue("Expected exists=\$false, got: $echoLine", echoLine.contains("exists=\$false"))

        // $rand(0, Int.MAX_VALUE) did not throw overflow exception and produced a valid non-negative Int
        val randValue = echoLine.substringAfter("rand=").trim().toLongOrNull()
        assertTrue("Expected valid rand value in 0..Int.MAX_VALUE, got: $echoLine", randValue != null && randValue in 0L..Int.MAX_VALUE.toLong())

        // /raw and /quote must never contain CR, LF, or NUL
        assertEquals(2, res.rawIrcCommands.size)
        for (cmd in res.rawIrcCommands) {
            assertFalse("CR found in raw IRC command: $cmd", cmd.contains('\r'))
            assertFalse("LF found in raw IRC command: $cmd", cmd.contains('\n'))
            assertFalse("NUL found in raw IRC command: $cmd", cmd.contains('\u0000'))
        }

        // MslEvaluator.wildcardMatch must handle ReDoS-style patterns in linear time
        val evilPattern = "*x".repeat(30) + "*y"
        val evilText = "x".repeat(2000) + "z"
        val startNs = System.nanoTime()
        assertFalse(MslEvaluator.wildcardMatch(evilPattern, evilText, ignoreCase = true))
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue("MslEvaluator.wildcardMatch took too long: ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun disablingOrUnloadingScriptCancelsOnlyItsActiveTimers() = runTest {
        val (engine, bridge, _) = createHarness(timerScope = this)
        val srcA = msl(
            """
            alias start_a {
              .timerA -m 0 100 msg #bangladesh tickA
            }
            """
        )
        val srcB = msl(
            """
            alias start_b {
              .timerB -m 0 100 msg #bangladesh tickB
            }
            """
        )

        engine.loadScript("scriptA", "a.mrc", srcA)
        engine.loadScript("scriptB", "b.mrc", srcB)
        engine.executePublicAlias(1L, "#bangladesh", "start_a", "")
        engine.executePublicAlias(1L, "#bangladesh", "start_b", "")

        assertTrue("timera" in engine.getActiveTimerNames() || "a" in engine.getActiveTimerNames())
        assertTrue("b" in engine.getActiveTimerNames())

        // Disable scriptA: timerA must cancel immediately, timerB stays active
        engine.setScriptEnabled("scriptA", false)
        assertFalse("a" in engine.getActiveTimerNames())
        assertTrue("b" in engine.getActiveTimerNames())

        advanceTimeBy(250.milliseconds)
        runCurrent()
        assertTrue(bridge.sentRaw.none { it.second.contains("tickA") })
        assertTrue(bridge.sentRaw.any { it.second.contains("tickB") })

        // Unload scriptB: timerB must cancel immediately and stop firing
        val countBeforeUnload = bridge.sentRaw.count { it.second.contains("tickB") }
        engine.unloadScript("scriptB")
        assertFalse("b" in engine.getActiveTimerNames())

        advanceTimeBy(500.milliseconds)
        runCurrent()
        assertEquals(countBeforeUnload, bridge.sentRaw.count { it.second.contains("tickB") })
    }

    @Test
    fun enforcesSharedCumulativeStepLimitAcrossRecursiveAliasCalls() = runTest {
        val (engine, _, _) = createHarness()
        // Each leaf call runs 250 loop iterations; calling it 12 times from a nested alias would be
        // > 3,000 steps (> MAX_EXECUTION_STEPS = 2000) if step budget is shared across frames,
        // whereas per-frame resetting would have let all 12 calls finish (12 * 250 steps).
        val src = msl(
            """
            alias inner_burn {
              var %i = 0
              while (%i < 250) {
                inc %i
              }
              inc %total_calls
            }
            alias outer_burn {
              set %total_calls 0
              var %k = 0
              while (%k < 12) {
                inner_burn
                inc %k
              }
            }
            """
        )

        engine.loadScript("step1", "step_limit.mrc", src)
        val res = engine.executePublicAlias(1L, "#bangladesh", "outer_burn", "")

        assertTrue("Expected execution to halt when cumulative step limit is exceeded", res.halted)
        val completedCalls = engine.getGlobalVariable("%total_calls")?.toIntOrNull() ?: 0
        assertTrue("Expected fewer than 12 nested calls to finish under shared step budget, got $completedCalls", completedCalls < 12)
        assertTrue(engine.consoleLogs.value.any { it.level == MslLogLevel.ERROR && it.message.contains("step limit", ignoreCase = true) })
    }

    @Test
    fun capsNestedStrOutputLengthWithoutOom() = runTest {
        val (engine, _, _) = createHarness()
        val src = msl(
            """
            alias str_bomb {
              var %nested = §str(§str(§str(A, 500), 500), 500)
              var %huge = §str(XY, 9999999)
              var %normal = §str(ab, 3)
              echo -a nestedLen=§len(%nested) hugeLen=§len(%huge) normal=%normal
            }
            """
        )

        engine.loadScript("str1", "str_cap.mrc", src)
        val res = engine.executePublicAlias(1L, "#bangladesh", "str_bomb", "")
        assertTrue(res.handled)

        val echoLine = res.echoes.last().second
        assertTrue(
            "Expected nested \$str length capped at ${MslEvaluator.MAX_STR_OUTPUT_LENGTH}, got: $echoLine",
            echoLine.contains("nestedLen=${MslEvaluator.MAX_STR_OUTPUT_LENGTH}"),
        )
        assertTrue(
            "Expected huge \$str length capped at ${MslEvaluator.MAX_STR_OUTPUT_LENGTH}, got: $echoLine",
            echoLine.contains("hugeLen=${MslEvaluator.MAX_STR_OUTPUT_LENGTH}"),
        )
        assertTrue(
            "Expected normal \$str to remain intact, got: $echoLine",
            echoLine.contains("normal=ababab"),
        )
    }

    @Test
    fun disablingOrUnloadingScriptCancelsBanUnbanAndPlayTimers() = runTest {
        val (engine, bridge, _) = createHarness(timerScope = this)
        val playFile = File(bridge.getScriptDir(), "lines.txt").apply {
            writeText("line1\nline2\nline3\n", Charsets.UTF_8)
        }
        assertTrue(playFile.exists())

        val src = msl(
            """
            alias start_bg {
              ban -u5 #bangladesh Troll
              play #bangladesh lines.txt 200
            }
            """
        )

        engine.loadScript("bg1", "bg.mrc", src)
        engine.executePublicAlias(1L, "#bangladesh", "start_bg", "")

        assertTrue(
            "Expected __ban_unban timer registered, got ${engine.getActiveTimerNames()}",
            engine.getActiveTimerNames().any { it.startsWith("__ban_unban_") },
        )
        assertTrue(
            "Expected __play timer registered, got ${engine.getActiveTimerNames()}",
            engine.getActiveTimerNames().any { it.startsWith("__play_") },
        )

        // Unload immediately before timers fire
        engine.unloadScript("bg1")
        assertTrue(
            "Expected all script timers cleared on unload, got ${engine.getActiveTimerNames()}",
            engine.getActiveTimerNames().isEmpty(),
        )

        advanceTimeBy(10_000.milliseconds)
        runCurrent()

        assertTrue(
            "Unban MODE -b must not fire after script unload: ${bridge.sentRaw}",
            bridge.sentRaw.none { it.second.contains("MODE #bangladesh -b") },
        )
        assertTrue(
            "/play lines must not fire after script unload: ${bridge.sentRaw}",
            bridge.sentRaw.none { it.second.contains("line1") || it.second.contains("line2") },
        )
    }
}

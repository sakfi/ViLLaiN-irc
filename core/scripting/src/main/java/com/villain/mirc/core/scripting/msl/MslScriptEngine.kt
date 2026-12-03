package com.villain.mirc.core.scripting.msl

import com.villain.mirc.core.irc.Hostmask
import com.villain.mirc.core.irc.IrcEvent
import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.protocol.IrcMessageParser
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.aliases.SlashAliasEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sandboxed, non-blocking pure-Kotlin mIRC Scripting Language (mSL) Runtime Interpreter.
 *
 * Manages script lifecycle (`LOAD`/`UNLOAD`), `#group on/off`, public & local aliases,
 * remote events (`on`/`ctcp`/`raw`), local & persistent `%variables`, `if`/`elseif`/`else`/`while`/`goto`,
 * coroutine-backed `.timer` jobs, dynamic `menu` popups, and graceful Windows-only fallbacks.
 */
@Singleton
class MslScriptEngine @Inject constructor(
    private val stateTracker: IrcStateTracker,
    private val slashAliasEngine: SlashAliasEngine,
) {
    private data class ActiveTimerEntry(
        val scriptId: String?,
        val job: Job,
    )

    private class StepBudget(
        var steps: Int = 0,
    )

    private val scripts = linkedMapOf<String, ParsedMslScript>()
    private val groupStates = ConcurrentHashMap<String, ConcurrentHashMap<String, Boolean>>() // scriptId -> (group -> enabled)
    private val globalVars = ConcurrentHashMap<String, String>()
    private val activeTimers = ConcurrentHashMap<String, ActiveTimerEntry>()
    private val autoTimerCounter = AtomicInteger(1)
    private val logIdGen = AtomicLong(1L)
    private val scriptsLock = Any()

    @Volatile
    private var variableStore: MslVariableStore = InMemoryMslVariableStore()

    @Volatile
    private var hostBridge: MslHostBridge = NoOpHostBridge()

    @Volatile
    private var timerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var onGroupStatesChanged: ((scriptId: String, disabledGroups: Set<String>) -> Unit)? = null

    private val _loadedScripts = MutableStateFlow<List<LoadedMslScriptSummary>>(emptyList())
    val loadedScripts: StateFlow<List<LoadedMslScriptSummary>> = _loadedScripts.asStateFlow()

    private val _consoleLogs = MutableStateFlow<List<MslConsoleLogEntry>>(emptyList())
    val consoleLogs: StateFlow<List<MslConsoleLogEntry>> = _consoleLogs.asStateFlow()

    private val _menuItems = MutableStateFlow<List<MslMenuItemDef>>(emptyList())
    val menuItems: StateFlow<List<MslMenuItemDef>> = _menuItems.asStateFlow()

    fun configure(
        hostBridge: MslHostBridge,
        variableStore: MslVariableStore = InMemoryMslVariableStore(),
        timerScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        onGroupStatesChanged: ((scriptId: String, disabledGroups: Set<String>) -> Unit)? = null,
    ) {
        this.hostBridge = hostBridge
        this.variableStore = variableStore
        this.timerScope = timerScope
        this.onGroupStatesChanged = onGroupStatesChanged

        globalVars.clear()
        for ((k, v) in variableStore.loadAll()) {
            globalVars[normalizeVarName(k)] = v
        }
    }

    suspend fun loadScript(
        id: String,
        fileName: String,
        sourceCode: String,
        enabled: Boolean = true,
        disabledGroups: Set<String> = emptySet(),
        triggerOnLoad: Boolean = false,
        serverId: Long = 1L,
    ): LoadedMslScriptSummary {
        val parsed = MslParser.parse(id = id, fileName = fileName, sourceCode = sourceCode, enabled = enabled)
        val groupMap = ConcurrentHashMap<String, Boolean>()
        for ((group, defaultOn) in parsed.initialGroupStates) {
            groupMap[group.lowercase()] = defaultOn
        }
        for (disabled in disabledGroups) {
            groupMap[disabled.lowercase()] = false
        }

        synchronized(scriptsLock) {
            scripts[id] = parsed
            groupStates[id] = groupMap
        }
        publishStateSnapshots()

        for (warn in parsed.parseWarnings) {
            logConsole(fileName, MslLogLevel.WARN, warn)
        }
        logConsole(
            fileName,
            MslLogLevel.INFO,
            "Loaded $fileName (${parsed.aliases.size} aliases, ${parsed.events.size} events, ${parsed.menus.size} menus)${if (!enabled) " [disabled]" else ""}",
        )

        if (enabled && triggerOnLoad) {
            dispatchLifecycleEvent(parsed, MslEventType.LOAD, serverId)
        }
        return toSummary(parsed)
    }

    suspend fun reloadScript(
        id: String,
        newSourceCode: String,
        serverId: Long = 1L,
    ): LoadedMslScriptSummary? {
        val existing = synchronized(scriptsLock) { scripts[id] } ?: return null
        val disabled = currentDisabledGroups(id)
        cancelTimersForScript(id)
        return loadScript(
            id = id,
            fileName = existing.fileName,
            sourceCode = newSourceCode,
            enabled = existing.enabled,
            disabledGroups = disabled,
            triggerOnLoad = existing.enabled,
            serverId = serverId,
        )
    }

    fun setScriptEnabled(id: String, enabled: Boolean) {
        val updated = synchronized(scriptsLock) {
            val cur = scripts[id] ?: return
            val next = cur.copy(enabled = enabled)
            scripts[id] = next
            next
        }
        if (!enabled) {
            cancelTimersForScript(id)
        }
        publishStateSnapshots()
        logConsole(
            updated.fileName,
            MslLogLevel.INFO,
            if (enabled) "Enabled ${updated.fileName}" else "Disabled ${updated.fileName}",
        )
    }

    suspend fun unloadScript(id: String, serverId: Long = 1L) {
        val removed = synchronized(scriptsLock) { scripts[id] } ?: return
        if (removed.enabled) {
            dispatchLifecycleEvent(removed, MslEventType.UNLOAD, serverId)
        }
        synchronized(scriptsLock) {
            scripts.remove(id)
            groupStates.remove(id)
        }
        cancelTimersForScript(id)
        publishStateSnapshots()
        logConsole(removed.fileName, MslLogLevel.INFO, "Unloaded ${removed.fileName}")
    }

    fun clearConsoleLogs() {
        _consoleLogs.value = emptyList()
    }

    fun getGlobalVariable(name: String): String? = globalVars[normalizeVarName(name)]

    fun setGlobalVariable(name: String, value: String) {
        globalVars[normalizeVarName(name)] = value
        persistGlobals()
    }

    fun getActiveTimerNames(): Set<String> = activeTimers.keys.toSet()

    fun cancelTimersForScript(scriptId: String) {
        val toCancel = activeTimers.entries.filter { it.value.scriptId == scriptId }
        for ((timerName, entry) in toCancel) {
            if (activeTimers.remove(timerName, entry)) {
                entry.job.cancel()
            }
        }
    }

    fun cancelAllTimers() {
        for ((_, entry) in activeTimers) {
            entry.job.cancel()
        }
        activeTimers.clear()
    }

    fun getMenuItemsForScope(scope: MslMenuScope): List<MslMenuItemDef> {
        return _menuItems.value.filter { scope in it.scopes }
    }

    fun hasPublicAlias(aliasName: String): Boolean {
        val target = aliasName.removePrefix("/").lowercase()
        return snapshotEnabledScripts().any { script ->
            script.aliases.any { !it.isLocal && it.name == target && isGroupEnabled(script.id, it.groupName) }
        }
    }

    suspend fun executePublicAlias(
        serverId: Long,
        activeBuffer: String,
        aliasName: String,
        rawArgs: String,
    ): MslExecutionResult {
        val target = aliasName.removePrefix("/").lowercase()
        val match = findAlias(scriptId = null, aliasName = target, allowLocal = false)
            ?: return MslExecutionResult(handled = false)
        val (script, aliasDef) = match
        val serverInfo = currentServerInfo(serverId)
        val tokens = if (rawArgs.isBlank()) emptyList() else rawArgs.trim().split(Regex("\\s+"))
        val ctx = MslExecutionContext(
            serverId = serverId,
            scriptId = script.id,
            scriptFileName = script.fileName,
            nick = serverInfo.nick,
            chan = if (isChannel(activeBuffer)) activeBuffer else "",
            active = activeBuffer,
            rawArgs = rawArgs.trim(),
            argTokens = tokens,
        )
        return executeStatements(script, aliasDef.body, ctx, depth = 0).copy(handled = true)
    }

    suspend fun executeMenuItem(
        menuItemId: String,
        serverId: Long,
        channel: String,
        targetNick: String = "",
    ): MslExecutionResult {
        val menu = _menuItems.value.firstOrNull { it.id == menuItemId }
            ?: return MslExecutionResult(handled = false)
        val script = synchronized(scriptsLock) { scripts[menu.scriptId] }
            ?: return MslExecutionResult(handled = false)
        if (!script.enabled || !isGroupEnabled(script.id, menu.groupName)) {
            return MslExecutionResult(handled = false)
        }
        val cleanNick = targetNick.trimStart('~', '&', '@', '%', '+')
        val ial = if (cleanNick.isNotBlank()) stateTracker.getIalEntry(serverId, cleanNick) else null
        val address = ial?.identAtHost.orEmpty()
        val fullAddr = if (cleanNick.isNotBlank() && address.isNotBlank()) "$cleanNick!$address" else cleanNick
        val argList = if (cleanNick.isNotBlank()) listOf(cleanNick) else emptyList()
        val ctx = MslExecutionContext(
            serverId = serverId,
            scriptId = script.id,
            scriptFileName = script.fileName,
            nick = cleanNick,
            pnick = targetNick.ifBlank { cleanNick },
            address = address,
            fullAddress = fullAddr,
            site = ial?.host.orEmpty(),
            chan = if (isChannel(channel)) channel else "",
            active = channel,
            targetNick = cleanNick,
            rawArgs = cleanNick,
            argTokens = argList,
        )
        return executeStatements(script, menu.statements, ctx, depth = 0).copy(handled = true)
    }

    /**
     * Dispatches `on <level>:INPUT:<target>:` before outgoing chat messages/commands are sent.
     * Returns `MslExecutionResult` with `halted = true` or `haltedDefault = true` if a script called `/halt` or `/haltdef`.
     */
    suspend fun dispatchInput(
        serverId: Long,
        activeBuffer: String,
        rawText: String,
    ): MslExecutionResult {
        val enabledScripts = snapshotEnabledScripts()
        if (enabledScripts.isEmpty()) return MslExecutionResult(handled = false)

        val serverInfo = currentServerInfo(serverId)
        val isChan = isChannel(activeBuffer)
        val tokens = if (rawText.isBlank()) emptyList() else rawText.trim().split(Regex("\\s+"))

        var anyMatched = false
        var halted = false
        var haltedDefault = false
        val allRaw = mutableListOf<String>()
        val allEchoes = mutableListOf<Pair<String, String>>()

        for (script in enabledScripts) {
            for (ev in script.events) {
                if (ev.type != MslEventType.INPUT) continue
                if (!isGroupEnabled(script.id, ev.groupName)) continue
                if (!matchesTarget(ev.targetPattern, activeBuffer, isChan)) continue

                anyMatched = true
                val ctx = MslExecutionContext(
                    serverId = serverId,
                    scriptId = script.id,
                    scriptFileName = script.fileName,
                    nick = serverInfo.nick,
                    chan = if (isChan) activeBuffer else "",
                    active = activeBuffer,
                    rawArgs = rawText,
                    argTokens = tokens,
                )
                val res = executeStatements(script, ev.body, ctx, depth = 0)
                allRaw.addAll(res.rawIrcCommands)
                allEchoes.addAll(res.echoes)
                if (res.halted) halted = true
                if (res.haltedDefault) haltedDefault = true
                if (halted) break
            }
            if (halted) break
        }
        return MslExecutionResult(
            handled = anyMatched,
            halted = halted,
            haltedDefault = haltedDefault,
            rawIrcCommands = allRaw,
            echoes = allEchoes,
        )
    }

    /**
     * Dispatches live [IrcEvent]s to all matching `on`, `ctcp`, and `raw` handlers across enabled scripts.
     */
    suspend fun dispatchIrcEvent(event: IrcEvent): MslExecutionResult {
        val enabledScripts = snapshotEnabledScripts()
        if (enabledScripts.isEmpty()) return MslExecutionResult(handled = false)

        return when (event) {
            is IrcEvent.PrivMsg -> {
                val type = if (event.isAction) MslEventType.ACTION else MslEventType.TEXT
                val isChan = isChannel(event.target)
                val hm = Hostmask.parse(event.senderHost.ifBlank { event.senderNick })
                val pnick = formatPrefixedNick(event.serverId, event.target, event.senderNick)
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = type,
                    serverId = event.serverId,
                    matchText = event.message,
                    target = if (isChan) event.target else event.senderNick,
                    isChan = isChan,
                    nick = event.senderNick,
                    pnick = pnick,
                    address = if (hm.user.isNotEmpty() || hm.host.isNotEmpty()) "${hm.user}@${hm.host}" else "",
                    fullAddress = event.senderHost.ifBlank { hm.full },
                    site = hm.host,
                    rawArgs = event.message,
                )
            }
            is IrcEvent.Notice -> {
                val isChan = isChannel(event.target)
                val hm = Hostmask.parse(event.senderHost.ifBlank { event.senderNick })
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.NOTICE,
                    serverId = event.serverId,
                    matchText = event.message,
                    target = if (isChan) event.target else event.senderNick,
                    isChan = isChan,
                    nick = event.senderNick,
                    address = if (hm.user.isNotEmpty() || hm.host.isNotEmpty()) "${hm.user}@${hm.host}" else "",
                    fullAddress = event.senderHost.ifBlank { hm.full },
                    site = hm.host,
                    rawArgs = event.message,
                )
            }
            is IrcEvent.Ctcp -> {
                val isChan = isChannel(event.target)
                val hm = Hostmask.parse(event.senderHost.ifBlank { event.senderNick })
                val fullCtcp = if (event.args.isBlank()) event.command else "${event.command} ${event.args}"
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.CTCP,
                    serverId = event.serverId,
                    matchText = fullCtcp,
                    target = if (isChan) event.target else event.senderNick,
                    isChan = isChan,
                    nick = event.senderNick,
                    address = if (hm.user.isNotEmpty() || hm.host.isNotEmpty()) "${hm.user}@${hm.host}" else "",
                    fullAddress = event.senderHost.ifBlank { hm.full },
                    site = hm.host,
                    rawArgs = fullCtcp,
                )
            }
            is IrcEvent.Join -> {
                val hm = Hostmask.parse(event.host.ifBlank { event.nick })
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.JOIN,
                    serverId = event.serverId,
                    matchText = "",
                    target = event.channel,
                    isChan = true,
                    nick = event.nick,
                    address = if (hm.user.isNotEmpty() || hm.host.isNotEmpty()) "${hm.user}@${hm.host}" else "",
                    fullAddress = event.host.ifBlank { hm.full },
                    site = hm.host,
                    rawArgs = event.channel,
                )
            }
            is IrcEvent.Part -> {
                val ial = stateTracker.getIalEntry(event.serverId, event.nick)
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.PART,
                    serverId = event.serverId,
                    matchText = event.reason,
                    target = event.channel,
                    isChan = true,
                    nick = event.nick,
                    address = ial?.identAtHost.orEmpty(),
                    fullAddress = ial?.let { "${it.nick}!${it.identAtHost}" } ?: event.nick,
                    site = ial?.host.orEmpty(),
                    rawArgs = event.reason,
                )
            }
            is IrcEvent.Quit -> {
                val ial = stateTracker.getIalEntry(event.serverId, event.nick)
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.QUIT,
                    serverId = event.serverId,
                    matchText = event.reason,
                    target = "*",
                    isChan = false,
                    nick = event.nick,
                    address = ial?.identAtHost.orEmpty(),
                    fullAddress = ial?.let { "${it.nick}!${it.identAtHost}" } ?: event.nick,
                    site = ial?.host.orEmpty(),
                    rawArgs = event.reason,
                )
            }
            is IrcEvent.Kick -> {
                val ial = stateTracker.getIalEntry(event.serverId, event.kickerNick)
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.KICK,
                    serverId = event.serverId,
                    matchText = event.reason,
                    target = event.channel,
                    isChan = true,
                    nick = event.kickerNick,
                    targetNick = event.targetNick,
                    address = ial?.identAtHost.orEmpty(),
                    fullAddress = ial?.let { "${it.nick}!${it.identAtHost}" } ?: event.kickerNick,
                    site = ial?.host.orEmpty(),
                    rawArgs = event.reason,
                )
            }
            is IrcEvent.ModeChange -> {
                val isChan = isChannel(event.target)
                val fullMode = (listOf(event.modes) + event.args).joinToString(" ")
                val modeRes = dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.MODE,
                    serverId = event.serverId,
                    matchText = fullMode,
                    target = event.target,
                    isChan = isChan,
                    nick = event.setterNick,
                    rawArgs = fullMode,
                )
                // Also fire BAN / UNBAN events when +b / -b is present on a channel
                if (isChan) {
                    var adding = true
                    var argIdx = 0
                    for (ch in event.modes) {
                        when (ch) {
                            '+' -> adding = true
                            '-' -> adding = false
                            'b' -> {
                                val mask = event.args.getOrNull(argIdx++) ?: continue
                                dispatchMatchedEvent(
                                    scripts = enabledScripts,
                                    type = if (adding) MslEventType.BAN else MslEventType.UNBAN,
                                    serverId = event.serverId,
                                    matchText = mask,
                                    target = event.target,
                                    isChan = true,
                                    nick = event.setterNick,
                                    banMask = mask,
                                    rawArgs = mask,
                                )
                            }
                            'o', 'h', 'v', 'a', 'q', 'k', 'e', 'I' -> argIdx++
                            'l' -> if (adding) argIdx++
                        }
                    }
                }
                modeRes
            }
            is IrcEvent.NickChange -> {
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.NICK,
                    serverId = event.serverId,
                    matchText = event.newNick,
                    target = "*",
                    isChan = false,
                    nick = event.oldNick,
                    newNick = event.newNick,
                    rawArgs = event.newNick,
                )
            }
            is IrcEvent.Registered -> {
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.CONNECT,
                    serverId = event.serverId,
                    matchText = event.networkName,
                    target = "*",
                    isChan = false,
                    nick = event.currentNick,
                    rawArgs = event.networkName,
                )
            }
            is IrcEvent.Disconnected -> {
                dispatchMatchedEvent(
                    scripts = enabledScripts,
                    type = MslEventType.DISCONNECT,
                    serverId = event.serverId,
                    matchText = event.reason,
                    target = "*",
                    isChan = false,
                    nick = currentServerInfo(event.serverId).nick,
                    rawArgs = event.reason,
                )
            }
            is IrcEvent.RawLine -> {
                if (event.direction != IrcEvent.RawLine.Direction.IN) return MslExecutionResult(handled = false)
                val parsed = IrcMessageParser.parse(event.line) ?: return MslExecutionResult(handled = false)
                val numeric = parsed.numeric?.toString() ?: return MslExecutionResult(handled = false)
                val payload = parsed.params.joinToString(" ")
                dispatchRawNumeric(enabledScripts, event.serverId, numeric, payload, parsed.params)
            }
            else -> MslExecutionResult(handled = false)
        }
    }

    private suspend fun dispatchLifecycleEvent(script: ParsedMslScript, type: MslEventType, serverId: Long) {
        val active = runCatching { hostBridge.getActiveBuffer(serverId) }.getOrDefault("")
        for (ev in script.events) {
            if (ev.type != type) continue
            if (!isGroupEnabled(script.id, ev.groupName)) continue
            val ctx = MslExecutionContext(
                serverId = serverId,
                scriptId = script.id,
                scriptFileName = script.fileName,
                nick = currentServerInfo(serverId).nick,
                chan = if (isChannel(active)) active else "",
                active = active,
            )
            executeStatements(script, ev.body, ctx, depth = 0)
        }
    }

    private suspend fun dispatchRawNumeric(
        scripts: List<ParsedMslScript>,
        serverId: Long,
        numeric: String,
        payload: String,
        params: List<String>,
    ): MslExecutionResult {
        var matchedAny = false
        val allRaw = mutableListOf<String>()
        val allEchoes = mutableListOf<Pair<String, String>>()
        val active = runCatching { hostBridge.getActiveBuffer(serverId) }.getOrDefault("")

        for (script in scripts) {
            for (ev in script.events) {
                if (ev.type != MslEventType.RAW) continue
                if (!isGroupEnabled(script.id, ev.groupName)) continue
                if (ev.rawNumeric != "*" && ev.rawNumeric != numeric) continue
                if (!matchesPattern(ev.matchPattern, payload, ev.isRegex)) continue

                matchedAny = true
                val ctx = MslExecutionContext(
                    serverId = serverId,
                    scriptId = script.id,
                    scriptFileName = script.fileName,
                    nick = currentServerInfo(serverId).nick,
                    active = active,
                    rawNumeric = numeric,
                    rawArgs = payload,
                    argTokens = params,
                )
                val res = executeStatements(script, ev.body, ctx, depth = 0)
                allRaw.addAll(res.rawIrcCommands)
                allEchoes.addAll(res.echoes)
            }
        }
        return MslExecutionResult(handled = matchedAny, rawIrcCommands = allRaw, echoes = allEchoes)
    }

    private suspend fun dispatchMatchedEvent(
        scripts: List<ParsedMslScript>,
        type: MslEventType,
        serverId: Long,
        matchText: String,
        target: String,
        isChan: Boolean,
        nick: String,
        pnick: String = nick,
        targetNick: String = "",
        address: String = "",
        fullAddress: String = "",
        site: String = "",
        banMask: String = "",
        newNick: String = "",
        rawArgs: String = "",
    ): MslExecutionResult {
        var matchedAny = false
        var halted = false
        var haltedDefault = false
        val allRaw = mutableListOf<String>()
        val allEchoes = mutableListOf<Pair<String, String>>()
        val active = runCatching { hostBridge.getActiveBuffer(serverId) }.getOrDefault(if (isChan) target else "")
        val tokens = if (rawArgs.isBlank()) emptyList() else rawArgs.trim().split(Regex("\\s+"))

        for (script in scripts) {
            for (ev in script.events) {
                if (ev.type != type) continue
                if (!isGroupEnabled(script.id, ev.groupName)) continue
                if (type in setOf(MslEventType.TEXT, MslEventType.NOTICE, MslEventType.ACTION, MslEventType.CTCP)) {
                    if (!matchesPattern(ev.matchPattern, matchText, ev.isRegex)) continue
                }
                if (type in setOf(
                        MslEventType.TEXT, MslEventType.NOTICE, MslEventType.ACTION, MslEventType.CTCP,
                        MslEventType.JOIN, MslEventType.PART, MslEventType.KICK,
                        MslEventType.BAN, MslEventType.UNBAN, MslEventType.MODE,
                    )
                ) {
                    if (!matchesTarget(ev.targetPattern, target, isChan)) continue
                }

                matchedAny = true
                val ctx = MslExecutionContext(
                    serverId = serverId,
                    scriptId = script.id,
                    scriptFileName = script.fileName,
                    nick = nick,
                    pnick = pnick,
                    address = address,
                    fullAddress = fullAddress,
                    site = site,
                    chan = if (isChan) target else "",
                    active = active.ifBlank { target },
                    targetNick = targetNick,
                    banMask = banMask,
                    newNick = newNick,
                    rawArgs = rawArgs,
                    argTokens = tokens,
                )
                val res = executeStatements(script, ev.body, ctx, depth = 0)
                allRaw.addAll(res.rawIrcCommands)
                allEchoes.addAll(res.echoes)
                if (res.halted) halted = true
                if (res.haltedDefault) haltedDefault = true
            }
        }
        return MslExecutionResult(
            handled = matchedAny,
            halted = halted,
            haltedDefault = haltedDefault,
            rawIrcCommands = allRaw,
            echoes = allEchoes,
        )
    }

    private class ExecFrame(
        val script: ParsedMslScript,
        val evalState: MslEvaluator.EvalState,
        val evaluator: MslEvaluator,
        val depth: Int,
        val stepBudget: StepBudget,
        var halted: Boolean = false,
        var haltedDefault: Boolean = false,
        var returned: Boolean = false,
        var returnValue: String? = null,
        var loopBreak: Boolean = false,
        var loopContinue: Boolean = false,
        val rawCommands: MutableList<String> = mutableListOf(),
        val echoes: MutableList<Pair<String, String>> = mutableListOf(),
    )

    private suspend fun executeStatements(
        script: ParsedMslScript,
        statements: List<MslStatement>,
        ctx: MslExecutionContext,
        depth: Int,
        stepBudget: StepBudget = StepBudget(),
    ): MslExecutionResult {
        if (depth > MAX_RECURSION_DEPTH) {
            logConsole(script.fileName, MslLogLevel.ERROR, "Max recursion depth ($MAX_RECURSION_DEPTH) exceeded; execution halted.")
            return MslExecutionResult(halted = true)
        }
        val evalState = MslEvaluator.EvalState(
            ctx = ctx,
            serverInfo = currentServerInfo(ctx.serverId),
        )
        val evaluator = MslEvaluator(
            stateTracker = stateTracker,
            getGlobalVar = { key -> globalVars[normalizeVarName(key)] },
            resolveScriptDir = { hostBridge.getScriptDir() },
            onWarn = { msg -> logConsole(script.fileName, MslLogLevel.WARN, msg) },
            invokeCustomIdentifier = { callerScriptId, name, args ->
                invokeCustomAliasAsIdentifier(callerScriptId, ctx, name, args, depth + 1, stepBudget)
            },
        )
        val frame = ExecFrame(
            script = script,
            evalState = evalState,
            evaluator = evaluator,
            depth = depth,
            stepBudget = stepBudget,
        )
        runStatementList(statements, frame)
        return MslExecutionResult(
            handled = true,
            halted = frame.halted,
            haltedDefault = frame.haltedDefault,
            returnValue = frame.returnValue,
            rawIrcCommands = frame.rawCommands.toList(),
            echoes = frame.echoes.toList(),
        )
    }

    private suspend fun invokeCustomAliasAsIdentifier(
        callerScriptId: String,
        parentCtx: MslExecutionContext,
        name: String,
        args: List<String>,
        depth: Int,
        stepBudget: StepBudget,
    ): String? {
        val match = findAlias(scriptId = callerScriptId, aliasName = name.lowercase(), allowLocal = true)
            ?: return null
        val (targetScript, aliasDef) = match
        val joined = args.joinToString(" ")
        val childCtx = parentCtx.copy(
            scriptId = targetScript.id,
            scriptFileName = targetScript.fileName,
            rawArgs = joined,
            argTokens = args,
        )
        val res = executeStatements(targetScript, aliasDef.body, childCtx, depth = depth, stepBudget = stepBudget)
        return res.returnValue ?: ""
    }

    private suspend fun runStatementList(statements: List<MslStatement>, frame: ExecFrame) {
        val labelMap = mutableMapOf<String, Int>()
        statements.forEachIndexed { idx, stmt ->
            if (stmt is MslStatement.Label) {
                labelMap[stmt.name] = idx
            }
        }

        var idx = 0
        while (idx < statements.size) {
            if (frame.returned || frame.halted || frame.loopBreak || frame.loopContinue) return
            if (++frame.stepBudget.steps > MAX_EXECUTION_STEPS) {
                logConsole(frame.script.fileName, MslLogLevel.ERROR, "Execution step limit ($MAX_EXECUTION_STEPS) reached; aborting to keep UI responsive.")
                frame.halted = true
                return
            }

            when (val stmt = statements[idx]) {
                is MslStatement.Label -> idx++
                is MslStatement.Goto -> {
                    val targetIdx = labelMap[stmt.targetLabel]
                    if (targetIdx != null) {
                        idx = targetIdx + 1
                    } else {
                        logConsole(frame.script.fileName, MslLogLevel.WARN, "Label :${stmt.targetLabel} not found.")
                        idx++
                    }
                }
                is MslStatement.IfChain -> {
                    var matched = false
                    for (branch in stmt.branches) {
                        if (frame.evaluator.evaluateCondition(branch.condition, frame.evalState)) {
                            runStatementList(branch.body, frame)
                            matched = true
                            break
                        }
                    }
                    if (!matched && stmt.elseBody.isNotEmpty()) {
                        runStatementList(stmt.elseBody, frame)
                    }
                    idx++
                }
                is MslStatement.WhileLoop -> {
                    while (!frame.returned && !frame.halted && frame.evaluator.evaluateCondition(stmt.condition, frame.evalState)) {
                        if (++frame.stepBudget.steps > MAX_EXECUTION_STEPS) {
                            logConsole(frame.script.fileName, MslLogLevel.ERROR, "Loop step limit reached; aborting while loop.")
                            frame.halted = true
                            break
                        }
                        frame.loopContinue = false
                        runStatementList(stmt.body, frame)
                        if (frame.loopBreak) {
                            frame.loopBreak = false
                            break
                        }
                        frame.loopContinue = false
                    }
                    idx++
                }
                is MslStatement.Command -> {
                    executeCommand(stmt.rawLine, frame)
                    idx++
                }
            }
        }
    }

    private suspend fun executeCommand(rawLine: String, frame: ExecFrame) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) return

        // Strip optional silent `.` and/or `/` command prefixes (e.g. `.msg`, `/halt`, `/.timer`)
        val stripped = trimmed.removePrefix("/").removePrefix(".").removePrefix("/").trim()
        if (stripped.isEmpty()) return

        val firstSpace = stripped.indexOfFirst { it.isWhitespace() }
        val cmdToken = (if (firstSpace < 0) stripped else stripped.substring(0, firstSpace)).lowercase()
        val rawArgs = if (firstSpace < 0) "" else stripped.substring(firstSpace + 1).trim()

        // Special handling for `.timer[name] ...` where name is attached directly to `timer`
        if (cmdToken.startsWith("timer")) {
            handleTimerCommand(cmdToken, rawArgs, frame)
            return
        }

        // Control-flow keywords that don't want full premature evaluation of variable names
        when (cmdToken) {
            "var" -> { handleVarCommand(rawArgs, frame); return }
            "set" -> { handleSetCommand(rawArgs, frame); return }
            "unset" -> { handleUnsetCommand(rawArgs, frame); return }
            "inc" -> { handleIncDecCommand(rawArgs, deltaSign = 1, frame = frame); return }
            "dec" -> { handleIncDecCommand(rawArgs, deltaSign = -1, frame = frame); return }
            "enable" -> { handleGroupToggle(rawArgs, enable = true, frame = frame); return }
            "disable" -> { handleGroupToggle(rawArgs, enable = false, frame = frame); return }
            "halt" -> { frame.halted = true; return }
            "haltdef" -> { frame.haltedDefault = true; return }
            "break" -> { frame.loopBreak = true; return }
            "continue" -> { frame.loopContinue = true; return }
            "return" -> {
                frame.returnValue = if (rawArgs.isEmpty()) "" else frame.evaluator.evaluateText(rawArgs, frame.evalState)
                frame.returned = true
                return
            }
            "dll", "comopen", "comclose", "comreg", "dialog", "did", "dde", "run" -> {
                logConsole(frame.script.fileName, MslLogLevel.WARN, "Skipped Windows-only command: $cmdToken $rawArgs".trim())
                return
            }
        }

        // Evaluate arguments for standard IRC / script commands
        val evalArgs = if (rawArgs.isEmpty()) "" else frame.evaluator.evaluateText(rawArgs, frame.evalState)
        val serverId = frame.evalState.ctx.serverId
        val activeChan = frame.evalState.ctx.chan.ifBlank { frame.evalState.ctx.active }

        when (cmdToken) {
            "msg", "privmsg" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val target = parts.getOrNull(0).orEmpty()
                val text = parts.getOrNull(1).orEmpty()
                if (target.isNotBlank() && text.isNotEmpty()) {
                    emitRaw(serverId, IrcCommandBuilder.privMsg(target, text), frame)
                }
            }
            "say" -> {
                if (activeChan.isNotBlank() && evalArgs.isNotEmpty()) {
                    emitRaw(serverId, IrcCommandBuilder.privMsg(activeChan, evalArgs), frame)
                }
            }
            "me" -> {
                if (activeChan.isNotBlank() && evalArgs.isNotEmpty()) {
                    emitRaw(serverId, IrcCommandBuilder.action(activeChan, evalArgs), frame)
                }
            }
            "describe" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val target = parts.getOrNull(0).orEmpty()
                val text = parts.getOrNull(1).orEmpty()
                if (target.isNotBlank() && text.isNotEmpty()) {
                    emitRaw(serverId, IrcCommandBuilder.action(target, text), frame)
                }
            }
            "notice" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val target = parts.getOrNull(0).orEmpty()
                val text = parts.getOrNull(1).orEmpty()
                if (target.isNotBlank() && text.isNotEmpty()) {
                    emitRaw(serverId, IrcCommandBuilder.notice(target, text), frame)
                }
            }
            "echo" -> handleEchoCommand(evalArgs, frame)
            "mode" -> {
                val tokens = evalArgs.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (tokens.isNotEmpty()) {
                    val target = tokens[0]
                    val modes = tokens.getOrNull(1).orEmpty()
                    val modeArgs = if (tokens.size > 2) tokens.drop(2) else emptyList()
                    emitRaw(serverId, IrcCommandBuilder.mode(target, modes, modeArgs), frame)
                }
            }
            "kick" -> {
                val parts = evalArgs.split(" ", limit = 3)
                val chan = parts.getOrNull(0).orEmpty()
                val nick = parts.getOrNull(1).orEmpty()
                val reason = parts.getOrNull(2).orEmpty()
                if (chan.isNotBlank() && nick.isNotBlank()) {
                    emitRaw(serverId, IrcCommandBuilder.kick(chan, nick, reason), frame)
                }
            }
            "ban" -> handleBanCommand(evalArgs, frame)
            "join", "j" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val chan = parts.getOrNull(0).orEmpty()
                val key = parts.getOrNull(1)?.ifBlank { null }
                if (chan.isNotBlank()) {
                    emitRaw(serverId, IrcCommandBuilder.join(chan, key), frame)
                }
            }
            "part", "p" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val first = parts.getOrNull(0).orEmpty()
                val (chan, reason) = if (isChannel(first)) {
                    first to parts.getOrNull(1).orEmpty()
                } else {
                    activeChan to evalArgs
                }
                if (chan.isNotBlank()) {
                    emitRaw(serverId, IrcCommandBuilder.part(chan, reason), frame)
                }
            }
            "nick" -> if (evalArgs.isNotBlank()) emitRaw(serverId, IrcCommandBuilder.nick(evalArgs.substringBefore(' ')), frame)
            "topic" -> {
                val parts = evalArgs.split(" ", limit = 2)
                val first = parts.getOrNull(0).orEmpty()
                if (isChannel(first)) {
                    emitRaw(serverId, IrcCommandBuilder.topic(first, parts.getOrNull(1)), frame)
                } else if (activeChan.isNotBlank()) {
                    emitRaw(serverId, IrcCommandBuilder.topic(activeChan, evalArgs.ifBlank { null }), frame)
                }
            }
            "whois" -> if (evalArgs.isNotBlank()) emitRaw(serverId, IrcCommandBuilder.whois(evalArgs.substringBefore(' ')), frame)
            "ctcp" -> {
                val parts = evalArgs.split(" ", limit = 3)
                val target = parts.getOrNull(0).orEmpty()
                val ctcpCmd = parts.getOrNull(1).orEmpty()
                val ctcpArgs = parts.getOrNull(2).orEmpty()
                if (target.isNotBlank() && ctcpCmd.isNotBlank()) {
                    emitRaw(serverId, IrcCommandBuilder.ctcp(target, ctcpCmd, ctcpArgs), frame)
                }
            }
            "raw", "quote" -> {
                val sanitized = sanitizeRawIrcLine(evalArgs)
                if (sanitized.isNotBlank()) {
                    emitRaw(serverId, sanitized, frame)
                }
            }
            "write" -> handleWriteCommand(evalArgs, frame)
            "writeini" -> handleWriteIniCommand(evalArgs, frame)
            "remini" -> handleRemIniCommand(evalArgs, frame)
            "play" -> handlePlayCommand(evalArgs, frame)
            else -> {
                // Check script-local or public alias invocation
                val aliasMatch = findAlias(scriptId = frame.script.id, aliasName = cmdToken, allowLocal = true)
                if (aliasMatch != null) {
                    val (targetScript, aliasDef) = aliasMatch
                    val tokens = if (evalArgs.isBlank()) emptyList() else evalArgs.trim().split(Regex("\\s+"))
                    val childCtx = frame.evalState.ctx.copy(
                        scriptId = targetScript.id,
                        scriptFileName = targetScript.fileName,
                        rawArgs = evalArgs,
                        argTokens = tokens,
                    )
                    val childRes = executeStatements(
                        script = targetScript,
                        statements = aliasDef.body,
                        ctx = childCtx,
                        depth = frame.depth + 1,
                        stepBudget = frame.stepBudget,
                    )
                    frame.rawCommands.addAll(childRes.rawIrcCommands)
                    frame.echoes.addAll(childRes.echoes)
                    if (childRes.halted) frame.halted = true
                    if (childRes.haltedDefault) frame.haltedDefault = true
                } else {
                    // Fallback: check built-in SlashAliasEngine (e.g., /op, /deop, /kb, /lockchan)
                    val builtIn = slashAliasEngine.resolve(serverId, activeChan, "/$cmdToken $evalArgs".trim())
                    if (builtIn.handled) {
                        for (rawCmd in builtIn.rawIrcCommands) emitRaw(serverId, rawCmd, frame)
                        for (fb in builtIn.localFeedback) {
                            frame.echoes.add(activeChan to fb)
                            hostBridge.appendEcho(serverId, activeChan, fb)
                        }
                    } else if (cmdToken.isNotBlank()) {
                        logConsole(frame.script.fileName, MslLogLevel.WARN, "Unknown or unsupported command: /$cmdToken")
                    }
                }
            }
        }
    }

    private suspend fun handleVarCommand(rawArgs: String, frame: ExecFrame) {
        var rest = rawArgs.trim()
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) return
            rest = rest.substring(sp + 1).trim()
        }
        // Split comma-separated assignments: `var %a = 1, %b = 2` (respecting parentheses)
        val assignments = splitCommaOutsideParens(rest)
        for (item in assignments) {
            val t = item.trim()
            if (!t.startsWith("%")) continue
            val eqIdx = t.indexOf('=')
            val (varName, rawVal) = if (eqIdx > 0) {
                t.substring(0, eqIdx).trim() to t.substring(eqIdx + 1).trim()
            } else {
                val sp = t.indexOfFirst { it.isWhitespace() }
                if (sp > 0) t.substring(0, sp).trim() to t.substring(sp + 1).trim() else t to ""
            }
            val key = normalizeVarName(varName)
            val evaluated = frame.evaluator.evaluateText(rawVal, frame.evalState)
            frame.evalState.localVars[key] = evaluated
        }
    }

    private suspend fun handleSetCommand(rawArgs: String, frame: ExecFrame) {
        var rest = rawArgs.trim()
        var unsetSec: Long? = null
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) return
            val flag = rest.substring(0, sp).lowercase()
            if (flag.startsWith("-u")) unsetSec = flag.substring(2).toLongOrNull()
            rest = rest.substring(sp + 1).trim()
        }
        if (!rest.startsWith("%")) return
        val sp = rest.indexOfFirst { it.isWhitespace() }
        val varName = if (sp < 0) rest else rest.substring(0, sp)
        val rawVal = if (sp < 0) "" else rest.substring(sp + 1).trim()
        val key = normalizeVarName(varName)
        val evaluated = frame.evaluator.evaluateText(rawVal, frame.evalState)
        globalVars[key] = evaluated
        persistGlobals()
        if (unsetSec != null && unsetSec > 0) {
            scheduleUnsetGlobal(key, unsetSec, scriptId = frame.script.id)
        }
    }

    private fun handleUnsetCommand(rawArgs: String, frame: ExecFrame) {
        val tokens = rawArgs.trim().split(Regex("\\s+")).filter { it.startsWith("%") }
        var globalsChanged = false
        for (tok in tokens) {
            val pat = normalizeVarName(tok)
            if (pat.contains('*') || pat.contains('?')) {
                frame.evalState.localVars.keys.removeAll { MslEvaluator.wildcardMatch(pat, it) }
                val toRemove = globalVars.keys.filter { MslEvaluator.wildcardMatch(pat, it) }
                toRemove.forEach { globalVars.remove(it); globalsChanged = true }
            } else {
                frame.evalState.localVars.remove(pat)
                if (globalVars.remove(pat) != null) globalsChanged = true
            }
        }
        if (globalsChanged) persistGlobals()
    }

    private suspend fun handleIncDecCommand(rawArgs: String, deltaSign: Int, frame: ExecFrame) {
        var rest = rawArgs.trim()
        var unsetSec: Long? = null
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) return
            val flag = rest.substring(0, sp).lowercase()
            if (flag.startsWith("-u")) unsetSec = flag.substring(2).toLongOrNull()
            rest = rest.substring(sp + 1).trim()
        }
        val parts = rest.split(Regex("\\s+"), limit = 2)
        val varName = parts.getOrNull(0)?.takeIf { it.startsWith("%") } ?: return
        val amountStr = parts.getOrNull(1)?.let { frame.evaluator.evaluateText(it, frame.evalState) }
        val amount = amountStr?.toDoubleOrNull() ?: 1.0
        val key = normalizeVarName(varName)

        val isLocal = frame.evalState.localVars.containsKey(key)
        val current = (if (isLocal) frame.evalState.localVars[key] else globalVars[key])?.toDoubleOrNull() ?: 0.0
        val next = current + (deltaSign * amount)
        val formatted = if (next == next.toLong().toDouble()) next.toLong().toString() else next.toString()

        if (isLocal) {
            frame.evalState.localVars[key] = formatted
        } else {
            globalVars[key] = formatted
            persistGlobals()
            if (unsetSec != null && unsetSec > 0) scheduleUnsetGlobal(key, unsetSec, scriptId = frame.script.id)
        }
    }

    private fun handleGroupToggle(rawArgs: String, enable: Boolean, frame: ExecFrame) {
        val groupName = rawArgs.trim().substringBefore(' ').lowercase()
        if (!groupName.startsWith("#")) return
        val map = groupStates.getOrPut(frame.script.id) { ConcurrentHashMap() }
        map[groupName] = enable
        onGroupStatesChanged?.invoke(frame.script.id, currentDisabledGroups(frame.script.id))
        publishStateSnapshots()
        logConsole(frame.script.fileName, MslLogLevel.INFO, "Group $groupName ${if (enable) "enabled" else "disabled"}")
    }

    private suspend fun handleTimerCommand(cmdToken: String, rawArgs: String, frame: ExecFrame) {
        val explicitName = cmdToken.removePrefix("timer").lowercase()
        var rest = rawArgs.trim()
        var isMillis = false
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) break
            val flag = rest.substring(0, sp).lowercase()
            if ('m' in flag) isMillis = true
            rest = rest.substring(sp + 1).trim()
        }

        // `.timerName off`
        if (rest.equals("off", ignoreCase = true)) {
            if (explicitName.isNotEmpty()) {
                activeTimers.remove(explicitName)?.job?.cancel()
            } else {
                cancelAllTimers()
            }
            return
        }

        // Parse `<reps> <interval> <command>` (also supports `timer name reps interval cmd` when explicitName is empty and first token isn't numeric)
        val tokens = rest.split(Regex("\\s+"), limit = 4)
        var timerName = explicitName
        var repsStr: String
        var intervalStr: String
        var commandStr: String

        if (timerName.isEmpty() && tokens.size >= 4 && tokens[0].toIntOrNull() == null) {
            timerName = tokens[0].lowercase()
            repsStr = tokens[1]
            intervalStr = tokens[2]
            commandStr = tokens[3]
        } else {
            if (tokens.size < 3) return
            if (timerName.isEmpty()) timerName = "t${autoTimerCounter.getAndIncrement()}"
            repsStr = tokens[0]
            intervalStr = tokens[1]
            commandStr = rest.substringAfter(tokens[0]).trim().substringAfter(tokens[1]).trim()
        }

        val reps = frame.evaluator.evaluateText(repsStr, frame.evalState).toIntOrNull() ?: return
        val intervalNum = frame.evaluator.evaluateText(intervalStr, frame.evalState).toDoubleOrNull() ?: return
        val delayMs = (if (isMillis) intervalNum else intervalNum * 1000.0).toLong().coerceAtLeast(10L)

        // Evaluate command line at timer creation time (standard mIRC behavior)
        val evaluatedCommand = frame.evaluator.evaluateText(commandStr, frame.evalState)
        val parsedStmts = MslParser.parseInlineCommands(evaluatedCommand)
        val capturedCtx = frame.evalState.ctx.copy()
        val capturedScript = frame.script
        val ownerScriptId = capturedScript.id

        activeTimers.remove(timerName)?.job?.cancel()
        var entryRef: ActiveTimerEntry? = null
        val job = timerScope.launch(start = CoroutineStart.LAZY) {
            try {
                var count = 0
                while (isActive && (reps == 0 || count < reps)) {
                    delay(delayMs)
                    if (!isActive || !isScriptActive(ownerScriptId)) break
                    executeStatements(capturedScript, parsedStmts, capturedCtx, depth = 0)
                    count++
                }
            } finally {
                entryRef?.let { activeTimers.remove(timerName, it) }
            }
        }
        val entry = ActiveTimerEntry(scriptId = ownerScriptId, job = job)
        entryRef = entry
        activeTimers[timerName] = entry
        job.start()
    }

    private fun handleEchoCommand(evalArgs: String, frame: ExecFrame) {
        var rest = evalArgs.trim()
        var target = frame.evalState.ctx.active.ifBlank { frame.evalState.ctx.chan }
        var explicitTarget = false

        // Parse leading flags like `-a`, `-s`, `-e`, `-t`, `-at`
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) return
            val flags = rest.substring(1, sp).lowercase()
            if ('a' in flags) {
                target = runCatching { hostBridge.getActiveBuffer(frame.evalState.ctx.serverId) }.getOrDefault(target)
                explicitTarget = true
            } else if ('s' in flags) {
                target = "Status"
                explicitTarget = true
            }
            rest = rest.substring(sp + 1).trim()
        }

        // Optional mIRC color index (e.g. `echo -a 4 Alert!`)
        val firstWord = rest.substringBefore(' ')
        if (firstWord.toIntOrNull() != null && rest.contains(' ')) {
            val colorNum = firstWord.toInt()
            if (colorNum in 0..99) {
                rest = rest.substringAfter(' ').trim()
            }
        }

        // Optional explicit `#channel` target if no `-a`/`-s` flag was supplied
        if (!explicitTarget && (rest.startsWith("#") || rest.startsWith("&")) && rest.contains(' ')) {
            target = rest.substringBefore(' ')
            rest = rest.substringAfter(' ').trim()
        }

        if (rest.isEmpty()) return
        frame.echoes.add(target to rest)
        hostBridge.appendEcho(frame.evalState.ctx.serverId, target, rest)
        logConsole(frame.script.fileName, MslLogLevel.ECHO, rest)
    }

    private suspend fun handleBanCommand(evalArgs: String, frame: ExecFrame) {
        val tokens = evalArgs.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return
        var idx = 0
        var unbanSec: Long? = null
        var kickToo = false
        while (idx < tokens.size && tokens[idx].startsWith("-")) {
            val flag = tokens[idx].lowercase()
            if ('k' in flag) kickToo = true
            val uIdx = flag.indexOf('u')
            if (uIdx > 0) unbanSec = flag.substring(uIdx + 1).takeWhile { it.isDigit() }.toLongOrNull()
            idx++
        }
        val chan = tokens.getOrNull(idx)?.takeIf { isChannel(it) }?.also { idx++ }
            ?: frame.evalState.ctx.chan
        val nickOrMask = tokens.getOrNull(idx) ?: return
        if (chan.isBlank()) return

        val serverId = frame.evalState.ctx.serverId
        val mask = if (nickOrMask.contains('!') || nickOrMask.contains('@')) {
            nickOrMask
        } else {
            val ial = stateTracker.getIalEntry(serverId, nickOrMask)
            if (ial != null && ial.host.isNotBlank()) "*!*@${ial.host}" else "$nickOrMask!*@*"
        }
        emitRaw(serverId, IrcCommandBuilder.mode(chan, "+b", listOf(mask)), frame)
        if (kickToo && !nickOrMask.contains('!')) {
            val reason = tokens.drop(idx + 1).joinToString(" ").ifBlank { "Banned" }
            emitRaw(serverId, IrcCommandBuilder.kick(chan, nickOrMask, reason), frame)
        }
        if (unbanSec != null && unbanSec > 0) {
            val delayMs = unbanSec * 1000L
            val ownerScriptId = frame.script.id
            val timerKey = "__ban_unban_${serverId}_${chan.lowercase()}_${mask.lowercase()}"
            var entryRef: ActiveTimerEntry? = null
            val job = timerScope.launch(start = CoroutineStart.LAZY) {
                try {
                    delay(delayMs)
                    if (isActive && isScriptActive(ownerScriptId)) {
                        hostBridge.sendRawIrc(serverId, IrcCommandBuilder.mode(chan, "-b", listOf(mask)))
                    }
                } finally {
                    entryRef?.let { activeTimers.remove(timerKey, it) }
                }
            }
            val entry = ActiveTimerEntry(scriptId = ownerScriptId, job = job)
            entryRef = entry
            activeTimers.put(timerKey, entry)?.job?.cancel()
            job.start()
        }
    }

    private fun handleWriteCommand(evalArgs: String, frame: ExecFrame) {
        var rest = evalArgs.trim()
        var clear = false
        while (rest.startsWith("-")) {
            val sp = rest.indexOf(' ')
            if (sp < 0) return
            if (rest.substring(1, sp).contains('c', ignoreCase = true)) clear = true
            rest = rest.substring(sp + 1).trim()
        }
        val parts = rest.split(" ", limit = 2)
        val fileName = parts.getOrNull(0).orEmpty()
        val lineText = parts.getOrNull(1).orEmpty()
        val file = resolveSandboxedFile(fileName) ?: run {
            logConsole(frame.script.fileName, MslLogLevel.WARN, "Blocked /write outside script sandbox: $fileName")
            return
        }
        runCatching {
            file.parentFile?.mkdirs()
            if (clear) {
                file.writeText(if (lineText.isNotEmpty()) "$lineText\n" else "", Charsets.UTF_8)
            } else if (lineText.isNotEmpty()) {
                file.appendText("$lineText\n", Charsets.UTF_8)
            }
        }
    }

    private fun handleWriteIniCommand(evalArgs: String, frame: ExecFrame) {
        val parts = evalArgs.split(" ", limit = 4)
        if (parts.size < 4) return
        val file = resolveSandboxedFile(parts[0]) ?: run {
            logConsole(frame.script.fileName, MslLogLevel.WARN, "Blocked /writeini outside script sandbox: ${parts[0]}")
            return
        }
        val section = parts[1]
        val item = parts[2]
        val value = parts[3]
        updateIniFile(file, section, item, value)
    }

    private fun handleRemIniCommand(evalArgs: String, frame: ExecFrame) {
        val parts = evalArgs.split(" ", limit = 3)
        if (parts.size < 2) return
        val file = resolveSandboxedFile(parts[0]) ?: run {
            logConsole(frame.script.fileName, MslLogLevel.WARN, "Blocked /remini outside script sandbox: ${parts[0]}")
            return
        }
        val section = parts[1]
        val item = parts.getOrNull(2)
        updateIniFile(file, section, item, newValue = null)
    }

    private fun handlePlayCommand(evalArgs: String, frame: ExecFrame) {
        val parts = evalArgs.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return
        val (target, fileName, delayMs) = when {
            parts.size >= 3 -> Triple(parts[0], parts[1], parts[2].toLongOrNull()?.coerceIn(200L, 10_000L) ?: 1_000L)
            parts.size == 2 && (isChannel(parts[0]) || !parts[0].contains('.')) -> Triple(parts[0], parts[1], 1_000L)
            else -> Triple(frame.evalState.ctx.chan.ifBlank { frame.evalState.ctx.active }, parts[0], 1_000L)
        }
        val file = resolveSandboxedFile(fileName) ?: return
        if (!file.exists() || target.isBlank()) return
        val lines = runCatching { file.readLines(Charsets.UTF_8) }.getOrDefault(emptyList()).take(50)
        val serverId = frame.evalState.ctx.serverId
        val ownerScriptId = frame.script.id
        val timerKey = "__play_${autoTimerCounter.getAndIncrement()}"
        var entryRef: ActiveTimerEntry? = null
        val job = timerScope.launch(start = CoroutineStart.LAZY) {
            try {
                for (line in lines) {
                    if (!isActive || !isScriptActive(ownerScriptId)) break
                    if (line.isNotBlank()) {
                        hostBridge.sendRawIrc(serverId, IrcCommandBuilder.privMsg(target, line))
                        delay(delayMs)
                    }
                }
            } finally {
                entryRef?.let { activeTimers.remove(timerKey, it) }
            }
        }
        val entry = ActiveTimerEntry(scriptId = ownerScriptId, job = job)
        entryRef = entry
        activeTimers.put(timerKey, entry)?.job?.cancel()
        job.start()
    }

    private fun updateIniFile(file: File, section: String, item: String?, newValue: String?) {
        runCatching {
            file.parentFile?.mkdirs()
            val lines = if (file.exists()) file.readLines(Charsets.UTF_8).toMutableList() else mutableListOf()
            val out = mutableListOf<String>()
            var inTargetSection = false
            var sectionFound = false
            var itemWritten = false

            for (line in lines) {
                val t = line.trim()
                if (t.startsWith("[") && t.endsWith("]")) {
                    if (inTargetSection && item != null && newValue != null && !itemWritten) {
                        out.add("$item=$newValue")
                        itemWritten = true
                    }
                    val secName = t.substring(1, t.length - 1).trim()
                    inTargetSection = secName.equals(section, ignoreCase = true)
                    if (inTargetSection) {
                        sectionFound = true
                        if (item == null && newValue == null) continue // remove whole section
                    }
                    out.add(line)
                } else if (inTargetSection) {
                    if (item == null && newValue == null) continue // skip lines in removed section
                    val eq = t.indexOf('=')
                    if (eq > 0 && t.substring(0, eq).trim().equals(item, ignoreCase = true)) {
                        if (newValue != null) {
                            out.add("$item=$newValue")
                            itemWritten = true
                        }
                        // If newValue == null, omit line (remini)
                    } else {
                        out.add(line)
                    }
                } else {
                    out.add(line)
                }
            }

            if (item != null && newValue != null && !itemWritten) {
                if (!sectionFound) out.add("[$section]")
                out.add("$item=$newValue")
            }
            file.writeText(out.joinToString("\n") + "\n", Charsets.UTF_8)
        }
    }

    private fun resolveSandboxedFile(rawPath: String): File? =
        MslEvaluator.resolveSandboxedFile(
            baseDir = hostBridge.getScriptDir(),
            rawPath = rawPath,
            allowBaseDir = false,
        )

    private fun scheduleUnsetGlobal(key: String, seconds: Long, scriptId: String? = null) {
        val timerKey = "__unset_$key"
        activeTimers.remove(timerKey)?.job?.cancel()
        var entryRef: ActiveTimerEntry? = null
        val job = timerScope.launch(start = CoroutineStart.LAZY) {
            try {
                delay(seconds * 1000L)
                if (globalVars.remove(key) != null) persistGlobals()
            } finally {
                entryRef?.let { activeTimers.remove(timerKey, it) }
            }
        }
        val entry = ActiveTimerEntry(scriptId = scriptId, job = job)
        entryRef = entry
        activeTimers[timerKey] = entry
        job.start()
    }

    private fun isScriptActive(scriptId: String): Boolean = synchronized(scriptsLock) {
        scripts[scriptId]?.enabled == true
    }

    private fun sanitizeRawIrcLine(raw: String): String =
        raw.replace("\r", "").replace("\n", "").replace("\u0000", "").trim()

    private suspend fun emitRaw(serverId: Long, rawLine: String, frame: ExecFrame) {
        val safeLine = rawLine.replace("\r", "").replace("\n", "").replace("\u0000", "")
        if (safeLine.isBlank()) return
        frame.rawCommands.add(safeLine)
        hostBridge.sendRawIrc(serverId, safeLine)
    }

    private fun findAlias(scriptId: String?, aliasName: String, allowLocal: Boolean): Pair<ParsedMslScript, MslAliasDef>? {
        val enabledScripts = snapshotEnabledScripts()
        // 1. Prefer script-local alias in caller script
        if (allowLocal && scriptId != null) {
            val owner = enabledScripts.firstOrNull { it.id == scriptId }
            val local = owner?.aliases?.firstOrNull {
                it.isLocal && it.name == aliasName && isGroupEnabled(owner.id, it.groupName)
            }
            if (owner != null && local != null) return owner to local
        }
        // 2. Public alias across enabled scripts
        for (script in enabledScripts) {
            val pub = script.aliases.firstOrNull {
                !it.isLocal && it.name == aliasName && isGroupEnabled(script.id, it.groupName)
            }
            if (pub != null) return script to pub
        }
        return null
    }

    private fun isGroupEnabled(scriptId: String, groupName: String?): Boolean {
        if (groupName == null) return true
        return groupStates[scriptId]?.get(groupName.lowercase()) != false
    }

    private fun currentDisabledGroups(scriptId: String): Set<String> {
        return groupStates[scriptId]?.filterValues { !it }?.keys?.toSet().orEmpty()
    }

    private fun snapshotEnabledScripts(): List<ParsedMslScript> = synchronized(scriptsLock) {
        scripts.values.filter { it.enabled }.toList()
    }

    private fun publishStateSnapshots() {
        val all = synchronized(scriptsLock) { scripts.values.toList() }
        _loadedScripts.value = all.map(::toSummary)

        val enabledScripts = all.filter { it.enabled }
        val publicAliases = enabledScripts
            .flatMap { script ->
                script.aliases
                    .filter { !it.isLocal && isGroupEnabled(script.id, it.groupName) }
                    .map { it.name }
            }
            .toSet()
        slashAliasEngine.setExternalAliases(publicAliases)

        _menuItems.value = enabledScripts.flatMap { script ->
            script.menus.filter { isGroupEnabled(script.id, it.groupName) }
        }
    }

    private fun toSummary(script: ParsedMslScript): LoadedMslScriptSummary = LoadedMslScriptSummary(
        id = script.id,
        fileName = script.fileName,
        sourceCode = script.sourceCode,
        enabled = script.enabled,
        aliasCount = script.aliases.size,
        eventCount = script.events.size,
        menuCount = script.menus.size,
        warningCount = script.parseWarnings.size,
        warnings = script.parseWarnings,
        publicAliasNames = script.aliases.filter { !it.isLocal }.map { it.name },
    )

    private fun currentServerInfo(serverId: Long): MslServerInfo {
        val bridged = runCatching { hostBridge.getServerInfo(serverId) }.getOrNull()
        val rt = stateTracker.servers.value[serverId]
        return MslServerInfo(
            host = bridged?.host.orEmpty(),
            port = bridged?.port ?: 6667,
            network = rt?.networkName?.ifBlank { null } ?: bridged?.network.orEmpty(),
            nick = rt?.currentNick?.ifBlank { null } ?: bridged?.nick.orEmpty(),
            altNick = bridged?.altNick.orEmpty(),
        )
    }

    private fun formatPrefixedNick(serverId: Long, channel: String, nick: String): String {
        if (!isChannel(channel)) return nick
        val user = stateTracker.servers.value[serverId]?.channels?.get(channel.lowercase())?.users?.get(nick.lowercase())
        return user?.displayName ?: nick
    }

    private fun matchesPattern(pattern: String, text: String, isRegex: Boolean): Boolean {
        if (pattern == "*") return true
        return if (isRegex) {
            MslEvaluator.regexMatch(pattern, text)
        } else {
            MslEvaluator.wildcardMatch(pattern, text, ignoreCase = true)
        }
    }

    private fun matchesTarget(targetPattern: String, actualTarget: String, isChan: Boolean): Boolean {
        val pat = targetPattern.trim()
        if (pat == "*" || pat.isEmpty()) return true
        if (pat == "#") return isChan
        if (pat == "?") return !isChan
        return pat.split(',').any { entry ->
            val e = entry.trim()
            when (e) {
                "*" -> true
                "#" -> isChan
                "?" -> !isChan
                else -> MslEvaluator.wildcardMatch(e, actualTarget, ignoreCase = true)
            }
        }
    }

    private fun logConsole(scriptName: String, level: MslLogLevel, message: String) {
        val entry = MslConsoleLogEntry(
            id = logIdGen.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            scriptName = scriptName,
            level = level,
            message = message,
        )
        _consoleLogs.update { cur -> (cur + entry).takeLast(MAX_CONSOLE_LOGS) }
    }

    private fun persistGlobals() {
        runCatching { variableStore.saveAll(globalVars.toMap()) }
    }

    private fun normalizeVarName(raw: String): String {
        val t = raw.trim().lowercase()
        return if (t.startsWith("%")) t else "%$t"
    }

    private fun isChannel(target: String): Boolean = target.startsWith("#") || target.startsWith("&")

    private fun splitCommaOutsideParens(raw: String): List<String> {
        val out = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in raw.indices) {
            when (raw[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    var next = i + 1
                    while (next < raw.length && raw[next].isWhitespace()) next++
                    if (next < raw.length && raw[next] == '%') {
                        out.add(raw.substring(start, i))
                        start = i + 1
                    }
                }
            }
        }
        out.add(raw.substring(start))
        return out
    }

    private class NoOpHostBridge : MslHostBridge {
        override suspend fun sendRawIrc(serverId: Long, rawLine: String) = Unit
        override fun appendEcho(serverId: Long, targetBuffer: String, text: String) = Unit
        override fun getActiveBuffer(serverId: Long): String = ""
        override fun getServerInfo(serverId: Long): MslServerInfo = MslServerInfo()
        override fun getScriptDir(): File = File(System.getProperty("java.io.tmpdir") ?: ".")
    }

    companion object {
        private const val MAX_EXECUTION_STEPS = 5_000
        private const val MAX_RECURSION_DEPTH = 32
        private const val MAX_CONSOLE_LOGS = 250
    }
}

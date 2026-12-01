package com.villain.mirc.core.scripting.aliases

import com.villain.mirc.core.irc.protocol.IrcCommandBuilder
import com.villain.mirc.core.irc.state.IrcStateTracker
import com.villain.mirc.core.scripting.automation.AutomationModules
import com.villain.mirc.core.scripting.defense.UltimateDefenseEngine
import javax.inject.Inject
import javax.inject.Singleton

data class TimedBanRequest(
    val channel: String,
    val nick: String,
    val hostmask: String,
    val reason: String,
)

data class AliasResolution(
    val handled: Boolean,
    val rawIrcCommands: List<String> = emptyList(),
    val localFeedback: List<String> = emptyList(),
    val timedBanRequest: TimedBanRequest? = null,
    val mslAliasName: String? = null,
    val mslAliasArgs: String = "",
)

/**
 * Lightweight pure-Kotlin slash-alias engine porting core Vliases.ini slash commands
 * (/op, /deop, /kb, /lockchan, /unlockchan, /operlock, /unbanall, /massop, /clonescan,
 * /clonekill, /banlist, /mimic, /autoop, /uds).
 * Strictly excludes F1-F12 hotkeys, !exec, and heavy mSL scripting runtime.
 */
@Singleton
class SlashAliasEngine @Inject constructor(
    private val stateTracker: IrcStateTracker,
    private val defenseEngine: UltimateDefenseEngine,
    private val automationModules: AutomationModules,
) {
    @Volatile
    private var externalAliases: Set<String> = emptySet()

    fun setExternalAliases(names: Set<String>) {
        externalAliases = names.map { it.removePrefix("/").lowercase() }.toSet()
    }

    fun getExternalAliases(): Set<String> = externalAliases

    fun resolve(
        serverId: Long,
        activeBuffer: String,
        rawInput: String,
    ): AliasResolution {
        if (!rawInput.startsWith("/")) return AliasResolution(handled = false)
        val trimmed = rawInput.substring(1).trim()
        if (trimmed.isEmpty()) return AliasResolution(handled = false)

        val tokens = trimmed.split(Regex("\\s+"))
        val cmd = tokens[0].lowercase()
        val args = tokens.drop(1)
        val serverState = stateTracker.servers.value[serverId]
        val modesPerLine = (serverState?.modesPerLine ?: 4).coerceAtLeast(1)

        return when (cmd) {
            "op" -> {
                if (args.isEmpty()) {
                    AliasResolution(true, localFeedback = listOf("Usage: /op <nick1> [nick2] ..."))
                } else if (!isChannel(activeBuffer)) {
                    AliasResolution(true, localFeedback = listOf("* /op can only be used in a channel"))
                } else {
                    val cmds = args.chunked(modesPerLine).map { chunk ->
                        IrcCommandBuilder.mode(activeBuffer, "+${"o".repeat(chunk.size)}", chunk)
                    }
                    AliasResolution(true, cmds)
                }
            }
            "deop" -> {
                if (args.isEmpty()) {
                    AliasResolution(true, localFeedback = listOf("Usage: /deop <nick1> [nick2] ..."))
                } else if (!isChannel(activeBuffer)) {
                    AliasResolution(true, localFeedback = listOf("* /deop can only be used in a channel"))
                } else {
                    val cmds = args.chunked(modesPerLine).map { chunk ->
                        IrcCommandBuilder.mode(activeBuffer, "-${"o".repeat(chunk.size)}", chunk)
                    }
                    AliasResolution(true, cmds)
                }
            }
            "kb" -> {
                val target = args.firstOrNull()
                if (target.isNullOrBlank()) {
                    AliasResolution(true, localFeedback = listOf("Usage: /kb <nick> [reason]"))
                } else if (!isChannel(activeBuffer)) {
                    AliasResolution(true, localFeedback = listOf("* /kb can only be used in a channel"))
                } else {
                    val reason = args.drop(1).joinToString(" ").ifBlank { "Access Denied" }
                    val ial = stateTracker.getIalEntry(serverId, target)
                    val host = ial?.host
                    val mask = if (!host.isNullOrBlank()) "*!*@$host" else "$target!*@*"
                    val fullHostmask = if (!host.isNullOrBlank()) "${ial.nick}!${ial.user}@$host" else ""
                    AliasResolution(
                        handled = true,
                        rawIrcCommands = listOf(
                            IrcCommandBuilder.mode(activeBuffer, "+b", listOf(mask)),
                            IrcCommandBuilder.kick(activeBuffer, target, reason),
                        ),
                        localFeedback = listOf("* Kick-banning $target ($mask) in $activeBuffer: $reason"),
                        timedBanRequest = TimedBanRequest(
                            channel = activeBuffer,
                            nick = target,
                            hostmask = fullHostmask,
                            reason = reason,
                        ),
                    )
                }
            }
            "lockchan" -> if (!isChannel(activeBuffer)) {
                AliasResolution(true, localFeedback = listOf("* /lockchan can only be used in a channel"))
            } else {
                AliasResolution(
                    handled = true,
                    rawIrcCommands = listOf(IrcCommandBuilder.mode(activeBuffer, "+mMiRcC")),
                    localFeedback = listOf("[LOCKDOWN] Channel $activeBuffer locked (+mMiRcC)"),
                )
            }
            "unlockchan" -> if (!isChannel(activeBuffer)) {
                AliasResolution(true, localFeedback = listOf("* /unlockchan can only be used in a channel"))
            } else {
                AliasResolution(
                    handled = true,
                    rawIrcCommands = listOf(IrcCommandBuilder.mode(activeBuffer, "-mMiRcC")),
                    localFeedback = listOf("[UNLOCKED] Channel $activeBuffer unlocked (-mMiRcC)"),
                )
            }
            "operlock" -> if (!isChannel(activeBuffer)) {
                AliasResolution(true, localFeedback = listOf("* /operlock can only be used in a channel"))
            } else {
                AliasResolution(
                    handled = true,
                    rawIrcCommands = listOf("SAMODE $activeBuffer +mMiRcCO"),
                    localFeedback = listOf("[OPER-LOCK] Channel $activeBuffer locked (+mMiRcCO)"),
                )
            }
            "unbanall" -> {
                val chan = args.firstOrNull()?.takeIf { isChannel(it) } ?: activeBuffer
                val bans = stateTracker.getBans(serverId, chan).map { it.mask }
                if (bans.isEmpty()) {
                    AliasResolution(true, localFeedback = listOf("* No bans cached in IBL for $chan (try /mode $chan +b)"))
                } else {
                    val cmds = bans.chunked(modesPerLine).map { chunk ->
                        IrcCommandBuilder.mode(chan, "-${"b".repeat(chunk.size)}", chunk)
                    }
                    AliasResolution(true, cmds, listOf("* Clearing ${bans.size} bans in $chan"))
                }
            }
            "banlist", "searchbannedhosts" -> {
                val chan = args.firstOrNull()?.takeIf { isChannel(it) } ?: activeBuffer
                val bans = stateTracker.getBans(serverId, chan)
                val feedback = if (bans.isEmpty()) {
                    listOf("* IBL empty for $chan")
                } else {
                    listOf("* Ban list for $chan (${bans.size}):") + bans.mapIndexed { idx, b ->
                        "[${idx + 1}] ${b.mask} (by ${b.setBy.ifBlank { "unknown" }})"
                    }
                }
                AliasResolution(true, localFeedback = feedback)
            }
            "massop" -> {
                val chan = serverState?.channels?.get(activeBuffer.lowercase())
                val myNick = serverState?.currentNick.orEmpty()
                val targets = chan?.users?.values
                    ?.filter { 'o' !in it.modes && !it.nick.equals(myNick, ignoreCase = true) }
                    ?.map { it.nick }
                    .orEmpty()
                if (targets.isEmpty()) {
                    AliasResolution(true, localFeedback = listOf("* No non-op users to op in $activeBuffer"))
                } else {
                    val cmds = targets.chunked(modesPerLine).map { chunk ->
                        IrcCommandBuilder.mode(activeBuffer, "+${"o".repeat(chunk.size)}", chunk)
                    }
                    AliasResolution(true, cmds, listOf("* Mass-opping ${targets.size} users in $activeBuffer"))
                }
            }
            "clonescan" -> {
                val chan = args.firstOrNull()?.takeIf { isChannel(it) } ?: activeBuffer
                val clones = stateTracker.findClones(serverId, chan)
                val feedback = if (clones.isEmpty()) {
                    listOf("* No clones detected in $chan")
                } else {
                    listOf("* Clone scan for $chan (${clones.size} hosts):") +
                        clones.map { (host, nicks) -> "[CLONE] $host (${nicks.size}): ${nicks.joinToString(", ")}" }
                }
                AliasResolution(true, localFeedback = feedback)
            }
            "clonekill" -> {
                val targetNick = args.firstOrNull()
                if (targetNick.isNullOrBlank()) {
                    AliasResolution(true, localFeedback = listOf("Usage: /clonekill <nick>"))
                } else if (!isChannel(activeBuffer)) {
                    AliasResolution(true, localFeedback = listOf("* /clonekill can only be used in a channel"))
                } else {
                    val host = stateTracker.getIalEntry(serverId, targetNick)?.host
                    if (host.isNullOrBlank()) {
                        AliasResolution(true, localFeedback = listOf("* Host not in IAL for $targetNick. Run /who $activeBuffer first."))
                    } else {
                        val clones = stateTracker.findClones(serverId, activeBuffer)[host.lowercase()].orEmpty()
                        val myNick = serverState?.currentNick.orEmpty()
                        val targets = (if (clones.isNotEmpty()) clones else listOf(targetNick))
                            .filterNot { it.equals(myNick, ignoreCase = true) }
                        val cmds = mutableListOf(IrcCommandBuilder.mode(activeBuffer, "+b", listOf("*!*@$host")))
                        targets.forEach { nick ->
                            cmds.add(IrcCommandBuilder.kick(activeBuffer, nick, "Clone Wipeout ($host)"))
                        }
                        AliasResolution(true, cmds, listOf("* Clone wipeout executed for *!*@$host (${targets.size} kicked)"))
                    }
                }
            }
            "mimic" -> {
                val target = args.firstOrNull()
                automationModules.setMimicTarget(target)
                val status = automationModules.mimicTarget.value?.let { "Mimic ON -> $it" } ?: "Mimic OFF"
                AliasResolution(true, localFeedback = listOf("* $status"))
            }
            "autoop" -> {
                val sub = args.getOrNull(0)?.lowercase()
                val nick = args.getOrNull(1)
                when {
                    sub == "add" && !nick.isNullOrBlank() -> {
                        automationModules.addAutoOpNick(nick)
                        AliasResolution(true, localFeedback = listOf("* Auto-Op added: $nick"))
                    }
                    sub == "del" && !nick.isNullOrBlank() -> {
                        automationModules.removeAutoOpNick(nick)
                        AliasResolution(true, localFeedback = listOf("* Auto-Op removed: $nick"))
                    }
                    else -> {
                        val list = automationModules.autoOpNicks.value
                        val current = if (list.isEmpty()) "(empty)" else list.sorted().joinToString(", ")
                        AliasResolution(true, localFeedback = listOf("* Auto-Op nicks: $current. Usage: /autoop <add|del> <nick>"))
                    }
                }
            }
            "uds" -> {
                val toggle = args.firstOrNull()?.lowercase()
                when (toggle) {
                    "on" -> {
                        defenseEngine.updateConfig { it.copy(masterEnabled = true) }
                        AliasResolution(true, localFeedback = listOf("* Ultimate Defense Suite ENABLED"))
                    }
                    "off" -> {
                        defenseEngine.updateConfig { it.copy(masterEnabled = false) }
                        AliasResolution(true, localFeedback = listOf("* Ultimate Defense Suite DISABLED"))
                    }
                    else -> {
                        val state = if (defenseEngine.config.value.masterEnabled) "ENABLED" else "DISABLED"
                        AliasResolution(true, localFeedback = listOf("* Ultimate Defense Suite is $state. Usage: /uds <on|off>"))
                    }
                }
            }
            else -> {
                if (cmd in externalAliases) {
                    val rawArgs = trimmed.substring(tokens[0].length).trim()
                    AliasResolution(
                        handled = true,
                        mslAliasName = cmd,
                        mslAliasArgs = rawArgs,
                    )
                } else {
                    AliasResolution(handled = false)
                }
            }
        }
    }

    private fun isChannel(target: String): Boolean =
        target.startsWith("#") || target.startsWith("&")
}

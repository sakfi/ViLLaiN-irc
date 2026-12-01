package com.villain.mirc.core.scripting

import com.villain.mirc.core.irc.IrcEvent

/**
 * Contract for pure-Kotlin native defense and automation modules (Milestone 4).
 * Zero AI hooks, zero remote !exec, zero heavy mSL runtime.
 */
interface NativeIrcModule {
    val moduleId: String
    val displayName: String
    val enabled: Boolean
    suspend fun onEvent(event: IrcEvent)
}

/**
 * Lightweight slash-alias definition for core Vliases.ini commands
 * (/op, /kb, /lockchan, /unbanall, /clonescan, /massop). No F1-F12 macros.
 */
data class SlashAlias(
    val command: String,
    val template: String,
    val description: String,
)

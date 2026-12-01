package com.villain.mirc.core.scripting.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure-Kotlin port of Ultimate Auto Op (no Auto-Voice) & Ultimate Mimic.
 */
@Singleton
class AutomationModules @Inject constructor() {

    private val _autoOpNicks = MutableStateFlow<Set<String>>(emptySet())
    val autoOpNicks: StateFlow<Set<String>> = _autoOpNicks.asStateFlow()

    private val _mimicTarget = MutableStateFlow<String?>(null)
    val mimicTarget: StateFlow<String?> = _mimicTarget.asStateFlow()

    fun addAutoOpNick(nick: String) {
        if (nick.isNotBlank()) _autoOpNicks.update { it + nick.trim().lowercase() }
    }

    fun removeAutoOpNick(nick: String) {
        _autoOpNicks.update { it - nick.trim().lowercase() }
    }

    fun shouldAutoOp(nick: String): Boolean = nick.lowercase() in _autoOpNicks.value

    fun setMimicTarget(nick: String?) {
        _mimicTarget.value = nick?.trim()?.takeIf { it.isNotEmpty() && !it.equals("off", ignoreCase = true) }
    }

    fun shouldMimic(senderNick: String): Boolean =
        _mimicTarget.value?.equals(senderNick, ignoreCase = true) == true
}

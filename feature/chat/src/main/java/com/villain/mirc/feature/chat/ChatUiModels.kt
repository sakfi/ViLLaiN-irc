package com.villain.mirc.feature.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.villain.mirc.core.irc.state.ChannelRank
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ChatLineItem(
    val id: Long,
    val bufferName: String,
    val senderNick: String,
    val content: String,
    val messageType: String,
    val timestampMillis: Long,
    val actionBufferTarget: String? = null,
)

data class BufferTabItem(
    val name: String,
    val topic: String = "",
    val unreadCount: Int = 0,
    val lastReadMessageId: Long = 0L,
)

enum class NickAction {
    // Tier 1 — Regular User: Quick Actions
    WHOIS,
    WHOWAS,
    QUERY,
    MENTION,

    // Tier 1 — Regular User: User List & Access
    TOGGLE_WHITELIST,
    TOGGLE_IGNORE,
    TOGGLE_NOTIFY,

    // Tier 1 — Regular User: CTCP + DCC
    CTCP_PING,
    CTCP_VERSION,
    CTCP_TIME,
    CTCP_FINGER,
    DCC_SEND,

    // Tier 2 — Channel Operator & Moderation
    OP,
    DEOP,
    HALFOP,
    DEHALFOP,
    VOICE,
    DEVOICE,
    PROTECT,
    DEPROTECT,
    OWNER,
    DEOWNER,
    KICK,
    BAN,
    KICK_BAN,
    TIMED_BAN_30M,
    TOGGLE_AUTO_OP,

    // Tier 3 — IRCop & Network Admin
    IRCOP_KILL,
    IRCOP_GLINE,
    IRCOP_KLINE,
    IRCOP_ZLINE,
    IRCOP_SHUN,
    IRCOP_SAJOIN,
    IRCOP_SAPART,
    IRCOP_SAMODE_OP,
    IRCOP_SAMODE_DEOP,
    IRCOP_CHGHOST,
    IRCOP_CHGIDENT,

    // Dynamic mIRC Script Popup Command (`menu nicklist`)
    SCRIPT_MENU_ITEM,
}

data class ScriptMenuUiItem(
    val id: String,
    val label: String,
    val scriptName: String,
)

data class MslScriptUiItem(
    val id: String,
    val fileName: String,
    val sourceCode: String,
    val enabled: Boolean,
    val aliasCount: Int,
    val eventCount: Int,
    val menuCount: Int,
    val warningCount: Int,
    val warnings: List<String>,
)

data class MslConsoleUiEntry(
    val id: Long,
    val timestampMillis: Long,
    val scriptName: String,
    val level: String,
    val message: String,
)

data class NickActionPayload(
    val action: NickAction,
    val reason: String = "",
    val param: String = "",
    val targetOverride: String = "",
)

data class NickActionContext(
    val cleanNick: String,
    val displayNick: String,
    val userAtHost: String?,
    val targetHost: String? = null,
    val banHostmask: String,
    val channel: String,
    val currentUserChannelRank: ChannelRank = ChannelRank.NONE,
    val isIrcOp: Boolean = false,
    val isWhitelisted: Boolean = false,
    val isIgnored: Boolean = false,
    val isAutoOp: Boolean = false,
    val isNotified: Boolean = false,
    val scriptMenuItems: List<ScriptMenuUiItem> = emptyList(),
) {
    val isChannelContext: Boolean
        get() = channel.startsWith("#") || channel.startsWith("&")

    val isChannelOp: Boolean
        get() = isIrcOp || currentUserChannelRank.isChannelOp

    /** Tier 2: Only visible in a channel when the user holds Halfop (%), Op (@), Admin (&), Owner (~), or IRCop. */
    val showChannelOpSection: Boolean
        get() = isChannelContext && isChannelOp

    /** Protect (+a/-a) & Owner (+q/-q) controls are visible to Admin (&), Owner (~), or IRCop. */
    val showProtectOwnerControls: Boolean
        get() = isIrcOp || currentUserChannelRank.canManageHigherRanks

    /** Tier 3: Only visible when the current user holds live network-wide IRCop / Admin status. */
    val showIrcOpSection: Boolean
        get() = isIrcOp

    val privilegeTierLabel: String?
        get() = when {
            isIrcOp -> "IRCop / Admin"
            isChannelContext && currentUserChannelRank == ChannelRank.OWNER -> "Owner (~)"
            isChannelContext && currentUserChannelRank == ChannelRank.ADMIN -> "Admin (&)"
            isChannelContext && currentUserChannelRank == ChannelRank.OP -> "Channel Op (@)"
            isChannelContext && currentUserChannelRank == ChannelRank.HALFOP -> "Halfop (%)"
            else -> null
        }
}

data class ChannelActionState(
    val channel: String,
    val topic: String = "",
    val modesSummary: String = "",
    val activeModes: Set<Char> = emptySet(),
    val channelKey: String? = null,
    val userLimit: Int? = null,
    val isBookmarked: Boolean = false,
    val isFavorite: Boolean = false,
    val note: String = "",
    val isBlacklisted: Boolean = false,
    val banCount: Int = 0,
    val scriptMenuItems: List<ScriptMenuUiItem> = emptyList(),
)

sealed interface ChannelAction {
    data object LeaveChannel : ChannelAction
    data object ViewTopic : ChannelAction
    data class SetTopic(val newTopic: String) : ChannelAction
    data class ApplyModes(val modeArgs: String) : ChannelAction
    data object ViewBanList : ChannelAction
    data object ViewExceptionAndInviteLists : ChannelAction
    data object CycleChannel : ChannelAction
    data object ToggleBookmark : ChannelAction
    data object ToggleFavorite : ChannelAction
    data class SaveNote(val note: String) : ChannelAction
    data object SearchHistory : ChannelAction
    data object ExportLog : ChannelAction
    data object ClearBuffer : ChannelAction
    data object ToggleBlacklist : ChannelAction
    data class ExecuteScriptMenu(val menuItemId: String) : ChannelAction
}

data class ChatDisplaySettings(
    val showUnreadMarker: Boolean = true,
    val showTimestamps: Boolean = true,
    val timestampFormat: String = "[HH:mm]",
    val fontSizeSp: Int = 13,
    val fontFamilyName: String = "SYSTEM",
    val messageSpacingDp: Int = 3,
    val renderMircColors: Boolean = true,
    val colorizeNicks: Boolean = true,
    val showSendButton: Boolean = true,
    val enterKeySends: Boolean = true,
    val highlightWords: List<String> = emptyList(),
    val currentNick: String = "",
    val nickCompleteEnabled: Boolean = true,
    val nickCompleteSuffix: String = ": ",
    val activeNicks: List<String> = emptyList(),
    val hasDarkWallpaperScrim: Boolean = false,
)

object ChatTextHelpers {

    fun formatTimestamp(timestampMillis: Long, formatPattern: String): String {
        val pattern = formatPattern.ifBlank { "[HH:mm]" }
        val inner = pattern.trim().removePrefix("[").removeSuffix("]")
        val hasBrackets = pattern.trim().startsWith("[") && pattern.trim().endsWith("]")
        val formatted = runCatching {
            SimpleDateFormat(inner, Locale.US).format(Date(timestampMillis))
        }.getOrElse {
            SimpleDateFormat("HH:mm", Locale.US).format(Date(timestampMillis))
        }
        return if (hasBrackets) "[$formatted]" else formatted
    }

    fun isNickMentioned(
        content: String,
        senderNick: String,
        currentNick: String,
    ): Boolean {
        val nick = currentNick.trim()
        if (content.isBlank() || nick.isEmpty()) return false
        if (senderNick.equals(nick, ignoreCase = true)) return false
        return matchesWholeWord(content, nick)
    }

    fun isHighlighted(
        content: String,
        senderNick: String,
        currentNick: String,
        highlightWords: List<String>,
    ): Boolean {
        if (content.isBlank()) return false
        if (currentNick.isNotBlank() && senderNick.equals(currentNick, ignoreCase = true)) {
            return false
        }
        if (isNickMentioned(content, senderNick, currentNick)) {
            return true
        }
        val keywords = highlightWords.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (keywords.isEmpty()) return false
        return keywords.any { keyword -> matchesWholeWord(content, keyword) }
    }

    private fun matchesWholeWord(content: String, word: String): Boolean {
        val escaped = Regex.escape(word)
        return Regex("(?i)(?:^|[^\\p{L}\\p{N}_])$escaped(?:$|[^\\p{L}\\p{N}_])").containsMatchIn(content)
    }

    fun matchNickCompletions(
        draft: String,
        activeNicks: List<String>,
        limit: Int = 4,
        cursorPosition: Int = draft.length,
    ): List<String> {
        if (draft.isBlank() || activeNicks.isEmpty()) return emptyList()
        val safeCursor = cursorPosition.coerceIn(0, draft.length)
        val beforeCursor = draft.substring(0, safeCursor)
        val currentToken = beforeCursor.substringAfterLast(' ')
        if (currentToken.length < 2 || currentToken.startsWith("/") || currentToken.startsWith("#")) {
            return emptyList()
        }
        return activeNicks
            .asSequence()
            .map { it.trimStart('~', '&', '@', '%', '+') }
            .distinctBy { it.lowercase() }
            .filter { it.startsWith(currentToken, ignoreCase = true) && !it.equals(currentToken, ignoreCase = true) }
            .take(limit)
            .toList()
    }

    fun applyNickCompletion(draft: String, chosenNick: String, suffix: String = " "): String {
        val lastSpace = draft.lastIndexOf(' ')
        return if (lastSpace < 0) {
            "$chosenNick$suffix"
        } else {
            draft.substring(0, lastSpace + 1) + chosenNick + " "
        }
    }

    /**
     * Replaces the partial nick token immediately before the cursor with `"$chosenNick "`
     * (single trailing space, no colon suffix) and moves the selection cursor directly after
     * the inserted trailing space.
     */
    fun applyNickCompletion(
        value: TextFieldValue,
        chosenNick: String,
    ): TextFieldValue {
        val text = value.text
        val cursor = value.selection.end.coerceIn(0, text.length)
        val beforeCursor = text.substring(0, cursor)
        val tokenStart = beforeCursor.lastIndexOf(' ').let { if (it < 0) 0 else it + 1 }
        val afterCursor = text.substring(cursor)
        val insertion = "$chosenNick "
        val remainingAfter = if (afterCursor.startsWith(' ')) afterCursor.substring(1) else afterCursor
        val updatedText = text.substring(0, tokenStart) + insertion + remainingAfter
        val newCursor = tokenStart + insertion.length
        return TextFieldValue(
            text = updatedText,
            selection = TextRange(newCursor),
        )
    }
}

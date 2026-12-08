package com.villain.mirc.feature.chat

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.villain.mirc.core.irc.state.ChannelRank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatTextHelpersTest {

    @Test
    fun formatTimestamp_respectsBracketsAndFallsBackSafely() {
        val ts = 1_700_000_000_000L
        val bracketed = ChatTextHelpers.formatTimestamp(ts, "[HH:mm]")
        assertTrue(bracketed.startsWith("[") && bracketed.endsWith("]"))

        val plain = ChatTextHelpers.formatTimestamp(ts, "HH:mm:ss")
        assertFalse(plain.startsWith("["))
        assertEquals(8, plain.length)

        val fallback = ChatTextHelpers.formatTimestamp(ts, "[INVALID_PATTERN_XYZ]")
        assertTrue(fallback.startsWith("[") && fallback.endsWith("]"))
    }

    @Test
    fun isHighlighted_matchesCurrentNickAndKeywordsWithWordBoundaries() {
        assertTrue(
            ChatTextHelpers.isHighlighted(
                content = "hey ViLLaiN, check #bangladesh",
                senderNick = "Alice",
                currentNick = "ViLLaiN",
                highlightWords = emptyList(),
            )
        )
        assertTrue(
            ChatTextHelpers.isHighlighted(
                content = "urgent ops needed!",
                senderNick = "Alice",
                currentNick = "ViLLaiN",
                highlightWords = listOf("urgent", "alert"),
            )
        )
        // Own messages must never self-highlight
        assertFalse(
            ChatTextHelpers.isHighlighted(
                content = "ViLLaiN testing urgent",
                senderNick = "ViLLaiN",
                currentNick = "ViLLaiN",
                highlightWords = listOf("urgent"),
            )
        )
        // Partial word substring should not false-trigger
        assertFalse(
            ChatTextHelpers.isHighlighted(
                content = "supervillainous",
                senderNick = "Alice",
                currentNick = "ViLLaiN",
                highlightWords = emptyList(),
            )
        )
    }

    @Test
    fun isNickMentioned_matchesCaseInsensitiveWholeWordAndExcludesSelf() {
        assertTrue(ChatTextHelpers.isNickMentioned("hey vill_user, welcome!", "DhakaBoy", "Vill_User"))
        assertTrue(ChatTextHelpers.isNickMentioned("VILL_USER: check this out", "Alice", "Vill_User"))
        assertTrue(ChatTextHelpers.isNickMentioned("ping [Vill_User] please", "Alice", "[Vill_User]"))
        assertFalse(ChatTextHelpers.isNickMentioned("Vill_User2 is someone else", "Alice", "Vill_User"))
        assertFalse(ChatTextHelpers.isNickMentioned("Vill_User talking about myself", "Vill_User", "Vill_User"))
        assertFalse(ChatTextHelpers.isNickMentioned("Vill_User talking about myself", "vill_user", "Vill_User"))
        assertFalse(ChatTextHelpers.isNickMentioned("nothing here", "Alice", ""))
    }

    @Test
    fun nickCompletion_matchesPrefixAndAppliesSuffix() {
        val nicks = listOf("@ViLLaiN", "+Victor", "Alice", "%ChanServ", "Woods_")
        val matches = ChatTextHelpers.matchNickCompletions("vi", nicks)
        assertEquals(listOf("ViLLaiN", "Victor"), matches)

        assertEquals(
            "ViLLaiN: ",
            ChatTextHelpers.applyNickCompletion("vi", "ViLLaiN", ": "),
        )
        assertEquals(
            "hello Victor ",
            ChatTextHelpers.applyNickCompletion("hello vi", "Victor", ": "),
        )
        assertTrue(ChatTextHelpers.matchNickCompletions("/vi", nicks).isEmpty())
    }

    @Test
    fun nickCompletionTextFieldValue_insertsSingleTrailingSpaceAndMovesCursorToEnd() {
        // Start of message: replaces partial token with "$nick " (no colon suffix) and moves cursor to end
        val atStart = ChatTextHelpers.applyNickCompletion(
            value = TextFieldValue(text = "Woo", selection = TextRange(3)),
            chosenNick = "Woods_",
        )
        assertEquals("Woods_ ", atStart.text)
        assertEquals(TextRange("Woods_ ".length), atStart.selection)

        // End of multi-word draft
        val atEnd = ChatTextHelpers.applyNickCompletion(
            value = TextFieldValue(text = "hey woo", selection = TextRange(7)),
            chosenNick = "Woods_",
        )
        assertEquals("hey Woods_ ", atEnd.text)
        assertEquals(TextRange("hey Woods_ ".length), atEnd.selection)

        // Mid-sentence edit: matches token at cursor, inserts "$nick " without double space, places cursor right after space
        val midSentence = "hey woo how are you"
        val midMatches = ChatTextHelpers.matchNickCompletions(
            draft = midSentence,
            activeNicks = listOf("@Woods_", "Alice"),
            cursorPosition = 7,
        )
        assertEquals(listOf("Woods_"), midMatches)

        val midCompleted = ChatTextHelpers.applyNickCompletion(
            value = TextFieldValue(text = midSentence, selection = TextRange(7)),
            chosenNick = "Woods_",
        )
        assertEquals("hey Woods_ how are you", midCompleted.text)
        assertEquals(TextRange("hey Woods_ ".length), midCompleted.selection)
    }

    @Test
    fun buildModeDelta_computesMinimalAddAndRemoveFlagsWithArgs() {
        val added = buildModeDelta(
            initialModes = setOf('n', 't'),
            initialKey = null,
            initialLimit = null,
            modeM = true,
            modeI = true,
            modeN = true,
            modeT = false,
            modeK = true,
            keyText = "pass123",
            modeL = true,
            limitVal = 50,
        )
        assertEquals("+mikl-t pass123 50", added)

        val removed = buildModeDelta(
            initialModes = setOf('m', 'k', 'l'),
            initialKey = "pass123",
            initialLimit = 50,
            modeM = false,
            modeI = false,
            modeN = false,
            modeT = false,
            modeK = false,
            keyText = "",
            modeL = false,
            limitVal = null,
        )
        assertEquals("-mkl pass123", removed)

        val noChange = buildModeDelta(
            initialModes = setOf('n', 't'),
            initialKey = null,
            initialLimit = null,
            modeM = false,
            modeI = false,
            modeN = true,
            modeT = true,
            modeK = false,
            keyText = "",
            modeL = false,
            limitVal = null,
        )
        assertEquals("", noChange)
    }

    @Test
    fun nickActionContext_adaptsSectionsStrictlyByPrivilegeTier() {
        fun ctx(channel: String, rank: ChannelRank, isIrcOp: Boolean) = NickActionContext(
            cleanNick = "Target",
            displayNick = "Target",
            userAtHost = "u@host.net",
            targetHost = "host.net",
            banHostmask = "*!*@host.net",
            channel = channel,
            currentUserChannelRank = rank,
            isIrcOp = isIrcOp,
        )

        // Tier 1: Regular & Voice users see NO Channel OP and NO IRCop sections
        val regular = ctx("#bangladesh", ChannelRank.NONE, isIrcOp = false)
        assertFalse(regular.showChannelOpSection)
        assertFalse(regular.showProtectOwnerControls)
        assertFalse(regular.showIrcOpSection)
        assertNull(regular.privilegeTierLabel)

        val voiced = ctx("#bangladesh", ChannelRank.VOICE, isIrcOp = false)
        assertFalse(voiced.showChannelOpSection)
        assertFalse(voiced.showProtectOwnerControls)
        assertFalse(voiced.showIrcOpSection)

        // Tier 2: Halfop (%) & Op (@) see Channel OP section, without Protect/Owner or IRCop
        val halfop = ctx("#bangladesh", ChannelRank.HALFOP, isIrcOp = false)
        assertTrue(halfop.showChannelOpSection)
        assertFalse(halfop.showProtectOwnerControls)
        assertFalse(halfop.showIrcOpSection)

        val op = ctx("#bangladesh", ChannelRank.OP, isIrcOp = false)
        assertTrue(op.showChannelOpSection)
        assertFalse(op.showProtectOwnerControls)
        assertFalse(op.showIrcOpSection)

        // Tier 2 Elevated: Admin (&) & Owner (~) unlock Protect/Owner buttons too
        val admin = ctx("#bangladesh", ChannelRank.ADMIN, isIrcOp = false)
        assertTrue(admin.showChannelOpSection)
        assertTrue(admin.showProtectOwnerControls)
        assertFalse(admin.showIrcOpSection)

        // Tier 3: IRCop unlocks all tiers globally (Channel OP in channels, IRCop everywhere)
        val ircOpInChan = ctx("#bangladesh", ChannelRank.NONE, isIrcOp = true)
        assertTrue(ircOpInChan.showChannelOpSection)
        assertTrue(ircOpInChan.showProtectOwnerControls)
        assertTrue(ircOpInChan.showIrcOpSection)

        val ircOpInQuery = ctx("Target", ChannelRank.NONE, isIrcOp = true)
        assertFalse(ircOpInQuery.showChannelOpSection)
        assertTrue(ircOpInQuery.showIrcOpSection)
    }
}

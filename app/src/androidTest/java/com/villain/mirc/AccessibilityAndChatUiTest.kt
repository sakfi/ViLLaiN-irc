package com.villain.mirc

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.villain.mirc.core.irc.state.ChannelRank
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChatDisplaySettings
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.ChatWorkspace
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.NickActionSheet
import com.villain.mirc.ui.settings.SettingSwitchRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityAndChatUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun settingSwitchRow_mergesSemanticsIntoSingleSwitchNode_andTogglesOnClick() {
        var toggledValue = false

        composeRule.setContent {
            MaterialTheme {
                var checked by remember { mutableStateOf(false) }
                SettingSwitchRow(
                    title = "Auto-Reconnect",
                    description = "Automatically reconnect on drop",
                    checked = checked,
                    onCheckedChange = { newVal ->
                        checked = newVal
                        toggledValue = newVal
                    },
                )
            }
        }

        val switchRoleMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

        // Exactly one merged toggleable switch node (prevents TalkBack double-focus)
        composeRule.onAllNodes(isToggleable()).assertCountEquals(1)
        composeRule.onAllNodes(switchRoleMatcher).assertCountEquals(1)

        val switchNode = composeRule.onNode(
            isToggleable() and hasText("Auto-Reconnect", substring = true),
        )
        switchNode.assertIsDisplayed()
        switchNode.assertIsOff()

        switchNode.performClick()
        composeRule.waitForIdle()

        switchNode.assertIsOn()
        assertTrue(toggledValue)
    }

    @Test
    fun nickActionSheet_showsKickBanConfirmationDialog_whenConfirmEnabled() {
        val dispatchedActions = mutableListOf<NickActionPayload>()

        val nickContext = NickActionContext(
            cleanNick = "Spammer",
            displayNick = "Spammer",
            userAtHost = "spam@192.0.2.55",
            banHostmask = "*!*@192.0.2.55",
            channel = "#bdchat",
            currentUserChannelRank = ChannelRank.OP,
            isIrcOp = false,
        )

        composeRule.setContent {
            MaterialTheme {
                NickActionSheet(
                    contextInfo = nickContext,
                    confirmBeforeKickBan = true,
                    onAction = { payload -> dispatchedActions.add(payload) },
                    onDismiss = {},
                )
            }
        }

        // Expand Tier 2 moderation section and tap Kick + Ban
        composeRule.onNodeWithText("Channel Operator & Moderation").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(hasText("Kick + Ban") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        // Confirmation dialog must appear and action must NOT fire before confirmation
        composeRule.onNodeWithText("Confirm Kick + Ban").assertIsDisplayed()
        composeRule.onNode(isDialog()).assertIsDisplayed()
        assertTrue(dispatchedActions.isEmpty())

        // Confirm inside AlertDialog
        composeRule.onAllNodesWithText("Kick + Ban")[1].performClick()
        composeRule.waitForIdle()

        assertEquals(1, dispatchedActions.size)
        assertEquals(NickAction.KICK_BAN, dispatchedActions.first().action)
    }

    @Test
    fun chatWorkspace_jumpToLatestPillAppearsWhenScrolledUp_andScrollsToBottomOnTap() {
        val messages = (1..120).map { idx ->
            ChatLineItem(
                id = idx.toLong(),
                bufferName = "#test",
                senderNick = "User$idx",
                content = "Sample IRC chat message line #$idx for scrollback verification",
                messageType = "PRIVMSG",
                timestampMillis = 1_700_000_000_000L + idx * 1_000L,
            )
        }
        val buffers = listOf(BufferTabItem(name = "#test"))

        composeRule.setContent {
            MaterialTheme {
                ChatWorkspace(
                    buffers = buffers,
                    activeBufferName = "#test",
                    messagesByBuffer = mapOf("#test" to messages),
                    showUnreadMarker = false,
                    onSendInput = { _, _ -> },
                    onNickClicked = {},
                    displaySettings = ChatDisplaySettings(
                        showUnreadMarker = false,
                        currentNick = "ViLLaiN",
                    ),
                    isConnected = true,
                    selectedNetworkName = "BDCHAT",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        composeRule.waitForIdle()

        // Initially anchored at the bottom -> Jump to Latest should not be displayed
        composeRule.onAllNodesWithText("Jump to Latest", substring = true).assertCountEquals(0)

        // Swipe down repeatedly on the message list to scroll away from the bottom
        val scrollableList = composeRule.onNode(hasScrollAction())
        repeat(6) {
            scrollableList.performTouchInput {
                swipeDown(startY = top + 100f, endY = bottom - 100f, durationMillis = 120L)
            }
        }
        composeRule.waitForIdle()

        // Jump to Latest pill must now be visible
        val jumpButton = composeRule.onNodeWithText("Jump to Latest", substring = true)
        jumpButton.assertIsDisplayed()

        // Tapping Jump to Latest scrolls back to the bottom and hides the pill
        jumpButton.performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("Jump to Latest", substring = true)
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Sample IRC chat message line #120", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun chatWorkspace_nickAutocomplete_insertsNickWithTrailingSpaceAndMovesCursorToEnd() {
        composeRule.setContent {
            MaterialTheme {
                ChatWorkspace(
                    buffers = listOf(BufferTabItem(name = "#bangladesh")),
                    activeBufferName = "#bangladesh",
                    messagesByBuffer = emptyMap(),
                    showUnreadMarker = false,
                    onSendInput = { _, _ -> },
                    onNickClicked = {},
                    displaySettings = ChatDisplaySettings(
                        showUnreadMarker = false,
                        currentNick = "ViLLaiN",
                        nickCompleteEnabled = true,
                        nickCompleteSuffix = ": ",
                        activeNicks = listOf("@Woods_", "+Alice", "Bob"),
                    ),
                    isConnected = true,
                    selectedNetworkName = "BDCHAT",
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        val inputField = composeRule.onNode(hasSetTextAction())
        inputField.performTextInput("Woo")
        composeRule.waitForIdle()

        // Tap suggested nickname chip
        composeRule.onNode(hasText("Woods_") and hasClickAction()).performClick()
        composeRule.waitForIdle()

        // Verify inserted text is "Woods_ " (no colon suffix) and cursor sits at end after space
        val node = inputField.fetchSemanticsNode()
        val editableText = node.config[SemanticsProperties.EditableText].text
        val selection = node.config[SemanticsProperties.TextSelectionRange]
        assertEquals("Woods_ ", editableText)
        assertEquals(TextRange("Woods_ ".length), selection)

        // Continuing to type appends cleanly after the trailing space
        inputField.performTextInput("yo")
        composeRule.waitForIdle()
        assertEquals(
            "Woods_ yo",
            inputField.fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
    }
}

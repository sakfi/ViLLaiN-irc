package com.villain.mirc

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.villain.mirc.core.irc.state.ChannelRank
import com.villain.mirc.feature.chat.BufferTabItem
import com.villain.mirc.feature.chat.ChannelNicklistPanel
import com.villain.mirc.feature.chat.ChatDisplaySettings
import com.villain.mirc.feature.chat.ChatLineItem
import com.villain.mirc.feature.chat.ChatWorkspace
import com.villain.mirc.feature.chat.NICKLIST_DRAWER_PANEL_TAG
import com.villain.mirc.feature.chat.NICKLIST_DRAWER_SCRIM_TAG
import com.villain.mirc.feature.chat.NickAction
import com.villain.mirc.feature.chat.NickActionContext
import com.villain.mirc.feature.chat.NickActionPayload
import com.villain.mirc.feature.chat.NickActionSheet
import com.villain.mirc.feature.chat.RightSideNicklistDrawer
import com.villain.mirc.feature.chat.rememberRightSideNicklistDragState
import com.villain.mirc.feature.chat.rightEdgeNicklistSwipe
import com.villain.mirc.ui.settings.SettingSwitchRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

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

    @Test
    fun rightSideNicklistDrawer_anchorsToRightEdge_notBottomSheet_andDismissesOnScrimTap() {
        var isNicklistOpen by mutableStateOf(false)
        var clickedNick: String? = null
        val nicks = listOf("@Woods_", "+Alice", "Bob")

        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("root_shell_container"),
                ) {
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
                            activeNicks = nicks,
                        ),
                        isConnected = true,
                        selectedNetworkName = "BDCHAT",
                        modifier = Modifier.fillMaxSize(),
                    )
                    RightSideNicklistDrawer(
                        visible = isNicklistOpen,
                        onDismiss = { isNicklistOpen = false },
                    ) {
                        ChannelNicklistPanel(
                            nicks = nicks,
                            channelName = "#bangladesh",
                            onNickClick = { clickedNick = it },
                            onClose = { isNicklistOpen = false },
                        )
                    }
                }
            }
        }

        // Closed initially
        composeRule.onAllNodesWithTag(NICKLIST_DRAWER_PANEL_TAG).assertCountEquals(0)

        // Open right-side nicklist panel
        composeRule.runOnIdle { isNicklistOpen = true }
        composeRule.waitForIdle()

        val panelNode = composeRule.onNodeWithTag(NICKLIST_DRAWER_PANEL_TAG)
        panelNode.assertIsDisplayed()
        // Must render in-window (not a modal dialog / bottom sheet)
        composeRule.onAllNodes(isDialog()).assertCountEquals(0)

        val rootBounds = composeRule.onNodeWithTag("root_shell_container").getUnclippedBoundsInRoot()
        val panelBounds = panelNode.getUnclippedBoundsInRoot()

        // Flush with right edge (Alignment.CenterEnd) and narrower than full width
        assertTrue(
            "Expected nicklist panel right edge (${panelBounds.right}) to align with root right edge (${rootBounds.right})",
            abs(panelBounds.right.value - rootBounds.right.value) <= 2f,
        )
        assertTrue(
            "Expected right-anchored drawer (left=${panelBounds.left} > rootLeft=${rootBounds.left})",
            panelBounds.left > rootBounds.left,
        )
        assertTrue(
            "Expected full-height side panel rather than bottom sheet (panelHeight=${panelBounds.height}, rootHeight=${rootBounds.height})",
            panelBounds.height >= rootBounds.height * 0.7f,
        )

        // Tapping a nick invokes callback without auto-dismissing the right-side drawer
        composeRule.onNode(hasText("@Woods_") and hasClickAction()).performClick()
        composeRule.waitForIdle()
        assertEquals("@Woods_", clickedNick)
        assertTrue(isNicklistOpen)
        panelNode.assertIsDisplayed()

        // Tapping the scrim on the left chat area dismisses the drawer cleanly
        composeRule.onNodeWithTag(NICKLIST_DRAWER_SCRIM_TAG).performTouchInput {
            click(Offset(x = left + 16f, y = centerY))
        }
        composeRule.waitForIdle()
        assertFalse(isNicklistOpen)
        composeRule.onAllNodesWithTag(NICKLIST_DRAWER_PANEL_TAG).assertCountEquals(0)
    }

    @Test
    fun rightSideNicklistDrawer_staysOpenAndResizesAboveImeInsets_whenKeyboardHeightChanges() {
        var isNicklistOpen by mutableStateOf(true)
        var simulatedImeBottom by mutableStateOf(0.dp)
        val nicks = listOf("@Woods_", "+Alice", "Bob", "Karim", "Rahim")

        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("root_ime_container"),
                ) {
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
                            activeNicks = nicks,
                        ),
                        isConnected = true,
                        selectedNetworkName = "BDCHAT",
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets(bottom = simulatedImeBottom)),
                    )
                    RightSideNicklistDrawer(
                        visible = isNicklistOpen,
                        onDismiss = { isNicklistOpen = false },
                        imeInsets = WindowInsets(bottom = simulatedImeBottom),
                    ) {
                        ChannelNicklistPanel(
                            nicks = nicks,
                            channelName = "#bangladesh",
                            onNickClick = {},
                            onClose = { isNicklistOpen = false },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        val rootBounds = composeRule.onNodeWithTag("root_ime_container").getUnclippedBoundsInRoot()
        val panelNode = composeRule.onNodeWithTag(NICKLIST_DRAWER_PANEL_TAG)
        panelNode.assertIsDisplayed()
        val boundsNoIme = panelNode.getUnclippedBoundsInRoot()

        // Simulate soft keyboard opening (260dp IME inset)
        composeRule.runOnIdle { simulatedImeBottom = 260.dp }
        composeRule.waitForIdle()

        assertTrue("Nicklist must remain open when IME rises", isNicklistOpen)
        panelNode.assertIsDisplayed()
        composeRule.onNodeWithText("NICKLIST (5)").assertIsDisplayed()
        composeRule.onNodeWithText("@Woods_").assertIsDisplayed()

        val boundsWithIme = panelNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected nicklist height (${boundsWithIme.height}) to shrink below non-IME height (${boundsNoIme.height})",
            boundsWithIme.height < boundsNoIme.height,
        )
        assertTrue(
            "Expected nicklist bottom (${boundsWithIme.bottom}) to sit above 260dp IME (rootBottom=${rootBounds.bottom})",
            boundsWithIme.bottom <= rootBounds.bottom - 250.dp,
        )
        assertTrue(
            "Expected nicklist to stay flush with right edge while IME is open",
            abs(boundsWithIme.right.value - rootBounds.right.value) <= 2f,
        )

        // Simulate soft keyboard closing -> nicklist remains open and expands back
        composeRule.runOnIdle { simulatedImeBottom = 0.dp }
        composeRule.waitForIdle()

        assertTrue("Nicklist must remain open when IME closes", isNicklistOpen)
        panelNode.assertIsDisplayed()
        val boundsAfterImeClose = panelNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected nicklist height (${boundsAfterImeClose.height}) to restore after IME closes",
            abs(boundsAfterImeClose.height.value - boundsNoIme.height.value) <= 2f,
        )
    }

    @Test
    fun rightEdgeSwipe_opensNicklistOnChannel_dismissesOnSwipeRight_andIsDisabledOnPm() {
        var isNicklistOpen by mutableStateOf(false)
        var activeBuffer by mutableStateOf("#bangladesh")
        val nicks = listOf("@Woods_", "+Alice", "Bob")

        composeRule.setContent {
            val dragState = rememberRightSideNicklistDragState()
            val isChannel = activeBuffer.startsWith("#") || activeBuffer.startsWith("&")
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("swipeable_chat_container")
                            .rightEdgeNicklistSwipe(
                                enabled = isChannel,
                                isOpen = isNicklistOpen,
                                dragState = dragState,
                                onOpen = { isNicklistOpen = true },
                            ),
                    ) {
                        ChatWorkspace(
                            buffers = listOf(BufferTabItem(name = activeBuffer)),
                            activeBufferName = activeBuffer,
                            messagesByBuffer = emptyMap(),
                            showUnreadMarker = false,
                            onSendInput = { _, _ -> },
                            onNickClicked = {},
                            displaySettings = ChatDisplaySettings(
                                showUnreadMarker = false,
                                currentNick = "ViLLaiN",
                                activeNicks = nicks,
                            ),
                            isConnected = true,
                            selectedNetworkName = "BDCHAT",
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    RightSideNicklistDrawer(
                        visible = isNicklistOpen,
                        onDismiss = { isNicklistOpen = false },
                        dragState = dragState,
                    ) {
                        ChannelNicklistPanel(
                            nicks = nicks,
                            channelName = activeBuffer,
                            onNickClick = {},
                            onClose = { isNicklistOpen = false },
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        assertFalse(isNicklistOpen)

        // Leftward swipe starting near the right edge opens the nicklist on a channel
        composeRule.onNodeWithTag("swipeable_chat_container").performTouchInput {
            swipeLeft(startX = right - 24f, endX = centerX, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertTrue("Right-edge leftward swipe must open nicklist on channel", isNicklistOpen)
        composeRule.onNodeWithTag(NICKLIST_DRAWER_PANEL_TAG).assertIsDisplayed()

        // Rightward swipe on the open panel dismisses it smoothly
        composeRule.onNodeWithTag(NICKLIST_DRAWER_PANEL_TAG).performTouchInput {
            swipeRight(startX = left + 24f, endX = right - 8f, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertFalse("Rightward swipe on open panel must dismiss nicklist", isNicklistOpen)
        composeRule.onAllNodesWithTag(NICKLIST_DRAWER_PANEL_TAG).assertCountEquals(0)

        // On a PM buffer, right-edge swipe must NOT open the nicklist
        composeRule.runOnIdle { activeBuffer = "DhakaBoy" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("swipeable_chat_container").performTouchInput {
            swipeLeft(startX = right - 24f, endX = centerX, durationMillis = 250L)
        }
        composeRule.waitForIdle()
        assertFalse("Right-edge swipe must stay disabled on PM buffers", isNicklistOpen)
        composeRule.onAllNodesWithTag(NICKLIST_DRAWER_PANEL_TAG).assertCountEquals(0)
    }
}

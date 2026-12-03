package com.villain.mirc.feature.chat

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.villain.mirc.core.formatting.MircFormatter
import kotlinx.coroutines.launch

@Composable
fun ChatWorkspace(
    buffers: List<BufferTabItem>,
    activeBufferName: String,
    messagesByBuffer: Map<String, List<ChatLineItem>>,
    showUnreadMarker: Boolean,
    onSendInput: (bufferName: String, rawText: String) -> Unit,
    onNickClicked: (nick: String) -> Unit,
    modifier: Modifier = Modifier,
    displaySettings: ChatDisplaySettings = ChatDisplaySettings(showUnreadMarker = showUnreadMarker),
    isConnected: Boolean = false,
    selectedNetworkName: String = "",
    pendingInsertText: String? = null,
    onPendingInsertConsumed: () -> Unit = {},
) {
    val activeBufItem = remember(buffers, activeBufferName) {
        if (activeBufferName.isBlank()) {
            BufferTabItem(name = "")
        } else {
            buffers.firstOrNull { it.name.equals(activeBufferName, ignoreCase = true) }
                ?: BufferTabItem(name = activeBufferName)
        }
    }
    val lines = remember(messagesByBuffer, activeBufferName) {
        messagesByBuffer[activeBufferName.lowercase()].orEmpty()
    }

    var draft by remember { mutableStateOf("") }

    LaunchedEffect(pendingInsertText) {
        if (!pendingInsertText.isNullOrEmpty()) {
            draft = if (draft.isBlank()) {
                pendingInsertText
            } else if (draft.endsWith(" ")) {
                "$draft$pendingInsertText"
            } else {
                "$draft $pendingInsertText"
            }
            onPendingInsertConsumed()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Active Buffer Feed (navigation handled via left drawer; no horizontal tab bar)
        BufferFeedPane(
            buffer = activeBufItem,
            messages = lines,
            displaySettings = displaySettings,
            isConnected = isConnected,
            selectedNetworkName = selectedNetworkName,
            onNickClicked = onNickClicked,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // Clean Chat Composer with optional Nick Tab-Completion chips
        val sendDraft = {
            val trimmed = draft.trim()
            if (trimmed.isNotEmpty()) {
                onSendInput(activeBufferName, trimmed)
                draft = ""
            }
        }

        val nickSuggestions = remember(draft, displaySettings.nickCompleteEnabled, displaySettings.activeNicks) {
            if (displaySettings.nickCompleteEnabled) {
                ChatTextHelpers.matchNickCompletions(draft, displaySettings.activeNicks)
            } else {
                emptyList()
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (nickSuggestions.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        nickSuggestions.forEach { nick ->
                            SuggestionChip(
                                onClick = {
                                    draft = ChatTextHelpers.applyNickCompletion(
                                        draft = draft,
                                        chosenNick = nick,
                                        suffix = displaySettings.nickCompleteSuffix,
                                    )
                                },
                                label = { Text(nick, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val placeholderText = if (activeBufferName.isBlank()) {
                        "Type /join #channel or /command"
                    } else {
                        "Message $activeBufferName or /command"
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text(placeholderText) },
                        singleLine = displaySettings.enterKeySends,
                        maxLines = if (displaySettings.enterKeySends) 1 else 4,
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (displaySettings.enterKeySends) ImeAction.Send else ImeAction.Default,
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { if (displaySettings.enterKeySends) sendDraft() },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (displaySettings.showSendButton || !displaySettings.enterKeySends) {
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = sendDraft, enabled = draft.isNotBlank()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BufferFeedPane(
    buffer: BufferTabItem,
    messages: List<ChatLineItem>,
    displaySettings: ChatDisplaySettings,
    isConnected: Boolean,
    selectedNetworkName: String,
    onNickClicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val themeBg = MaterialTheme.colorScheme.background
    val isLightTheme = themeBg.luminance() > 0.5f
    val onDarkScrim = displaySettings.hasDarkWallpaperScrim && isLightTheme
    val defaultFg = if (onDarkScrim) Color(0xFFEAEAEA) else MaterialTheme.colorScheme.onBackground
    val defaultBg = if (onDarkScrim) Color.Black else themeBg
    val secondaryTextColor = if (onDarkScrim) Color(0xFFB4BAC4) else MaterialTheme.colorScheme.onSurfaceVariant
    val accentNickColor = if (onDarkScrim) Color(0xFF4FC3F7) else MaterialTheme.colorScheme.primary
    val systemEventColor = if (onDarkScrim) Color(0xFF66BB6A) else MaterialTheme.colorScheme.secondary
    val useLightNickPalette = isLightTheme && !displaySettings.hasDarkWallpaperScrim
    val fontFamily = remember(displaySettings.fontFamilyName) {
        resolveFontFamily(displaySettings.fontFamilyName)
    }
    val msgFontSize = displaySettings.fontSizeSp.coerceIn(10, 22).sp
    val tsFontSize = (displaySettings.fontSizeSp - 2).coerceIn(9, 18).sp

    val isNearBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) {
                true
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= (total - 3).coerceAtLeast(0)
            }
        }
    }

    var unreadWhileScrolledUp by remember(buffer.name) { mutableIntStateOf(0) }
    var lastSeenTailId by remember(buffer.name) { mutableStateOf(messages.lastOrNull()?.id) }

    // Scroll to the latest line when switching buffers.
    LaunchedEffect(buffer.name) {
        unreadWhileScrolledUp = 0
        lastSeenTailId = messages.lastOrNull()?.id
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    // Clear scrolled-up unread badge as soon as the user returns near the bottom.
    LaunchedEffect(isNearBottom) {
        if (isNearBottom) {
            unreadWhileScrolledUp = 0
        }
    }

    // Auto-scroll only when the user is already near the bottom; otherwise preserve scroll position.
    val latestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(latestMessageId) {
        if (latestMessageId == null || latestMessageId == lastSeenTailId) return@LaunchedEffect
        lastSeenTailId = latestMessageId
        if (isNearBottom) {
            listState.scrollToItem(messages.lastIndex)
        } else {
            unreadWhileScrolledUp += 1
        }
    }

    Column(modifier = modifier) {
        if (buffer.topic.isNotBlank()) {
            val formattedTopic = remember(buffer.topic, displaySettings.renderMircColors, defaultFg, defaultBg) {
                if (displaySettings.renderMircColors) {
                    MircFormatter.format(buffer.topic, defaultFg, defaultBg)
                } else {
                    AnnotatedString(MircFormatter.stripFormatting(buffer.topic))
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = formattedTopic,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = fontFamily,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        if (messages.isEmpty()) {
            val emptyHint = when {
                buffer.name.isNotBlank() -> "No messages in ${buffer.name} yet."
                isConnected -> {
                    val net = selectedNetworkName.ifBlank { "server" }
                    "Connected to $net. Type /join #channel to enter a channel."
                }
                else -> "Disconnected. Open the menu to connect to ${selectedNetworkName.ifBlank { "BDCHAT" }}, then /join #channel."
            }
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Text(
                    text = emptyHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = secondaryTextColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(displaySettings.messageSpacingDp.dp),
                ) {
                itemsIndexed(messages, key = { _, item -> item.id }) { index, item ->
                    val ts = remember(item.timestampMillis, displaySettings.timestampFormat) {
                        ChatTextHelpers.formatTimestamp(item.timestampMillis, displaySettings.timestampFormat)
                    }
                    val formattedBody = remember(
                        item.id,
                        item.content,
                        displaySettings.renderMircColors,
                        defaultFg,
                        defaultBg,
                    ) {
                        if (displaySettings.renderMircColors) {
                            MircFormatter.format(item.content, defaultFg, defaultBg)
                        } else {
                            AnnotatedString(MircFormatter.stripFormatting(item.content))
                        }
                    }
                    val highlighted = remember(
                        item.id,
                        item.content,
                        item.senderNick,
                        displaySettings.currentNick,
                        displaySettings.highlightWords,
                    ) {
                        (item.messageType == "PRIVMSG" || item.messageType == "ACTION") &&
                            ChatTextHelpers.isHighlighted(
                                content = MircFormatter.stripFormatting(item.content),
                                senderNick = item.senderNick,
                                currentNick = displaySettings.currentNick,
                                highlightWords = displaySettings.highlightWords,
                            )
                    }

                    val rowModifier = if (highlighted) {
                        Modifier
                            .fillMaxWidth()
                            .background(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }

                    Row(
                        modifier = rowModifier,
                        verticalAlignment = Alignment.Top,
                    ) {
                        if (displaySettings.showTimestamps) {
                            Text(
                                text = ts,
                                fontSize = tsFontSize,
                                fontFamily = FontFamily.Monospace,
                                color = secondaryTextColor,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        when (item.messageType) {
                            "JOIN", "PART", "KICK", "QUIT", "NOTICE" -> {
                                Text(
                                    text = formattedBody,
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    fontStyle = FontStyle.Italic,
                                    color = systemEventColor,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            "ACTION" -> {
                                Text(
                                    text = "* ${item.senderNick} ",
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = accentNickColor,
                                    modifier = Modifier.clickable { onNickClicked(item.senderNick) },
                                )
                                Text(
                                    text = formattedBody,
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    fontStyle = FontStyle.Italic,
                                    color = defaultFg,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            else -> {
                                Text(
                                    text = "<${item.senderNick}>",
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    color = if (displaySettings.colorizeNicks) {
                                        nickColorFor(
                                            nick = item.senderNick,
                                            isLightTheme = useLightNickPalette,
                                            fallback = accentNickColor,
                                        )
                                    } else {
                                        accentNickColor
                                    },
                                    modifier = Modifier.clickable { onNickClicked(item.senderNick) },
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = formattedBody,
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    color = defaultFg,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    if (displaySettings.showUnreadMarker &&
                        buffer.lastReadMessageId > 0L &&
                        item.id == buffer.lastReadMessageId &&
                        index < messages.lastIndex
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = "  NEW  ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                fontWeight = FontWeight.Bold,
                            )
                            HorizontalDivider(
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = !isNearBottom,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                ) {
                    FilledTonalButton(
                        onClick = {
                            unreadWhileScrolledUp = 0
                            scope.launch {
                                if (messages.isNotEmpty()) {
                                    listState.animateScrollToItem(messages.lastIndex)
                                }
                            }
                        },
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Jump to latest messages",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (unreadWhileScrolledUp > 0) {
                                "Jump to Latest ($unreadWhileScrolledUp)"
                            } else {
                                "Jump to Latest"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private fun resolveFontFamily(name: String): FontFamily = when (name.uppercase()) {
    "SANS_SERIF" -> FontFamily.SansSerif
    "SERIF" -> FontFamily.Serif
    "MONOSPACE" -> FontFamily.Monospace
    else -> FontFamily.Default
}

private val DARK_NICK_PALETTE = listOf(
    Color(0xFF00E5FF),
    Color(0xFF80CBC4),
    Color(0xFFFFAB91),
    Color(0xFFCE93D8),
    Color(0xFFA5D6A7),
    Color(0xFFFFE082),
    Color(0xFF90CAF9),
    Color(0xFFF48FB1),
)

private val LIGHT_NICK_PALETTE = listOf(
    Color(0xFF00579B),
    Color(0xFF00695C),
    Color(0xFFBF360C),
    Color(0xFF6A1B9A),
    Color(0xFF2E7D32),
    Color(0xFF9E5A00),
    Color(0xFF1565C0),
    Color(0xFFAD1457),
)

private fun nickColorFor(nick: String, isLightTheme: Boolean, fallback: Color): Color {
    if (nick.isBlank()) return fallback
    val palette = if (isLightTheme) LIGHT_NICK_PALETTE else DARK_NICK_PALETTE
    val idx = (nick.lowercase().hashCode() and 0x7FFFFFFF) % palette.size
    return palette[idx]
}

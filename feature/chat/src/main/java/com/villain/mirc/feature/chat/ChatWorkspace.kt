package com.villain.mirc.feature.chat

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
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
import androidx.compose.material.icons.filled.Palette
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.villain.mirc.core.formatting.MircFormatter
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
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
    onOpenBuffer: (bufferName: String) -> Unit = {},
    vColorsEnabled: Boolean = false,
    onToggleVColors: (() -> Unit)? = null,
    onOpenVColorsStudio: (() -> Unit)? = null,
) {
    val normalizedActive = activeBufferName.trim()
    val activeBufItem = remember(buffers, normalizedActive) {
        if (normalizedActive.isBlank()) {
            BufferTabItem(name = "")
        } else {
            buffers.firstOrNull { it.name.equals(normalizedActive, ignoreCase = true) }
                ?: BufferTabItem(name = normalizedActive)
        }
    }
    val lines = remember(messagesByBuffer, normalizedActive) {
        val key = normalizedActive.lowercase()
        messagesByBuffer[key]
            ?: messagesByBuffer.entries.firstOrNull { it.key.equals(normalizedActive, ignoreCase = true) }?.value
            ?: emptyList()
    }

    var draftValue by remember { mutableStateOf(TextFieldValue("")) }

    LaunchedEffect(pendingInsertText) {
        if (!pendingInsertText.isNullOrEmpty()) {
            val currentText = draftValue.text
            val updatedText = if (currentText.isBlank()) {
                pendingInsertText
            } else if (currentText.endsWith(" ")) {
                "$currentText$pendingInsertText"
            } else {
                "$currentText $pendingInsertText"
            }
            draftValue = TextFieldValue(
                text = updatedText,
                selection = TextRange(updatedText.length),
            )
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
            onOpenBuffer = onOpenBuffer,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        // Clean Chat Composer with optional Nick Tab-Completion chips
        val sendDraft = {
            val trimmed = draftValue.text.trim()
            if (trimmed.isNotEmpty()) {
                onSendInput(activeBufferName, trimmed)
                draftValue = TextFieldValue("")
            }
        }

        val nickSuggestions = remember(
            draftValue.text,
            draftValue.selection,
            displaySettings.nickCompleteEnabled,
            displaySettings.activeNicks,
        ) {
            if (displaySettings.nickCompleteEnabled) {
                ChatTextHelpers.matchNickCompletions(
                    draft = draftValue.text,
                    activeNicks = displaySettings.activeNicks,
                    cursorPosition = draftValue.selection.end,
                )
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
                                    draftValue = ChatTextHelpers.applyNickCompletion(
                                        value = draftValue,
                                        chosenNick = nick,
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
                    if (onToggleVColors != null || onOpenVColorsStudio != null) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (vColorsEnabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .combinedClickable(
                                    onClickLabel = if (vColorsEnabled) "Disable V-Colors" else "Enable V-Colors",
                                    onLongClickLabel = "Open V-Colors Studio",
                                    onClick = { onToggleVColors?.invoke() ?: onOpenVColorsStudio?.invoke() },
                                    onLongClick = { onOpenVColorsStudio?.invoke() },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = if (vColorsEnabled) "V-Colors Active (tap to toggle, hold for Studio)" else "V-Colors Off (tap to toggle, hold for Studio)",
                                tint = if (vColorsEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    val placeholderText = if (activeBufferName.isBlank()) {
                        "Type /join #channel or /command"
                    } else {
                        "Message $activeBufferName or /command"
                    }
                    OutlinedTextField(
                        value = draftValue,
                        onValueChange = { draftValue = it },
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
                        IconButton(
                            onClick = sendDraft,
                            enabled = draftValue.text.isNotBlank(),
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BufferFeedPane(
    buffer: BufferTabItem,
    messages: List<ChatLineItem>,
    displaySettings: ChatDisplaySettings,
    isConnected: Boolean,
    selectedNetworkName: String,
    onNickClicked: (String) -> Unit,
    onOpenBuffer: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val themeBg = MaterialTheme.colorScheme.background
    val isLightTheme = themeBg.luminance() > 0.5f
    val onDarkScrim = displaySettings.hasDarkWallpaperScrim && isLightTheme
    val defaultFg = if (onDarkScrim) Color(0xFFEAEAEA) else MaterialTheme.colorScheme.onBackground
    val defaultBg = if (onDarkScrim) Color.Black else themeBg
    val secondaryTextColor = if (onDarkScrim) Color(0xFFB4BAC4) else MaterialTheme.colorScheme.onSurfaceVariant
    val accentNickColor = if (onDarkScrim) Color(0xFF4FC3F7) else MaterialTheme.colorScheme.primary
    val systemEventColor = if (onDarkScrim) Color(0xFF66BB6A) else MaterialTheme.colorScheme.secondary
    val mentionBarColor = if (isLightTheme && !onDarkScrim) Color(0xFFB91C1C) else Color(0xFFEF4444)
    val mentionContainerTint = mentionBarColor.copy(alpha = if (isLightTheme && !onDarkScrim) 0.12f else 0.16f)
    val useLightNickPalette = isLightTheme && !displaySettings.hasDarkWallpaperScrim
    val fontFamily = remember(displaySettings.fontFamilyName) {
        resolveFontFamily(displaySettings.fontFamilyName)
    }
    val msgFontSize = displaySettings.fontSizeSp.coerceIn(10, 22).sp
    val tsFontSize = (displaySettings.fontSizeSp - 2).coerceIn(9, 18).sp
    val isChannelBuffer = buffer.name.startsWith("#") || buffer.name.startsWith("&")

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

    val viewportHeight by remember {
        derivedStateOf { listState.layoutInfo.viewportSize.height }
    }
    val imeVisible = WindowInsets.isImeVisible
    val imeBottomPx = WindowInsets.ime.getBottom(density)

    val bufferKey = buffer.name.lowercase()
    var unreadWhileScrolledUp by remember(bufferKey) { mutableIntStateOf(0) }
    var lastSeenTailId by remember(bufferKey) { mutableStateOf(messages.lastOrNull()?.id) }
    var lastSeenCount by remember(bufferKey) { mutableIntStateOf(messages.size) }
    var wasNearBottom by remember(bufferKey) { mutableStateOf(true) }
    var prevViewportHeight by remember(bufferKey) { mutableIntStateOf(0) }

    // Scroll to the latest line when switching buffers.
    LaunchedEffect(bufferKey) {
        unreadWhileScrolledUp = 0
        wasNearBottom = true
        lastSeenTailId = messages.lastOrNull()?.id
        lastSeenCount = messages.size
        if (messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
    }

    // Track whether the user is anchored near the bottom (ignore transient dips while viewport is shrinking for IME).
    LaunchedEffect(isNearBottom, listState.isScrollInProgress, viewportHeight) {
        if (isNearBottom) {
            unreadWhileScrolledUp = 0
        }
        if (viewportHeight >= prevViewportHeight || prevViewportHeight == 0) {
            wasNearBottom = isNearBottom
        }
    }

    // Keep the newest messages visible when the soft keyboard opens or viewport height shrinks.
    LaunchedEffect(viewportHeight, imeVisible, imeBottomPx) {
        val shrunk = prevViewportHeight > 0 && viewportHeight in 1 until prevViewportHeight
        if ((shrunk || imeVisible) && wasNearBottom && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
        }
        if (viewportHeight > 0) {
            prevViewportHeight = viewportHeight
        }
    }

    // Auto-scroll when new lines arrive or persisted history backfills while anchored near the bottom.
    val latestMessageId = messages.lastOrNull()?.id
    LaunchedEffect(latestMessageId, messages.size) {
        val tailChanged = latestMessageId != null && latestMessageId != lastSeenTailId
        val backfilled = messages.size > lastSeenCount
        lastSeenCount = messages.size
        if (tailChanged) {
            lastSeenTailId = latestMessageId
            if (isNearBottom || wasNearBottom) {
                listState.scrollToItem(messages.lastIndex)
            } else {
                unreadWhileScrolledUp += 1
            }
        } else if (backfilled && (isNearBottom || wasNearBottom) && messages.isNotEmpty()) {
            listState.scrollToItem(messages.lastIndex)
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
                        .semantics { liveRegion = LiveRegionMode.Polite }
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
                    val isChatContent = item.messageType == "PRIVMSG" || item.messageType == "ACTION"
                    val isChannelNickMention = remember(
                        item.id,
                        item.content,
                        item.senderNick,
                        isChannelBuffer,
                        displaySettings.currentNick,
                    ) {
                        isChannelBuffer &&
                            isChatContent &&
                            ChatTextHelpers.isNickMentioned(
                                content = MircFormatter.stripFormatting(item.content),
                                senderNick = item.senderNick,
                                currentNick = displaySettings.currentNick,
                            )
                    }
                    val highlighted = remember(
                        item.id,
                        item.content,
                        item.senderNick,
                        isChannelNickMention,
                        displaySettings.currentNick,
                        displaySettings.highlightWords,
                    ) {
                        isChannelNickMention || (
                            isChatContent &&
                                ChatTextHelpers.isHighlighted(
                                    content = MircFormatter.stripFormatting(item.content),
                                    senderNick = item.senderNick,
                                    currentNick = displaySettings.currentNick,
                                    highlightWords = displaySettings.highlightWords,
                                )
                            )
                    }

                    val baseRowModifier = when {
                        isChannelNickMention -> {
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    color = mentionContainerTint,
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .drawBehind {
                                    val barWidth = 3.dp.toPx()
                                    drawRect(
                                        color = mentionBarColor,
                                        topLeft = Offset.Zero,
                                        size = Size(barWidth, size.height),
                                    )
                                }
                                .padding(start = 8.dp, end = 6.dp, top = 3.dp, bottom = 3.dp)
                        }
                        highlighted -> {
                            Modifier
                                .fillMaxWidth()
                                .background(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        }
                        item.actionBufferTarget != null -> {
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(4.dp),
                                )
                                .clickable { onOpenBuffer(item.actionBufferTarget) }
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        }
                        else -> Modifier.fillMaxWidth()
                    }
                    val bodyFontWeight = if (isChannelNickMention) FontWeight.Bold else FontWeight.Normal

                    Row(
                        modifier = baseRowModifier,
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
                            "JOIN", "PART", "KICK", "QUIT", "NOTICE", "PM_NOTICE" -> {
                                val isPmAlert = item.actionBufferTarget != null
                                Text(
                                    text = formattedBody,
                                    fontSize = msgFontSize,
                                    fontFamily = fontFamily,
                                    fontStyle = if (isPmAlert) FontStyle.Normal else FontStyle.Italic,
                                    fontWeight = if (isPmAlert) FontWeight.SemiBold else FontWeight.Normal,
                                    textDecoration = if (isPmAlert) TextDecoration.Underline else TextDecoration.None,
                                    color = if (isPmAlert) accentNickColor else systemEventColor,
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
                                    fontWeight = bodyFontWeight,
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
                                    fontWeight = bodyFontWeight,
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
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { liveRegion = LiveRegionMode.Polite },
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

package com.villain.mirc.feature.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

const val NICKLIST_DRAWER_PANEL_TAG = "right_side_nicklist_panel"
const val NICKLIST_DRAWER_SCRIM_TAG = "right_side_nicklist_scrim"

private val NICKLIST_DRAWER_MAX_WIDTH = 264.dp
private val NICKLIST_EDGE_SWIPE_ZONE = 72.dp
private const val NICKLIST_SWIPE_OPEN_THRESHOLD = 0.25f
private const val NICKLIST_SWIPE_VELOCITY_THRESHOLD_PX = 400f
private const val NICKLIST_DRAWER_ANIM_MS = 220

/**
 * Shared interactive drag state between the right-edge swipe-to-open gesture on the chat
 * container and [RightSideNicklistDrawer], enabling smooth finger-tracked slide-in/slide-out.
 */
@Stable
class RightSideNicklistDragState {
    var dragFraction by mutableStateOf<Float?>(null)
        private set

    val isDragging: Boolean
        get() = dragFraction != null

    internal fun updateDrag(fraction: Float) {
        dragFraction = fraction.coerceIn(0f, 1f)
    }

    internal fun endDrag() {
        dragFraction = null
    }
}

@Composable
fun rememberRightSideNicklistDragState(): RightSideNicklistDragState =
    remember { RightSideNicklistDragState() }

/**
 * Attaches a conflict-free right-edge leftward swipe recognizer to open [RightSideNicklistDrawer].
 *
 * - Only activates when [enabled] is `true` (active channel buffer, not Radar/PM/Status) and
 *   [isOpen] is `false`, for touches starting inside the rightmost [edgeZone] strip (wide enough
 *   to reach past Android's ~24dp system right-edge back gesture inset).
 * - Never consumes `down` events and observes moves on [PointerEventPass.Main] after children, so
 *   message/nick taps, vertical `LazyColumn` scrolling, and horizontal child scrollables (such as
 *   bottom nick-completion chips or text field selection) remain completely unaffected.
 */
fun Modifier.rightEdgeNicklistSwipe(
    enabled: Boolean,
    isOpen: Boolean,
    dragState: RightSideNicklistDragState,
    onOpen: () -> Unit,
    edgeZone: Dp = NICKLIST_EDGE_SWIPE_ZONE,
    drawerWidth: Dp = NICKLIST_DRAWER_MAX_WIDTH,
): Modifier = pointerInput(enabled, isOpen, dragState, onOpen, edgeZone, drawerWidth) {
    if (!enabled || isOpen) return@pointerInput
    val edgeZonePx = edgeZone.toPx()
    val drawerWidthPx = drawerWidth.toPx().coerceAtLeast(1f)
    val touchSlop = viewConfiguration.touchSlop

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (size.width <= 0 || down.position.x < size.width - edgeZonePx) {
            return@awaitEachGesture
        }

        var totalDx = 0f
        var totalDy = 0f
        var dragging = false
        val velocityTracker = VelocityTracker()

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break

            val delta = change.positionChange()
            if (!dragging) {
                if (change.isConsumed) {
                    return@awaitEachGesture
                }
                totalDx += delta.x
                totalDy += delta.y

                if (abs(totalDy) > touchSlop && abs(totalDy) >= abs(totalDx)) {
                    // Vertical scroll (e.g. chat LazyColumn) owns this gesture.
                    return@awaitEachGesture
                }
                if (totalDx > touchSlop) {
                    // Rightward swipe while closed; ignore.
                    return@awaitEachGesture
                }
                if (totalDx < -touchSlop && abs(totalDx) > abs(totalDy) * 1.25f) {
                    dragging = true
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    dragState.updateDrag(-totalDx / drawerWidthPx)
                }
            } else {
                totalDx += delta.x
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                dragState.updateDrag(-totalDx / drawerWidthPx)
            }
        }

        if (dragging) {
            val finalFraction = dragState.dragFraction ?: 0f
            val vx = velocityTracker.calculateVelocity().x
            val shouldOpen = finalFraction >= NICKLIST_SWIPE_OPEN_THRESHOLD ||
                vx <= -NICKLIST_SWIPE_VELOCITY_THRESHOLD_PX
            dragState.endDrag()
            if (shouldOpen) {
                onOpen()
            }
        }
    }
}

/**
 * Rightward horizontal swipe recognizer attached to the open nicklist panel and scrim to dismiss
 * smoothly without interfering with vertical nicklist scrolling or filter input interactions.
 */
private fun Modifier.rightSideNicklistDismissSwipe(
    enabled: Boolean,
    dragState: RightSideNicklistDragState,
    onDismiss: () -> Unit,
    drawerWidth: Dp = NICKLIST_DRAWER_MAX_WIDTH,
): Modifier = pointerInput(enabled, dragState, onDismiss, drawerWidth) {
    if (!enabled) return@pointerInput
    val drawerWidthPx = drawerWidth.toPx().coerceAtLeast(1f)
    val touchSlop = viewConfiguration.touchSlop

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var totalDx = 0f
        var totalDy = 0f
        var dragging = false
        val velocityTracker = VelocityTracker()

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break

            val delta = change.positionChange()
            if (!dragging) {
                if (change.isConsumed) {
                    return@awaitEachGesture
                }
                totalDx += delta.x
                totalDy += delta.y

                if (abs(totalDy) > touchSlop && abs(totalDy) >= abs(totalDx)) {
                    return@awaitEachGesture
                }
                if (totalDx < -touchSlop) {
                    return@awaitEachGesture
                }
                if (totalDx > touchSlop && abs(totalDx) > abs(totalDy) * 1.25f) {
                    dragging = true
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    dragState.updateDrag(1f - (totalDx / drawerWidthPx))
                }
            } else {
                totalDx += delta.x
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                change.consume()
                dragState.updateDrag(1f - (totalDx / drawerWidthPx))
            }
        }

        if (dragging) {
            val finalFraction = dragState.dragFraction ?: 1f
            val vx = velocityTracker.calculateVelocity().x
            val shouldClose = finalFraction <= (1f - NICKLIST_SWIPE_OPEN_THRESHOLD) ||
                vx >= NICKLIST_SWIPE_VELOCITY_THRESHOLD_PX
            dragState.endDrag()
            if (shouldClose) {
                onDismiss()
            }
        }
    }
}

/**
 * Right-anchored slide-in drawer overlay for the channel nicklist.
 *
 * Uses an in-window [Box] overlay (rather than a separate Dialog/ModalBottomSheet window) so
 * opening or closing the soft keyboard (`IME`) never steals focus or auto-dismisses the nicklist.
 * Applying [navigationBarsPadding] and [imePadding] dynamically shrinks the panel height to stay
 * completely visible above the keyboard, matching the main channel chat pane.
 */
@Composable
fun RightSideNicklistDrawer(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    imeInsets: WindowInsets? = null,
    dragState: RightSideNicklistDragState? = null,
    content: @Composable () -> Unit,
) {
    val effectiveDragState = dragState ?: rememberRightSideNicklistDragState()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val dragFraction = effectiveDragState.dragFraction
    val openProgress = remember { Animatable(if (visible) 1f else 0f) }

    LaunchedEffect(dragFraction) {
        if (dragFraction != null) {
            openProgress.snapTo(dragFraction)
        }
    }

    LaunchedEffect(visible, dragFraction == null) {
        if (dragFraction == null) {
            val target = if (visible) 1f else 0f
            if (openProgress.value != target) {
                openProgress.animateTo(
                    targetValue = target,
                    animationSpec = tween(
                        durationMillis = NICKLIST_DRAWER_ANIM_MS,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
    }

    val effectiveProgress = (dragFraction ?: openProgress.value).coerceIn(0f, 1f)
    val shouldCompose = visible || dragFraction != null || openProgress.value > 0.001f

    if (!shouldCompose) return

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f * effectiveProgress))
                .then(
                    if (visible) {
                        Modifier
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { currentOnDismiss() },
                            )
                            .rightSideNicklistDismissSwipe(
                                enabled = true,
                                dragState = effectiveDragState,
                                onDismiss = { currentOnDismiss() },
                            )
                    } else {
                        Modifier
                    },
                )
                .testTag(NICKLIST_DRAWER_SCRIM_TAG),
        )

        val imeInsetModifier = if (imeInsets == null) {
            Modifier.imePadding()
        } else {
            Modifier.windowInsetsPadding(imeInsets)
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .navigationBarsPadding()
                .then(imeInsetModifier)
                .fillMaxHeight()
                .widthIn(max = NICKLIST_DRAWER_MAX_WIDTH)
                .fillMaxWidth()
                .graphicsLayer {
                    translationX = size.width * (1f - effectiveProgress)
                }
                .rightSideNicklistDismissSwipe(
                    enabled = visible,
                    dragState = effectiveDragState,
                    onDismiss = { currentOnDismiss() },
                )
                .testTag(NICKLIST_DRAWER_PANEL_TAG),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                content()
            }
        }
    }
}

/**
 * Scrollable, filterable channel nicklist panel shared by both the compact right-side slide-in
 * drawer and the permanent expanded/tablet side pane.
 */
@Composable
fun ChannelNicklistPanel(
    nicks: List<String>,
    onNickClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    channelName: String = "",
    showFilter: Boolean = true,
    onClose: (() -> Unit)? = null,
) {
    var filterQuery by rememberSaveable { mutableStateOf("") }
    val filteredNicks = remember(nicks, filterQuery) {
        val q = filterQuery.trim()
        if (q.isEmpty()) nicks else nicks.filter { it.contains(q, ignoreCase = true) }
    }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "NICKLIST (${filteredNicks.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (channelName.isNotBlank()) {
                    Text(
                        text = channelName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Nicklist",
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        if (showFilter && nicks.isNotEmpty()) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                placeholder = { Text("Filter nicks", style = MaterialTheme.typography.bodySmall) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon = if (filterQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { filterQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear nick filter",
                            )
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )
        }

        if (filteredNicks.isEmpty()) {
            Text(
                text = if (nicks.isEmpty()) "No users in active buffer" else "No matching nicks",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(filteredNicks, key = { it }) { nick ->
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onNickClick(nick) }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = nick,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

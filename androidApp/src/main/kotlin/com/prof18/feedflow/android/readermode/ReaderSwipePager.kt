package com.prof18.feedflow.android.readermode

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import co.touchlab.kermit.Logger
import com.prof18.feedflow.shared.presentation.ReaderPageSlot
import com.prof18.feedflow.shared.presentation.ReaderPagerWindow
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * fork (Phase 4i / 4l): what the current reader page says about the finger it has just seen.
 * The page's script reports at touchstart whether the touch started where a sideways drag belongs
 * to the page (code blocks, tables) or while text is selected.
 */
@Stable
class ReaderSwipeState {
    internal var pageBlocked: Boolean? by mutableStateOf(null)

    fun onPageTouch(blocked: Boolean) {
        pageBlocked = blocked
    }
}

private val log = Logger.withTag("ReaderSwipe")

/**
 * fork (Phase 4l): lays up to three real reader views (previous, current, next) side by side,
 * keyed by articleId so moving to a neighbour promotes its already-rendered WebView with zero
 * reload or flash and keeps the previous WebView alive with its scroll position and translations.
 *
 * The finger is watched before the WebView sees it; once the drag is clearly sideways it is taken
 * from the WebView.
 */
@Composable
internal fun ReaderSwipePager(
    window: ReaderPagerWindow,
    enabled: Boolean,
    waitForPageVerdict: Boolean,
    swipeState: ReaderSwipeState,
    onNavigate: (next: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    emptyContent: @Composable () -> Unit = {},
    pageContent: @Composable (slot: ReaderPageSlot) -> Unit,
) {
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val edgePx = with(density) { EDGE_DP.dp.toPx() }
    val flickPx = with(density) { FLICK_MIN_DP.dp.toPx() }
    val flickVelocity = with(density) { FLICK_VELOCITY_DP.dp.toPx() }
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var settling by remember { mutableStateOf(false) }
    var settledTargetId by remember { mutableStateOf<String?>(null) }

    val latestPrevious by rememberUpdatedState(window.previous)
    val latestNext by rememberUpdatedState(window.next)
    val latestEnabled by rememberUpdatedState(enabled)
    val latestWaitForVerdict by rememberUpdatedState(waitForPageVerdict)
    val latestNavigate by rememberUpdatedState(onNavigate)

    // Hold the slide offset until the ViewModel promotes settledTargetId to current, then snap
    // offset to 0f on the exact same composition pass so the promoted WebView never shifts a pixel.
    val currentId = window.current?.articleId
    LaunchedEffect(currentId, settledTargetId) {
        val target = settledTargetId ?: return@LaunchedEffect
        if (currentId == target) {
            offset.snapTo(0f)
            settledTargetId = null
            settling = false
        } else {
            delay(HANDOFF_TIMEOUT_MS)
            log.w { "navigation to $target did not complete in time; snapping back" }
            offset.animateTo(0f, tween(BACK_MS, easing = FastOutSlowInEasing))
            settledTargetId = null
            settling = false
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val width = with(density) { maxWidth.toPx() }
        val latestWidth by rememberUpdatedState(width)

        fun settle(dx: Float, vx: Float) {
            val w = latestWidth
            val toNext = dx < 0
            val neighbor = if (toNext) latestNext else latestPrevious
            val far = abs(dx) >= w * GO_FRACTION
            val flick = abs(vx) > flickVelocity && abs(dx) > flickPx && (vx < 0) == toNext
            settling = true
            scope.launch {
                if (neighbor != null && (far || flick)) {
                    offset.animateTo(if (toNext) -w else w, tween(SLIDE_MS, easing = FastOutSlowInEasing))
                    log.i { "swipe ${if (toNext) "next" else "previous"} to=${neighbor.articleId}" }
                    settledTargetId = neighbor.articleId
                    latestNavigate(toNext)
                } else {
                    offset.animateTo(0f, tween(BACK_MS, easing = FastOutSlowInEasing))
                    settling = false
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent(PointerEventPass.Initial).changes
                                .firstOrNull { it.changedToDownIgnoreConsumed() } ?: continue
                            val w = latestWidth
                            if (!latestEnabled || settling || settledTargetId != null ||
                                down.position.x < edgePx || down.position.x > w - edgePx
                            ) {
                                continue
                            }
                            swipeState.pageBlocked = null
                            val start = down.position
                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, start)
                            var dragging = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.count { it.pressed } > 1) {
                                    if (dragging) settle(0f, 0f)
                                    break
                                }
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (dragging) {
                                        change.consume()
                                        settle(change.position.x - start.x, tracker.calculateVelocity().x)
                                    }
                                    break
                                }
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val dx = change.position.x - start.x
                                val dy = change.position.y - start.y
                                if (!dragging) {
                                    if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) break
                                    if (abs(dx) <= touchSlop || abs(dx) <= abs(dy) * LOCK_RATIO) continue
                                    val elapsed = change.uptimeMillis - down.uptimeMillis
                                    // A long press starts a text selection: its drag belongs to the page.
                                    if (elapsed > LONG_PRESS_MS) break
                                    if (latestWaitForVerdict) {
                                        val blocked = swipeState.pageBlocked
                                        if (blocked == true) break
                                        if (blocked == null && elapsed < VERDICT_WAIT_MS) continue
                                    }
                                    dragging = true
                                }
                                change.consume()
                                val allowed = if (dx < 0) latestNext != null else latestPrevious != null
                                scope.launch { offset.snapTo(if (allowed) dx else dx * RESIST) }
                            }
                        }
                    }
                },
        ) {
            val slots = window.slots
            if (slots.isEmpty()) {
                emptyContent()
            } else {
                // On the exact frame that window.current becomes settledTargetId, treat offset as 0f
                // immediately before LaunchedEffect snaps Animatable back to 0f.
                val effectiveOffset = if (settledTargetId != null && currentId == settledTargetId) 0f else offset.value
                for (slot in slots) {
                    val relativeIndex = when {
                        slot.articleId == window.previous?.articleId -> -1
                        slot.articleId == window.next?.articleId -> 1
                        else -> 0
                    }
                    key(slot.articleId) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (slot.isCurrent) 1f else 0f)
                                .graphicsLayer {
                                    translationX = effectiveOffset + relativeIndex * width
                                },
                        ) {
                            pageContent(slot)
                        }
                    }
                }
            }
        }
    }
}

private const val EDGE_DP = 24
private const val FLICK_MIN_DP = 40
private const val FLICK_VELOCITY_DP = 800
private const val GO_FRACTION = 0.22f
private const val LOCK_RATIO = 1.2f
private const val RESIST = 0.25f
private const val SLIDE_MS = 220
private const val BACK_MS = 180
private const val LONG_PRESS_MS = 400L
private const val VERDICT_WAIT_MS = 150L
private const val HANDOFF_TIMEOUT_MS = 1_500L

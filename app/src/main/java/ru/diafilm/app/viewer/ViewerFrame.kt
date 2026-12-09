package ru.diafilm.app.viewer

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import ru.diafilm.app.catalog.FilmFrame
import ru.diafilm.app.ui.LocalStrings
import kotlin.math.abs

/**
 * Frame image with navigation gestures.
 *
 * - Long press (2 seconds, finger held still) toggles controls in both UI modes.
 *   The toggle is handled by the viewer root so it works over the whole screen,
 *   including when controls are visible.
 * - Vertical swipe: up = next frame, down = previous frame (both UI modes).
 * - Horizontal swipe: previous/next (direction configurable, both UI modes).
 * - Tap in hidden mode: top third or left 20% = previous, otherwise next.
 * - Swipe down from top edge in hidden mode also reveals controls.
 * - Mouse wheel / keyboard arrows work for navigation.
 */
@Composable
fun ViewerFrame(
    frame: FilmFrame,
    displayMode: DisplayMode,
    controlsHidden: Boolean,
    invertSwipe: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleControls: () -> Unit,
    onShowControls: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale = when (displayMode) {
        DisplayMode.FIT_4_3 -> ContentScale.Fit
        DisplayMode.FILL_HEIGHT -> ContentScale.FillHeight
        DisplayMode.STRETCH -> ContentScale.FillBounds
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(controlsHidden) { runCatching { focusRequester.requestFocus() } }

    val latestControlsHidden = rememberUpdatedState(controlsHidden)
    val latestInvertSwipe = rememberUpdatedState(invertSwipe)
    val latestOnPrevious = rememberUpdatedState(onPrevious)
    val latestOnNext = rememberUpdatedState(onNext)
    val latestOnToggleControls = rememberUpdatedState(onToggleControls)
    val latestOnShowControls = rememberUpdatedState(onShowControls)

    Box(
        modifier = modifier.fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionUp -> { onPrevious(); true }
                    Key.DirectionRight, Key.DirectionDown, Key.Spacebar -> { onNext(); true }
                    Key.Escape -> { onToggleControls(); true }
                    else -> false
                }
            }
            // Mouse wheel
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val dy = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            if (dy > 0f) latestOnNext.value() else if (dy < 0f) latestOnPrevious.value()
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            }
            // Tap/swipe for touch. A 2-second hold is handled by the viewer
            // root, so here we only distinguish taps from swipes and suppress
            // navigation after a long hold.
            .pointerInput(Unit) {
                val touchSlop = 35f
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downPos = down.position
                    var lastPos = downPos
                    var movedTooFar = false
                    var releasedUptime = down.uptimeMillis

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: break
                        lastPos = change.position
                        val moved = abs(change.position.x - downPos.x) + abs(change.position.y - downPos.y)
                        if (moved > touchSlop) movedTooFar = true
                        change.consume()
                        if (!change.pressed) {
                            releasedUptime = change.uptimeMillis
                            break
                        }
                    }

                    val heldMs = releasedUptime - down.uptimeMillis
                    // A 2-second hold was already handled by the viewer root
                    // (toggle controls). Do not also navigate on its release.
                    if (heldMs >= 2000L) return@awaitEachGesture

                    if (!movedTooFar) {
                        // Quick tap: navigate only in hidden mode.
                        if (latestControlsHidden.value) {
                            val inTopThird = downPos.y < size.height / 3f
                            val inLeftEdge = downPos.x < size.width * 0.2f
                            if (inTopThird || inLeftEdge) latestOnPrevious.value() else latestOnNext.value()
                        }
                        return@awaitEachGesture
                    }

                    val dx = lastPos.x - downPos.x
                    val dy = lastPos.y - downPos.y
                    val absDx = abs(dx)
                    val absDy = abs(dy)
                    if (absDx > 60f && absDx > absDy * 1.2f) {
                        val goNext = if (latestInvertSwipe.value) dx > 0f else dx < 0f
                        if (goNext) latestOnNext.value() else latestOnPrevious.value()
                    } else if (absDy > 60f && absDy > absDx * 1.2f) {
                        // Swipe down starting at the top edge reveals the UI;
                        // elsewhere up = next frame, down = previous frame.
                        val fromTopEdge = downPos.y < size.height * 0.12f
                        if (dy > 0f && fromTopEdge && latestControlsHidden.value) {
                            latestOnShowControls.value()
                        } else if (dy < 0f) {
                            latestOnNext.value()
                        } else {
                            latestOnPrevious.value()
                        }
                    }
                }
            }
    ) {
        AsyncImage(
            model = frame.imageUrl,
            contentDescription = LocalStrings.current.frameDescription(frame.index),
            contentScale = scale,
            modifier = Modifier.fillMaxSize()
        )
    }
}

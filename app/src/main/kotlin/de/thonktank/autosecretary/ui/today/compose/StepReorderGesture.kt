package de.thonktank.autosecretary.ui.today.compose

import android.graphics.Rect as AndroidRect
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.presentation.today.TodayFeatureState
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** A gesture emits existing Today actions; it never owns a persisted order. */
@Stable
internal class StepReorderGesture(
    private val view: View,
    private val scroller: EdgeAutoScroller?,
) {
    private var actions: TodayActionSink = TodayActionSink { }
    private var order: List<String> = emptyList()
    private var phase = TodayFeatureState.Reorder.Phase.IDLE
    private val bounds = mutableStateMapOf<String, Rect>()
    private var emittedPreview: List<String> = emptyList()
    var movingId: String? by mutableStateOf(null)
        private set
    private var pointerY by mutableFloatStateOf(0f)
    private var grabbedAt by mutableFloatStateOf(0f)
    private val refreshPreview = Runnable { preview() }

    fun bind(ids: List<String>, reorder: TodayFeatureState.Reorder, sink: TodayActionSink) {
        actions = sink
        order = ids
        phase = reorder.phase
        bounds.keys.retainAll(ids.toSet())
        if (movingId != null && !ids.contains(movingId)) cancel()
    }

    fun position(id: String, value: Rect) {
        if (bounds[id] != value) {
            bounds[id] = value
            if (movingId != null) {
                view.removeCallbacks(refreshPreview)
                view.post(refreshPreview)
            }
        }
    }

    fun begin(id: String, windowY: Float) {
        if (order.size < 2 || phase != TodayFeatureState.Reorder.Phase.IDLE || movingId != null) return
        val rectangle = bounds[id] ?: return
        grabbedAt = windowY - rectangle.top
        pointerY = windowY
        emittedPreview = order
        movingId = id
        // Once the long press owns the drag, the surrounding native ScrollView
        // must not intercept the subsequent vertical pointer movement.
        view.parent?.requestDisallowInterceptTouchEvent(true)
        actions.emit(TodayAction.beginReorder(id, order))
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    fun drag(windowY: Float) {
        if (movingId == null) return
        // The dragged row is re-laid out after every preview. Local deltas can include that
        // movement; keep the pointer in the same window space as the row bounds instead.
        pointerY = windowY
        preview()
        val visible = AndroidRect()
        if (view.getGlobalVisibleRect(visible)) {
            val screen = IntArray(2)
            val window = IntArray(2)
            view.getLocationOnScreen(screen)
            view.getLocationInWindow(window)
            val visibleTopInWindow = visible.top - screen[1] + window[1]
            scroller?.update(pointerY - visibleTopInWindow, visible.height())
        }
    }

    private fun preview() {
        val id = movingId ?: return
        // Wait for the authoritative preview to be laid out before choosing its next boundary.
        // Crossing the moving row's own midpoint would otherwise repeatedly swap it back and
        // forth after a layout change, even while the pointer is stationary.
        val current = order
        if (current != emittedPreview) return
        val index = current.indexOf(id)
        val moving = bounds[id] ?: return
        if (index < 0) return
        val center = pointerY - grabbedAt + moving.height / 2f
        var target = index
        while (target < current.lastIndex) {
            val nextCenter = bounds[current[target + 1]]?.center?.y ?: break
            if (center <= nextCenter) break
            target++
        }
        while (target > 0) {
            val previousCenter = bounds[current[target - 1]]?.center?.y ?: break
            if (center >= previousCenter) break
            target--
        }
        val next = moved(current, id, target)
        if (next != emittedPreview) {
            emittedPreview = next
            actions.emit(TodayAction.previewReorder(id, next))
        }
    }

    fun lift(id: String): Float = if (movingId == id)
        pointerY - grabbedAt - (bounds[id]?.top ?: pointerY) else 0f

    fun drop() {
        val id = movingId ?: return
        val finalOrder = emittedPreview
        movingId = null
        view.parent?.requestDisallowInterceptTouchEvent(false)
        scroller?.stop()
        view.removeCallbacks(refreshPreview)
        val index = finalOrder.indexOf(id)
        actions.emit(TodayAction.dropReorder(id, finalOrder.getOrNull(index + 1)))
    }

    fun cancel() {
        val id = movingId
        movingId = null
        scroller?.stop()
        view.removeCallbacks(refreshPreview)
        if (id != null) {
            view.parent?.requestDisallowInterceptTouchEvent(false)
            actions.emit(TodayAction.cancelReorder(id))
        }
    }

    fun accessibleMove(id: String, target: Int): Boolean {
        if (phase != TodayFeatureState.Reorder.Phase.IDLE || movingId != null || id !in order
            || target !in order.indices) return false
        val next = moved(order, id, target)
        if (next == order) return false
        actions.emit(TodayAction.beginReorder(id, order))
        actions.emit(TodayAction.previewReorder(id, next))
        actions.emit(TodayAction.dropReorder(id, next.getOrNull(next.indexOf(id) + 1)))
        view.announceForAccessibility(view.context.getString(R.string.a11y_today_step_moved))
        return true
    }

    private fun moved(source: List<String>, id: String, target: Int): List<String> =
        source.toMutableList().apply {
            if (!remove(id)) return source
            add(target.coerceIn(0, size), id)
        }
}

@Composable
internal fun rememberStepReorderGesture(
    itemId: String,
    ids: List<String>,
    reorder: TodayFeatureState.Reorder,
    actions: TodayActionSink,
    scrollHost: EdgeAutoScroller.ScrollHost?,
): StepReorderGesture {
    val view = LocalView.current
    val density = LocalDensity.current.density
    val state = remember(itemId, view, scrollHost) {
        StepReorderGesture(view, scrollHost?.let {
            EdgeAutoScroller(it, { SystemClock.uptimeMillis() }, (56 * density).toInt(), 360 * density)
        })
    }
    SideEffect { state.bind(ids, reorder, actions) }
    DisposableEffect(state) { onDispose { state.cancel() } }
    return state
}

internal fun Modifier.stepReorder(
    identity: String,
    state: StepReorderGesture,
): Modifier = this
    .onGloballyPositioned {
        // Keep the full row geometry when the surrounding native ScrollView clips it.
        val top = it.localToWindow(Offset.Zero)
        state.position(identity, Rect(top.x, top.y, top.x + it.size.width, top.y + it.size.height))
    }
    .zIndex(if (state.movingId == identity) 1f else 0f)

/** Text is a drag handle; holding an interactive repetition/timer/menu control remains its own gesture. */
@Composable
internal fun Modifier.stepReorderHandle(identity: String, state: StepReorderGesture): Modifier {
    var coordinates by remember(identity) { mutableStateOf<LayoutCoordinates?>(null) }
    return this.onGloballyPositioned { coordinates = it }.pointerInput(identity, state) {
        detectDragGesturesAfterLongPress(
            onDragStart = { point -> coordinates?.takeIf { it.isAttached }?.let {
                state.begin(identity, it.localToWindow(point).y)
            } },
            onDrag = { change, _ ->
                if (state.movingId == identity) {
                    val position = coordinates?.takeIf { it.isAttached }?.localToWindow(change.position)
                    if (position == null) state.cancel()
                    else {
                        change.consume()
                        state.drag(position.y)
                    }
                }
            },
            onDragEnd = { state.drop() },
            onDragCancel = { state.cancel() },
        )
    }
}

internal data class PrototypeSwipeAction(val label: String, val perform: () -> Unit)

/** The header locks horizontal gestures; the complete sheet follows it, as in SwipeHeader. */
@Composable
internal fun PrototypeSwipeSurface(
    identity: String,
    palette: DayPalette,
    right: PrototypeSwipeAction?,
    left: PrototypeSwipeAction?,
    modifier: Modifier = Modifier,
    liftedBy: Float = 0f,
    reordering: Boolean = false,
    removalAnimations: PrototypeRemovalAnimations? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val currentRight by rememberUpdatedState(right)
    val currentLeft by rememberUpdatedState(left)
    val currentReordering by rememberUpdatedState(reordering)
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    var offset by remember(identity, removalAnimations) { mutableFloatStateOf(0f) }
    var width by remember(identity) { mutableFloatStateOf(1f) }
    var settling by remember(identity, removalAnimations) { mutableStateOf<Job?>(null) }
    var headerCoordinates by remember(identity) { mutableStateOf<LayoutCoordinates?>(null) }
    val removal = removalAnimations?.let { rememberPrototypeRemovalEntry(it, identity) }
    val threshold = min(96 * density, width * .32f)
    val settle: (Boolean) -> Unit = { accepted ->
        settling?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) offset = 0f
        else settling = scope.launch {
            if (accepted) delay(90)
            animate(offset, 0f, animationSpec = tween(170)) { value, _ -> offset = value }
        }
    }
    Box(modifier.onSizeChanged { width = it.width.toFloat() }
        .onGloballyPositioned { removal?.position(it) }) {
        val reveal = if (offset >= 0) currentRight else currentLeft
        if (offset != 0f && reveal != null) {
            val armed = abs(offset) >= threshold
            Box(Modifier.matchParentSize().drawWithContent {
                clipRect(left = if (offset > 0) 0f else size.width + offset,
                    right = if (offset > 0) offset else size.width) { this@drawWithContent.drawContent() }
            }.background(Color(if (armed) palette.accent else palette.leaf2)),
                contentAlignment = if (offset > 0) Alignment.CenterStart else Alignment.CenterEnd) {
                BasicText((if (offset > 0) "✓ " else "↶ ") + reveal.label,
                    Modifier.padding(horizontal = 8.dp),
                    style = TextStyle(color = Color(if (armed) palette.accentText else palette.ink2),
                        fontSize = 16.sp, fontWeight = if (armed) FontWeight.Bold else FontWeight.Normal))
            }
        }
        Box(Modifier.graphicsLayer {
            translationX = offset
            translationY = liftedBy + (removal?.placementY ?: 0f)
            shadowElevation = if (reordering) 6 * density else 0f
            removal?.swipeX = offset
            removal?.liftY = liftedBy
        }.then(if (removal == null) Modifier else Modifier.recordForRemoval(removal))) {
            val headerGesture = Modifier.onGloballyPositioned { headerCoordinates = it }.pointerInput(identity, removal) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val origin = headerCoordinates?.localToWindow(down.position) ?: down.position
                    removal?.newGesture()
                    settling?.cancel()
                    offset = 0f
                    var dragging = false
                    var accepted = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            // Compose represents ACTION_CANCEL as an already-consumed release.
                            // Check even after the swipe has locked, before consuming it ourselves.
                            if (change.isConsumed) break
                            if (event.changes.count { it.pressed } > 1 || currentReordering) break
                            val point = headerCoordinates?.localToWindow(change.position) ?: change.position
                            val dx = point.x - origin.x
                            val dy = abs(point.y - origin.y)
                            if (!dragging) {
                                if (dy > viewConfiguration.touchSlop && dy >= abs(dx)) break
                                if (abs(dx) > viewConfiguration.touchSlop && abs(dx) > 1.4f * dy) {
                                    if (change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                                    dragging = true
                                }
                            }
                            if (dragging) {
                                change.consume()
                                val action = if (dx >= 0) currentRight else currentLeft
                                offset = if (action == null) 0f else sign(dx) * min(abs(dx), width)
                                if (!change.pressed) {
                                    if (action != null && abs(dx) >= min(96 * density, width * .32f)) {
                                        accepted = true
                                        removal?.acceptedSwipe(if (dx > 0) 1 else -1)
                                        action.perform()
                                    }
                                    break
                                }
                            } else if (!change.pressed) break
                        }
                    } finally { settle(accepted) }
                }
            }
            content(headerGesture)
        }
    }
}

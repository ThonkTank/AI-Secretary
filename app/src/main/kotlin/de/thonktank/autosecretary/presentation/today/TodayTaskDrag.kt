package de.thonktank.autosecretary.presentation.today

import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import kotlin.math.abs

/** Viewport-only gesture state; TaskListDrop owns every ordering and writing decision. */
@Stable
internal class TodayTaskDrag(
    private val view: View,
    private val list: LazyListState,
    private val density: Float,
) {
    private class Handle(val coordinates: LayoutCoordinates, val stationary: () -> Unit)
    private val handles = mutableMapOf<String, Handle>()
    private var order: TaskListDrop.Order? = null
    private var today: TodayActionSink? = null
    private var catalog: TaskManagementActionSink? = null
    private var viewport: LayoutCoordinates? = null
    private var source by mutableStateOf<String?>(null)
    private var target by mutableStateOf<String?>(null)
    private var after by mutableStateOf(false)
    private var pointerY by mutableFloatStateOf(0f)
    private var moved = false
    private var downY = 0f
    private var originalOffset = 0
    private var liftedHeight = 0
    private var stationary: (() -> Unit)? = null
    var pending by mutableStateOf<TaskListDrop.Pending?>(null)
        private set

    private val edge = EdgeAutoScroller(object : EdgeAutoScroller.ScrollHost {
        override fun scrollBy(dy: Int) {
            list.dispatchRawDelta(dy.toFloat())
            refreshTarget()
        }
        override fun postOnAnimation(frame: Runnable) { view.postOnAnimation(frame) }
        override fun removeCallbacks(frame: Runnable) { view.removeCallbacks(frame) }
    }, { SystemClock.uptimeMillis() }, (48 * density).toInt().coerceAtLeast(1), 520 * density)

    fun bind(value: TaskListDrop.Order, today: TodayActionSink, catalog: TaskManagementActionSink) {
        order = value
        this.today = today
        this.catalog = catalog
        if (pending != null && !value.pendingStillApplies(pending)) pending = null
        val key = source ?: return
        val anchor = target
        if (!value.eligible(key) || anchor != null && !value.allows(key, anchor)) cancel()
    }

    fun reject() { pending = null }

    fun viewport(value: LayoutCoordinates) { viewport = value }

    fun register(key: String, coordinates: LayoutCoordinates, hold: () -> Unit) {
        handles[key] = Handle(coordinates, hold)
    }

    fun unregister(key: String) { handles.remove(key) }

    fun sourceAt(local: Offset): String? {
        val root = viewport?.takeIf { it.isAttached }?.localToRoot(local) ?: return null
        val current = order ?: return null
        if (pending != null || source != null) return null
        return handles.entries.firstOrNull { (key, handle) ->
            current.eligible(key) && handle.coordinates.isAttached &&
                handle.coordinates.boundsInRoot().contains(root)
        }?.key
    }

    fun begin(key: String, y: Float): Boolean {
        val current = order ?: return false
        if (pending != null || !current.eligible(key)) return false
        val handle = handles[key] ?: return false
        val info = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return false
        val group = current.group(key) ?: return false
        source = key
        stationary = handle.stationary
        downY = y
        pointerY = y
        originalOffset = info.offset
        // Controls occupy the first LazyColumn item. All projected rows keep their original keys.
        liftedHeight = list.layoutInfo.visibleItemsInfo
            .filter { it.index - 1 in group.first()..group.last() }.sumOf { it.size }
        moved = false
        target = null
        view.parent?.requestDisallowInterceptTouchEvent(true)
        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        return true
    }

    fun move(y: Float, slop: Float) {
        if (source == null) return
        pointerY = y
        moved = moved || abs(y - downY) > slop
        refreshTarget()
        val height = viewport?.takeIf { it.isAttached }?.size?.height ?: return
        if (moved) edge.update(y, height)
    }

    private fun refreshTarget() {
        val key = source ?: return
        val current = order ?: return
        val layout = list.layoutInfo
        target = null
        if (!moved || pointerY < layout.viewportStartOffset || pointerY >= layout.viewportEndOffset) return
        val hit = layout.visibleItemsInfo.firstOrNull {
            pointerY >= it.offset && pointerY < it.offset + it.size
        } ?: return
        val anchor = hit.key as? String ?: return
        if (!current.allows(key, anchor)) return
        val group = current.group(anchor) ?: return
        val members = layout.visibleItemsInfo.filter { it.index - 1 in group.first()..group.last() }
        val first = members.firstOrNull() ?: return
        val last = members.last()
        after = when {
            first.index - 1 > group.first() && last.index - 1 == group.last() -> true
            last.index - 1 < group.last() && first.index - 1 == group.first() -> false
            else -> pointerY >= (first.offset + last.offset + last.size) / 2f
        }
        target = anchor
    }

    fun lifting(key: String): Boolean {
        val current = order ?: return false
        val moving = source ?: return false
        val group = current.group(moving) ?: return false
        return current.group(key) === group
    }

    fun translation(key: String, index: Int): Float {
        val current = order ?: return 0f
        val moving = source ?: return 0f
        val from = current.group(moving) ?: return 0f
        if (lifting(key)) {
            val currentOffset = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == moving }?.offset
                ?: originalOffset
            return pointerY - downY + originalOffset - currentOffset
        }
        val to = current.group(target) ?: return 0f
        val insertion = if (after) to.last() + 1 else to.first()
        return when {
            index >= insertion && index < from.first() -> liftedHeight.toFloat()
            index > from.last() && index < insertion -> -liftedHeight.toFloat()
            else -> 0f
        }
    }

    fun drop() {
        val key = source ?: return
        val current = order ?: run { cancel(); return }
        val candidate = if (moved) current.drop(key, target, after) else null
        val hold = if (moved) null else stationary
        cancel()
        if (candidate != null) {
            pending = candidate
            current.commit(candidate, requireNotNull(today), requireNotNull(catalog))
        } else hold?.invoke()
    }

    fun cancel() {
        if (source != null) view.parent?.requestDisallowInterceptTouchEvent(false)
        source = null
        target = null
        stationary = null
        edge.stop()
    }
}

/** The list, rather than a disposable row, retains the held pointer during edge scrolling. */
internal fun Modifier.taskDragContainer(drag: TodayTaskDrag): Modifier = this
    .onGloballyPositioned { drag.viewport(it) }
    .pointerInput(drag) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val key = drag.sourceAt(down.position) ?: return@awaitEachGesture
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (!drag.begin(key, held.position.y)) return@awaitEachGesture
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == held.id } ?: break
                    if (change.isConsumed || event.changes.any { it.id != held.id && it.pressed }) break
                    change.consume()
                    drag.move(change.position.y, viewConfiguration.touchSlop)
                    if (!change.pressed) {
                        drag.drop()
                        break
                    }
                }
            } finally { drag.cancel() }
        }
    }

@Composable
internal fun Modifier.taskDragHandle(key: String, drag: TodayTaskDrag,
                                    stationary: () -> Unit = {}): Modifier {
    val current by rememberUpdatedState(stationary)
    DisposableEffect(key, drag) { onDispose { drag.unregister(key) } }
    return this.onGloballyPositioned { drag.register(key, it) { current() } }
}

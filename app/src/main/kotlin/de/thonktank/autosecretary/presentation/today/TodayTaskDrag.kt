package de.thonktank.autosecretary.presentation.today

import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import de.thonktank.autosecretary.PresentationTrace
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.compose.freezeCardFrame
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Bounds of only the active group, in the unshifted LazyColumn coordinates. */
internal data class TaskDragGroupBounds(val top: Int, val bottom: Int) {
    val height: Int get() = bottom - top
    fun after(pointerY: Float): Boolean = pointerY >= (top + bottom) / 2f
}

internal fun taskDragGroupBounds(
    group: IntRange, visible: IntRange, top: Int, bottom: Int,
    heightAt: (Int) -> Int,
): TaskDragGroupBounds = TaskDragGroupBounds(
    top - (group.first until visible.first).sumOf(heightAt),
    bottom + (visible.last + 1..group.last).sumOf(heightAt),
)

/** No additional order state: compare the two authoritative snapshots only during a hold. */
internal fun sameTaskDragRows(previous: TaskListDrop.Order, current: TaskListDrop.Order): Boolean {
    val before = previous.ordered(null)
    val after = current.ordered(null)
    return before.size == after.size && before.indices.all {
        TaskListDrop.rowKey(before[it]) == TaskListDrop.rowKey(after[it])
    }
}

/** Viewport-only gesture state; TaskListDrop owns every ordering and writing decision. */
@Stable
internal class TodayTaskDrag(
    private val view: View,
    private val list: LazyListState,
    private val density: Float,
    private val graphics: GraphicsContext,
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
    private var liftedHeight by mutableIntStateOf(0)
    // Match the native viewport's fallback for a not-yet-measured row. Measurements
    // are retained only for the two active groups and only until this gesture ends.
    private val estimatedHeight = (80 * density).roundToInt().coerceAtLeast(1)
    private val sourceHeights = mutableMapOf<String, Int>()
    private val targetHeights = mutableMapOf<String, Int>()
    private var targetGroupKey: String? = null
    private var stationary: (() -> Unit)? = null
    private data class Lift(val image: ImageBitmap, val origin: Offset)
    private var lift by mutableStateOf<Lift?>(null)
    private var captureAttempted = false
    private var tracedWindow = emptyList<String>()
    private var tracedDetachedLift = false
    var pending by mutableStateOf<TaskListDrop.Pending?>(null)
        private set

    private val edge = EdgeAutoScroller(object : EdgeAutoScroller.ScrollHost {
        override fun scrollBy(dy: Int) {
            val consumed = list.dispatchRawDelta(dy.toFloat())
            refreshTarget()
            if (PresentationTrace.enabled()) {
                val window = visibleKeys()
                if (window != tracedWindow) {
                    trace("edge-window", "consumed=$consumed first=${window.firstOrNull()} last=${window.lastOrNull()}")
                    window.filterNot { it in tracedWindow }.forEach { trace("edge-visible", it) }
                    tracedWindow = window
                }
            }
        }
        override fun postOnAnimation(frame: Runnable) { view.postOnAnimation(frame) }
        override fun removeCallbacks(frame: Runnable) { view.removeCallbacks(frame) }
    }, { SystemClock.uptimeMillis() }, (48 * density).toInt().coerceAtLeast(1), 520 * density)

    fun bind(value: TaskListDrop.Order, today: TodayActionSink, catalog: TaskManagementActionSink) {
        val previous = order
        order = value
        this.today = today
        this.catalog = catalog
        if (pending != null && !value.pendingStillApplies(pending)) pending = null
        val key = source ?: return
        val anchor = target
        // A structural read changes the meaning of the held layout indices. Do not
        // commit a gesture against a different row order, even if both IDs survive.
        if (previous != null && previous !== value && !sameTaskDragRows(previous, value) ||
            !value.eligible(key) || anchor != null && !value.allows(key, anchor)) cancel()
    }

    fun reject() { pending = null }

    fun hasActivePlacement(): Boolean = source != null || pending != null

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
        sourceHeights.clear()
        targetHeights.clear()
        targetGroupKey = null
        liftedHeight = groupBounds(current, group, list.layoutInfo.visibleItemsInfo, sourceHeights)
            ?.height ?: return false
        source = key
        stationary = handle.stationary
        downY = y
        pointerY = y
        originalOffset = info.offset
        moved = false
        target = null
        captureAttempted = false
        tracedDetachedLift = false
        tracedWindow = emptyList()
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
        val from = current.group(key) ?: return
        groupBounds(current, from, layout.visibleItemsInfo, sourceHeights)?.let {
            liftedHeight = it.height
        }
        target = null
        if (!moved || pointerY < layout.viewportStartOffset || pointerY >= layout.viewportEndOffset) return
        val hit = layout.visibleItemsInfo.firstOrNull {
            pointerY >= it.offset && pointerY < it.offset + it.size
        } ?: return
        val anchor = hit.key as? String ?: return
        if (!current.allows(key, anchor)) return
        val group = current.group(anchor) ?: return
        val groupKey = TaskListDrop.rowKey(current.ordered(null)[group.first()])
        if (groupKey != targetGroupKey) {
            targetHeights.clear()
            targetGroupKey = groupKey
        }
        val bounds = groupBounds(current, group, layout.visibleItemsInfo, targetHeights) ?: return
        after = bounds.after(pointerY)
        target = anchor
    }

    private fun groupBounds(
        current: TaskListDrop.Order, group: TaskListDrop.Group,
        items: List<LazyListItemInfo>, measured: MutableMap<String, Int>,
    ): TaskDragGroupBounds? {
        // Controls occupy the first LazyColumn item; the order uses projected row indices.
        val range = group.first() + 1..group.last() + 1
        val members = items.filter { it.index in range }
        val rows = current.ordered(null)
        // Lazy layout may still describe the previous projection after a read.
        // Never use a neighbour's height or offset as a group member's geometry.
        if (members.any { it.key != TaskListDrop.rowKey(rows[it.index - 1]) }) return null
        val first = members.firstOrNull() ?: return null
        val last = members.last()
        members.forEach { item ->
            (item.key as? String)?.let { measured[it] = item.size }
        }
        return taskDragGroupBounds(range, first.index..last.index, first.offset,
            last.offset + last.size) { index ->
            measured[TaskListDrop.rowKey(rows[index - 1])] ?: estimatedHeight
        }
    }

    fun lifting(key: String): Boolean {
        val current = order ?: return false
        val moving = source ?: return false
        val group = current.group(moving) ?: return false
        return current.group(key) === group
    }

    fun liveLift(key: String): Boolean = lifting(key) && lift == null

    private fun visibleKeys(): List<String> {
        val layout = list.layoutInfo
        return layout.visibleItemsInfo.filter {
            it.offset < layout.viewportEndOffset && it.offset + it.size > layout.viewportStartOffset
        }.mapNotNull { it.key as? String }
    }

    private fun trace(kind: String, detail: String) {
        if (PresentationTrace.enabled()) PresentationTrace.emit("compose-task-drag", kind, detail)
    }

    /** Freeze just the held card, not the whole list or a second composition of it. */
    fun drawRow(key: String, coordinates: LayoutCoordinates?, scope: ContentDrawScope) = with(scope) {
        if (!lifting(key)) {
            drawContent()
            return@with
        }
        val host = viewport?.takeIf { it.isAttached }
        if (source == key && lift == null && !captureAttempted &&
            host != null && coordinates != null && coordinates.isAttached) {
            val x = host.localPositionOf(coordinates, Offset.Zero).x
            val crop = Rect(
                floor((-x).coerceAtLeast(0f)),
                floor((-originalOffset.toFloat()).coerceAtLeast(0f)),
                ceil((host.size.width - x).coerceAtMost(size.width)),
                ceil((host.size.height - originalOffset.toFloat()).coerceAtMost(size.height)),
            )
            if (!crop.isEmpty) {
                captureAttempted = true
                val layer = graphics.createGraphicsLayer()
                try {
                    layer.record(IntSize(size.width.roundToInt(), size.height.roundToInt())) {
                        scope.drawContent()
                    }
                    val image = freezeCardFrame(layer, this, layoutDirection, size, crop).asImageBitmap()
                    lift = Lift(image, Offset(x + crop.left, originalOffset + crop.top))
                } catch (failure: RuntimeException) {
                    Log.e("TodayTaskDrag", "Could not freeze held card", failure)
                    trace("capture-failed", key)
                } finally {
                    graphics.releaseGraphicsLayer(layer)
                }
            }
        }
        // While frozen, leave the original lazy item in layout, but draw the pixels only once.
        if (lift == null) drawContent()
    }

    /** Draw in the viewport, independently of whether the source lazy item is still composed. */
    fun drawLift(scope: DrawScope) = with(scope) {
        val image = lift ?: return@with
        val top = image.origin + Offset(0f, pointerY - downY)
        clipRect { drawImage(image.image, topLeft = top) }
        val key = source
        if (PresentationTrace.enabled() && !tracedDetachedLift && key != null &&
            key !in visibleKeys() && top.y < size.height && top.y + image.image.height > 0f) {
            tracedDetachedLift = true
            trace("lift-outside-source-window", key)
        }
    }

    fun translation(key: String, index: Int): Float {
        val current = order ?: return 0f
        val moving = source ?: return 0f
        val from = current.group(moving) ?: return 0f
        if (lifting(key)) {
            if (lift != null) return 0f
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
        if (moved) refreshTarget()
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
        lift = null
        captureAttempted = false
        tracedWindow = emptyList()
        tracedDetachedLift = false
        sourceHeights.clear()
        targetHeights.clear()
        targetGroupKey = null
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

/** The row records a single frame on demand; the viewport owns the lifted pixels. */
@Composable
internal fun Modifier.taskDragRow(key: String, drag: TodayTaskDrag): Modifier {
    val coordinates = remember(key, drag) { arrayOfNulls<LayoutCoordinates>(1) }
    return this.onGloballyPositioned { coordinates[0] = it }
        .drawWithContent { drag.drawRow(key, coordinates[0], this) }
}

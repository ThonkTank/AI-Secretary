package de.thonktank.autosecretary.ui.today.compose

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect as AndroidRect
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.OneShotPreDrawListener
import androidx.core.view.doOnPreDraw
import de.thonktank.autosecretary.PresentationTrace
import de.thonktank.autosecretary.cardPrototypeTrace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Offsets in one LazyColumn layout, never in the individual card's parent.
 * Only visible items are sampled. A different surviving anchor or a reordered
 * intersection is not a removal-only reflow. */
internal data class PrototypeListPlacement(
    val anchor: Pair<String, Int>,
    val offsets: Map<String, Int>,
) {
    fun shiftsTo(after: PrototypeListPlacement, removed: Set<String>): Map<String, Int> {
        if (removed.none { it in offsets } || removed.any { it in after.offsets }) return emptyMap()
        if (anchor.first == after.anchor.first && anchor.second != after.anchor.second ||
            anchor.first != after.anchor.first && anchor.first !in removed) return emptyMap()
        val common = offsets.keys.intersect(after.offsets.keys)
        if (offsets.keys.filter { it in common } != after.offsets.keys.filter { it in common })
            return emptyMap()
        return common.associateWith { offsets.getValue(it) - after.offsets.getValue(it) }
            .filterValues { it != 0 }
    }
}

/**
 * Freezes a visible frame while an accepted swipe's AndroidViews are still attached. Only a
 * subsequent authoritative removal starts its exit. The overlay has no input/accessibility tree.
 */
@Stable
internal class PrototypeRemovalAnimations(
    private val view: View,
    private val graphics: GraphicsContext,
    private val density: Density,
    private val direction: LayoutDirection,
    private val scope: CoroutineScope,
    private val listPlacement: (() -> PrototypeListPlacement?)? = null,
) {
    private val entries = linkedSetOf<Entry>()
    private var present: Set<String> = emptySet()
    private var disposed = false
    private var placementCleanup: OneShotPreDrawListener? = null
    private data class ListShift(val before: PrototypeListPlacement, val removed: Set<String>)
    private var listShift: ListShift? = null
    private val cleanup = Runnable { reconcile(present) }

    @Stable
    inner class Entry internal constructor(val identity: String, val layer: GraphicsLayer) {
        var placementY by mutableFloatStateOf(0f)
            private set
        var swipeX = 0f
        var liftY = 0f
        var recorded = false
        private var windowBounds: Rect? = null
        private var parentY: Float? = null
        private var releasedAt = 0L
        private var releasedDirection = 0
        private var frozen: FrozenExit? = null
        internal var acceptedPlacement: PrototypeListPlacement? = null
            private set
        private val expire = Runnable { frozen = null; releasedDirection = 0; acceptedPlacement = null }
        private var placement: Job? = null
        internal var nextPosition = false
        internal var attached = true
        internal var released = false
        internal var exit: ExitDrawable? = null
        internal var animator: ValueAnimator? = null

        internal fun frozenBitmapForTest(): Bitmap? = frozen?.bitmap

        fun newGesture() {
            view.removeCallbacks(expire)
            frozen = null
            releasedDirection = 0
            acceptedPlacement = null
        }
        fun acceptedSwipe(direction: Int) {
            newGesture()
            releasedAt = SystemClock.uptimeMillis()
            releasedDirection = direction
            if (ValueAnimator.areAnimatorsEnabled()) acceptedPlacement = listPlacement?.invoke()
            if (ValueAnimator.areAnimatorsEnabled()) frozen = try {
                capture()
            } catch (failure: RuntimeException) {
                // A failed decorative capture must not discard the accepted Today operation.
                Log.e("CardPrototype", "Could not capture swipe exit", failure)
                trace("capture-failed", identity)
                null
            }
            view.postDelayed(expire, 2_000)
        }

        private fun viewportInWindow(): Rect? {
            val visibleOnScreen = AndroidRect()
            if (!view.getGlobalVisibleRect(visibleOnScreen)) return null
            val screen = IntArray(2)
            val window = IntArray(2)
            view.getLocationOnScreen(screen)
            view.getLocationInWindow(window)
            return Rect(
                (visibleOnScreen.left - screen[0] + window[0]).toFloat(),
                (visibleOnScreen.top - screen[1] + window[1]).toFloat(),
                (visibleOnScreen.right - screen[0] + window[0]).toFloat(),
                (visibleOnScreen.bottom - screen[1] + window[1]).toFloat(),
            )
        }

        private fun capture(): FrozenExit? {
            if (!recorded || !attached || !view.isAttachedToWindow) return null
            val full = windowBounds ?: return null
            val viewport = viewportInWindow() ?: return null
            // Capture the at-rest horizontal extent, so the existing 90ms settle delay can return
            // a rejected/non-removing swipe without clipping a later, acknowledged exit.
            val left = max(0, floor(viewport.left - full.left).toInt())
            val top = max(0, floor(viewport.top - full.top - placementY - liftY).toInt())
            val right = min(full.width.roundToInt(), ceil(viewport.right - full.left).toInt())
            val bottom = min(full.height.roundToInt(), ceil(viewport.bottom - full.top - placementY - liftY).toInt())
            if (right <= left || bottom <= top) return null
            val crop = Rect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
            return FrozenExit(freezeCardFrame(layer, density, direction, Size(full.width, full.height), crop), crop)
        }

        fun position(coordinates: LayoutCoordinates) {
            val top = coordinates.localToWindow(Offset.Zero)
            windowBounds = Rect(top.x, top.y, top.x + coordinates.size.width,
                top.y + coordinates.size.height)
            if (listPlacement != null) {
                // LazyItem parents are unrelated coordinate spaces.
                applyListShift()
                return
            }
            val next = coordinates.positionInParent().y
            val previous = parentY
            parentY = next
            if (nextPosition) {
                nextPosition = false
                if (previous != null) shiftBy(previous - next)
            }
        }

        internal fun shiftBy(delta: Float) {
            if (delta == 0f || !ValueAnimator.areAnimatorsEnabled()) return
            placement?.cancel()
            placementY += delta
            trace("shift", identity)
            placement = scope.launch {
                animate(placementY, 0f, animationSpec = tween(160)) { value, _ -> placementY = value }
            }
        }

        internal fun startExit(): Boolean {
            if (releasedDirection == 0 || SystemClock.uptimeMillis() - releasedAt >= 2_000
                || !ValueAnimator.areAnimatorsEnabled() || !view.isAttachedToWindow) return false
            val image = frozen ?: return false
            val full = windowBounds?.translate(Offset(swipeX, placementY + liftY)) ?: return false
            val viewport = viewportInWindow() ?: return false
            val imageBounds = image.localBounds.translate(full.topLeft)
            val visible = imageBounds.intersect(viewport)
            if (visible.isEmpty) return false
            val root = view.rootView
            val origin = IntArray(2)
            root.getLocationInWindow(origin)
            val rootOffset = Offset(-origin[0].toFloat(), -origin[1].toFloat())
            val drawable = ExitDrawable(image.bitmap, imageBounds.translate(rootOffset), visible.translate(rootOffset))
            exit = drawable
            view.removeCallbacks(expire)
            frozen = null
            acceptedPlacement = null
            root.overlay.add(drawable)
            val distance = if (releasedDirection < 0) -drawable.visible.right
                else root.width - drawable.visible.left
            trace("exit-start", identity)
            animator = ValueAnimator.ofFloat(0f, distance).apply {
                duration = 145
                addUpdateListener { drawable.move(it.animatedValue as Float) }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { release(this@Entry) }
                    override fun onAnimationCancel(animation: Animator) { release(this@Entry) }
                })
                start()
            }
            return true
        }

        internal fun disposeLayer() {
            view.removeCallbacks(expire)
            frozen = null
            acceptedPlacement = null
            placement?.cancel()
            placement = null
            graphics.releaseGraphicsLayer(layer)
        }
    }

    fun create(identity: String): Entry = Entry(identity, graphics.createGraphicsLayer()).also { entries.add(it) }

    fun detached(entry: Entry) {
        entry.attached = false
        if (disposed) { release(entry); return }
        // Disposal callbacks run before the next SideEffect publishes the authoritative keys.
        // Give that same commit a chance to distinguish a removed model from a hidden renderer.
        view.removeCallbacks(cleanup)
        view.post(cleanup)
    }

    fun reconcile(identities: Set<String>) {
        if (disposed) return
        val previous = present
        val removed = previous - identities
        val before = if (removed.isNotEmpty()) listPlacement?.invoke() else null
        present = identities
        val animated = linkedSetOf<String>()
        var acceptedFrame: PrototypeListPlacement? = null
        for (entry in entries.toList()) {
            if (entry.identity in present) {
                if (!entry.attached || entry.exit != null) release(entry)
            } else if (entry.exit == null) {
                val frame = entry.acceptedPlacement
                if (entry.startExit()) {
                    animated.add(entry.identity)
                    if (animated.size == 1) acceptedFrame = frame
                } else release(entry)
            }
        }
        if (previous != identities) listShift = null
        if (animated.isNotEmpty()) {
            if (listPlacement == null) {
                // Step entries still share one parent.
                entries.filter { it.attached && it.identity in present }.forEach { it.nextPosition = true }
            } else if (before != null && removed == animated && identities.all { it in previous }) {
                // If the new layout already exists, fall back to the accepted
                // frame; shiftsTo still checks its anchor and order.
                val old = if (animated.all { it in before.offsets }) before
                    else acceptedFrame?.takeIf { animated.all { key -> key in it.offsets } }
                if (old != null) listShift = ListShift(old, animated)
                applyListShift()
            }
            placementCleanup?.removeListener()
            placementCleanup = view.doOnPreDraw {
                applyListShift()
                listShift = null
                entries.forEach { it.nextPosition = false }
                placementCleanup = null
            }
        }
    }

    private fun applyListShift() {
        val pending = listShift ?: return
        val after = listPlacement?.invoke()
        if (after == null) {
            listShift = null
            return
        }
        if (pending.removed.any { it in after.offsets }) return
        listShift = null
        val shifts = pending.before.shiftsTo(after, pending.removed)
        entries.filter { it.attached && it.identity in present }.forEach { entry ->
            shifts[entry.identity]?.let { entry.shiftBy(it.toFloat()) }
        }
    }

    fun dispose() {
        disposed = true
        listShift = null
        view.removeCallbacks(cleanup)
        placementCleanup?.removeListener()
        placementCleanup = null
        entries.toList().forEach(::release)
    }

    private fun release(entry: Entry) {
        if (entry.released) return
        entry.released = true
        entries.remove(entry)
        entry.animator?.cancel()
        entry.animator = null
        entry.exit?.let {
            view.rootView.overlay.remove(it)
            trace("exit-end", entry.identity)
        }
        entry.exit = null
        entry.disposeLayer()
    }

    private fun trace(event: String, identity: String) {
        if (PresentationTrace.enabled()) PresentationTrace.emit("prototype-removal", event, identity)
    }
}

@Composable
internal fun rememberPrototypeRemovalAnimations(
    identity: Any,
    present: List<String>,
    listPlacement: (() -> PrototypeListPlacement?)? = null,
): PrototypeRemovalAnimations {
    val view = LocalView.current
    val graphics = LocalGraphicsContext.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val animations = remember(identity, view, graphics, density, direction) {
        PrototypeRemovalAnimations(view, graphics, density, direction, scope, listPlacement)
    }
    SideEffect { animations.reconcile(present.toSet()) }
    DisposableEffect(animations) { onDispose { animations.dispose() } }
    return animations
}

@Composable
internal fun rememberPrototypeRemovalEntry(owner: PrototypeRemovalAnimations, identity: String): PrototypeRemovalAnimations.Entry {
    val entry = remember(owner, identity) { owner.create(identity) }
    DisposableEffect(entry) { onDispose { owner.detached(entry) } }
    return entry
}

internal fun Modifier.recordForRemoval(entry: PrototypeRemovalAnimations.Entry): Modifier = drawWithContent {
    // Use DrawScope's extension: it restores the draw node when a software snapshot replays it.
    cardPrototypeTrace("card.removal.record") {
        entry.layer.record(IntSize(size.width.roundToInt(), size.height.roundToInt())) {
            this@drawWithContent.drawContent()
        }
    }
    entry.recorded = true
    drawLayer(entry.layer)
}

/** Replay a recorded card while its AndroidViews are attached; retain only independent pixels. */
internal fun freezeCardFrame(layer: GraphicsLayer, density: Density, direction: LayoutDirection,
                             size: Size, crop: Rect): Bitmap {
    val bitmap = Bitmap.createBitmap(crop.width.roundToInt(), crop.height.roundToInt(), Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    canvas.translate(-crop.left, -crop.top)
    CanvasDrawScope().draw(density, direction, Canvas(canvas), size) { drawLayer(layer) }
    return bitmap
}

private data class FrozenExit(val bitmap: Bitmap, val localBounds: Rect)

/** Detached AndroidViews may discard their RenderNodes; the frozen pixels are independent. */
internal class ExitDrawable(
    private val bitmap: Bitmap,
    private val full: Rect,
    val visible: Rect,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var distance = 0f
    init { move(0f) }
    fun move(value: Float) {
        distance = value
        setBounds((visible.left + value).roundToInt(), visible.top.roundToInt(),
            (visible.right + value).roundToInt(), visible.bottom.roundToInt())
        invalidateSelf()
    }
    override fun draw(canvas: AndroidCanvas) {
        val saved = canvas.save()
        canvas.translate(distance, 0f)
        canvas.clipRect(visible.left, visible.top, visible.right, visible.bottom)
        canvas.drawBitmap(bitmap, full.left, full.top, paint)
        canvas.restoreToCount(saved)
    }
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Suppress("DEPRECATION") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

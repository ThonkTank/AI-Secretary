package de.thonktank.autosecretary.ui.leaf

import android.content.Context
import android.graphics.RectF
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.UiStyle
import de.thonktank.autosecretary.cardPrototypeTrace
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Experimental layout adapter. All contour building, drawing and caching stay in WoodGrainView. */
@Composable
fun ComposeGrainSurface(
    palette: DayPalette,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    shape: LeafShape = LeafShape(6f, 28f, 6f, 22f),
    content: @Composable ComposeGrainScope.() -> Unit,
) {
    val registry = remember { ComposeGrainRegistry() }
    val scope = remember(registry) { ComposeGrainScope(registry) }
    DisposableEffect(registry) { onDispose { registry.dispose() } }
    Box(modifier.onGloballyPositioned { registry.position(it) }) {
        AndroidView(
            factory = { context -> ComposeGrainBridgeView(context).also { registry.attach(it) } },
            modifier = Modifier.matchParentSize(),
            onRelease = { registry.detach(it) },
            update = { it.bindSurface(palette, expanded, shape) },
        )
        // The inset is the exposed lower sheet in the existing TodayOverviewView.TaskRow.
        Box(Modifier.padding(end = if (expanded) 4.dp else 0.dp,
            bottom = if (expanded) 5.dp else 0.dp)) {
            scope.content()
        }
    }
}

/** A source belongs to its composition identity; disposing a row removes its grain immediately. */
class ComposeGrainScope internal constructor(private val registry: ComposeGrainRegistry) {
    @Composable
    fun anchorModifier(key: Any, level: Int, widthDp: Float = 0f, heightDp: Float = 0f): Modifier {
        val source = remember(registry, key) { ComposeGrainAnchor() }
        DisposableEffect(registry, key, source) {
            registry.addAnchor(key, source)
            onDispose { registry.removeAnchor(key, source) }
        }
        SideEffect {
            source.level = max(0, level)
            source.widthDp = max(0f, widthDp)
            source.heightDp = max(0f, heightDp)
            registry.changed()
        }
        return Modifier.onGloballyPositioned {
            source.coordinates = it
            registry.changed()
        }
    }

    @Composable
    fun textMask(key: Any): ComposeGrainTextMask {
        val source = remember(registry, key) { ComposeGrainTextMask(registry) }
        DisposableEffect(registry, key, source) {
            registry.addText(key, source)
            onDispose { registry.removeText(key, source) }
        }
        return source
    }

    /** Native specialty graphics paint their own labels; mask only their clipped viewport. */
    @Composable
    fun boundsMaskModifier(key: Any): Modifier {
        val source = remember(registry, key) { ComposeGrainBoundsMask() }
        DisposableEffect(registry, key, source) {
            registry.addBounds(key, source)
            onDispose { registry.removeBounds(key, source) }
        }
        return Modifier.onGloballyPositioned {
            source.coordinates = it
            registry.changed()
        }
    }
}

/** Attach both callbacks to the actual BasicText, so masks follow visible lines, not containers. */
class ComposeGrainTextMask internal constructor(private val registry: ComposeGrainRegistry) {
    internal var coordinates: LayoutCoordinates? = null
    internal var layout: TextLayoutResult? = null
    val modifier: Modifier = Modifier.onGloballyPositioned {
        coordinates = it
        registry.changed()
    }
    val onTextLayout: (TextLayoutResult) -> Unit = {
        layout = it
        registry.changed()
    }
}

internal class ComposeGrainAnchor {
    var coordinates: LayoutCoordinates? = null
    var level = 0
    var widthDp = 0f
    var heightDp = 0f
}

internal class ComposeGrainBoundsMask {
    var coordinates: LayoutCoordinates? = null
}

internal data class GrainBounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun android() = RectF(left, top, right, bottom)
    companion object {
        fun of(rect: Rect) = GrainBounds(rect.left, rect.top, rect.right, rect.bottom)
    }
}
internal data class ResolvedGrainAnchor(val bounds: GrainBounds, val level: Int)
internal data class ResolvedComposeGrain(
    val width: Int,
    val height: Int,
    val anchors: List<ResolvedGrainAnchor>,
    val masks: List<GrainBounds>,
)

/** Collects final Compose coordinates without a second observable UI-state tree. */
internal class ComposeGrainRegistry {
    private var root: LayoutCoordinates? = null
    private var bridge: ComposeGrainBridgeView? = null
    private val anchors = linkedMapOf<Any, ComposeGrainAnchor>()
    private val texts = linkedMapOf<Any, ComposeGrainTextMask>()
    private val bounds = linkedMapOf<Any, ComposeGrainBoundsMask>()

    fun position(coordinates: LayoutCoordinates) { root = coordinates; changed() }
    fun attach(view: ComposeGrainBridgeView) { bridge = view; view.resolve = ::resolve; changed() }
    fun detach(view: ComposeGrainBridgeView) {
        if (bridge === view) bridge = null
        view.release()
    }
    fun dispose() { bridge?.release(); bridge = null; root = null; anchors.clear(); texts.clear(); bounds.clear() }
    fun changed() { bridge?.scheduleGeometry() }
    fun addAnchor(key: Any, source: ComposeGrainAnchor) { anchors[key] = source; changed() }
    fun removeAnchor(key: Any, source: ComposeGrainAnchor) {
        if (anchors[key] === source) { anchors.remove(key); changed() }
    }
    fun addText(key: Any, source: ComposeGrainTextMask) { texts[key] = source; changed() }
    fun removeText(key: Any, source: ComposeGrainTextMask) {
        if (texts[key] === source) { texts.remove(key); changed() }
    }
    fun addBounds(key: Any, source: ComposeGrainBoundsMask) { bounds[key] = source; changed() }
    fun removeBounds(key: Any, source: ComposeGrainBoundsMask) {
        if (bounds[key] === source) { bounds.remove(key); changed() }
    }

    private fun resolve(width: Int, height: Int, density: Float): ResolvedComposeGrain? =
        cardPrototypeTrace("card.grain.resolve") { resolveGeometry(width, height, density) }

    private fun resolveGeometry(width: Int, height: Int, density: Float): ResolvedComposeGrain? {
        val parent = root
        if (parent == null || !parent.isAttached || width <= 0 || height <= 0)
            return null // First placement has not published coordinates yet; do not build a blank frame.
        val viewport = Rect(0f, 0f, width.toFloat(), height.toFloat())
        val resolved = anchors.values.mapNotNull { source ->
            val child = source.coordinates?.takeIf { it.isAttached } ?: return@mapNotNull null
            val visible = parent.localBoundingBoxOf(child, clipBounds = true).intersect(viewport)
            if (visible.isEmpty) return@mapNotNull null
            var bounds = parent.localBoundingBoxOf(child, clipBounds = false)
            if (source.widthDp > 0 && source.heightDp > 0) {
                val center = bounds.center
                val halfWidth = source.widthDp * density / 2f
                val halfHeight = source.heightDp * density / 2f
                bounds = Rect(center.x - halfWidth, center.y - halfHeight,
                    center.x + halfWidth, center.y + halfHeight)
            }
            ResolvedGrainAnchor(GrainBounds.of(bounds), source.level)
        }
        val masks = texts.values.flatMap { source ->
            val child = source.coordinates?.takeIf { it.isAttached } ?: return@flatMap emptyList()
            val layout = source.layout ?: return@flatMap emptyList()
            val visible = parent.localBoundingBoxOf(child, clipBounds = true).intersect(viewport)
            if (visible.isEmpty) return@flatMap emptyList()
            visibleTextLines(layout).mapNotNull { line ->
                val points = listOf(line.topLeft, line.topRight, line.bottomLeft, line.bottomRight)
                    .map { parent.localPositionOf(child, it) }
                val translated = Rect(points.minOf { it.x }, points.minOf { it.y },
                    points.maxOf { it.x }, points.maxOf { it.y }).intersect(visible)
                if (translated.isEmpty) null else GrainBounds.of(translated)
            }
        }
        val nativeMasks = bounds.values.mapNotNull { source ->
            val child = source.coordinates?.takeIf { it.isAttached } ?: return@mapNotNull null
            val visible = parent.localBoundingBoxOf(child, clipBounds = true).intersect(viewport)
            if (visible.isEmpty) null else GrainBounds.of(visible)
        }
        return ResolvedComposeGrain(width, height, resolved, masks + nativeMasks)
    }
}

internal fun visibleTextLines(layout: TextLayoutResult): List<Rect> = buildList {
    val text = layout.layoutInput.text.text
    for (line in 0 until layout.lineCount) {
        val start = layout.getLineStart(line)
        val end = layout.getLineEnd(line, visibleEnd = true)
        if (!layout.isLineEllipsized(line) && text.substring(start, end).all {
                it.isWhitespace() || Character.isSpaceChar(it) || it == '\u200b'
            }) continue
        val left = min(layout.getLineLeft(line), layout.getLineRight(line))
        val right = max(layout.getLineLeft(line), layout.getLineRight(line))
        if (right > left) add(Rect(left, layout.getLineTop(line), right, layout.getLineBottom(line)))
    }
}

/** Native paint/outline layer. Its final layout owns the shaped WoodGrainView's resize rebind. */
internal class ComposeGrainBridgeView(context: Context) : FrameLayout(context) {
    private val grain = WoodGrainView(context, LeafShape(6f, 28f, 6f, 22f))
    private var palette: DayPalette? = null
    private var expanded = false
    private var style: SurfaceStyle? = null
    private var queued = false
    private var lastInk: Int? = null
    internal var lastGeometry: ResolvedComposeGrain? = null
        private set
    internal var resolve: ((Int, Int, Float) -> ResolvedComposeGrain?)? = null
    private val publish = Runnable { queued = false; bindFinalGeometry() }

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        addView(grain, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun bindSurface(colors: DayPalette, expanded: Boolean, shape: LeafShape) {
        palette = colors
        this.expanded = expanded
        val next = SurfaceStyle(shape, colors.leaf1, colors.leaf3, colors.leaf1Edge,
            colors.shadowAlpha, expanded)
        if (style != next) {
            style = next
            val front = shape.drawable(context, colors.leaf1, colors.leaf1Edge, 1f)
            background = if (expanded) LayerDrawable(arrayOf(
                shape.drawable(context, colors.leaf3, colors.leaf1Edge, 1f), front,
            )).apply {
                setLayerInset(0, dp(3f), dp(4f), 0, 0)
                setLayerInset(1, 0, 0, dp(4f), dp(5f))
            } else front
            elevation = (if (expanded) 3f else 2f) * resources.displayMetrics.density
            if (Build.VERSION.SDK_INT >= 28) {
                val shadow = UiStyle.alpha(0xff000000.toInt(), min(1f, colors.shadowAlpha * .6f))
                outlineSpotShadowColor = shadow
                outlineAmbientShadowColor = shadow
            }
            grain.setShape(shape)
            grain.visibility = if (expanded) View.VISIBLE else View.INVISIBLE
            grain.invalidate()
            if (!expanded) { lastGeometry = null; lastInk = null }
            requestLayout()
        }
        scheduleGeometry()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val width = max(0, right - left - if (expanded) dp(4f) else 0)
        val height = max(0, bottom - top - if (expanded) dp(5f) else 0)
        grain.layout(0, 0, width, height)
        // A shaped WoodGrainView deliberately does not rebuild in onSizeChanged.
        bindFinalGeometry()
        scheduleGeometry()
    }

    fun scheduleGeometry() {
        if (!queued) { queued = true; post(publish) }
    }

    private fun bindFinalGeometry() {
        if (!expanded) return // Collapsed Today cards deliberately have no contour layer.
        val colors = palette ?: return
        val geometry = resolve?.invoke(grain.width, grain.height, resources.displayMetrics.density) ?: return
        if (geometry == lastGeometry && lastInk == colors.light) return
        lastGeometry = geometry
        lastInk = colors.light
        grain.setInk(colors.light)
        cardPrototypeTrace("card.grain.bind") {
            grain.bind(colors, geometry.anchors.map { WoodGrainView.Anchor(it.bounds.android(), it.level) },
                geometry.masks.map { it.android() })
        }
    }

    fun release() { removeCallbacks(publish); queued = false; resolve = null }
    override fun onDetachedFromWindow() { removeCallbacks(publish); queued = false; super.onDetachedFromWindow() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); scheduleGeometry() }
    private fun dp(value: Float) = (value * resources.displayMetrics.density).roundToInt()
    private data class SurfaceStyle(val shape: LeafShape, val fill: Int, val lower: Int,
        val edge: Int, val shadow: Float, val expanded: Boolean)
}

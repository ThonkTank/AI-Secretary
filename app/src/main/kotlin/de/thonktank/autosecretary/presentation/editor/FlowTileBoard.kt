package de.thonktank.autosecretary.presentation.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.FlowEditorState
import de.thonktank.autosecretary.FlowEditorViewModel
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

private data class TileDrag(
    val source: String, val mode: FlowTileMove, val origin: Offset,
    val pointer: Offset, val boxes: Map<String, Rect>, val keyboard: Boolean = false,
)

/** The resting surface is tiles only. Additional handles appear on long-press/keyboard request. */
@Composable
internal fun FlowTileBoard(state: FlowEditorState, palette: DayPalette, editor: FlowEditorViewModel,
                           scroll: ScrollState, viewport: Rect) {
    val graph = state.draft.graph
    val restingSpans = remember(graph) { tileSpans(graph) }
    val frontiers = remember(graph) { graph.stepIds.associateWith { tileFrontier(graph, it, restingSpans) } }
    val boxes = remember(graph) { mutableMapOf<String, Rect>() }
    val landingBoxes = remember(graph) { mutableStateMapOf<String, Rect>() }
    var boardOrigin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember(graph) { mutableStateOf<TileDrag?>(null) }
    var proposal by remember(graph) { mutableStateOf<FlowTileProposal?>(null) }
    var selected by remember(graph) { mutableStateOf<String?>(null) }
    val currentViewport by rememberUpdatedState(viewport)
    val density = LocalDensity.current
    val compactViewport = viewport.height > 0 && viewport.height < with(density) { 400.dp.toPx() }
    val margin = with(density) { 24.dp.toPx() }
    val edge = with(density) { 56.dp.toPx() }
    val speed = with(density) { 420.dp.toPx() }
    fun cancel() { drag = null; proposal = null }
    fun closeTools() { cancel(); selected = null }
    fun apply() {
        val value = proposal
        closeTools()
        value?.let { editor.arrange(it.graph) }
    }
    fun preview(value: TileDrag) {
        val point = value.pointer - boardOrigin
        val movingCenter = value.boxes.getValue(value.source).center + point - value.origin
        proposal = tileDropProposal(graph, value.source, value.mode,
            if (value.mode in listOf(FlowTileMove.JOIN, FlowTileMove.RESIZE_LEFT, FlowTileMove.RESIZE_RIGHT))
                point else movingCenter, value.boxes, margin)
    }
    fun begin(id: String, kind: FlowTileMove, pointer: Offset, keyboard: Boolean = false) {
        if (!boxes.containsKey(id)) return
        // Keep IME/window geometry fixed during pointer capture: hiding it here
        // can cancel the gesture or move the already measured drop destination.
        proposal = null
        drag = TileDrag(id, kind, pointer - boardOrigin,
            pointer, boxes.toMap(), keyboard)
    }
    fun move(pointer: Offset) { drag?.let { drag = it.copy(pointer = pointer); preview(requireNotNull(drag)) } }
    fun select(id: String) { cancel(); selected = id }

    BackHandler(drag != null || selected != null) { closeTools() }
    // One frame loop per gesture, not one coroutine per pointer event. Scrolling never changes
    // the frozen hit boxes; only the pointer's offset into the content is adjusted.
    LaunchedEffect(drag?.source, drag?.keyboard) {
        if (drag == null || drag?.keyboard == true) return@LaunchedEffect
        var previous = withFrameNanos { it }
        var previousOrigin = boardOrigin
        while (isActive && drag != null) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1_000_000_000f).coerceIn(0f, .05f)
            previous = now
            drag?.let { value ->
                val velocity = flowEdgeVelocity(value.pointer.y, currentViewport, edge, speed)
                // Only scroll while more tiles can be revealed. With an
                // open IME a fully visible small board is close to the viewport edge;
                // scrolling it anyway moves a shared landing out from under the finger.
                val contentTop = boardOrigin.y + value.boxes.values.minOf { it.top }
                val contentBottom = boardOrigin.y + value.boxes.values.maxOf { it.bottom }
                if (velocity < 0f && contentTop < currentViewport.top + margin ||
                    velocity > 0f && contentBottom > currentViewport.bottom - margin)
                    scroll.scrollBy(velocity * dt)
                // Pointer movement already updates the preview. Recompute here only
                // when scrolling actually moved the board, not on every idle frame.
                if (previousOrigin != boardOrigin) {
                    previousOrigin = boardOrigin
                    preview(value)
                }
            }
        }
    }
    val currentDrag = drag
    val shown = proposal?.graph ?: graph
    val spans = if (shown === graph) restingSpans else remember(shown) { tileSpans(shown) }
    val resizing = currentDrag?.mode in listOf(FlowTileMove.RESIZE_LEFT, FlowTileMove.RESIZE_RIGHT)
    val movingIds = currentDrag?.takeUnless { resizing }?.let {
        if (it.mode == FlowTileMove.BRANCH && proposal?.mode != FlowTileMove.JOIN) graph.branchFrom(it.source) else setOf(it.source)
    }.orEmpty()
    Column(Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) false
        else if (event.key == Key.Escape && (drag != null || selected != null)) { closeTools(); true }
        else drag?.takeIf { it.keyboard }?.let { value ->
            when (event.key) {
                Key.Enter, Key.Spacebar -> { apply(); true }
                Key.DirectionLeft -> { move(value.pointer + Offset(-margin * 2, 0f)); true }
                Key.DirectionRight -> { move(value.pointer + Offset(margin * 2, 0f)); true }
                Key.DirectionUp -> { move(value.pointer + Offset(0f, -margin * 2)); true }
                Key.DirectionDown -> { move(value.pointer + Offset(0f, margin * 2)); true }
                else -> false
            }
        } ?: false
    }) {
        if (graph.stepIds.isNotEmpty() && !compactViewport) {
            val hint = when {
                selected != null -> "Zweig an den Rand ziehen · zum Verbinden in die Mitte ziehen"
                else -> "Tippen zum Bearbeiten · ziehen zum Verschieben · halten für weitere Gesten"
            }
            EditorText(hint, Color.argb(palette.ink2), 14, serif = false,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        Layout(content = {
            state.draft.steps.forEach { step -> key(step.id) {
                val isRoot = shown.roots().contains(step.id)
                val cadence = "Start · alle ${step.intervalDays ?: 1} Tage"
                val highlighted = step.id == selected || step.id == currentDrag?.source || step.id == proposal?.target
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .flowTileGrip(graph, { begin(step.id, if (selected == step.id) FlowTileMove.BRANCH else FlowTileMove.STEP, it) }, ::move, ::apply, ::cancel)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false
                        else when {
                            event.key == Key.Menu || event.key == Key.F10 && event.isShiftPressed -> { editor.openStep(step.id); true }
                            event.key == Key.Spacebar && drag == null -> {
                                boxes[step.id]?.let { begin(step.id, FlowTileMove.STEP, it.center + boardOrigin, true) }; true
                            }
                            else -> false
                        }
                    }
                    .background(Color.argb(palette.leaf1), RoundedCornerShape(8.dp))
                    .border(if (highlighted) 2.dp else 1.dp,
                        Color.argb(if (highlighted) palette.accent else palette.leaf1Edge), RoundedCornerShape(8.dp))
                    .combinedClickable(role = Role.Button, onLongClickLabel = "Zweig, Verbindung oder Breite ändern",
                        onLongClick = { select(step.id) }, onClick = { closeTools(); editor.openStep(step.id) })
                    .semantics {
                        contentDescription = step.text
                        stateDescription = if (isRoot) cadence else
                            "Nach " + shown.predecessors(step.id).joinToString(" und ") { state.draft.step(it).text }
                    }.testTag("flow-editor:tile:${step.id}"),
                    contentAlignment = Alignment.Center) {
                    Column(Modifier.padding(horizontal =
                        if (spans.getValue(step.id).right - spans.getValue(step.id).left < .3f) 2.dp else 7.dp,
                        vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                      if (isRoot) BasicText("Start", style = TextStyle(color = Color.argb(palette.ink2),
                          fontFamily = EditorSans, fontSize = 11.sp))
                      BasicText(step.text, style = TextStyle(color = Color.argb(palette.ink),
                        fontFamily = EditorSans, fontSize = 16.sp, textAlign = TextAlign.Center,
                        localeList = LocaleList(Locale("de-DE")),
                        hyphens = Hyphens.Auto, lineBreak = LineBreak.Paragraph))
                      if (spans.getValue(step.id).explicitParents && !isRoot)
                          BasicText("Nach " + shown.predecessors(step.id).joinToString(" und ") { state.draft.step(it).text },
                              style = TextStyle(color = Color.argb(palette.ink2), fontSize = 12.sp, textAlign = TextAlign.Center))
                    }
                    if (selected == step.id && frontiers.getValue(step.id).size > 1) {
                        listOf(FlowTileMove.RESIZE_LEFT to Alignment.CenterStart,
                            FlowTileMove.RESIZE_RIGHT to Alignment.CenterEnd).forEach { (kind, alignment) ->
                            Box(Modifier.align(alignment).width(24.dp).fillMaxHeight()
                                .testTag("flow-editor:resize:${kind.name}:${step.id}")
                                .flowTileGrip(graph, { begin(step.id, kind, it) }, ::move, ::apply, ::cancel)
                                .semantics { contentDescription = if (kind == FlowTileMove.RESIZE_LEFT)
                                    "Linke Kante ziehen" else "Rechte Kante ziehen" },
                                contentAlignment = alignment) {
                                Box(Modifier.padding(horizontal = 3.dp).width(3.dp).height(22.dp)
                                    .background(Color.argb(palette.accent), RoundedCornerShape(2.dp)))
                            }
                        }
                    }
                }
            } }
        }, modifier = Modifier.fillMaxWidth().testTag("flow-editor:board")
            .drawBehind {
                drawFlowArrows(shown, spans, landingBoxes, Color.argb(palette.accent))
                if (currentDrag?.mode == FlowTileMove.STEP && proposal == null)
                    tileJoinLandings(graph, currentDrag.source, currentDrag.boxes, margin).forEach { landing ->
                        drawLine(Color.argb(palette.accent).copy(alpha = .6f),
                            Offset(landing.box.left, landing.box.center.y),
                            Offset(landing.box.right, landing.box.center.y), 3.dp.toPx())
                    }
                // The prospective landing tiles remain visible underneath the lifted tiles.
                if (currentDrag != null && proposal != null) movingIds.forEach { id ->
                    landingBoxes[id]?.let { box ->
                        drawRoundRect(Color.argb(palette.accent).copy(alpha = .1f), box.topLeft,
                            Size(box.width, box.height), CornerRadius(8.dp.toPx()))
                        drawRoundRect(Color.argb(palette.accent), box.topLeft,
                            Size(box.width, box.height), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                    }
                }
            }
            .onGloballyPositioned { boardOrigin = it.localToRoot(Offset.Zero) }) { measurables, constraints ->
            val gap = 6.dp.roundToPx()
            val rowGap = (if (compactViewport) 14.dp else 22.dp).roundToPx()
            val gutter = if (spans.values.any { it.explicitParents }) 8.dp.roundToPx() else 0
            val width = (constraints.maxWidth - 2 * gutter).coerceAtLeast(1)
            val landingWidths = measurables.indices.map { index ->
                val id = state.draft.steps[index].id
                val span = spans.getValue(id)
                ((span.right - span.left) * width).roundToInt() -
                    (if (span.left > 0f) gap / 2 else 0) - (if (span.right < 1f) gap / 2 else 0)
            }
            val widths = measurables.indices.map { index ->
                val id = state.draft.steps[index].id
                if (id in movingIds) currentDrag!!.boxes.getValue(id).width.roundToInt() else landingWidths[index]
            }
            val rowCount = spans.values.maxOfOrNull { it.endRow } ?: 0
            val heights = (0 until rowCount).associateWith { 48.dp.roundToPx() }.toMutableMap()
            measurables.forEachIndexed { i, measurable ->
                val span = spans.getValue(state.draft.steps[i].id)
                // The floating tile keeps its old size; the landing uses the prospective
                // width so wrapped labels do not change the rows again on release.
                val needed = measurable.minIntrinsicHeight(landingWidths[i].coerceAtLeast(1))
                val available = (span.row until span.endRow).sumOf { heights.getValue(it) } +
                    (span.endRow - span.row - 1) * rowGap
                if (needed > available) heights[span.endRow - 1] = heights.getValue(span.endRow - 1) + needed - available
            }
            val rowY = mutableMapOf<Int, Int>(); var total = 0
            heights.keys.sorted().forEach { row -> rowY[row] = total; total += heights.getValue(row) + rowGap }
            rowY[rowCount] = total
            val places = measurables.mapIndexed { i, measurable ->
                val id = state.draft.steps[i].id
                val span = spans.getValue(id)
                val height = if (id in movingIds) currentDrag!!.boxes.getValue(id).height.roundToInt()
                    else rowY.getValue(span.endRow) - rowY.getValue(span.row) - rowGap
                measurable.measure(Constraints.fixed(widths[i].coerceAtLeast(1), height.coerceAtLeast(1)))
            }
            val delta = currentDrag?.let { it.pointer - boardOrigin - it.origin } ?: Offset.Zero
            layout(constraints.maxWidth, (total - rowGap).coerceAtLeast(0)) {
                places.forEachIndexed { i, p ->
                    val id = state.draft.steps[i].id; val span = spans.getValue(id)
                    val left = gutter + (span.left * width).roundToInt() + if (span.left > 0f) gap / 2 else 0
                    val top = rowY.getValue(span.row)
                    val landingWidth = landingWidths[i].coerceAtLeast(1)
                    landingBoxes[id] = Rect(left.toFloat(), top.toFloat(), left + landingWidth.toFloat(),
                        (rowY.getValue(span.endRow) - rowGap).toFloat())
                    if (currentDrag == null) boxes[id] = Rect(left.toFloat(), top.toFloat(), left + p.width.toFloat(), top + p.height.toFloat())
                    if (id in movingIds) {
                        val origin = currentDrag!!.boxes.getValue(id)
                        p.place((origin.left + delta.x).roundToInt(), (origin.top + delta.y).roundToInt(), zIndex = 1f)
                    } else p.place(left, top)
                }
            }
        }
        if (proposal != null || drag != null) {
            val value = proposal
            val hint = if (value == null) "Zum Ziel ziehen · Zurück bricht ab" else {
                val relation = if (value.mode == FlowTileMove.JOIN) "Zusammenführen mit"
                    else when (value.placement) {
                        FlowTileGraph.Placement.BEFORE -> "Vor"
                        FlowTileGraph.Placement.AFTER -> "Nach"
                        FlowTileGraph.Placement.LEFT -> "Links neben"
                        else -> "Rechts neben"
                    }
                if (value.mode in listOf(FlowTileMove.RESIZE_LEFT, FlowTileMove.RESIZE_RIGHT) ||
                    value.placement == FlowTileGraph.Placement.AFTER)
                    "Nach " + value.graph.predecessors(value.source).joinToString(" und ") { state.draft.step(it).text }
                else "$relation ${state.draft.step(value.target).text}"
            }
            EditorText(hint, Color.argb(palette.accent), 16, serif = false,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(top = 8.dp))
        }
        if (drag == null && selected?.let { frontiers[it].orEmpty().size > 1 } == true)
            EditorText("Kante ziehen, um die Vorgänger zu ändern.", Color.argb(palette.ink2), 14,
                serif = false, modifier = Modifier.padding(top = 8.dp))
    }
}

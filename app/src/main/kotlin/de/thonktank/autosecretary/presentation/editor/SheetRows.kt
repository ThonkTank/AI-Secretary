package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.editor.TaskWeek
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter
import kotlin.math.abs

/** Measure actual row centres so wrapping text and an open detail form do not distort drop positions. */
internal class SheetReorder {
    val centers = mutableMapOf<String, Float>()
    var viewportTop = 0f
    var viewportBottom = 0f
    var source by mutableStateOf<String?>(null)
    var target by mutableStateOf<String?>(null)
    var pointerY = 0f

    fun update(delta: Float) {
        pointerY += delta
        target = centers.minByOrNull { abs(pointerY - it.value) }?.key
    }

    fun clear() {
        source = null
        target = null
    }
}

@Composable
internal fun SheetRows(
    rows: List<EditorStepState>,
    expanded: String?,
    week: TaskWeek?,
    drag: SheetReorder,
    scroll: ScrollState,
    compact: Boolean,
    palette: DayPalette,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
    fields: @Composable (EditorStepState) -> Unit,
) {
    LaunchedEffect(drag.source) {
        if (drag.source == null) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val margin = (drag.viewportBottom - drag.viewportTop) * .1f
            val speed = when {
                drag.pointerY < drag.viewportTop + margin -> -margin / 6f
                drag.pointerY > drag.viewportBottom - margin -> margin / 6f
                else -> 0f
            }
            if (speed != 0f) {
                scroll.scrollBy(speed)
                drag.update(0f)
            }
        }
    }
    val sourceIndex = rows.indexOfFirst { it.id == drag.source }
    rows.forEachIndexed { index, step ->
        key(step.id) {
            DisposableEffect(Unit) {
                onDispose {
                    drag.centers.remove(step.id)
                    if (drag.source == step.id) drag.clear()
                }
            }
            val drop = drag.target == step.id && sourceIndex >= 0 && sourceIndex != index
            val accent = Color.argb(palette.accent)
            if (drop && sourceIndex > index) Spacer(Modifier.height(2.dp).fillMaxWidth().background(accent))
            else SheetRule(palette)
            Column(Modifier.fillMaxWidth().onGloballyPositioned {
                drag.centers[step.id] = it.positionInRoot().y + it.size.height / 2f
            }.background(if (step.id == drag.source) accent.copy(alpha = .14f) else Color.Transparent)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val inline = week != null && !compact
                    Row(Modifier.weight(if (inline) TITLE_WEIGHT else 1f),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (rows.size > 1) Grip(step, index, rows, drag, palette, onAction)
                        Column(Modifier.weight(1f).testTag("task-editor:step:${step.id}")
                            .clickable(role = Role.Button) {
                                if (step.id == expanded) onAction(TaskEditorAction.applyStepDetail())
                                else onAction(TaskEditorAction.expandStep(step.id))
                            }.heightIn(min = 48.dp).padding(horizontal = 3.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.Center) {
                            EditorText(step.text.ifBlank { stringResource(R.string.step_name_hint) },
                                Color.argb(palette.ink), 16, serif = false, maxLines = 3)
                            val meta = formatter.sheetStepMeta(step, week != null)
                            if (meta.isNotEmpty()) EditorText(meta, Color.argb(palette.muted), 13,
                                serif = false, maxLines = 2)
                        }
                    }
                    if (week != null && inline) DayCells(step, week, palette, Modifier.weight(1f - TITLE_WEIGHT), onAction)
                    if (week == null) EditorButton(stringResource(R.string.step_remove), palette,
                        { onAction(TaskEditorAction.removeStep(step.id)) }, destructive = true)
                }
                if (week != null && compact) DayCells(step, week, palette, Modifier.fillMaxWidth(), onAction)
            }
            if (drop && sourceIndex < index) Spacer(Modifier.height(2.dp).fillMaxWidth().background(accent))
            if (expanded == step.id) fields(step)
        }
    }
}

@Composable
private fun Grip(step: EditorStepState, index: Int, rows: List<EditorStepState>, drag: SheetReorder,
                 palette: DayPalette, onAction: (TaskEditorAction) -> Unit) {
    val label = stringResource(R.string.sheet_drag, step.text)
    val up = stringResource(R.string.a11y_editor_move_up_step, step.text)
    val down = stringResource(R.string.a11y_editor_move_down_step, step.text)
    val moves = buildList {
        if (index > 0) add(CustomAccessibilityAction(up) {
            onAction(TaskEditorAction.moveStep(step.id, rows[index - 1].id, false))
            true
        })
        if (index < rows.lastIndex) add(CustomAccessibilityAction(down) {
            onAction(TaskEditorAction.moveStep(step.id, rows[index + 1].id, true))
            true
        })
    }
    Canvas(Modifier.width(24.dp).height(48.dp).semantics {
        contentDescription = label
        customActions = moves
    }.pointerInput(rows, step.id) {
        detectDragGestures(
            onDragStart = {
                drag.source = step.id
                drag.pointerY = drag.centers.getValue(step.id)
                drag.update(0f)
            },
            onDrag = { change, distance -> change.consume(); drag.update(distance.y) },
            onDragCancel = drag::clear,
            onDragEnd = {
                val to = rows.indexOfFirst { it.id == drag.target }
                if (to >= 0 && to != index) onAction(TaskEditorAction.moveStep(step.id, rows[to].id, to > index))
                drag.clear()
            },
        )
    }) {
        for (x in listOf(-2.5f, 2.5f)) for (y in -1..1) {
            drawCircle(Color.argb(palette.muted), 1.15.dp.toPx(), center + Offset(x.dp.toPx(), (5 * y).dp.toPx()))
        }
    }
}

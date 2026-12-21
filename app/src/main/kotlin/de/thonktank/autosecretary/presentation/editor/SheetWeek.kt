package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.editor.TaskWeek
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import kotlin.math.floor

internal val dayLabels = listOf(R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu,
    R.string.day_fri, R.string.day_sat, R.string.day_sun)
internal const val TITLE_WEIGHT = .38f
private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.")

@Composable
internal fun WeekHeading(week: TaskWeek, offset: Int, palette: DayPalette, compact: Boolean, change: (Int) -> Unit) {
    val ink = Color.argb(palette.ink)
    val muted = Color.argb(palette.muted)
    SheetRule(palette)
    if (week.dated) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        EditorButton("‹", palette, { change(offset - 1) }, enabled = offset > 0,
            contentDescription = stringResource(R.string.sheet_prev))
        EditorText("${dateFormat.format(week.monday)} – ${dateFormat.format(week.monday.plusDays(6))}", ink, 16,
            serif = false)
        EditorButton("›", palette, { change(offset + 1) }, contentDescription = stringResource(R.string.sheet_next))
    }
    val total = week.totals.sum()
    val title = if (total == 1) stringResource(R.string.sheet_once) else stringResource(R.string.editor_summary_steps, total)
    val period = stringResource(if (week.dated) R.string.sheet_selected_week else R.string.sheet_week)
    if (compact) EditorText("$title $period", ink, 16, Modifier.padding(top = 6.dp), serif = false, bold = true)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!compact) Column(Modifier.weight(TITLE_WEIGHT).padding(start = 4.dp)) {
            EditorText(title, ink, 16, serif = false, bold = true)
            EditorText(period, muted, 14, serif = false)
        }
        val high = week.totals.maxOrNull()?.coerceAtLeast(1) ?: 1
        Row(Modifier.weight(1f - TITLE_WEIGHT)) {
            week.totals.forEachIndexed { index, count ->
                Column(Modifier.weight(1f).testTag("sheet:count:$index"),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    EditorText(stringResource(dayLabels[index]), muted, 13, serif = false)
                    EditorText(if (week.visits[index] == 0) "–" else count.toString(), ink, 14, serif = false, bold = true)
                    Box(Modifier.padding(top = 2.dp).height(20.dp), contentAlignment = Alignment.BottomCenter) {
                        Spacer(Modifier.width(15.dp).height((20f * count / high).dp)
                            .background(Color.argb(palette.accent).copy(alpha = .77f),
                                RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DayCells(
    step: EditorStepState, week: TaskWeek, palette: DayPalette, modifier: Modifier,
    onAction: (TaskEditorAction) -> Unit,
) {
    val fixed = step.cadenceMode == StepCadenceMode.INTERVAL
    var target by remember { mutableIntStateOf(-1) }
    var warn by remember(week, step.id) { mutableStateOf(false) }
    val selected = (0..6).filter { week.selected(step, it) }
    val days = DayOfWeek.values()
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { index, day ->
                val available = week.visits[index] > 0
                val checked = index in selected
                val label = stringResource(R.string.sheet_day, step.text, stringResource(dayLabels[index]))
                val active = checked && !fixed
                val drag = if (!active) Modifier else Modifier.pointerInput(step.id, week, index) {
                    fun locate(x: Float) {
                        val over = index + floor(x / size.width).toInt()
                        target = if (over in 0..6 && week.visits[over] > 0 && over !in selected) over else -1
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { locate(it.x) },
                        onHorizontalDrag = { change, _ -> change.consume(); locate(change.position.x) },
                        onDragCancel = { target = -1 },
                        onDragEnd = {
                            if (target >= 0) onAction(TaskEditorAction.stepDay(step.id, day, days[target]))
                            target = -1
                        },
                    )
                }
                Box(Modifier.weight(1f).height(48.dp).testTag("sheet:${step.id}:$index")
                    .semantics { contentDescription = label }
                    .then(drag)
                    .toggleable(checked, enabled = available && !fixed, role = Role.Checkbox) {
                        if (checked && selected.size == 1 && step.weekdayMask.countOneBits() <= 1) warn = true
                        else onAction(TaskEditorAction.stepDay(step.id, null, day))
                    }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(21.dp)) {
                        val fill = Color.argb(palette.accent)
                        val edge = Color.argb(palette.muted)
                        val r = size.minDimension / 2f
                        if (!available) {
                            drawLine(edge.copy(alpha = .5f), Offset(r * .65f, r), Offset(r * 1.35f, r), 1.dp.toPx())
                        } else {
                            if (checked || target == index) drawCircle(fill.copy(alpha =
                                if (target == index) .4f else 1f), if (fixed) r * .75f else r)
                            if (!checked || fixed) drawCircle(edge.copy(alpha = .68f), r - .6.dp.toPx(),
                                style = Stroke(1.dp.toPx(), pathEffect = if (fixed)
                                    PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx())) else null))
                            if (checked) {
                                val light = Color.argb(palette.accentText)
                                val joint = Offset(.86f * r, 1.28f * r)
                                drawLine(light, Offset(.57f * r, r), joint, 1.6.dp.toPx(), StrokeCap.Round)
                                drawLine(light, joint, Offset(1.45f * r, .7f * r), 1.6.dp.toPx(), StrokeCap.Round)
                            }
                        }
                    }
                }
            }
        }
        if (warn) EditorText(stringResource(R.string.sheet_last_day), Color.argb(palette.muted), 13,
            Modifier.padding(bottom = 6.dp), serif = false)
    }
}

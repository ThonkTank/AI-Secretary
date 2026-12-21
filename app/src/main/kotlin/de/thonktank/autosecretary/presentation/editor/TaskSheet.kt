package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.TaskEditorScreenState
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.editor.TaskWeek
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun ColumnScope.TaskSheet(
    state: EditorUiState,
    sheet: TaskEditorScreenState?,
    palette: DayPalette,
    today: LocalDate,
    layout: EditorLayout,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
) {
    val draft = state.draft
    val nav = state.navigation
    val expanded = nav.expandedStepId
    val details = expanded == null && (nav.page == EditorUiState.Page.TITLE || nav.page == EditorUiState.Page.SCHEDULE)
    val rows = if (nav.addingSteps) draft.steps.filterNot { it.id == expanded } else draft.steps
    val once = draft.recurrence == Recurrence.ONCE
    val pad = if (layout.compact) 10.dp else 18.dp
    val scroll = rememberScrollState()
    val drag = remember { SheetReorder() }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val week = remember(draft, sheet?.calendar, today, offset) {
        if (once) null else TaskWeek(draft, sheet?.calendar, today, offset, rows)
    }
    LaunchedEffect(week?.dated) { if (week?.dated != true) offset = 0 }
    val summary = { onAction(TaskEditorAction.navigate(EditorUiState.Page.SUMMARY, false)) }
    val frame = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 680.dp).fillMaxWidth()
        .padding(horizontal = pad)
    Row(frame, verticalAlignment = Alignment.CenterVertically) {
        EditorButton(stringResource(R.string.editor_cancel), palette, { onAction(TaskEditorAction.requestClose()) })
        Spacer(Modifier.weight(1f))
        if (details) {
            EditorButton(stringResource(R.string.action_delete), palette,
                { onAction(TaskEditorAction.requestDelete()) },
                Modifier.testTag("task-editor:delete"), destructive = true, enabled = !state.saving)
        } else {
            EditorText(stringResource(R.string.editor_ctx_edit), Color.argb(palette.muted), 18, italic = true)
        }
    }
    Column(
        frame.weight(1f).onGloballyPositioned {
            drag.viewportTop = it.positionInRoot().y
            drag.viewportBottom = drag.viewportTop + it.size.height
        }.testTag("task-editor:sheet").verticalScroll(scroll).padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        LeafSurface(palette, Modifier.fillMaxWidth(), topEnd = 40, bottomStart = 26,
            padding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)) {
            Column {
                val titleAction = if (details) stringResource(R.string.sheet_collapse)
                    else stringResource(R.string.a11y_editor_summary_row, stringResource(R.string.field_title_label),
                        draft.title, stringResource(R.string.editor_change))
                Row(Modifier.fillMaxWidth().testTag("task-editor:details")
                    .semantics { contentDescription = titleAction }.clickable(role = Role.Button) {
                    if (details) summary() else onAction(TaskEditorAction.navigate(EditorUiState.Page.TITLE, true))
                }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (details) {
                        EditorText(stringResource(R.string.field_title_label), Color.argb(palette.muted), 18,
                            Modifier.weight(1f), italic = true)
                    } else Column(Modifier.weight(1f)) {
                        EditorText(draft.title.ifBlank { stringResource(R.string.field_title_hint) },
                            Color.argb(palette.ink), 28, maxLines = 3)
                        val meta = buildList {
                            add(if (draft.recurrence == Recurrence.WEEKDAYS && draft.weekdayMask == 31)
                                stringResource(R.string.editor_weekdays_workweek) else formatter.rhythm(state))
                            add(formatter.time(state))
                            draft.estimatedMinutes?.let { add(stringResource(R.string.sheet_minutes, it)) }
                            if (draft.deadlineOn != null || (draft.boundKind != TaskBoundKind.FOREVER &&
                                (draft.boundUntilOn != null || draft.remainingCount != null))) add(formatter.bound(state))
                        }
                        EditorText(meta.joinToString(" · "), Color.argb(palette.muted), 16, italic = true)
                    }
                    SheetIcon(palette, if (details) SheetSymbol.UP else SheetSymbol.PENCIL)
                }
                if (details) {
                    LaunchedEffect(Unit) { scroll.scrollTo(0) }
                    EditorTitlePage(state, palette, today, onAction, inline = true)
                    EditorSchedulePage(state, palette, layout, onAction, inline = true)
                    BoundOrDeadline(state, palette, today, onAction)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                        EditorButton(stringResource(R.string.sheet_done), palette, summary, primary = true)
                    }
                }
            }
        }
        LeafSurface(palette, Modifier.fillMaxWidth(), topStart = 30, topEnd = 8, bottomEnd = 30, bottomStart = 8,
            padding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    EditorText(stringResource(if (once) R.string.sheet_steps else R.string.sheet_plan),
                        Color.argb(palette.ink), 22, Modifier.weight(1f))
                    if (!nav.addingSteps) EditorButton(stringResource(R.string.sheet_add), palette,
                        { onAction(TaskEditorAction.beginBatch()) }, Modifier.testTag("task-editor:add-step"),
                        contentDescription = stringResource(R.string.step_add))
                }
                @Composable
                fun Fields(step: EditorStepState) {
                    var target by remember(step.id) { mutableStateOf<Int?>(null) }
                    target?.let { position ->
                        LaunchedEffect(step.id) { scroll.scrollTo(position) }
                    }
                    Column(Modifier.fillMaxWidth().onGloballyPositioned {
                        // Capture once, before scrolling changes the form's position in the viewport.
                        if (target == null) target = (scroll.value + it.positionInRoot().y - drag.viewportTop).roundToInt()
                    }
                        .background(Color.argb(palette.leaf2), RoundedCornerShape(18.dp)).padding(12.dp)) {
                        if (nav.addingSteps) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            EditorText(stringResource(R.string.sheet_batch), Color.argb(palette.muted), 16,
                                Modifier.weight(1f), italic = true)
                            if (WindowInsets.ime.getBottom(LocalDensity.current) > 0) {
                                EditorButton(stringResource(R.string.sheet_apply), palette,
                                    { onAction(TaskEditorAction.applyStepDetail()) },
                                    Modifier.testTag("sheet:add-names"))
                            }
                        }
                        EditorStepFields(step, !once, palette, layout, state.feedback.issues,
                            requestInitialFocus = nav.addingSteps, multilineNote = true,
                            showQuestion = false, batch = nav.addingSteps,
                            allowedDays = if (draft.recurrence == Recurrence.WEEKDAYS) draft.weekdayMask else 0x7f) {
                            onAction(TaskEditorAction.changeStep(step.id, it))
                        }
                        val i = rows.indexOfFirst { it.id == step.id }
                        if (i >= 0 && rows.size > 1) Row {
                            if (i > 0) MoveButton(R.string.editor_move_up_symbol,
                                stringResource(R.string.a11y_editor_move_up_step, step.text), palette) {
                                onAction(TaskEditorAction.moveStep(step.id, rows[i - 1].id, false))
                            }
                            if (i < rows.lastIndex) MoveButton(R.string.editor_move_down_symbol,
                                stringResource(R.string.a11y_editor_move_down_step, step.text), palette) {
                                onAction(TaskEditorAction.moveStep(step.id, rows[i + 1].id, true))
                            }
                        }
                        ChipFlow(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            EditorButton(stringResource(if (nav.addingSteps) R.string.editor_cancel else R.string.step_remove),
                                palette, { onAction(TaskEditorAction.removeStep(step.id)) },
                                destructive = !nav.addingSteps)
                            EditorButton(stringResource(if (nav.addingSteps) R.string.sheet_apply else R.string.sheet_done),
                                palette, { onAction(TaskEditorAction.applyStepDetail()) }, primary = true)
                        }
                    }
                }
                if (nav.addingSteps) draft.steps.find { it.id == expanded }?.let { Fields(it) }
                if (week != null) WeekHeading(week, offset, palette, layout.compact) { offset = it }
                SheetRows(rows, expanded, week, drag, scroll, layout.compact, palette, formatter, onAction) {
                    Fields(it)
                }
                if (rows.isEmpty() && !nav.addingSteps)
                    EditorText(stringResource(R.string.sheet_no_steps), Color.argb(palette.muted), 16,
                        Modifier.padding(12.dp), serif = false)
                if (!once && rows.any { it.cadenceMode == StepCadenceMode.INTERVAL })
                    EditorText(stringResource(R.string.sheet_interval), Color.argb(palette.muted), 14,
                        Modifier.padding(8.dp), serif = false)
            }
        }
        SheetHistory(sheet?.history, palette, layout.compact)
    }
    if (state.feedback.storageError.isNotEmpty())
        EditorText(state.feedback.storageError, Color.argb(palette.bad), 15, frame, serif = false)
    Row(frame.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        EditorButton(stringResource(if (state.saving) R.string.update_busy else R.string.action_save),
            palette, { onAction(TaskEditorAction.save()) }, Modifier.testTag("task-editor:primary"),
            primary = true, enabled = !state.saving)
        if (!state.saving) EditorButton(stringResource(R.string.sheet_undo), palette,
            { onAction(TaskEditorAction.undo()) }, enabled = sheet?.canUndo == true)
    }
}

internal enum class SheetSymbol { PENCIL, UP, DOWN }

@Composable
internal fun SheetIcon(palette: DayPalette, symbol: SheetSymbol) {
    Canvas(Modifier.padding(horizontal = 6.dp).size(18.dp)) {
        fun line(x: Float, y: Float, endX: Float, endY: Float) = drawLine(
            Color.argb(palette.muted), Offset(size.width * x, size.height * y),
            Offset(size.width * endX, size.height * endY), 1.6.dp.toPx(), StrokeCap.Round)
        if (symbol == SheetSymbol.PENCIL) {
            line(.12f,.88f,.18f,.63f)
            line(.18f,.63f,.73f,.08f)
            line(.73f,.08f,.92f,.27f)
            line(.92f,.27f,.37f,.82f)
            line(.37f,.82f,.12f,.88f)
            line(.6f,.21f,.79f,.4f)
        } else {
            val y = if (symbol == SheetSymbol.DOWN) .36f else .64f
            line(.24f,y,.5f,1f-y)
            line(.5f,1f-y,.76f,y)
        }
    }
}

@Composable
internal fun SheetRule(palette: DayPalette) {
    Spacer(Modifier.fillMaxWidth().height(1.dp).background(Color.argb(palette.leaf1Edge)))
}

package de.thonktank.autosecretary.presentation.editor

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.ValidationIssue
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.RestTimerPolicy
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepAmountKind
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter

@Composable
internal fun EditorStepsPage(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    formatter: TaskEditorTextFormatter,
    dispatcher: TaskEditorComposeDispatcher,
) {
    Question(R.string.editor_frage_schritte, palette)
    state.draft.steps.forEachIndexed { index, step ->
        CollapsedStep(state, step, index, palette, formatter, dispatcher)
    }
    val addLabel = stringResource(R.string.step_add)
    val addShape = leafShape(10, 64, 10, 64)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .height(52.dp)
            .drawBehind {
                drawRoundRect(
                    color = Color.argb(palette.dot),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
                    style = Stroke(
                        width = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(6.dp.toPx(), 5.dp.toPx()),
                        ),
                    ),
                )
            }
            .clickable(role = Role.Button) {
                dispatcher.emit(TaskEditorStateReducer.addStep(state))
            }
            .semantics {
                role = Role.Button
                contentDescription = addLabel
            }
            .testTag("task-editor:add-step")
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        EditorText(
            stringResource(R.string.editor_step_add_label, addLabel),
            Color.argb(palette.ink2),
            15,
            serif = false,
        )
    }
}

@Composable
private fun CollapsedStep(
    state: EditorUiState,
    step: EditorStepState,
    index: Int,
    palette: DayPalette,
    formatter: TaskEditorTextFormatter,
    dispatcher: TaskEditorComposeDispatcher,
) {
    val title = step.text.ifEmpty { stringResource(R.string.step_name_hint) }
    val meta = formatter.stepMeta(step)
    val accessibleMeta = meta.ifEmpty { stringResource(R.string.editor_summary_empty) }
    val description = stringResource(R.string.a11y_editor_step_row, index + 1, title, accessibleMeta)
    val up = stringResource(R.string.a11y_editor_move_up_step, title)
    val down = stringResource(R.string.a11y_editor_move_down_step, title)
    val error = stepHasAnyIssue(state, step.id)
    val even = index % 2 == 0
    LeafSurface(
        palette = palette,
        level = 2,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).testTag("task-editor:step:${step.id}"),
        rotation = if (even) -.8f else .9f,
        topStart = if (even) 56 else 8,
        topEnd = if (even) 8 else 56,
        bottomEnd = if (even) 56 else 8,
        bottomStart = if (even) 8 else 56,
        clickableLabel = description,
        onClick = { dispatcher.emit(TaskEditorStateReducer.expandStep(state, step.id)) },
        padding = PaddingValues(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 12.dp),
        fillOverride = if (error) Color.argb(palette.bad).copy(alpha = .10f) else null,
        edgeOverride = if (error) Color.argb(palette.bad) else null,
        strokeWidth = if (error) 2.dp else 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().semantics {
                customActions = listOf(
                    CustomAccessibilityAction(up) {
                        moveStep(state, index, index - 1, dispatcher)
                        true
                    },
                    CustomAccessibilityAction(down) {
                        moveStep(state, index, index + 1, dispatcher)
                        true
                    },
                )
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EditorText((index + 1).toString(), Color.argb(palette.muted), 16, italic = true)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                EditorText(
                    title,
                    Color.argb(if (error) palette.bad else palette.ink),
                    19,
                    maxLines = 1,
                )
                if (meta.isNotEmpty()) {
                    EditorText(meta, Color.argb(palette.muted), 14, italic = true, maxLines = 1)
                }
            }
            MoveButton(R.string.editor_move_up_symbol, up, palette) {
                moveStep(state, index, index - 1, dispatcher)
            }
            MoveButton(R.string.editor_move_down_symbol, down, palette) {
                moveStep(state, index, index + 1, dispatcher)
            }
        }
    }
}

@Composable
private fun MoveButton(
    @StringRes symbol: Int,
    description: String,
    palette: DayPalette,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(48.dp)
            .height(48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = description
            },
        contentAlignment = Alignment.Center,
    ) {
        EditorText(stringResource(symbol), Color.argb(palette.dot), 15, serif = false)
    }
}

@Composable
internal fun EditorStepDetailPage(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    dispatcher: TaskEditorComposeDispatcher,
) {
    val index = dispatcher.expandedIndex()
    if (index < 0) return
    val step = state.draft.steps[index]
    EditorStepFields(step,
        state.draft.recurrence != Recurrence.ONCE,
        palette, layout, state.feedback.issues) { update ->
        dispatcher.emit(TaskEditorStateReducer.updateStep(state, index, update))
    }
}

@Composable
internal fun EditorStepFields(
    step: EditorStepState,
    showCadence: Boolean,
    palette: DayPalette,
    layout: EditorLayout,
    issues: Set<ValidationIssue>,
    requestInitialFocus: Boolean = false,
    multilineNote: Boolean = false,
    showQuestion: Boolean = true,
    onChange: (EditorStepState) -> Unit,
) {
    val titleError = issues.contains(ValidationIssue.step(ValidationIssue.Field.STEP_TITLE, step.id))
    val titleFocus = remember(step.id) { FocusRequester() }
    val focusedInput = LocalEditorFocusedInputTag.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val keyboard = LocalSoftwareKeyboardController.current
    var initialFocusPending by remember(step.id) {
        mutableStateOf(requestInitialFocus && focusedInput.value == null)
    }
    LaunchedEffect(titleError, step.id, windowFocused) {
        if (windowFocused && (titleError || initialFocusPending)) {
            titleFocus.requestFocus()
            if (requestInitialFocus) keyboard?.show()
            initialFocusPending = false
        }
    }
    if (showQuestion) Question(R.string.editor_frage_schritt, palette)
    EditorInput(
        value = step.text,
        onValueChange = { onChange(step.withText(it)) },
        palette = palette,
        modifier = Modifier.fillMaxWidth().padding(top = if (showQuestion) 22.dp else 8.dp).height(48.dp),
        hint = stringResource(R.string.step_name_hint),
        error = titleError,
        focusRequester = titleFocus,
        tag = focusTag("title", step.id),
    )
    if (titleError) {
        ErrorText(R.string.err_step_empty, palette)
    }
    if (showCadence) {
        StepCadence(step, palette, layout, issues, onChange)
    }
    Label(R.string.step_amount_label, palette, Modifier.padding(top = 24.dp, bottom = 10.dp))
    ChipFlow {
        amountChoices.forEach { (label, kind) ->
            EditorChip(label, step.prescription.amount.kind() == kind, palette) {
                onChange(step.withAmount(selectedAmount(kind, step.prescription.amount)))
            }
        }
    }
    AmountInputs(step, palette, onChange)
    if (step.prescription.amount is StepAmount.SetsReps) {
        RestTimerInputs(step, palette, onChange)
    }
    if (issues.contains(ValidationIssue.step(ValidationIssue.Field.STEP_AMOUNT, step.id))) {
        ErrorText(R.string.err_amount_zero, palette)
    }
    EditorStepNoteField(step.id, step.note, palette, multilineNote) {
        onChange(step.withNote(it))
    }
}

/** Shared note input, including a note-only draft with no source template. */
@Composable
internal fun EditorStepNoteField(
    stepId: String,
    note: String,
    palette: DayPalette,
    multiline: Boolean,
    requestInitialFocus: Boolean = false,
    onChange: (String) -> Unit,
) {
    val noteFocus = remember(stepId) { FocusRequester() }
    val focusedInput = LocalEditorFocusedInputTag.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val keyboard = LocalSoftwareKeyboardController.current
    var initialFocusPending by remember(stepId) {
        mutableStateOf(requestInitialFocus && focusedInput.value == null)
    }
    LaunchedEffect(stepId, windowFocused) {
        if (windowFocused && initialFocusPending) {
            noteFocus.requestFocus()
            keyboard?.show()
            initialFocusPending = false
        }
    }
    Label(R.string.step_note_label, palette, Modifier.padding(top = 24.dp, bottom = 4.dp))
    EditorInput(
        value = note,
        onValueChange = onChange,
        palette = palette,
        modifier = Modifier.fillMaxWidth().then(if (multiline) Modifier else Modifier.height(48.dp)),
        multiline = multiline,
        hint = stringResource(R.string.field_note_hint),
        focusRequester = noteFocus,
        tag = focusTag("note", stepId),
    )
}

@Composable
private fun StepCadence(
    step: EditorStepState,
    palette: DayPalette,
    layout: EditorLayout,
    issues: Set<ValidationIssue>,
    onChange: (EditorStepState) -> Unit,
) {
    Label(R.string.editor_label_tage_frage, palette, Modifier.padding(top = 24.dp, bottom = 10.dp))
    ChipFlow {
        cadenceChoices.forEach { (label, cadence) ->
            EditorChip(label, step.cadenceMode == cadence, palette) {
                onChange(step.withCadenceMode(cadence))
            }
        }
    }
    when (step.cadenceMode) {
        StepCadenceMode.WEEKDAYS -> WeekdayPicker(
            mask = step.weekdayMask,
            columns = layout.weekdayColumns,
            palette = palette,
            modifier = Modifier.padding(top = 14.dp),
        ) {
            if (it != 0) onChange(step.withWeekdayMask(it))
        }
        StepCadenceMode.INTERVAL -> {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorInput(
                    value = step.intervalDays?.toString().orEmpty(),
                    onValueChange = {
                        onChange(step.withIntervalDays(it.toIntOrNull()))
                    },
                    palette = palette,
                    modifier = Modifier.width(96.dp),
                    number = true,
                    error = issues.contains(ValidationIssue.step(ValidationIssue.Field.STEP_INTERVAL, step.id)),
                    tag = focusTag("interval", step.id),
                )
                Label(R.string.editor_interval_unit, palette, Modifier.padding(start = 12.dp))
            }
            if (issues.contains(ValidationIssue.step(ValidationIssue.Field.STEP_INTERVAL, step.id))) {
                ErrorText(R.string.err_interval_zero, palette)
            }
        }
        else -> Unit
    }
}

@Composable
private fun AmountInputs(
    step: EditorStepState,
    palette: DayPalette,
    onChange: (EditorStepState) -> Unit,
) {
    when (val amount = step.prescription.amount) {
        is StepAmount.None -> Unit
        is StepAmount.SetsReps -> Row(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            NumberInput(
                amount.sets,
                R.string.amount_sets_unit,
                palette,
                { value ->
                    onChange(
                        step.withAmount(StepAmount.setsReps(value ?: 0, amount.repetitions)),
                    )
                },
                Modifier.weight(1f),
                focusTag("sets", step.id),
            )
            EditorText(
                stringResource(R.string.editor_multiply),
                Color.argb(palette.muted),
                22,
                Modifier.width(34.dp).padding(bottom = 17.dp),
            )
            NumberInput(
                amount.repetitions,
                R.string.amount_reps_unit,
                palette,
                { value ->
                    onChange(
                        step.withAmount(StepAmount.setsReps(amount.sets, value ?: 0)),
                    )
                },
                Modifier.weight(1f),
                focusTag("repetitions", step.id),
            )
        }
        is StepAmount.Repetitions -> NumberInput(
            amount.repetitions,
            R.string.amount_reps_unit,
            palette,
            { value -> onChange(step.withAmount(StepAmount.repetitions(value ?: 0))) },
            Modifier.fillMaxWidth().padding(top = 12.dp),
            focusTag("repetitions", step.id),
        )
        is StepAmount.Duration -> DurationInputs(
            minutes = amount.seconds / 60,
            seconds = amount.seconds % 60,
            palette = palette,
            minuteTag = focusTag("duration-minutes", step.id),
            secondTag = focusTag("duration-seconds", step.id),
        ) { minutes, seconds ->
            onChange(step.withAmount(StepAmount.duration(minutes * 60 + seconds)))
        }
    }
}

@Composable
private fun RestTimerInputs(
    step: EditorStepState,
    palette: DayPalette,
    onChange: (EditorStepState) -> Unit,
) {
    Label(R.string.step_rest_timer_label, palette, Modifier.padding(top = 20.dp, bottom = 10.dp))
    ChipFlow {
        EditorChip(R.string.rest_timer_inherit, step.prescription.rest.mode == RestTimerPolicy.Mode.INHERIT, palette) {
            onChange(step.withRestTimerPolicy(RestTimerPolicy.inherit()))
        }
        EditorChip(R.string.rest_timer_custom, step.prescription.rest.mode == RestTimerPolicy.Mode.CUSTOM, palette) {
            onChange(step.withRestTimerPolicy(RestTimerPolicy.custom(60)))
        }
        EditorChip(R.string.rest_timer_off, step.prescription.rest.mode == RestTimerPolicy.Mode.OFF, palette) {
            onChange(step.withRestTimerPolicy(RestTimerPolicy.off()))
        }
    }
    if (step.prescription.rest.mode == RestTimerPolicy.Mode.CUSTOM) {
        val total = step.prescription.rest.customSeconds ?: 60
        DurationInputs(
            minutes = total / 60,
            seconds = total % 60,
            palette = palette,
            minuteTag = focusTag("rest-minutes", step.id),
            secondTag = focusTag("rest-seconds", step.id),
        ) { minutes, seconds ->
            val value = (minutes * 60 + seconds).coerceAtLeast(1)
            onChange(step.withRestTimerPolicy(RestTimerPolicy.custom(value)))
        }
    }
}

@Composable
private fun DurationInputs(
    minutes: Int,
    seconds: Int,
    palette: DayPalette,
    minuteTag: String,
    secondTag: String,
    onChange: (Int, Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        NumberInput(
            minutes,
            R.string.amount_minutes_unit,
            palette,
            { onChange((it ?: 0).coerceAtLeast(0), seconds) },
            Modifier.weight(1f),
            minuteTag,
        )
        NumberInput(
            seconds,
            R.string.amount_seconds_unit,
            palette,
            { onChange(minutes, (it ?: 0).coerceIn(0, 59)) },
            Modifier.weight(1f),
            secondTag,
        )
    }
}

private fun moveStep(
    state: EditorUiState,
    from: Int,
    to: Int,
    dispatcher: TaskEditorComposeDispatcher,
) {
    val bounded = to.coerceIn(0, state.draft.steps.lastIndex)
    val next = TaskEditorStateReducer.moveStep(state, from, bounded)
    if (next !== state) dispatcher.emit(next)
}

private fun stepHasAnyIssue(state: EditorUiState, stepId: String): Boolean =
    state.hasStepIssue(ValidationIssue.Field.STEP_TITLE, stepId) ||
            state.hasStepIssue(ValidationIssue.Field.STEP_AMOUNT, stepId) ||
            state.hasStepIssue(ValidationIssue.Field.STEP_INTERVAL, stepId)

private fun EditorUiState.hasStepIssue(field: ValidationIssue.Field, stepId: String): Boolean =
    feedback.issues.contains(ValidationIssue.step(field, stepId))

private fun focusTag(field: String, stepId: String): String = "step:$stepId:$field"

private fun selectedAmount(kind: StepAmountKind, previous: StepAmount): StepAmount = when (kind) {
    StepAmountKind.SETS_REPS -> if (previous is StepAmount.SetsReps) previous else StepAmount.setsReps(3, 12)
    StepAmountKind.REPS -> if (previous is StepAmount.Repetitions) previous else StepAmount.repetitions(12)
    StepAmountKind.DURATION -> if (previous is StepAmount.Duration) previous else StepAmount.duration(45)
    StepAmountKind.NONE -> StepAmount.none()
}

private val amountChoices = listOf(
    R.string.amount_none to StepAmountKind.NONE,
    R.string.amount_sets_reps to StepAmountKind.SETS_REPS,
    R.string.amount_reps to StepAmountKind.REPS,
    R.string.amount_duration to StepAmountKind.DURATION,
)


private val cadenceChoices = listOf(
    R.string.editor_tage_immer to StepCadenceMode.ALWAYS,
    R.string.editor_tage_feste to StepCadenceMode.WEEKDAYS,
    R.string.editor_tage_intervall to StepCadenceMode.INTERVAL,
)

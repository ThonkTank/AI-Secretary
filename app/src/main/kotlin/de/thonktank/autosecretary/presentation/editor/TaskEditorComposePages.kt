package de.thonktank.autosecretary.presentation.editor

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.widget.EditText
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.Utf16
import de.thonktank.autosecretary.ValidationIssue
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskTitle
import de.thonktank.autosecretary.domain.model.TimeOfDay
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun EditorPageContent(
    state: EditorUiState,
    palette: DayPalette,
    today: LocalDate,
    layout: EditorLayout,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        when {
            state.navigation.expandedStepId != null -> EditorStepDetailPage(
                state,
                palette,
                layout,
                onAction,
            )
            state.navigation.page == EditorUiState.Page.TITLE -> EditorTitlePage(state, palette, today, onAction)
            state.navigation.page == EditorUiState.Page.SCHEDULE -> EditorSchedulePage(state, palette, layout, onAction)
            state.navigation.page == EditorUiState.Page.STEPS -> EditorStepsPage(state, palette, layout, formatter, onAction)
            else -> EditorSummaryPage(state, palette, formatter, onAction)
        }
    }
}

@Composable
internal fun EditorTitlePage(
    state: EditorUiState,
    palette: DayPalette,
    today: LocalDate,
    onAction: (TaskEditorAction) -> Unit,
    inline: Boolean = false,
) {
    val titleError = state.hasIssue(ValidationIssue.Field.TITLE)
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(titleError) { if (titleError) titleFocus.requestFocus() }
    if (!inline) Question(R.string.editor_frage_titel, palette)
    EditorInput(
        value = state.draft.title,
        onValueChange = { onAction(TaskEditorAction.title(Utf16.prefix(it, TaskTitle.MAX_LENGTH))) },
        palette = palette,
        modifier = Modifier.fillMaxWidth().padding(top = if (inline) 0.dp else 20.dp).heightIn(min = 52.dp),
        hint = stringResource(R.string.field_title_hint),
        error = titleError,
        textSize = 25,
        serif = true,
        focusRequester = titleFocus,
        tag = "task:title",
    )
    if (titleError) {
        if (TaskTitle.normalize(state.draft.title).isEmpty()) {
            ErrorText(R.string.err_title_empty, palette)
        } else {
            ErrorText(R.string.err_title_long, palette, TaskTitle.MAX_LENGTH)
        }
    }
    Label(R.string.field_note_label, palette, Modifier.padding(top = 26.dp, bottom = 4.dp))
    EditorInput(
        value = state.draft.note,
        onValueChange = { onAction(TaskEditorAction.note(it)) },
        palette = palette,
        modifier = Modifier.fillMaxWidth(),
        hint = stringResource(R.string.field_note_hint),
        multiline = true,
        tag = "task:note",
    )
    if (!inline) BoundOrDeadline(state, palette, today, onAction)
}

@Composable
internal fun BoundOrDeadline(
    state: EditorUiState,
    palette: DayPalette,
    today: LocalDate,
    onAction: (TaskEditorAction) -> Unit,
) {
    val context = LocalContext.current
    Label(
        if (state.draft.recurrence == Recurrence.ONCE) R.string.editor_label_deadline
        else R.string.field_bound_label,
        palette,
        Modifier.padding(top = 26.dp, bottom = 10.dp),
    )
    ChipFlow {
        if (state.draft.recurrence == Recurrence.ONCE) {
            EditorChip(R.string.deadline_none, state.draft.deadlineOn == null, palette) {
                onAction(TaskEditorAction.deadline(null))
            }
            EditorChip(R.string.deadline_today, state.draft.deadlineOn == today, palette) {
                onAction(TaskEditorAction.deadline(today))
            }
            EditorChip(R.string.deadline_tomorrow, state.draft.deadlineOn == today.plusDays(1), palette) {
                onAction(TaskEditorAction.deadline(today.plusDays(1)))
            }
            val custom = state.draft.deadlineOn != null && state.draft.deadlineOn != today &&
                    state.draft.deadlineOn != today.plusDays(1)
            EditorChip(R.string.deadline_date, custom, palette) {
                pickDate(context, state.draft.deadlineOn ?: today, today) {
                    onAction(TaskEditorAction.deadline(it))
                }
            }
        } else {
            EditorChip(R.string.bound_forever, state.draft.boundKind == TaskBoundKind.FOREVER, palette) {
                onAction(TaskEditorAction.boundKind(TaskBoundKind.FOREVER))
            }
            EditorChip(R.string.bound_until, state.draft.boundKind == TaskBoundKind.UNTIL_DATE, palette) {
                onAction(TaskEditorAction.boundKind(TaskBoundKind.UNTIL_DATE))
            }
            EditorChip(R.string.bound_weeks, state.draft.boundKind == TaskBoundKind.FOR_WEEKS, palette) {
                onAction(TaskEditorAction.boundKind(TaskBoundKind.FOR_WEEKS))
            }
            EditorChip(R.string.bound_times, state.draft.boundKind == TaskBoundKind.N_TIMES, palette) {
                onAction(TaskEditorAction.boundKind(TaskBoundKind.N_TIMES))
            }
        }
    }
    when {
        state.draft.recurrence == Recurrence.ONCE && state.draft.deadlineOn != null -> ValueLeaf(
            stringResource(R.string.bound_until_value, state.draft.deadlineOn.formatGerman()),
            palette,
        ) {
            pickDate(context, state.draft.deadlineOn, today) {
                onAction(TaskEditorAction.deadline(it))
            }
        }
        state.draft.boundKind == TaskBoundKind.UNTIL_DATE && state.draft.recurrence != Recurrence.ONCE -> {
            val value = state.draft.boundUntilOn ?: today
            ValueLeaf(stringResource(R.string.bound_until_value, value.formatGerman()), palette) {
                pickDate(context, value, today) {
                    onAction(TaskEditorAction.boundDate(it))
                }
            }
        }
        state.draft.boundKind == TaskBoundKind.FOR_WEEKS && state.draft.recurrence != Recurrence.ONCE -> {
            val weeks = state.draft.boundWeeks?.coerceAtLeast(1) ?: 1
            ValueLeaf(
                stringResource(R.string.bound_weeks_value, weeks,
                    (state.draft.boundUntilOn ?: today.plusWeeks(weeks.toLong())).formatGerman()),
                palette,
            ) {
                pickNumber(context, weeks) {
                    onAction(TaskEditorAction.boundWeeks(it))
                }
            }
        }
        state.draft.boundKind == TaskBoundKind.N_TIMES && state.draft.recurrence != Recurrence.ONCE -> {
            val count = state.draft.remainingCount ?: 1
            ValueLeaf(stringResource(R.string.bound_times_value, count), palette) {
                pickNumber(context, count.coerceAtLeast(1)) {
                    onAction(TaskEditorAction.boundCount(it))
                }
            }
        }
    }
    if (state.hasIssue(ValidationIssue.Field.BOUND)) ErrorText(R.string.err_until_past, palette)
}

@Composable
private fun ValueLeaf(text: String, palette: DayPalette, onClick: () -> Unit) {
    val description = stringResource(R.string.a11y_editor_value_row, text, stringResource(R.string.editor_change))
    LeafSurface(
        palette = palette,
        level = 3,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
        clickableLabel = description,
        onClick = onClick,
        padding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            EditorText(text, Color.argb(palette.ink2), 17, Modifier.weight(1f))
            EditorText(stringResource(R.string.editor_change), Color.argb(palette.accent), 14, italic = true)
        }
    }
}

@Composable
internal fun EditorSchedulePage(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    onAction: (TaskEditorAction) -> Unit,
    inline: Boolean = false,
) {
    if (inline) Label(R.string.sheet_rhythm, palette, Modifier.padding(top = 18.dp))
    else Question(R.string.editor_frage_rhythmus, palette)
    ChipFlow(Modifier.padding(top = if (inline) 8.dp else 24.dp)) {
        recurrenceChoices.forEach { (label, value) ->
            EditorChip(label, state.draft.recurrence == value, palette) {
                if (state.draft.recurrence != value) onAction(TaskEditorAction.recurrence(value))
            }
        }
    }
    when (state.draft.recurrence) {
        Recurrence.WEEKDAYS -> {
            WeekdayPicker(
                mask = state.draft.weekdayMask,
                columns = layout.weekdayColumns,
                narrowChips = inline,
                palette = palette,
                modifier = Modifier.padding(top = 14.dp),
            ) {
                onAction(TaskEditorAction.toggleWeekday(it))
            }
            if (state.hasIssue(ValidationIssue.Field.WEEKDAYS)) ErrorText(R.string.err_weekdays_empty, palette)
        }
        Recurrence.INTERVAL -> {
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EditorInput(
                    value = state.draft.intervalDays.toString(),
                    onValueChange = {
                        onAction(TaskEditorAction.interval(it.toIntOrNull() ?: 0))
                    },
                    palette = palette,
                    modifier = Modifier.width(96.dp),
                    number = true,
                    error = state.hasIssue(ValidationIssue.Field.INTERVAL),
                    tag = "task:interval",
                )
                Label(R.string.editor_interval_unit, palette, Modifier.padding(start = 12.dp))
            }
            if (state.hasIssue(ValidationIssue.Field.INTERVAL)) ErrorText(R.string.err_interval_zero, palette)
        }
        else -> Unit
    }
    Label(R.string.field_timeofday_label, palette, Modifier.padding(top = 24.dp, bottom = 10.dp))
    ChipFlow {
        timeChoices.forEach { (label, value) ->
            val selected = if (state.draft.recurrence == Recurrence.ONCE) state.draft.slot == value.slot
                else state.draft.timeOfDayMask and value.bit != 0
            EditorChip(label, selected, palette) { onAction(TaskEditorAction.toggleTime(value)) }
        }
    }
    if (state.draft.recurrence != Recurrence.ONCE) {
        if (state.hasIssue(ValidationIssue.Field.TIMES)) ErrorText(R.string.err_timeofday_empty, palette)
        Label(R.string.field_backlog_label, palette, Modifier.padding(top = 26.dp, bottom = 8.dp))
        ChipFlow {
            EditorChip(
                R.string.backlog_collapse,
                state.draft.missedOccurrenceMode == MissedOccurrenceMode.COLLAPSE,
                palette,
            ) {
                onAction(TaskEditorAction.missedOccurrences(MissedOccurrenceMode.COLLAPSE))
            }
            EditorChip(
                R.string.backlog_accumulate,
                state.draft.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE,
                palette,
            ) {
                onAction(TaskEditorAction.missedOccurrences(MissedOccurrenceMode.ACCUMULATE))
            }
        }
        EditorText(
            stringResource(R.string.field_backlog_description),
            Color.argb(palette.muted),
            14,
            Modifier.padding(top = 7.dp),
            serif = false,
        )
    }
    DurationPicker(state, palette, onAction)
}

@Composable
private fun DurationPicker(
    state: EditorUiState,
    palette: DayPalette,
    onAction: (TaskEditorAction) -> Unit,
) {
    Label(R.string.field_duration_label, palette, Modifier.padding(top = 24.dp, bottom = 10.dp))
    val fixed = listOf(15 to R.string.duration_15, 30 to R.string.duration_30,
        45 to R.string.duration_45, 60 to R.string.duration_60)
    val custom = state.draft.estimatedMinutes != null && fixed.none { it.first == state.draft.estimatedMinutes }
    val durationFocus = remember { FocusRequester() }
    val durationError = state.hasIssue(ValidationIssue.Field.DURATION)
    LaunchedEffect(durationError, custom) {
        if (durationError && custom) durationFocus.requestFocus()
    }
    ChipFlow {
        fixed.forEach { (minutes, label) ->
            EditorChip(label, state.draft.estimatedMinutes == minutes, palette) {
                onAction(TaskEditorAction.duration(minutes))
            }
        }
        EditorChip(R.string.duration_custom, custom, palette) {
            onAction(TaskEditorAction.customDuration())
        }
    }
    if (custom) {
        NumberInput(
            value = state.draft.estimatedMinutes,
            unit = R.string.duration_custom_unit,
            palette = palette,
            onValueChange = { onAction(TaskEditorAction.duration(it)) },
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            tag = "task:duration",
            focusRequester = durationFocus,
        )
    }
    if (durationError) ErrorText(R.string.err_duration_zero, palette)
}

@Composable
private fun EditorSummaryPage(
    state: EditorUiState,
    palette: DayPalette,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
) {
    val titleDescription = stringResource(
        R.string.a11y_editor_summary_row,
        stringResource(R.string.field_title_label),
        state.draft.title,
        stringResource(R.string.editor_change),
    )
    LeafSurface(
        palette = palette,
        modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp),
        rotation = -.7f,
        clickableLabel = titleDescription,
        onClick = { onAction(TaskEditorAction.navigate(EditorUiState.Page.TITLE, true)) },
        padding = PaddingValues(horizontal = 26.dp, vertical = 24.dp),
    ) {
        Column {
            EditorText(state.draft.title, Color.argb(palette.ink), 30)
            EditorText(
                formatter.summaryLine(state),
                Color.argb(palette.muted),
                16,
                Modifier.padding(top = 8.dp),
                italic = true,
            )
        }
    }
    val rows = mutableListOf(
        SummaryItem(R.string.field_rhythm_label, formatter.rhythm(state), EditorUiState.Page.SCHEDULE),
        SummaryItem(R.string.field_timeofday_label, formatter.time(state), EditorUiState.Page.SCHEDULE),
        SummaryItem(R.string.field_duration_label, formatter.duration(state), EditorUiState.Page.SCHEDULE),
        SummaryItem(
            if (state.draft.recurrence == Recurrence.ONCE) R.string.editor_label_deadline else R.string.field_bound_label,
            formatter.bound(state),
            EditorUiState.Page.TITLE,
        ),
        SummaryItem(R.string.field_steps_label, formatter.steps(state), EditorUiState.Page.STEPS),
    )
    rows += SummaryItem(
        R.string.field_note_label,
        state.draft.note.ifEmpty { formatter.empty() },
        EditorUiState.Page.TITLE,
    )
    rows.forEachIndexed { index, item ->
        SummaryRow(item, index, palette) { onAction(TaskEditorAction.navigate(item.page, true)) }
    }
}

@Composable
private fun SummaryRow(item: SummaryItem, index: Int, palette: DayPalette, onClick: () -> Unit) {
    val label = stringResource(item.label)
    val description = stringResource(
        R.string.a11y_editor_summary_row,
        label,
        item.value,
        stringResource(R.string.editor_change),
    )
    val even = index % 2 == 0
    LeafSurface(
        palette = palette,
        level = if (item.label == R.string.field_note_label) 3 else 2,
        modifier = Modifier.fillMaxWidth().padding(bottom = 9.dp),
        rotation = floatArrayOf(1.1f, -1.5f, .8f, -.7f, 1.4f, -1f, .7f)[index % 7],
        topStart = if (even) 8 else 56,
        topEnd = if (even) 56 else 8,
        bottomEnd = if (even) 8 else 56,
        bottomStart = if (even) 56 else 8,
        clickableLabel = description,
        onClick = onClick,
        padding = PaddingValues(start = 16.dp, top = 9.dp, end = 14.dp, bottom = 9.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                EditorText(label, Color.argb(palette.muted), 14, italic = true)
                EditorText(item.value, Color.argb(palette.ink2), 18, maxLines = 1)
            }
            EditorText(stringResource(R.string.editor_change), Color.argb(palette.accent), 14, italic = true)
        }
    }
}

@Composable
internal fun WeekdayPicker(
    mask: Int,
    columns: Int,
    palette: DayPalette,
    modifier: Modifier = Modifier,
    allowed: Int = 0x7f,
    narrowChips: Boolean = false,
    onToggle: (Int) -> Unit,
) {
    val labels = listOf(
        R.string.day_mon, R.string.day_tue, R.string.day_wed, R.string.day_thu,
        R.string.day_fri, R.string.day_sat, R.string.day_sun,
    )
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { label ->
                    val index = labels.indexOf(label)
                    EditorChip(
                        label = label,
                        selected = mask and (1 shl index) != 0,
                        palette = palette,
                        onClick = { onToggle(1 shl index) },
                        horizontalPadding = if (narrowChips) 2.dp else 16.dp,
                        enabled = allowed and (1 shl index) != 0,
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

private fun EditorUiState.hasIssue(field: ValidationIssue.Field): Boolean =
    feedback.issues.contains(ValidationIssue.task(field))

private data class SummaryItem(
    @param:StringRes val label: Int,
    val value: String,
    val page: EditorUiState.Page,
)

private val recurrenceChoices = listOf(
    R.string.rhythm_once to Recurrence.ONCE,
    R.string.rhythm_daily to Recurrence.DAILY,
    R.string.rhythm_weekdays to Recurrence.WEEKDAYS,
    R.string.rhythm_every_n to Recurrence.INTERVAL,
)

private val timeChoices = listOf(
    R.string.tod_morning to TimeOfDay.MORNING,
    R.string.tod_noon to TimeOfDay.MIDDAY,
    R.string.tod_evening to TimeOfDay.EVENING,
    R.string.tod_night to TimeOfDay.NIGHT,
)

private fun LocalDate.formatGerman(): String = "%02d.%02d.".format(dayOfMonth, monthValue)

private fun pickDate(
    context: android.content.Context,
    initial: LocalDate,
    minimum: LocalDate,
    onSelected: (LocalDate) -> Unit,
) {
    val value = if (initial.isBefore(minimum)) minimum else initial
    DatePickerDialog(
        context,
        { _, year, month, day -> onSelected(LocalDate.of(year, month + 1, day)) },
        value.year,
        value.monthValue - 1,
        value.dayOfMonth,
    ).apply {
        datePicker.minDate = minimum.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.show()
}

private fun pickNumber(context: android.content.Context, initial: Int, onSelected: (Int) -> Unit) {
    val input = EditText(context).apply {
        inputType = android.text.InputType.TYPE_CLASS_NUMBER
        setText(initial.coerceAtLeast(1).toString())
        setSelectAllOnFocus(true)
    }
    AlertDialog.Builder(context)
        .setView(input)
        .setPositiveButton(R.string.step_apply) { _, _ ->
            onSelected(input.text.toString().toIntOrNull()?.coerceAtLeast(1) ?: 1)
        }
        .setNegativeButton(R.string.ask_delete_keep, null)
        .show()
}

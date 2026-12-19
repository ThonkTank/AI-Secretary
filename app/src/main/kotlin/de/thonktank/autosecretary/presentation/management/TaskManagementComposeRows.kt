package de.thonktank.autosecretary.presentation.management

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog.Placement
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import java.time.format.DateTimeFormatter

@Composable
internal fun TaskManagementComposeRow(
    row: TaskManagementRow,
    state: TaskManagementUiState,
    palette: DayPalette,
    dispatcher: TaskManagementComposeDispatcher,
    callbacks: TaskManagementComposeCallbacks,
    dropIndicator: Boolean,
    selectedSwapStep: String?,
    onSelectSwap: (String?) -> Unit,
    onOpenTaskMenu: (String) -> Unit,
    rowModifier: Modifier = Modifier,
) {
    val modifier = rowModifier
        .fillMaxWidth()
        .testTag("all-tasks:row:${row.key}")
        .dropIndicator(palette, dropIndicator)
    when (row.kind) {
        TaskManagementRow.Kind.TASK_HEADER -> TaskHeaderRow(
            row, state.isExpanded(row.placement), palette, callbacks, onOpenTaskMenu, modifier,
        )
        TaskManagementRow.Kind.STEP_TARGET -> StepTargetRow(modifier, dropIndicator)
        TaskManagementRow.Kind.STEP -> StepRow(
            row,
            palette,
            dispatcher,
            callbacks,
            selectedSwapStep,
            onSelectSwap,
            modifier,
        )
        TaskManagementRow.Kind.STEP_ADD -> AddStepRow(row, palette, callbacks, modifier)
        TaskManagementRow.Kind.SLOT_HEADER -> SlotHeaderRow(row, palette, modifier)
        TaskManagementRow.Kind.SCHEDULE_TARGET -> ScheduleTargetRow(modifier, dropIndicator)
        TaskManagementRow.Kind.SCHEDULE -> ScheduleRow(row, palette, dispatcher, modifier)
        TaskManagementRow.Kind.EMPTY -> EmptyRow(row, state, palette, modifier)
    }
}

@Composable
private fun TaskHeaderRow(
    row: TaskManagementRow,
    expanded: Boolean,
    palette: DayPalette,
    callbacks: TaskManagementComposeCallbacks,
    onOpenTaskMenu: (String) -> Unit,
    modifier: Modifier,
) {
    val item = row.placement
    val resources = LocalResources.current
    val meta = taskMeta(item)
    val shape = if (expanded) leafShape(28.dp, 12.dp, 0.dp, 0.dp)
    else leafShape(28.dp, 12.dp, 28.dp, 12.dp)
    Column(
        modifier = modifier
            .leaf(palette, shape)
            .semantics {
                contentDescription = resources.getString(
                    R.string.a11y_task_row,
                    item.task.title,
                    meta,
                )
            }
            .padding(start = 16.dp, top = 11.dp, end = 6.dp,
                bottom = if (expanded) 0.dp else 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                TaskManagementText(item.task.title, color(palette.ink), 19, serif = true)
                TaskManagementText(
                    meta,
                    color(palette.hint),
                    13,
                    Modifier.padding(top = 1.dp),
                    maxLines = 1,
                )
            }
            TaskManagementActionText(
                "✎",
                palette,
                { callbacks.onEditTask(item.task.id.value) },
                Modifier
                    .size(44.dp)
                    .testTag("all-tasks:edit:${item.cardKey}")
                    .semantics {
                        contentDescription = resources.getString(
                            R.string.a11y_edit_task,
                            item.task.title,
                        )
                    },
                minHeight = 44.dp,
            )
            TaskManagementActionText(
                "⋮",
                palette,
                { onOpenTaskMenu(item.task.id.value) },
                Modifier
                    .size(44.dp)
                    .semantics {
                        contentDescription = resources.getString(
                            R.string.a11y_task_menu,
                            item.task.title,
                        )
                    },
                minHeight = 44.dp,
            )
        }
        val steps = stepLine(item, expanded)
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = item.steps.isNotEmpty(),
                    role = Role.Button,
                    onClick = { callbacks.onToggleTask(item.cardKey) },
                    onLongClick = null,
                )
                .semantics {
                    if (item.steps.isNotEmpty()) {
                        contentDescription = resources.getString(
                            if (expanded) R.string.a11y_collapse_task
                            else R.string.a11y_expand_task,
                        )
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            TaskManagementText(steps, color(palette.ink2), 14)
        }
    }
}

@Composable
private fun StepTargetRow(modifier: Modifier, selected: Boolean) =
    Spacer(modifier.height(if (selected) 12.dp else 0.dp))

@Composable
private fun StepRow(
    row: TaskManagementRow,
    palette: DayPalette,
    dispatcher: TaskManagementComposeDispatcher,
    callbacks: TaskManagementComposeCallbacks,
    selectedSwapStep: String?,
    onSelectSwap: (String?) -> Unit,
    modifier: Modifier,
) {
    val resources = LocalResources.current
    val actions = mutableListOf<CustomAccessibilityAction>()
    fun action(label: Int, block: () -> Boolean) {
        actions += CustomAccessibilityAction(resources.getString(label), block)
    }
    if (!row.placement.archived) {
        if (dispatcher.canMoveStepBy(row, -1)) {
            action(R.string.a11y_step_up) { dispatcher.moveStepBy(row, -1) }
        }
        if (dispatcher.canMoveStepBy(row, 1)) {
            action(R.string.a11y_step_down) { dispatcher.moveStepBy(row, 1) }
        }
        if (dispatcher.canMoveStepToTask(row, -1)) {
            action(R.string.a11y_step_previous_task) { dispatcher.moveStepToTask(row, -1) }
        }
        if (dispatcher.canMoveStepToTask(row, 1)) {
            action(R.string.a11y_step_next_task) { dispatcher.moveStepToTask(row, 1) }
        }
        action(R.string.a11y_step_select_swap) {
            onSelectSwap(row.step.id)
            true
        }
        if (selectedSwapStep != null && selectedSwapStep != row.step.id) {
            action(R.string.a11y_step_swap_selected) {
                callbacks.onSwapSteps(selectedSwapStep, row.step.id)
                onSelectSwap(null)
                true
            }
        }
    }
    Box(
        modifier = modifier
            .leaf(palette, leafShape(0.dp, 0.dp, 0.dp, 0.dp))
            .padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
            .semantics {
                val selected = selectedSwapStep == row.step.id
                contentDescription = buildString {
                    append(resources.getString(R.string.a11y_step_row, row.step.text))
                    if (selected) {
                        append(' ')
                        append(resources.getString(R.string.a11y_step_selected))
                    }
                }
                if (selected) liveRegion = LiveRegionMode.Polite
                customActions = actions
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .background(color(palette.leaf1).copy(alpha = .72f), RoundedCornerShape(18.dp))
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = { callbacks.onEditStep(row.taskId, row.step.id) },
                    onLongClick = { },
                )
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!row.placement.archived) {
                TaskManagementText("☰", color(palette.dot), 20, Modifier.width(44.dp))
            }
            TaskManagementText(row.step.text, color(palette.ink), 17, Modifier.weight(1f))
        }
    }
}

@Composable
private fun AddStepRow(
    row: TaskManagementRow,
    palette: DayPalette,
    callbacks: TaskManagementComposeCallbacks,
    modifier: Modifier,
) {
    val resources = LocalResources.current
    Box(
        modifier = modifier
            .leaf(palette, leafShape(0.dp, 0.dp, 42.dp, 8.dp))
            .heightIn(min = 44.dp)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = { callbacks.onAddStep(row.taskId) },
                onLongClick = null,
            )
            .semantics {
                contentDescription = resources.getString(R.string.a11y_add_step_target)
            }
            .padding(start = 20.dp, end = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        TaskManagementText("＋ ${stringResource(R.string.all_add_step)}", color(palette.ink2), 14)
    }
}

@Composable
private fun SlotHeaderRow(row: TaskManagementRow, palette: DayPalette, modifier: Modifier) {
    TaskManagementText(
        slotLabel(row.slot),
        color(palette.muted),
        18,
        modifier.padding(start = 4.dp, top = 16.dp, bottom = 5.dp).semantics { heading() },
        serif = true,
        bold = true,
    )
}

@Composable
private fun ScheduleTargetRow(modifier: Modifier, selected: Boolean) =
    Spacer(modifier.height(if (selected) 12.dp else 0.dp))

@Composable
private fun ScheduleRow(
    row: TaskManagementRow,
    palette: DayPalette,
    dispatcher: TaskManagementComposeDispatcher,
    modifier: Modifier,
) {
    val resources = LocalResources.current
    val actions = mutableListOf<CustomAccessibilityAction>()
    if (dispatcher.canMoveScheduleBy(row, -1)) {
        actions += CustomAccessibilityAction(resources.getString(R.string.a11y_schedule_up)) {
            dispatcher.moveScheduleBy(row, -1)
        }
    }
    if (dispatcher.canMoveScheduleBy(row, 1)) {
        actions += CustomAccessibilityAction(resources.getString(R.string.a11y_schedule_down)) {
            dispatcher.moveScheduleBy(row, 1)
        }
    }
    if (dispatcher.canMoveScheduleToSlot(row, -1)) {
        actions += CustomAccessibilityAction(
            resources.getString(R.string.a11y_schedule_previous_slot),
        ) {
            dispatcher.moveScheduleToSlot(row, -1)
        }
    }
    if (dispatcher.canMoveScheduleToSlot(row, 1)) {
        actions += CustomAccessibilityAction(
            resources.getString(R.string.a11y_schedule_next_slot),
        ) {
            dispatcher.moveScheduleToSlot(row, 1)
        }
    }
    Row(
        modifier = modifier
            .padding(bottom = 7.dp)
            .leaf(palette, leafShape(22.dp, 10.dp, 22.dp, 10.dp))
            .defaultMinSize(minHeight = 54.dp)
            .semantics {
                contentDescription = resources.getString(
                    R.string.a11y_schedule_row,
                    row.placement.task.title,
                    slotLabelPlain(resources, row.slot),
                    recurrenceLabelPlain(resources, row.placement.task.calendar.recurrence),
                )
                customActions = actions
            }
            .padding(start = 8.dp, top = 3.dp, end = 10.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TaskManagementText("☰", color(palette.dot), 20, Modifier.width(48.dp))
        Column(Modifier.weight(1f)) {
            TaskManagementText(row.placement.task.title, color(palette.ink), 18, serif = true)
            TaskManagementText(recurrenceLabel(row.placement.task.calendar.recurrence), color(palette.hint), 13)
        }
    }
}

@Composable
private fun EmptyRow(
    row: TaskManagementRow,
    state: TaskManagementUiState,
    palette: DayPalette,
    modifier: Modifier,
) {
    val title: Int
    val subtitle: Int
    when (row.emptyReason) {
        TaskManagementRow.EmptyReason.SEARCH -> {
            title = R.string.all_empty_search_title
            subtitle = R.string.all_empty_search_subtitle
        }
        TaskManagementRow.EmptyReason.FILTERS -> {
            title = R.string.all_empty_filter_title
            subtitle = if (state.mode == TaskManagementUiState.Mode.SORT) {
                R.string.all_empty_filter_sort_subtitle
            } else R.string.all_empty_filter_subtitle
        }
        else -> {
            title = R.string.all_empty_status_title
            subtitle = R.string.all_empty_status_subtitle
        }
    }
    val shape = leafShape(10.dp, 64.dp, 10.dp, 64.dp)
    Column(
        modifier = modifier
            .border(1.dp, color(palette.dot), shape)
            .padding(horizontal = 22.dp, vertical = 28.dp),
    ) {
        TaskManagementText(stringResource(title), color(palette.ink), 25, serif = true)
        TaskManagementText(
            stringResource(subtitle),
            color(palette.hint),
            16,
            Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
internal fun TaskManagementComposeTaskMenu(
    item: Placement,
    palette: DayPalette,
    callbacks: TaskManagementComposeCallbacks,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.leaf(palette, level = 1, shape = leafShape(8.dp, 24.dp, 8.dp, 24.dp))) {
        TaskManagementActionText(
            stringResource(R.string.task_delete), palette,
            { onClose(); callbacks.onDeleteTask(item.task.id.value, item.task.title) },
            Modifier.fillMaxWidth(), minHeight = 48.dp,
        )
    }
}

@Composable
private fun taskMeta(item: Placement): String {
    val resources = LocalResources.current
    val timing = item.task.calendar.nextDueOn?.let {
        resources.getString(
            R.string.all_next_due,
            it.format(DateTimeFormatter.ofPattern("dd.MM.")),
        )
    } ?: resources.getString(R.string.all_no_due)
    val base = "${recurrenceLabel(item.task.calendar.recurrence)} · $timing"
    return if (item.archived) "$base · ${stringResource(R.string.all_archived)}" else base
}

@Composable
private fun stepLine(item: Placement, expanded: Boolean): String {
    val count = item.steps.size
    if (count == 0) return stringResource(R.string.all_no_steps)
    if (item.hasStepMatches()) {
        return stringResource(R.string.all_steps_matching, item.matchingSteps.size, count) + " ⌃"
    }
    val label = if (count == 1) stringResource(R.string.all_step_count)
    else stringResource(R.string.all_steps_count, count)
    return label + if (expanded) " ⌃" else " ⌄"
}

private fun slotLabelPlain(
    resources: android.content.res.Resources,
    slot: de.thonktank.autosecretary.domain.model.TaskSlot,
): String = resources.getString(
        when (slot) {
            de.thonktank.autosecretary.domain.model.TaskSlot.MORNING -> R.string.slot_morning
            de.thonktank.autosecretary.domain.model.TaskSlot.MIDDAY -> R.string.slot_midday
            de.thonktank.autosecretary.domain.model.TaskSlot.EVENING -> R.string.slot_evening
            de.thonktank.autosecretary.domain.model.TaskSlot.LATER -> R.string.slot_later
        },
    )

private fun recurrenceLabelPlain(
    resources: android.content.res.Resources,
    value: de.thonktank.autosecretary.domain.model.Recurrence,
): String = resources.getString(
        when (value) {
            de.thonktank.autosecretary.domain.model.Recurrence.ONCE -> R.string.rhythm_once
            de.thonktank.autosecretary.domain.model.Recurrence.DAILY -> R.string.rhythm_daily
            de.thonktank.autosecretary.domain.model.Recurrence.INTERVAL -> R.string.rhythm_every_n
            de.thonktank.autosecretary.domain.model.Recurrence.WEEKDAYS -> R.string.rhythm_weekdays
        },
    )

private fun Modifier.dropIndicator(palette: DayPalette, visible: Boolean): Modifier {
    if (!visible) return this
    return drawWithContent {
        drawContent()
        val inset = 12.dp.toPx()
        drawRect(
            color = color(palette.light),
            topLeft = Offset(inset, 0f),
            size = Size((size.width - inset * 2).coerceAtLeast(0f), 3.dp.toPx()),
        )
    }
}

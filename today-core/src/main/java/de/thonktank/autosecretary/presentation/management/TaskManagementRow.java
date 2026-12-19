package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog.Placement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Stable rows for display and commands, indexed in the order that each command edits. */
final class TaskManagementRow {
    enum Kind { TASK_HEADER, STEP_TARGET, STEP, STEP_ADD, SLOT_HEADER,
        SCHEDULE_TARGET, SCHEDULE, EMPTY }
    enum EmptyReason { SEARCH, FILTERS, STATUS }

    final Kind kind;
    final String key;
    final Placement placement;
    final int placementIndex;
    final int stepIndex;
    final TaskStepTemplate step;
    final String taskId;
    final String beforeId;
    final TaskSlot slot;
    final EmptyReason emptyReason;

    private TaskManagementRow(Kind kind, String key, Placement placement, int placementIndex,
                              int stepIndex, String beforeId, TaskSlot slot, EmptyReason emptyReason) {
        this.kind = kind;
        this.key = key;
        this.placement = placement;
        this.placementIndex = placementIndex;
        this.stepIndex = stepIndex;
        this.step = stepIndex < 0 ? null : placement.steps.get(stepIndex);
        this.taskId = placement == null ? null : placement.task.id.value;
        this.beforeId = beforeId;
        this.slot = slot;
        this.emptyReason = emptyReason;
    }

    static List<TaskManagementRow> project(TaskManagementUiState state) {
        if (state.mode == TaskManagementUiState.Mode.SORT) return scheduleRows(state);
        if (state.tasks.isEmpty()) return Collections.singletonList(empty(state));
        List<TaskManagementRow> result = new ArrayList<>();
        TaskSlot currentSlot = null;
        for (int i = 0; i < state.tasks.size(); i++) {
            Placement item = state.tasks.get(i);
            if (item.slot != currentSlot) {
                currentSlot = item.slot;
                result.add(header("task-slot:", currentSlot));
            }
            result.add(new TaskManagementRow(Kind.TASK_HEADER, "task:" + item.cardKey,
                    item, i, -1, null, null, null));
            if (!state.isExpanded(item)) continue;
            int count = item.hasStepMatches() ? item.matchingSteps.size() : item.steps.size();
            for (int j = 0; j < count; j++) {
                int index = item.hasStepMatches() ? item.matchingSteps.get(j) : j;
                String id = item.steps.get(index).id;
                if (!item.archived) result.add(target(item, null, id));
                result.add(new TaskManagementRow(Kind.STEP, "step:" + item.cardKey + ':' + id,
                        item, i, index, null, null, null));
            }
            if (!item.archived) result.add(target(item, null, null));
            result.add(new TaskManagementRow(Kind.STEP_ADD, "add:" + item.cardKey,
                    item, i, -1, null, null, null));
        }
        return Collections.unmodifiableList(result);
    }

    private static List<TaskManagementRow> scheduleRows(TaskManagementUiState state) {
        if (state.schedule.isEmpty()) return Collections.singletonList(empty(state));
        List<TaskManagementRow> result = new ArrayList<>();
        int index = 0;
        for (TaskSlot slot : TaskSlot.values()) {
            if (!state.slots.isEmpty() && !state.slots.contains(slot)) continue;
            result.add(header("slot:", slot));
            while (index < state.schedule.size() && state.schedule.get(index).slot == slot) {
                Placement item = state.schedule.get(index);
                result.add(target(null, slot, item.entry.id));
                result.add(new TaskManagementRow(Kind.SCHEDULE, "schedule:" + item.entry.id,
                        item, index, -1, null, slot, null));
                index++;
            }
            result.add(target(null, slot, null));
        }
        return Collections.unmodifiableList(result);
    }

    private static TaskManagementRow header(String prefix, TaskSlot slot) {
        return new TaskManagementRow(Kind.SLOT_HEADER, prefix + slot.name(), null, -1, -1, null, slot, null);
    }

    private static TaskManagementRow target(Placement item, TaskSlot slot, String beforeId) {
        Kind kind = item == null ? Kind.SCHEDULE_TARGET : Kind.STEP_TARGET;
        String owner = item == null ? slot.name() : item.cardKey;
        String before = beforeId == null ? "end" : beforeId;
        return new TaskManagementRow(kind, kind.name() + ':' + owner + ':' + before,
                item, -1, -1, beforeId, slot, null);
    }

    private static TaskManagementRow empty(TaskManagementUiState state) {
        EmptyReason reason;
        if (!state.query.trim().isEmpty()) reason = EmptyReason.SEARCH;
        else if (!state.slots.isEmpty() || !state.recurrences.isEmpty() || state.weekday != 0)
            reason = EmptyReason.FILTERS;
        else reason = EmptyReason.STATUS;
        return new TaskManagementRow(Kind.EMPTY, "empty:" + reason, null, -1, -1, null, null, reason);
    }
}

package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Flat, stable row projection consumed by the virtualized management list. */
final class TaskManagementRow {
    enum Kind { TASK_HEADER, STEP_TARGET, STEP, STEP_ADD, SLOT_HEADER,
        SCHEDULE_TARGET, SCHEDULE, EMPTY }

    final Kind kind;
    final String key;
    final long stableId;
    final TaskManagementUiState.TaskItem task;
    final TaskStepTemplate step;
    final TaskManagementUiState.ScheduleItem schedule;
    final String taskId;
    final String cardKey;
    final String beforeId;
    final TaskSlot slot;
    final boolean endTarget;
    final EmptyReason emptyReason;

    enum EmptyReason { NO_TASKS, SEARCH, FILTERS, STATUS }

    private TaskManagementRow(Kind kind, String key, TaskManagementUiState.TaskItem task,
                        TaskStepTemplate step,
                        TaskManagementUiState.ScheduleItem schedule, String taskId, String cardKey,
                        String beforeId, TaskSlot slot, boolean endTarget,
                        EmptyReason emptyReason) {
        this.kind = kind;
        this.key = key;
        this.stableId = stableId(key);
        this.task = task;
        this.step = step;
        this.schedule = schedule;
        this.taskId = taskId;
        this.cardKey = cardKey;
        this.beforeId = beforeId;
        this.slot = slot;
        this.endTarget = endTarget;
        this.emptyReason = emptyReason;
    }

    static List<TaskManagementRow> project(TaskManagementUiState state) {
        if (state.mode == TaskManagementUiState.Mode.SORT) return scheduleRows(state);
        return taskRows(state);
    }

    private static List<TaskManagementRow> taskRows(TaskManagementUiState state) {
        if (state.tasks.isEmpty()) return Collections.singletonList(empty(state));
        List<TaskManagementRow> result = new ArrayList<>();
        TaskSlot currentSlot = null;
        for (TaskManagementUiState.TaskItem item : state.tasks) {
            if (item.slot != currentSlot) {
                currentSlot = item.slot;
                result.add(new TaskManagementRow(Kind.SLOT_HEADER, "task-slot:" + currentSlot.name(),
                        null, null, null, null, null, null, currentSlot, false, null));
            }
            String taskId = item.task.id.value;
            String cardKey = item.cardKey;
            result.add(new TaskManagementRow(Kind.TASK_HEADER, "task:" + cardKey,
                    item, null, null, taskId, cardKey, null, null, false, null));
            if (!item.expanded) continue;
            for (TaskStepTemplate step : item.visibleSteps) {
                if (!item.archived)
                    result.add(target(Kind.STEP_TARGET, taskId, cardKey,
                            step.id, null, false));
                result.add(new TaskManagementRow(Kind.STEP, "step:" + cardKey + ':' + step.id,
                        item, step, null, taskId, cardKey, null, null, false, null));
            }
            if (!item.archived)
                result.add(target(Kind.STEP_TARGET, taskId, cardKey, null, null, true));
            result.add(new TaskManagementRow(Kind.STEP_ADD, "add:" + cardKey,
                    item, null, null, taskId, cardKey,
                    null, null, true, null));
        }
        return Collections.unmodifiableList(result);
    }

    private static List<TaskManagementRow> scheduleRows(TaskManagementUiState state) {
        if (state.schedule.isEmpty()) return Collections.singletonList(empty(state));
        List<TaskManagementRow> result = new ArrayList<>();
        for (TaskSlot slot : TaskSlot.values()) {
            if (!state.slots.isEmpty() && !state.slots.contains(slot)) continue;
            result.add(new TaskManagementRow(Kind.SLOT_HEADER, "slot:" + slot.name(),
                    null, null, null, null, null, null, slot, false, null));
            for (TaskManagementUiState.ScheduleItem item : state.schedule) {
                if (item.slot != slot) continue;
                result.add(target(Kind.SCHEDULE_TARGET, null, null, item.id, slot, false));
                result.add(new TaskManagementRow(Kind.SCHEDULE, "schedule:" + item.id,
                        null, null, item, item.taskId, null, null, slot, false, null));
            }
            result.add(target(Kind.SCHEDULE_TARGET, null, null, null, slot, true));
        }
        return Collections.unmodifiableList(result);
    }

    private static TaskManagementRow target(Kind kind, String taskId, String cardKey, String beforeId,
                                      TaskSlot slot, boolean end) {
        String owner = taskId == null ? slot.name() : cardKey;
        String before = beforeId == null ? "end" : beforeId;
        return new TaskManagementRow(kind, kind.name() + ':' + owner + ':' + before,
                null, null, null,
                taskId, cardKey, beforeId, slot,
                end, null);
    }

    private static TaskManagementRow empty(TaskManagementUiState state) {
        EmptyReason reason;
        if (!state.query.trim().isEmpty()) reason = EmptyReason.SEARCH;
        else if (!state.slots.isEmpty() || !state.recurrences.isEmpty() || state.weekday != 0)
            reason = EmptyReason.FILTERS;
        else reason = EmptyReason.STATUS;
        return new TaskManagementRow(Kind.EMPTY, "empty:" + reason, null,
                null, null, null, null, null, null, false, reason);
    }

    private static long stableId(String value) {
        long hash = 0xcbf29ce484222325L;
        for (int index = 0; index < value.length(); index++) {
            hash ^= value.charAt(index);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}

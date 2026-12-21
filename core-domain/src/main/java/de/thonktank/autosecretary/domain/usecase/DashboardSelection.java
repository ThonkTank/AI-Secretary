package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.*;

/** Decide which executions represent a day before loading their steps or rewards. */
final class DashboardSelection {
    final List<Occurrence> primary = new ArrayList<>();
    final List<Occurrence> additional = new ArrayList<>();
    final List<String> openIds = new ArrayList<>();
    final List<Occurrence> history = new ArrayList<>();
    final List<String> closedIds = new ArrayList<>();
    private final Set<String> cardOwners = new HashSet<>();
    private final List<TaskId> conditions = new ArrayList<>();
    private final List<TaskId> archivedSummaries = new ArrayList<>();
    private final Map<TaskSlot, Map<TaskId, Integer>> counts = new EnumMap<>(TaskSlot.class);
    private final Map<TaskSlot, Set<TaskId>> flows = new EnumMap<>(TaskSlot.class);
    private final Set<TaskId> openTasks = new HashSet<>();

    DashboardSelection(LocalDate today, Map<TaskId, Task> tasks, List<Occurrence> open, List<Occurrence> completed) {
        var slots = new TodayQueue.AccumulatedSlots();
        Set<TaskId> recorded = new HashSet<>();
        for (var row : completed) {
            if (row.state == OccurrenceState.ENDED_FOR_TODAY) slots.ended(row.taskId.value, row.slot);
            if (row.kind == OccurrenceKind.FLOW_STEP || !tasks.containsKey(row.taskId)) continue;
            history.add(row);
            closedIds.add(row.id);
            recorded.add(row.taskId);
        }

        Set<TaskId> included = new HashSet<>();
        List<Occurrence> candidates = new ArrayList<>();
        for (var row : open) {
            if (row.kind == OccurrenceKind.FLOW_STEP) {
                flows.computeIfAbsent(row.slot, ignored -> new HashSet<>()).add(row.taskId);
                continue;
            }
            openTasks.add(row.taskId);
            counts.computeIfAbsent(row.slot, ignored -> new HashMap<>()).merge(row.taskId, 1, Integer::sum);
            Task task = tasks.get(row.taskId);
            if (task != null && !task.archived && !task.conditionDone && task.kind != TaskKind.FLOW)
                candidates.add(row);
        }
        candidates.sort(Comparator.comparing((Occurrence row) -> row.scheduledOn)
                .thenComparingInt(row -> row.sortOrder).thenComparing(row -> row.id));
        for (var row : candidates) {
            Task task = tasks.get(row.taskId);
            openIds.add(row.id);
            cardOwners.add(ComboProgress.taskOwner(row.taskId));
            if (slots.include(task.id.value, row.slot, task.calendar.missedOccurrenceMode)) {
                included.add(task.id);
                primary.add(row);
            } else additional.add(row);
        }
        // A completed execution does not suppress an ongoing condition.
        for (Task task : tasks.values()) {
            if (task.archived && today.equals(task.lastCompletedOn) && !recorded.contains(task.id))
                archivedSummaries.add(task.id);
            if (task.ongoing && !task.conditionText.isEmpty() && !task.archived
                    && !task.conditionDone && !included.contains(task.id)) {
                conditions.add(task.id);
                cardOwners.add(ComboProgress.taskOwner(task.id));
            }
        }
    }

    Set<String> cardComboOwners() {
        return new HashSet<>(cardOwners);
    }

    List<TaskId> withoutOccurrence(List<FlowTaskSheet> sheets) {
        Set<TaskId> represented = new HashSet<>();
        for (var sheet : sheets) represented.add(sheet.task.id);
        List<TaskId> result = new ArrayList<>(archivedSummaries);
        for (TaskId id : conditions) if (!represented.contains(id)) result.add(id);
        return result;
    }

    int backlog(Occurrence row, Task task) {
        return task.calendar.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE
                ? counts.get(row.slot).get(task.id) - 1 : 0;
    }

    boolean canUndo(Occurrence row, Task task) {
        boolean inSlot = counts.getOrDefault(row.slot, Collections.emptyMap()).containsKey(task.id);
        return switch (UndoQueueConflict.scope(row, task)) {
            case NONE -> true;
            case TASK -> !openTasks.contains(task.id);
            case SLOT -> !inSlot;
            case SLOT_INCLUDING_FLOW -> !inSlot && !flows.getOrDefault(row.slot, Collections.emptySet()).contains(task.id);
        };
    }
}

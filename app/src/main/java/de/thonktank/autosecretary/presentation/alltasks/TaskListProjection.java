package de.thonktank.autosecretary.presentation.alltasks;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.presentation.today.TimelineItemUiModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Joins execution rows to their catalogue placement. Only an unmatched placement is a template. */
public final class TaskListProjection {
    public static final class Row {
        private final TimelineItemUiModel entry;
        private final AllTasksUiState.TaskItem definition;

        private final Task orderingTask;

        Row(TimelineItemUiModel entry, AllTasksUiState.TaskItem definition, Task orderingTask) {
            this.orderingTask = orderingTask;
            this.entry = entry;
            this.definition = definition;
        }
        public TimelineItemUiModel entry() { return entry; }
        public AllTasksUiState.TaskItem definition() { return definition; }

        public Task orderingTask() { return orderingTask; }

        private TaskPriority priority() { return orderingTask == null ? TaskPriority.NORMAL : orderingTask.priority; }
        private long catalogOrder() { return orderingTask == null ? Long.MAX_VALUE : orderingTask.catalogOrder; }
    }

    public static List<Row> rows(TodayUiModel today, AllTasksUiState catalog, boolean all, boolean priority) {
        if (catalog == null) catalog = AllTasksUiState.empty();
        Map<String, AllTasksUiState.TaskItem> definitions = new HashMap<>();
        Map<String, Task> tasks = new HashMap<>();
        for (var item : catalog.tasks) {
            definitions.put(item.cardKey, item);
            tasks.put(item.task.id.value, item.task);
        }
        Set<String> represented = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        List<TimelineItemUiModel> entries = new ArrayList<>(today.timeline);
        if (all) {
            var overrides = new HashMap<String, TodayUiModel.OpenTask>();
            for (var item : today.otherTasks) overrides.put(item.row.actionTarget.item.key(), item);
            for (int i = 0; i < entries.size(); i++) {
                var row = entries.get(i).task;
                if (row == null) continue;
                var full = overrides.remove(row.actionTarget.item.key());
                if (full != null) entries.set(i, TimelineItemUiModel.task(full.row));
            }
            for (var item : today.otherTasks) if (overrides.containsKey(item.row.actionTarget.item.key()))
                entries.add(TimelineItemUiModel.task(item.row));
        }
        boolean filtered = !catalog.query.trim().isEmpty() || !catalog.slots.isEmpty()
                || !catalog.recurrences.isEmpty() || catalog.weekday != 0
                || catalog.status != AllTasksUiState.Status.ACTIVE;
        for (var item : entries) {
            if (item.task == null) {
                if (!all && !filtered && !priority) rows.add(new Row(item, null, null));
                continue;
            }
            var target = item.task.actionTarget;
            String key = AllTasksUiState.cardKey(target.taskId, target.slot);
            var definition = definitions.get(key);
            represented.add(key);
            if (definition != null || !filtered) rows.add(new Row(item, definition, tasks.get(target.taskId)));
        }
        if (all) for (var item : catalog.tasks) {
            if (!represented.contains(item.cardKey)) rows.add(new Row(null, item, item.task));
        }
        if (priority) rows.sort(Comparator.comparing(Row::priority).thenComparingLong(Row::catalogOrder)
                .thenComparing(row -> row.orderingTask == null ? "" : row.orderingTask.id.value));
        return rows;
    }

    private TaskListProjection() {}
}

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

        Row(TimelineItemUiModel entry, AllTasksUiState.TaskItem definition) {
            this.entry = entry;
            this.definition = definition;
        }
        public TimelineItemUiModel entry() { return entry; }
        public AllTasksUiState.TaskItem definition() { return definition; }

        private TaskPriority priority() { return definition == null ? TaskPriority.NORMAL : definition.task.priority; }
        private long catalogOrder() { return definition == null ? Long.MAX_VALUE : definition.task.catalogOrder; }
    }

    public static List<Row> rows(TodayUiModel today, AllTasksUiState catalog, boolean all, boolean priority) {
        if (catalog == null) catalog = AllTasksUiState.empty();
        Map<String, AllTasksUiState.TaskItem> definitions = new HashMap<>();
        for (var item : catalog.tasks) definitions.put(item.cardKey, item);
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
                if (!all && !filtered && !priority) rows.add(new Row(item, null));
                continue;
            }
            var target = item.task.actionTarget;
            String key = AllTasksUiState.cardKey(target.taskId, target.slot);
            var definition = definitions.get(key);
            represented.add(key);
            if (definition != null || !filtered) rows.add(new Row(item, definition));
        }
        if (all) for (var item : catalog.tasks) {
            if (!represented.contains(item.cardKey)) rows.add(new Row(null, item));
        }
        if (priority) rows.sort(Comparator.comparing(Row::priority).thenComparingLong(Row::catalogOrder));
        return rows;
    }

    private TaskListProjection() {}
}

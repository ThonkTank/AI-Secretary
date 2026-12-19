package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.presentation.today.TimelineItemUiModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One ordered snapshot for list rendering and drag. Selection only changes the expanded detail. */
public final class TaskListProjection {
    private final List<TimelineItemUiModel> timeline;
    private final TaskListCatalog catalog;
    private final boolean all;
    private final boolean priority;
    public final List<Row> rows;
    public final int taskCount;

    public TaskListProjection(TodayUiModel day, TaskListCatalog catalog, boolean all, boolean priority) {
        this.timeline = day.timeline;
        this.catalog = catalog;
        this.all = all;
        this.priority = priority;
        rows = rows(day, catalog, all, priority);
        taskCount = (int) rows.stream().filter(row -> row.key != null).count();
    }

    public boolean matches(TodayUiModel day, TaskListCatalog catalog, boolean all, boolean priority) {
        return timeline == day.timeline && this.catalog == catalog && this.all == all && this.priority == priority;
    }

    public static final class Row {
        private final TimelineItemUiModel entry;
        private final TaskListCatalog.Placement definition;
        private final Task orderingTask;
        public final String key;
        public final TodayUiModel.OpenTask execution;
        public final boolean inToday;
        public final boolean multiple;

        private Row(TimelineItemUiModel entry, TaskListCatalog.Placement definition, Task orderingTask,
                    TodayUiModel.OpenTask execution, boolean inToday, boolean multiple) {
            this.orderingTask = orderingTask;
            this.entry = entry;
            this.definition = definition;
            this.execution = execution;
            this.inToday = inToday;
            this.multiple = multiple;
            key = entry == null ? "template:" + definition.cardKey
                    : entry.task == null ? null : entry.task.actionTarget.item.key();
        }

        private static Row calendar(TimelineItemUiModel item) {
            return new Row(item, null, null, null, false, false);
        }

        private static Row template(TaskListCatalog.Placement item) {
            return new Row(null, item, item.task, null, false, false);
        }

        public TimelineItemUiModel entry() { return entry; }
        public TaskListCatalog.Placement definition() { return definition; }
        public Task orderingTask() { return orderingTask; }

        private TaskPriority priority() { return orderingTask == null ? TaskPriority.NORMAL : orderingTask.priority; }
        private long catalogOrder() { return orderingTask == null ? Long.MAX_VALUE : orderingTask.catalogOrder; }
    }

    public static List<Row> rows(TodayUiModel today, TaskListCatalog catalog, boolean all, boolean priority) {
        if (catalog == null) catalog = TaskListCatalog.empty();
        // Qualify repeated executions before filtering. A full version of a Today row counts only once.
        var counts = new HashMap<String, Integer>();
        for (var task : today.openTasks) counts.merge(task.row.taskId, 1, Integer::sum);
        var extra = new ArrayList<TodayUiModel.OpenTask>();
        if (all) for (var task : today.otherTasks) {
            if (today.execution(task.key(), false) != null) continue;
            extra.add(task);
            counts.merge(task.row.taskId, 1, Integer::sum);
        }

        Set<TaskListCatalog.Placement> represented = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        for (var item : today.timeline) {
            if (item.task == null) {
                if (!all && !catalog.filtered && !priority) rows.add(Row.calendar(item));
                continue;
            }
            var execution = today.execution(item.task.actionTarget.item.key(), all);
            var entry = execution != null && execution.row != item.task ? TimelineItemUiModel.task(execution.row) : item;
            add(rows, represented, catalog, entry, execution, true, counts.getOrDefault(entry.task.taskId, 0) > 1);
        }
        for (var task : extra)
            add(rows, represented, catalog, TimelineItemUiModel.task(task.row), task, false, counts.get(task.row.taskId) > 1);
        if (all) for (var item : catalog.placements) {
            if (!represented.contains(item)) rows.add(Row.template(item));
        }
        if (priority) rows.sort(Comparator.comparing(Row::priority).thenComparingLong(Row::catalogOrder)
                .thenComparing(row -> row.orderingTask == null ? "" : row.orderingTask.id.value));
        return Collections.unmodifiableList(rows);
    }

    private static void add(List<Row> rows, Set<TaskListCatalog.Placement> represented, TaskListCatalog catalog,
                            TimelineItemUiModel entry, TodayUiModel.OpenTask execution, boolean inToday, boolean multiple) {
        var target = entry.task.actionTarget;
        var definition = catalog.definition(target);
        if (definition != null) represented.add(definition);
        if (catalog.includes(definition))
            rows.add(new Row(entry, definition, catalog.orderingTask(target.taskId), execution, inToday, multiple));
    }
}

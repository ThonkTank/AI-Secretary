package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;
import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One ordered snapshot for list rendering and drag. Selection only changes the expanded detail. */
public final class TaskListProjection {
    private final List<TodayUiModel.OpenTask> executions;
    private final List<CalendarEventSnapshot> calendar;
    private final TaskListCatalog catalog;
    private final TaskListScope scope;
    private final boolean priority;
    public final List<Row> rows;
    public final int taskCount;

    public TaskListProjection(TodayUiModel day, TaskListCatalog catalog, boolean priority) {
        executions = day.openTasks;
        calendar = day.calendar;
        this.catalog = catalog;
        scope = day.scope;
        this.priority = priority;
        rows = rows(day, catalog, priority);
        taskCount = (int) rows.stream().filter(row -> row.key != null).count();
    }

    /** Resolve menu actions against the filtered list even when the row is outside the viewport. */
    public static TimelineTaskUiModel header(TodayUiModel day, TaskListCatalog catalog, String key) {
        var task = day.execution(key, day.scope);
        if (task == null || (catalog != null && !catalog.includes(catalog.definition(task.row.actionTarget))))
            return null;
        return task.row;
    }

    public boolean matches(TodayUiModel day, TaskListCatalog catalog, boolean priority) {
        return executions == day.openTasks && this.catalog == catalog && scope == day.scope
                && this.priority == priority
                && (!showsCalendar(catalog, scope, priority) || calendar == day.calendar);
    }

    private static boolean showsCalendar(TaskListCatalog catalog, TaskListScope scope, boolean priority) {
        return scope == TaskListScope.TODAY && !priority && (catalog == null || !catalog.filtered);
    }

    public abstract static class Row {
        public final String key;
        private final Task orderingTask;

        private Row(String key, Task orderingTask) {
            this.key = key;
            this.orderingTask = orderingTask;
        }

        public Task orderingTask() { return orderingTask; }
        private TaskPriority priority() { return orderingTask == null ? TaskPriority.NORMAL : orderingTask.priority; }
        private long catalogOrder() { return orderingTask == null ? Long.MAX_VALUE : orderingTask.catalogOrder; }
    }

    public static final class Execution extends Row {
        public final TodayUiModel.OpenTask task;
        public final boolean inToday;
        public final boolean multiple;

        private Execution(TodayUiModel.OpenTask task, Task orderingTask, boolean inToday, boolean multiple) {
            super(task.key(), orderingTask);
            this.task = task;
            this.inToday = inToday;
            this.multiple = multiple;
        }
    }

    public static final class Template extends Row {
        public final TaskListCatalog.Placement definition;

        private Template(TaskListCatalog.Placement definition) {
            super("template:" + definition.cardKey, definition.task);
            this.definition = definition;
        }
    }

    public static final class Calendar extends Row {
        public final CalendarEventSnapshot event;

        private Calendar(CalendarEventSnapshot event) {
            super(null, null);
            this.event = event;
        }
    }

    public static List<Row> rows(TodayUiModel today, TaskListCatalog catalog, boolean priority) {
        boolean all = today.scope == TaskListScope.ALL;
        if (catalog == null) catalog = TaskListCatalog.empty();
        // Qualify repeated executions before filtering. A full version of a Today row counts only once.
        var counts = new HashMap<String, Integer>();
        for (var task : today.openTasks) counts.merge(task.row.taskId, 1, Integer::sum);
        var extra = new ArrayList<TodayUiModel.OpenTask>();
        if (all) for (var task : today.otherTasks) {
            if (today.execution(task.key(), TaskListScope.TODAY) != null) continue;
            extra.add(task);
            counts.merge(task.row.taskId, 1, Integer::sum);
        }

        Set<TaskListCatalog.Placement> represented = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        List<CalendarEventSnapshot> events = showsCalendar(catalog, today.scope, priority)
                ? today.calendar : Collections.emptyList();
        int next = 0;
        for (var item : today.openTasks) {
            // Preserve manual order. Events precede the first matching or later slot, including ties.
            while (next < events.size() && events.get(next).minuteOfDay <= item.row.slot.anchorMinute)
                rows.add(new Calendar(events.get(next++)));
            var task = all ? today.execution(item.key(), today.scope) : item;
            add(rows, represented, catalog, task, true, counts.get(task.row.taskId) > 1);
        }
        while (next < events.size()) rows.add(new Calendar(events.get(next++)));
        for (var task : extra)
            add(rows, represented, catalog, task, false, counts.get(task.row.taskId) > 1);
        if (all) for (var item : catalog.placements) {
            if (!represented.contains(item)) rows.add(new Template(item));
        }
        if (priority) rows.sort(Comparator.comparing(Row::priority).thenComparingLong(Row::catalogOrder)
                .thenComparing(row -> row.orderingTask == null ? "" : row.orderingTask.id.value));
        return Collections.unmodifiableList(rows);
    }

    private static void add(List<Row> rows, Set<TaskListCatalog.Placement> represented, TaskListCatalog catalog,
                            TodayUiModel.OpenTask execution, boolean inToday, boolean multiple) {
        var target = execution.row.actionTarget;
        var definition = catalog.definition(target);
        if (definition != null) represented.add(definition);
        if (catalog.includes(definition))
            rows.add(new Execution(execution, catalog.orderingTask(target.taskId), inToday, multiple));
    }
}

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
import java.util.Map;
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
        executions = day.executions;
        calendar = day.calendar;
        this.catalog = catalog;
        scope = day.scope;
        this.priority = priority;
        rows = rows(day, catalog, priority);
        taskCount = (int) rows.stream()
                .filter(row -> row instanceof Execution || row instanceof Template).count();
    }

    /** Resolve menu actions against the filtered list even when the row is outside the viewport. */
    public static TimelineTaskUiModel header(TodayUiModel day, TaskListCatalog catalog, String key) {
        var task = day.execution(key, day.scope);
        if (task == null || (catalog != null && !catalog.includes(catalog.definition(task.row.actionTarget))))
            return null;
        return task.row;
    }

    public boolean matches(TodayUiModel day, TaskListCatalog catalog, boolean priority) {
        return executions == day.executions && this.catalog == catalog && scope == day.scope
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

        private Calendar(CalendarEventSnapshot event, String key) {
            super(key, null);
            this.event = event;
        }
    }

    private static String calendarRowKey(CalendarEventSnapshot event,
                                         Map<String, Integer> occurrences) {
        String base = event.calendarKey;
        int occurrence = occurrences.getOrDefault(base, 0);
        occurrences.put(base, occurrence + 1);
        return occurrence == 0 ? base : base + ":" + occurrence;
    }

    public static List<Row> rows(TodayUiModel today, TaskListCatalog catalog, boolean priority) {
        boolean all = today.scope == TaskListScope.ALL;
        if (catalog == null) catalog = TaskListCatalog.empty();
        Set<TaskListCatalog.Placement> represented = new HashSet<>();
        List<Row> rows = new ArrayList<>();
        List<CalendarEventSnapshot> events = showsCalendar(catalog, today.scope, priority)
                ? today.calendar : Collections.emptyList();
        int next = 0;
        Map<String, Integer> calendarOccurrences = new HashMap<>();
        for (var item : today.executions) {
            // Preserve manual order. Events precede the first matching or later slot, including ties.
            while (next < events.size() && events.get(next).minuteOfDay <= item.row.slot.anchorMinute) {
                CalendarEventSnapshot event = events.get(next++);
                rows.add(new Calendar(event, calendarRowKey(event, calendarOccurrences)));
            }
            var target = item.row.actionTarget;
            var definition = catalog.definition(target);
            if (all && definition != null) represented.add(definition);
            if (catalog.includes(definition))
                rows.add(new Execution(item, catalog.orderingTask(target.taskId),
                        !all || today.execution(item.key(), TaskListScope.TODAY) != null,
                        today.multipleExecutions(target.taskId)));
        }
        while (next < events.size()) {
            CalendarEventSnapshot event = events.get(next++);
            rows.add(new Calendar(event, calendarRowKey(event, calendarOccurrences)));
        }
        if (all) for (var item : catalog.placements) {
            if (!represented.contains(item)) rows.add(new Template(item));
        }
        if (priority) rows.sort(Comparator.comparing(Row::priority).thenComparingLong(Row::catalogOrder)
                .thenComparing(row -> row.orderingTask == null ? "" : row.orderingTask.id.value));
        return Collections.unmodifiableList(rows);
    }
}

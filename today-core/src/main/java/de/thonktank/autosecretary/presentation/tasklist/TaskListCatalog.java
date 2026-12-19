package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.presentation.today.TaskActionTarget;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One filtered snapshot for Today, All and management. Each placement keeps its schedule identity. */
public final class TaskListCatalog {
    private static final TaskListCatalog EMPTY = new TaskListCatalog(
            new TaskCatalog(Collections.emptyList()), TaskListFilter.defaults());

    public final TaskCatalog source;
    public final TaskListFilter filter;
    final boolean filtered;
    public final List<Placement> placements;
    /** Counts before search, recurrence, slot and local weekday restrictions. */
    public final int statusCount;
    public final int activeCount;
    private final Map<String, Placement> byCard = new HashMap<>();
    private final Map<String, Task> byTask = new HashMap<>();

    public static TaskListCatalog empty() { return EMPTY; }

    public TaskListCatalog(TaskCatalog source, TaskListFilter filter) {
        this.source = source;
        this.filter = filter;
        filtered = filter.active();
        String needle = filter.query.trim().toLowerCase(Locale.GERMAN);
        List<Placement> selected = new ArrayList<>();
        int active = 0;
        int inStatus = 0;
        for (TaskCatalog.Item item : source.items) {
            Task task = item.task;
            boolean archived = task.archived || task.conditionDone;
            if (!archived) active += item.schedule.size();
            if (filter.status == TaskListFilter.Status.ACTIVE && archived
                    || filter.status == TaskListFilter.Status.ARCHIVED && !archived) continue;
            inStatus += item.schedule.size();
            if (!filter.recurrences.isEmpty() && !filter.recurrences.contains(task.calendar.recurrence)) continue;
            List<Integer> matches = matchingSteps(item.steps, needle);
            if (!needle.isEmpty() && matches.isEmpty() && !contains(task.title, needle)) continue;
            for (TaskScheduleEntry entry : item.schedule) {
                if (!filter.slots.isEmpty() && !filter.slots.contains(entry.slot)) continue;
                selected.add(new Placement(item, entry, archived, matches));
            }
        }
        activeCount = active;
        statusCount = inStatus;
        selected.sort(Comparator.comparingInt((Placement value) -> value.slot.rank)
                .thenComparingLong(value -> value.task.catalogOrder)
                .thenComparing(value -> value.task.id.value));
        placements = Collections.unmodifiableList(selected);
        for (Placement item : placements) {
            byCard.put(item.cardKey, item);
            byTask.put(item.task.id.value, item.task);
        }
    }

    private static List<Integer> matchingSteps(List<TaskStepTemplate> steps, String needle) {
        if (needle.isEmpty()) return Collections.emptyList();
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++)
            if (contains(steps.get(i).text, needle)) result.add(i);
        return Collections.unmodifiableList(result);
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.GERMAN).contains(needle);
    }

    public static String cardKey(String taskId, TaskSlot slot) { return taskId + '|' + slot.name(); }

    Placement definition(TaskActionTarget target) {
        return byCard.get(cardKey(target.taskId, target.slot));
    }

    // With no explicit filter, an execution in a former slot remains visible.
    boolean includes(Placement placement) { return placement != null || !filtered; }

    // An execution can still refer to a former slot of a task with another visible placement.
    Task orderingTask(String taskId) { return byTask.get(taskId); }

    public static final class Placement {
        public final Task task;
        public final TaskScheduleEntry entry;
        public final TaskSlot slot;
        public final String cardKey;
        public final boolean archived;
        public final List<TaskStepTemplate> steps;
        /** Indices in the complete template order, shared across slots. */
        public final List<Integer> matchingSteps;

        private Placement(TaskCatalog.Item item, TaskScheduleEntry entry, boolean archived, List<Integer> matches) {
            task = item.task;
            this.entry = entry;
            slot = entry.slot;
            cardKey = cardKey(task.id.value, slot);
            this.archived = archived;
            steps = item.steps;
            matchingSteps = matches;
        }

        public boolean hasStepMatches() { return !matchingSteps.isEmpty(); }
    }
}

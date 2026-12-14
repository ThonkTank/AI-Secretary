package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Complete immutable render and control state for the management tab. */
public final class TaskManagementUiState {
    public enum Mode { LIST, SORT }


    public final TaskCatalog catalog;
    public final TaskManagementPresentationState presentation;
    public final TaskListFilter filter;
    public final String query;
    public final TaskListFilter.Status status;
    public final Set<TaskSlot> slots;
    public final Set<Recurrence> recurrences;
    /** ISO weekday 1..7, or zero for no weekday filter. */
    public final int weekday;
    public final Mode mode;
    public final Set<String> expandedCardKeys;
    public final List<TaskItem> tasks;
    public final TaskListCatalog listCatalog;
    public final List<ScheduleItem> schedule;
    /** Placement-card count after status, before time/rhythm/search filters. */
    public final int taskPoolSize;
    /** Active schedule-placement count before time/rhythm/weekday/search filters. */
    public final int schedulePoolSize;

    private TaskManagementUiState(TaskCatalog catalog, TaskManagementPresentationState presentation) {
        this.catalog = catalog == null ? new TaskCatalog(Collections.emptyList()) : catalog;
        this.presentation = presentation == null
                ? TaskManagementPresentationState.defaults() : presentation;
        this.filter = this.presentation.filter;
        this.query = this.filter.query;
        this.status = this.filter.status;
        this.slots = this.filter.slots;
        this.recurrences = this.filter.recurrences;
        this.weekday = this.presentation.mode == Mode.SORT ? this.presentation.sortWeekday : 0;
        this.mode = this.presentation.mode;
        this.expandedCardKeys = this.presentation.expandedCardKeys;
        this.taskPoolSize = countTaskPool();
        this.schedulePoolSize = countSchedulePool();
        this.tasks = Collections.unmodifiableList(projectTasks());
        this.listCatalog = new TaskListCatalog(filter, this.presentation.priorityOrder, tasks);
        this.schedule = Collections.unmodifiableList(projectSchedule());
    }

    public static TaskManagementUiState empty() {
        return new TaskManagementUiState(null, TaskManagementPresentationState.defaults());
    }

    public static TaskManagementUiState from(TaskCatalog catalog,
                                       TaskManagementPresentationState presentation) {
        return new TaskManagementUiState(catalog, presentation);
    }

    public TaskManagementUiState withCatalog(TaskCatalog value) {
        return new TaskManagementUiState(value, presentation);
    }
    public TaskManagementUiState withQuery(String value) {
        return withFilter(filter.withQuery(value));
    }
    public TaskManagementUiState withStatus(TaskListFilter.Status value) {
        return withFilter(filter.withStatus(value));
    }
    public TaskManagementUiState withSlots(Set<TaskSlot> value) {
        return withFilter(filter.withSlots(value));
    }
    public TaskManagementUiState withRecurrences(Set<Recurrence> value) {
        return withFilter(filter.withRecurrences(value));
    }
    public TaskManagementUiState withWeekday(int value) {
        return mode == Mode.SORT ? new TaskManagementUiState(catalog,
                presentation.withSortWeekday(value)) : this;
    }
    public TaskManagementUiState withMode(Mode value) {
        return new TaskManagementUiState(catalog, presentation.withMode(value));
    }
    public TaskManagementUiState resetVisibleFilters() {
        return new TaskManagementUiState(catalog, presentation.resetSortWeekdayIfVisible()
                .withFilter(filter.resetVisibleFilters()));
    }
    public TaskManagementUiState toggleExpanded(String cardKey) {
        return new TaskManagementUiState(catalog, presentation.toggleExpanded(cardKey));
    }
    private TaskManagementUiState withFilter(TaskListFilter value) {
        return new TaskManagementUiState(catalog, presentation.withFilter(value));
    }

    private List<TaskItem> projectTasks() {
        List<TaskItem> result = new ArrayList<>();
        String needle = normalizedQuery(query);
        for (TaskCatalog.Item item : catalog.items) {
            boolean archived = item.task.archived || item.task.conditionDone;
            if (!inStatus(archived)) continue;
            if (!recurrences.isEmpty() && !recurrences.contains(item.task.recurrence)) continue;
            boolean titleMatch = contains(item.task.title, needle);
            List<TaskStepTemplate> matchingSteps = matchingSteps(item.steps, needle);
            if (!needle.isEmpty() && !titleMatch && matchingSteps.isEmpty()) continue;
            for (TaskScheduleEntry placement : item.schedule) {
                if (!slots.isEmpty() && !slots.contains(placement.slot)) continue;
                String cardKey = TaskListCatalog.cardKey(item.task.id.value, placement.slot);
                boolean manual = expandedCardKeys.contains(cardKey);
                result.add(new TaskItem(item, placement, manual,
                        titleMatch, matchingSteps, needle));
            }
        }
        result.sort(Comparator.comparingInt((TaskItem value) -> value.slot.rank)
                .thenComparingLong(value -> value.task.catalogOrder)
                .thenComparing(value -> value.task.id.value));
        return result;
    }

    private List<ScheduleItem> projectSchedule() {
        List<ScheduleItem> result = new ArrayList<>();
        for (TaskCatalog.Item item : catalog.items) {
            Task task = item.task;
            if (task.archived || task.conditionDone || status == TaskListFilter.Status.ARCHIVED) continue;
            if (!recurrences.isEmpty() && !recurrences.contains(task.recurrence)) continue;
            if (!matches(item, query) || !eligibleOn(task, weekday)) continue;
            for (TaskScheduleEntry entry : item.schedule) {
                if (!slots.isEmpty() && !slots.contains(entry.slot)) continue;
                result.add(new ScheduleItem(entry.id, task.id.value, task.title,
                        entry.slot, entry.displayOrder, task.recurrence));
            }
        }
        result.sort(Comparator.comparingInt((ScheduleItem value) -> value.slot.rank)
                .thenComparingLong(value -> value.displayOrder).thenComparing(value -> value.id));
        return result;
    }

    private static boolean matches(TaskCatalog.Item item, String query) {
        String needle = normalizedQuery(query);
        if (needle.isEmpty()) return true;
        if (contains(item.task.title, needle)) return true;
        for (TaskStepTemplate step : item.steps)
            if (contains(step.text, needle)) return true;
        return false;
    }

    private int countTaskPool() {
        int count = 0;
        for (TaskCatalog.Item item : catalog.items) {
            boolean archived = item.task.archived || item.task.conditionDone;
            if (inStatus(archived)) count += item.schedule.size();
        }
        return count;
    }

    private int countSchedulePool() {
        int count = 0;
        for (TaskCatalog.Item item : catalog.items)
            if (!item.task.archived && !item.task.conditionDone) count += item.schedule.size();
        return count;
    }

    private boolean inStatus(boolean archived) {
        return status == TaskListFilter.Status.ALL || status == TaskListFilter.Status.ARCHIVED && archived
                || status == TaskListFilter.Status.ACTIVE && !archived;
    }

    private static List<TaskStepTemplate> matchingSteps(List<TaskStepTemplate> steps,
                                                         String needle) {
        if (needle.isEmpty()) return Collections.emptyList();
        List<TaskStepTemplate> result = new ArrayList<>();
        for (TaskStepTemplate step : steps) if (contains(step.text, needle)) result.add(step);
        return result;
    }

    private static String normalizedQuery(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.GERMAN);
    }

    private static boolean contains(String value, String needle) {
        return value != null && value.toLowerCase(Locale.GERMAN).contains(needle);
    }

    private static boolean eligibleOn(Task task, int weekday) {
        if (weekday == 0 || task.recurrence == Recurrence.DAILY
                || task.recurrence == Recurrence.INTERVAL) return true;
        if (task.recurrence == Recurrence.WEEKDAYS)
            return (task.weekdayMask & 1 << (weekday - 1)) != 0;
        return task.nextDueOn != null
                && task.nextDueOn.getDayOfWeek() == DayOfWeek.of(weekday);
    }

    public static final class TaskItem extends TaskListCatalog.Placement {
        public final List<TaskStepTemplate> steps;
        public final List<TaskStepTemplate> visibleSteps;
        public final List<TaskStepTemplate> matchingSteps;
        public final List<TaskScheduleEntry> schedule;
        public final TaskScheduleEntry placement;
        public final boolean expanded;
        public final boolean manuallyExpanded;
        public final boolean searchExpanded;
        public final boolean titleMatch;
        public final String needle;
        TaskItem(TaskCatalog.Item item, TaskScheduleEntry placement,
                 boolean manuallyExpanded, boolean titleMatch,
                 List<TaskStepTemplate> matchingSteps, String needle) {
            super(item.task, placement.slot);
            steps = item.steps; schedule = item.schedule;
            this.placement = placement;
            this.manuallyExpanded = manuallyExpanded;
            this.matchingSteps = Collections.unmodifiableList(new ArrayList<>(matchingSteps));
            this.searchExpanded = !needle.isEmpty() && !matchingSteps.isEmpty();
            this.expanded = manuallyExpanded || searchExpanded;
            this.visibleSteps = searchExpanded ? this.matchingSteps : steps;
            this.titleMatch = titleMatch;
            this.needle = needle;
        }
    }

    public static final class ScheduleItem {
        public final String id;
        public final String taskId;
        public final String title;
        public final TaskSlot slot;
        public final long displayOrder;
        public final Recurrence recurrence;
        ScheduleItem(String id, String taskId, String title, TaskSlot slot,
                     long displayOrder, Recurrence recurrence) {
            this.id = id; this.taskId = taskId; this.title = title; this.slot = slot;
            this.displayOrder = displayOrder; this.recurrence = recurrence;
        }
    }
}

package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog.Placement;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Complete immutable render and control state for the management tab. */
public final class TaskManagementUiState {
    public enum Mode { LIST, SORT }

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
    public final List<Placement> tasks;
    public final TaskListCatalog listCatalog;
    public final List<Placement> schedule;
    /** Placement-card count after status, before time/rhythm/search filters. */
    public final int taskPoolSize;
    /** Active schedule-placement count before time/rhythm/weekday/search filters. */
    public final int schedulePoolSize;

    private TaskManagementUiState(TaskCatalog source, TaskManagementPresentationState presentation,
                                  TaskManagementUiState previous) {
        this.presentation = presentation;
        filter = presentation.filter;
        query = filter.query;
        status = filter.status;
        slots = filter.slots;
        recurrences = filter.recurrences;
        mode = presentation.mode;
        weekday = mode == Mode.SORT ? presentation.sortWeekday : 0;
        expandedCardKeys = presentation.expandedCardKeys;

        boolean sameSelection = previous != null && previous.listCatalog.source == source
                && previous.filter.equals(filter);
        listCatalog = sameSelection ? previous.listCatalog : new TaskListCatalog(source, filter);
        taskPoolSize = listCatalog.statusCount;
        schedulePoolSize = listCatalog.activeCount;
        tasks = listCatalog.placements;
        schedule = sameSelection && weekday == previous.weekday ? previous.schedule : projectSchedule();
    }

    public static TaskManagementUiState empty() {
        return from(null, TaskManagementPresentationState.defaults());
    }

    public static TaskManagementUiState from(TaskCatalog catalog, TaskManagementPresentationState presentation) {
        return new TaskManagementUiState(catalog == null ? TaskListCatalog.empty().source : catalog,
                presentation == null ? TaskManagementPresentationState.defaults() : presentation, null);
    }

    public TaskManagementUiState withCatalog(TaskCatalog value) {
        return new TaskManagementUiState(value == null ? TaskListCatalog.empty().source : value, presentation, this);
    }

    public TaskManagementUiState withPresentation(TaskManagementPresentationState value) {
        return presentation.equals(value) ? this : new TaskManagementUiState(listCatalog.source, value, this);
    }

    public boolean isExpanded(Placement item) {
        return item.hasStepMatches() || expandedCardKeys.contains(item.cardKey);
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
        return mode == Mode.SORT ? withPresentation(presentation.withSortWeekday(value)) : this;
    }
    public TaskManagementUiState withMode(Mode value) {
        return withPresentation(presentation.withMode(value));
    }
    public TaskManagementUiState resetVisibleFilters() {
        return withPresentation(presentation.resetSortWeekdayIfVisible()
                .withFilter(filter.resetVisibleFilters()));
    }
    public TaskManagementUiState toggleExpanded(String cardKey) {
        return withPresentation(presentation.toggleExpanded(cardKey));
    }
    private TaskManagementUiState withFilter(TaskListFilter value) {
        return withPresentation(presentation.withFilter(value));
    }

    private List<Placement> projectSchedule() {
        List<Placement> result = new ArrayList<>();
        for (Placement item : tasks)
            if (!item.archived && eligibleOn(item.task, weekday)) result.add(item);
        result.sort(Comparator.comparingInt((Placement item) -> item.slot.rank)
                .thenComparingLong(item -> item.entry.displayOrder).thenComparing(item -> item.entry.id));
        return Collections.unmodifiableList(result);
    }

    private static boolean eligibleOn(Task task, int weekday) {
        var calendar = task.calendar;
        if (weekday == 0 || calendar.recurrence == Recurrence.DAILY
                || calendar.recurrence == Recurrence.INTERVAL) return true;
        if (calendar.recurrence == Recurrence.WEEKDAYS)
            return (calendar.weekdayMask & 1 << (weekday - 1)) != 0;
        return calendar.nextDueOn != null
                && calendar.nextDueOn.getDayOfWeek() == DayOfWeek.of(weekday);
    }
}

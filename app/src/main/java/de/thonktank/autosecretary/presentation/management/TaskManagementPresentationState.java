package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/** Immutable rendering snapshot of the shared filter and the management display choices. */
public final class TaskManagementPresentationState {
    /** Null keeps the scope defaults (day order today, priority in all tasks). */
    public final Boolean priorityOrder;
    public final TaskListFilter filter;
    public final TaskManagementUiState.Mode mode;
    /** Local ISO weekday (0 means any day); retained but inactive outside SORT. */
    public final int sortWeekday;
    public final Set<String> expandedCardKeys;

    public TaskManagementPresentationState(TaskListFilter filter, TaskManagementUiState.Mode mode,
                                     Set<String> expandedCardKeys) {
        this(filter, mode, expandedCardKeys, null, 0);
    }

    TaskManagementPresentationState(TaskListFilter filter, TaskManagementUiState.Mode mode,
                              Set<String> expandedCardKeys, Boolean priorityOrder, int sortWeekday) {
        this.priorityOrder = priorityOrder;
        this.sortWeekday = sortWeekday < 0 || sortWeekday > 7 ? 0 : sortWeekday;
        TaskManagementUiState.Mode safeMode = mode == null ? TaskManagementUiState.Mode.LIST : mode;
        TaskListFilter safeFilter = filter == null ? TaskListFilter.defaults() : filter;
        this.mode = safeMode;
        this.filter = safeMode == TaskManagementUiState.Mode.SORT
                ? safeFilter.withStatus(TaskListFilter.Status.ACTIVE) : safeFilter;
        this.expandedCardKeys = Collections.unmodifiableSet(new LinkedHashSet<>(
                expandedCardKeys == null ? Collections.emptySet() : expandedCardKeys));
    }

    public static TaskManagementPresentationState defaults() {
        return new TaskManagementPresentationState(TaskListFilter.defaults(),
                TaskManagementUiState.Mode.LIST, Collections.emptySet());
    }

    public TaskManagementPresentationState withFilter(TaskListFilter value) {
        return new TaskManagementPresentationState(value, mode, expandedCardKeys, priorityOrder, sortWeekday);
    }

    public TaskManagementPresentationState withPriorityOrder(Boolean priority) {
        return new TaskManagementPresentationState(filter, mode, expandedCardKeys, priority, sortWeekday);
    }

    public TaskManagementPresentationState withMode(TaskManagementUiState.Mode value) {
        return new TaskManagementPresentationState(filter, value, expandedCardKeys, priorityOrder, sortWeekday);
    }

    public TaskManagementPresentationState withSortWeekday(int value) {
        return new TaskManagementPresentationState(filter, mode, expandedCardKeys, priorityOrder, value);
    }

    public TaskManagementPresentationState resetSortWeekdayIfVisible() {
        return mode == TaskManagementUiState.Mode.SORT ? withSortWeekday(0) : this;
    }

    public TaskManagementPresentationState toggleExpanded(String cardKey) {
        Set<String> values = new LinkedHashSet<>(expandedCardKeys);
        if (!values.add(cardKey)) values.remove(cardKey);
        return new TaskManagementPresentationState(filter, mode, values, priorityOrder, sortWeekday);
    }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TaskManagementPresentationState)) return false;
        TaskManagementPresentationState value = (TaskManagementPresentationState) other;
        return Objects.equals(priorityOrder, value.priorityOrder) && filter.equals(value.filter) && mode == value.mode
                && sortWeekday == value.sortWeekday && expandedCardKeys.equals(value.expandedCardKeys);
    }

    @Override public int hashCode() {
        return Objects.hash(filter, mode, expandedCardKeys, priorityOrder, sortWeekday);
    }
}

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
    public final Set<String> expandedCardKeys;

    public TaskManagementPresentationState(TaskListFilter filter, TaskManagementUiState.Mode mode,
                                     Set<String> expandedCardKeys) {
        this(filter, mode, expandedCardKeys, null);
    }

    TaskManagementPresentationState(TaskListFilter filter, TaskManagementUiState.Mode mode,
                              Set<String> expandedCardKeys, Boolean priorityOrder) {
        this.priorityOrder = priorityOrder;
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
        return new TaskManagementPresentationState(value, mode, expandedCardKeys, priorityOrder);
    }

    public TaskManagementPresentationState withPriorityOrder(Boolean priority) {
        return new TaskManagementPresentationState(filter, mode, expandedCardKeys, priority);
    }

    public TaskManagementPresentationState withMode(TaskManagementUiState.Mode value) {
        return new TaskManagementPresentationState(filter, value, expandedCardKeys, priorityOrder);
    }

    public TaskManagementPresentationState toggleExpanded(String cardKey) {
        Set<String> values = new LinkedHashSet<>(expandedCardKeys);
        if (!values.add(cardKey)) values.remove(cardKey);
        return new TaskManagementPresentationState(filter, mode, values, priorityOrder);
    }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TaskManagementPresentationState)) return false;
        TaskManagementPresentationState value = (TaskManagementPresentationState) other;
        return Objects.equals(priorityOrder, value.priorityOrder) && filter.equals(value.filter) && mode == value.mode
                && expandedCardKeys.equals(value.expandedCardKeys);
    }

    @Override public int hashCode() {
        return Objects.hash(filter, mode, expandedCardKeys, priorityOrder);
    }
}

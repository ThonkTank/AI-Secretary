package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/** Android-free, immutable controls shared by the execution list and catalog. */
public final class TaskListFilter {
    public enum Status { ACTIVE, ARCHIVED, ALL }

    public final String query;
    public final Status status;
    public final Set<TaskSlot> slots;
    public final Set<Recurrence> recurrences;
    public final int weekday;

    public TaskListFilter(String query, Status status, Set<TaskSlot> slots,
                          Set<Recurrence> recurrences, int weekday) {
        this.query = query == null ? "" : query;
        this.status = status == null ? Status.ACTIVE : status;
        this.slots = Collections.unmodifiableSet(copySlots(slots));
        this.recurrences = Collections.unmodifiableSet(copyRecurrences(recurrences));
        this.weekday = weekday < 0 || weekday > 7 ? 0 : weekday;
    }

    public boolean active() {
        return !query.trim().isEmpty() || !slots.isEmpty() || !recurrences.isEmpty()
                || weekday != 0 || status != Status.ACTIVE;
    }

    public static TaskListFilter defaults() {
        return new TaskListFilter("", Status.ACTIVE, Collections.emptySet(),
                Collections.emptySet(), 0);
    }

    public TaskListFilter withQuery(String value) {
        return copy(value, status, slots, recurrences, weekday);
    }
    public TaskListFilter withStatus(Status value) {
        return copy(query, value, slots, recurrences, weekday);
    }
    public TaskListFilter withSlots(Set<TaskSlot> value) {
        return copy(query, status, value, recurrences, weekday);
    }
    public TaskListFilter withRecurrences(Set<Recurrence> value) {
        return copy(query, status, slots, value, weekday);
    }
    public TaskListFilter withWeekday(int value) {
        return copy(query, status, slots, recurrences, value);
    }

    public TaskListFilter resetVisibleFilters() {
        return copy(query, Status.ACTIVE, Collections.emptySet(),
                Collections.emptySet(), 0);
    }

    private TaskListFilter copy(String query, Status status,
                                Set<TaskSlot> slots, Set<Recurrence> recurrences, int weekday) {
        return new TaskListFilter(query, status, slots, recurrences, weekday);
    }

    private static EnumSet<TaskSlot> copySlots(Set<TaskSlot> values) {
        return values == null || values.isEmpty() ? EnumSet.noneOf(TaskSlot.class)
                : EnumSet.copyOf(values);
    }

    private static EnumSet<Recurrence> copyRecurrences(Set<Recurrence> values) {
        return values == null || values.isEmpty() ? EnumSet.noneOf(Recurrence.class)
                : EnumSet.copyOf(values);
    }

    @Override public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof TaskListFilter)) return false;
        TaskListFilter value = (TaskListFilter) other;
        return weekday == value.weekday && query.equals(value.query) && status == value.status
                && slots.equals(value.slots) && recurrences.equals(value.recurrences);
    }

    @Override public int hashCode() {
        return Objects.hash(query, status, slots, recurrences, weekday);
    }
}

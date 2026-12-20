package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/** Calendar of one task or flow. Placements and completion history are independent of its cursor. */
public final class TaskCalendar {
    public final TaskId id;
    public final TaskKind kind;
    public final Recurrence recurrence;
    public final int intervalDays;
    public final int weekdayMask;
    public final LocalDate nextDueOn;
    /** First due date, retained across edits and planning for step intervals. */
    public final LocalDate cadenceAnchorOn;
    public final TaskBoundKind boundKind;
    public final LocalDate boundUntilOn;
    public final Integer boundWeeks;
    public final Integer remainingCount;
    public final MissedOccurrenceMode missedOccurrenceMode;

    public TaskCalendar(TaskId id, TaskKind kind, Recurrence recurrence, int intervalDays, int weekdayMask,
                        LocalDate nextDueOn, LocalDate cadenceAnchorOn, TaskBoundKind boundKind,
                        LocalDate boundUntilOn, Integer boundWeeks, Integer remainingCount,
                        MissedOccurrenceMode missedOccurrenceMode) {
        if (id == null || kind == null || recurrence == null || boundKind == null || missedOccurrenceMode == null)
            throw new IllegalArgumentException("Task identity, recurrence and bound are required");
        if (recurrence == Recurrence.WEEKDAYS && weekdayMask == 0)
            throw new IllegalArgumentException("Weekday recurrence needs at least one weekday");
        this.id = id;
        this.kind = kind;
        this.recurrence = recurrence;
        this.intervalDays = Math.max(1, intervalDays);
        this.weekdayMask = weekdayMask;
        this.nextDueOn = nextDueOn;
        this.cadenceAnchorOn = cadenceAnchorOn;
        this.boundKind = recurrence == Recurrence.ONCE ? TaskBoundKind.FOREVER : boundKind;
        this.boundUntilOn = boundUntilOn;
        this.boundWeeks = this.boundKind == TaskBoundKind.FOR_WEEKS ? boundWeeks : null;
        this.remainingCount = this.boundKind == TaskBoundKind.N_TIMES ? remainingCount : null;
        this.missedOccurrenceMode = missedOccurrenceMode;
    }

    static TaskCalendar from(TaskId id, TaskKind kind, TaskDefinition draft, LocalDate next, LocalDate anchor) {
        return new TaskCalendar(id, kind, draft.recurrence, draft.intervalDays, draft.weekdayMask,
                next, anchor, draft.boundKind, draft.boundUntilOn, draft.boundWeeks,
                draft.remainingCount, draft.missedOccurrenceMode);
    }

    public TaskCalendar edit(TaskDefinition draft, LocalDate next) {
        return from(id, kind, draft, next, cadenceAnchorOn);
    }

    TaskCalendar withKind(TaskKind value) {
        return new TaskCalendar(id, value, recurrence, intervalDays, weekdayMask, nextDueOn, cadenceAnchorOn,
                boundKind, boundUntilOn, boundWeeks, remainingCount, missedOccurrenceMode);
    }

    public boolean allows(int alreadyPlanned) {
        return boundKind != TaskBoundKind.N_TIMES
                || remainingCount != null && alreadyPlanned < remainingCount;
    }

    public TaskCalendar afterPlanning(LocalDate next, int count) {
        Integer remaining = remainingCount;
        if (boundKind == TaskBoundKind.N_TIMES)
            remaining = Math.max(0, (remainingCount == null ? 0 : remainingCount) - count);
        return withProgress(next, remaining);
    }

    TaskCalendar withProgress(LocalDate next, Integer remaining) {
        if (Objects.equals(next, nextDueOn) && Objects.equals(remaining, remainingCount)) return this;
        return new TaskCalendar(id, kind, recurrence, intervalDays, weekdayMask, next, cadenceAnchorOn,
                boundKind, boundUntilOn, boundWeeks, remaining, missedOccurrenceMode);
    }
}

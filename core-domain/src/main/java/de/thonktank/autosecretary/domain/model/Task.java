package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;

/** A task definition. Time-of-day placement lives exclusively in {@link TaskSchedule}. */
public final class Task {
    public final TaskId id;
    public final TaskKind kind;
    public final String title;
    public final TaskCalendar calendar;
    public final boolean ongoing;
    public final String conditionText;
    public final boolean conditionDone;
    public final boolean archived;
    public final LocalDate lastScheduledOn;
    public final LocalDate lastCompletedOn;
    public final long catalogOrder;
    public final boolean hasCompletedOccurrence;
    public final Integer estimatedMinutes;
    public final LocalDate deadlineOn;
    public final TaskPriority priority;
    public final String note;

    public Task(TaskCalendar calendar, String title, boolean ongoing, String conditionText,
                boolean conditionDone, boolean archived, LocalDate lastScheduledOn, LocalDate lastCompletedOn,
                long catalogOrder, boolean hasCompletedOccurrence, Integer estimatedMinutes,
                LocalDate deadlineOn, String note, TaskPriority priority) {
        this.priority = java.util.Objects.requireNonNull(priority);
        this.title = TaskTitle.requireValid(title);
        if (ongoing && (conditionText == null || conditionText.trim().isEmpty()))
            throw new IllegalArgumentException("Ongoing task needs a completion condition");
        if (estimatedMinutes != null && estimatedMinutes < 1)
            throw new IllegalArgumentException("Estimated duration must be positive");
        this.calendar = calendar;
        this.id = calendar.id;
        this.kind = calendar.kind;
        this.ongoing = ongoing;
        this.conditionText = conditionText == null ? "" : conditionText.trim();
        this.conditionDone = conditionDone;
        this.archived = archived;
        this.lastScheduledOn = lastScheduledOn;
        this.lastCompletedOn = lastCompletedOn;
        this.catalogOrder = catalogOrder;
        this.hasCompletedOccurrence = hasCompletedOccurrence;
        this.estimatedMinutes = estimatedMinutes;
        this.deadlineOn = calendar.recurrence == Recurrence.ONCE ? deadlineOn : null;
        this.note = note == null ? "" : note;
    }

    public static Task create(TaskId id, TaskDefinition definition, LocalDate firstDueOn,
                              long catalogOrder) {
        definition.requirePositiveNewLimit();
        return new Task(TaskCalendar.from(id, TaskKind.TASK, definition, firstDueOn, firstDueOn),
                definition.title, false, "", false, false, null, null, catalogOrder, false,
                definition.estimatedMinutes, definition.deadlineOn, definition.note, TaskPriority.NORMAL);
    }

    public static Task restore(TaskId id, String title, Recurrence recurrence, int intervalDays,
                               int weekdayMask, boolean ongoing, String conditionText,
                               boolean conditionDone, boolean archived, LocalDate nextDueOn,
                               LocalDate lastScheduledOn, LocalDate lastCompletedOn,
                               LocalDate cadenceAnchorOn, long catalogOrder,
                               boolean hasCompletedOccurrence, Integer estimatedMinutes,
                               TaskBoundKind boundKind, LocalDate boundUntilOn, Integer boundWeeks,
                               Integer remainingCount, LocalDate deadlineOn, String note) {
        return restore(id, title, recurrence, intervalDays, weekdayMask, ongoing, conditionText,
                conditionDone, archived, nextDueOn, lastScheduledOn, lastCompletedOn,
                cadenceAnchorOn, catalogOrder, hasCompletedOccurrence, estimatedMinutes,
                boundKind, boundUntilOn, boundWeeks, remainingCount, deadlineOn, note,
                MissedOccurrenceMode.COLLAPSE);
    }

    public static Task restore(TaskId id, String title, Recurrence recurrence, int intervalDays,
                               int weekdayMask, boolean ongoing, String conditionText,
                               boolean conditionDone, boolean archived, LocalDate nextDueOn,
                               LocalDate lastScheduledOn, LocalDate lastCompletedOn,
                               LocalDate cadenceAnchorOn, long catalogOrder,
                               boolean hasCompletedOccurrence, Integer estimatedMinutes,
                               TaskBoundKind boundKind, LocalDate boundUntilOn, Integer boundWeeks,
                               Integer remainingCount, LocalDate deadlineOn, String note,
                               MissedOccurrenceMode missedOccurrenceMode) {
        var calendar = new TaskCalendar(id, TaskKind.TASK, recurrence, intervalDays, weekdayMask,
                nextDueOn, cadenceAnchorOn, boundKind, boundUntilOn, boundWeeks, remainingCount,
                missedOccurrenceMode);
        return new Task(calendar, title, ongoing, conditionText, conditionDone, archived, lastScheduledOn,
                lastCompletedOn, catalogOrder, hasCompletedOccurrence, estimatedMinutes, deadlineOn,
                note, TaskPriority.NORMAL);
    }

    public Task edit(String newTitle, long newCatalogOrder) {
        return new Task(calendar, newTitle, ongoing, conditionText, conditionDone, archived,
                lastScheduledOn, lastCompletedOn, newCatalogOrder, hasCompletedOccurrence,
                estimatedMinutes, deadlineOn, note, priority);
    }

    public Task editDefinition(TaskDefinition definition, long newCatalogOrder) {
        return editDefinition(definition, newCatalogOrder, calendar.nextDueOn);
    }

    public Task editDefinition(TaskDefinition definition, long newCatalogOrder, LocalDate nextDueOn) {
        var edited = TaskCalendar.from(id, kind, definition, nextDueOn, calendar.cadenceAnchorOn);
        return new Task(edited, definition.title, ongoing, conditionText, conditionDone, archived,
                lastScheduledOn, lastCompletedOn, newCatalogOrder, hasCompletedOccurrence,
                definition.estimatedMinutes, definition.deadlineOn, definition.note, priority);
    }

    public Task withCatalogOrder(long newCatalogOrder) { return edit(title, newCatalogOrder); }

    public Task withKind(TaskKind value) {
        return kind == value ? this : withAttributes(calendar.withKind(value), priority);
    }

    public Task withPriority(TaskPriority value) {
        return priority == value ? this : withAttributes(calendar, value);
    }

    private Task withAttributes(TaskCalendar value, TaskPriority newPriority) {
        return new Task(value, title, ongoing, conditionText, conditionDone, archived,
                lastScheduledOn, lastCompletedOn, catalogOrder, hasCompletedOccurrence,
                estimatedMinutes, deadlineOn, note, newPriority);
    }

    public Task afterPlanning(LocalDate next, int count) {
        return withAttributes(calendar.afterPlanning(next, count), priority);
    }

    public Task withPlanningProgress(TaskCalendar planned) {
        if (!id.equals(planned.id)) throw new IllegalArgumentException("Calendar belongs to another task");
        return withAttributes(calendar.withProgress(planned.nextDueOn, planned.remainingCount), priority);
    }

    public Task withOccurrenceState(boolean newArchived, LocalDate newLastScheduledOn,
                                    LocalDate newLastCompletedOn, boolean newHasCompletedOccurrence) {
        return new Task(calendar, title, ongoing, conditionText, conditionDone, newArchived,
                newLastScheduledOn, newLastCompletedOn,
                catalogOrder, newHasCompletedOccurrence, estimatedMinutes, deadlineOn, note, priority);
    }

    public Task closeCondition(LocalDate completedOn) {
        return new Task(calendar, title, ongoing, conditionText, true, true, lastScheduledOn,
                completedOn, catalogOrder, hasCompletedOccurrence, estimatedMinutes, deadlineOn, note, priority);
    }

    public Task reopenCondition() {
        return new Task(calendar, title, ongoing, conditionText, false, false, lastScheduledOn,
                lastCompletedOn, catalogOrder, hasCompletedOccurrence, estimatedMinutes, deadlineOn, note, priority);
    }
}

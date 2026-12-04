package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;

public final class TaskDefinition {
    public final String title;
    public final Integer estimatedMinutes;
    public final TaskSlot fallbackSlot;
    public final Recurrence recurrence;
    public final int intervalDays;
    public final int weekdayMask;
    public final int timeOfDayMask;
    public final TaskBoundKind boundKind;
    public final LocalDate boundUntilOn;
    public final Integer boundWeeks;
    public final Integer remainingCount;
    public final LocalDate deadlineOn;
    public final String note;
    public final MissedOccurrenceMode missedOccurrenceMode;
    public final List<TaskStepDefinition> steps;

    public TaskDefinition(String title, Integer estimatedMinutes, TaskSlot fallbackSlot,
                          Recurrence recurrence, int intervalDays, int weekdayMask,
                          int timeOfDayMask, TaskBoundKind boundKind, LocalDate boundUntilOn,
                          Integer boundWeeks, Integer remainingCount, LocalDate deadlineOn,
                          String note, List<TaskStepDefinition> steps) {
        this(title, estimatedMinutes, fallbackSlot, recurrence, intervalDays, weekdayMask,
                timeOfDayMask, boundKind, boundUntilOn, boundWeeks, remainingCount, deadlineOn,
                note, MissedOccurrenceMode.COLLAPSE, steps);
    }

    public TaskDefinition(String title, Integer estimatedMinutes, TaskSlot fallbackSlot,
                          Recurrence recurrence, int intervalDays, int weekdayMask,
                          int timeOfDayMask, TaskBoundKind boundKind, LocalDate boundUntilOn,
                          Integer boundWeeks, Integer remainingCount, LocalDate deadlineOn,
                          String note, MissedOccurrenceMode missedOccurrenceMode,
                          List<TaskStepDefinition> steps) {
        if (title == null || title.trim().isEmpty() || title.trim().length() > 120)
            throw new IllegalArgumentException("Task title must contain 1 to 120 characters");
        if (estimatedMinutes != null && estimatedMinutes < 1)
            throw new IllegalArgumentException("Estimated duration must be positive");
        if (fallbackSlot == null || recurrence == null || boundKind == null
                || missedOccurrenceMode == null || steps == null)
            throw new IllegalArgumentException("Task definition is incomplete");
        if (recurrence == Recurrence.WEEKDAYS && (weekdayMask & 0x7f) == 0)
            throw new IllegalArgumentException("Weekday recurrence needs a weekday");
        if (recurrence == Recurrence.INTERVAL && intervalDays < 1)
            throw new IllegalArgumentException("Interval must be positive");
        if (recurrence != Recurrence.ONCE && (timeOfDayMask & TimeOfDay.ALL_MASK) == 0)
            throw new IllegalArgumentException("Recurring task needs a time of day");
        LocalDate until = null;
        Integer weeks = null;
        Integer count = null;
        LocalDate deadline = null;
        if (recurrence == Recurrence.ONCE) {
            deadline = deadlineOn;
        } else if (boundKind == TaskBoundKind.UNTIL_DATE) {
            if (boundUntilOn == null) throw new IllegalArgumentException("End date is required");
            until = boundUntilOn;
        } else if (boundKind == TaskBoundKind.FOR_WEEKS) {
            if (boundUntilOn == null || boundWeeks == null || boundWeeks < 1)
                throw new IllegalArgumentException("Positive week bound and end date are required");
            until = boundUntilOn;
            weeks = boundWeeks;
        } else if (boundKind == TaskBoundKind.N_TIMES) {
            if (remainingCount == null || remainingCount < 0)
                throw new IllegalArgumentException("Occurrence count must not be negative");
            count = remainingCount;
        }
        List<TaskStepDefinition> copied = new ArrayList<>();
        Set<String> identities = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            TaskStepDefinition step = Objects.requireNonNull(steps.get(i), "step");
            if (step.id != null && !identities.add(step.id))
                throw new IllegalArgumentException("Schritt-ID ist mehrfach vorhanden: " + step.id);
            if (step.position != i) throw new IllegalArgumentException("Step positions must be contiguous");
            copied.add(recurrence == Recurrence.ONCE
                    && (step.weekdayMask != 0 || step.intervalDays != 0)
                    ? new TaskStepDefinition(step.id, i, step.text, 0, 0,
                    step.prescription, step.note, step.activationKind)
                    : step);
        }
        this.title = title.trim();
        this.estimatedMinutes = estimatedMinutes;
        this.fallbackSlot = fallbackSlot;
        this.recurrence = recurrence;
        this.intervalDays = recurrence == Recurrence.INTERVAL ? intervalDays : 1;
        this.weekdayMask = recurrence == Recurrence.WEEKDAYS ? weekdayMask & 0x7f : 0;
        this.timeOfDayMask = recurrence == Recurrence.ONCE ? 0 : timeOfDayMask & TimeOfDay.ALL_MASK;
        this.boundKind = recurrence == Recurrence.ONCE ? TaskBoundKind.FOREVER : boundKind;
        this.boundUntilOn = until;
        this.boundWeeks = weeks;
        this.remainingCount = count;
        this.deadlineOn = deadline;
        this.note = note == null ? "" : note;
        this.missedOccurrenceMode = missedOccurrenceMode;
        this.steps = Collections.unmodifiableList(copied);
    }

    /** Returns the current editable values, including an exhausted schedule's zero balance. */
    public static TaskDefinition from(Task task, List<TaskStepTemplate> templates,
                                      List<TaskScheduleEntry> placements) {
        if (placements.isEmpty()) throw new IllegalArgumentException("Task needs a schedule placement");
        int times = 0;
        for (TaskScheduleEntry entry : placements) times |= TimeOfDay.fromSlot(entry.slot).bit;
        List<TaskStepDefinition> steps = new ArrayList<>();
        for (TaskStepTemplate template : templates) steps.add(template.definition());
        return new TaskDefinition(task.title, task.estimatedMinutes, placements.get(0).slot,
                task.recurrence, task.intervalDays, task.weekdayMask, times, task.boundKind,
                task.boundUntilOn, task.boundWeeks, task.remainingCount, task.deadlineOn, task.note,
                task.missedOccurrenceMode, steps);
    }

    /** A zero balance describes an exhausted schedule. Setting a new limit requires a positive count. */
    public void requirePositiveNewLimit() {
        if (boundKind == TaskBoundKind.N_TIMES && remainingCount == 0)
            throw new IllegalArgumentException("Die neue Anzahl muss positiv sein.");
    }

    public TaskSlot primarySlot() {
        return recurrence == Recurrence.ONCE ? fallbackSlot
                : TimeOfDay.earliestSlot(timeOfDayMask, fallbackSlot);
    }

    /** Concise canonical definition for callers that do not need advanced editor fields. */
    public static TaskDefinition basic(String title, TaskSlot slot, Recurrence recurrence,
                                       int intervalDays, int weekdayMask,
                                       List<String> stepTitles) {
        List<TaskStepDefinition> steps = new ArrayList<>();
        for (String value : stepTitles)
            if (value != null && !value.trim().isEmpty())
                steps.add(new TaskStepDefinition(null, steps.size(), value, 0,
                        0, StepPrescription.forAmount(StepAmount.none()), "",
                        StepActivationKind.SCHEDULED));
        return new TaskDefinition(title, null, slot, recurrence, intervalDays, weekdayMask,
                recurrence == Recurrence.ONCE ? 0 : TimeOfDay.fromSlot(slot).bit,
                TaskBoundKind.FOREVER, null, null, null, null, "", steps);
    }
}

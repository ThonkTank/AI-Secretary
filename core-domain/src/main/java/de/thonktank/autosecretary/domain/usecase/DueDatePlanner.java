package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.List;
import java.util.Set;

/** Pure calendar planning. It does not inspect or mutate open occurrence state. */
final class DueDatePlanner {
    Plan throughToday(Task task, TaskSchedule schedule, LocalDate today, List<Occurrence> history,
                      List<TaskStepTemplate> templates) {
        List<PlannedDue> dues = new ArrayList<>();
        LocalDate cursor = task.planningCursor();
        if (!allowed(task, 0))
            return new Plan(dues, null, cursor != null);
        Map<TaskSlot, Set<LocalDate>> existingDates = new EnumMap<>(TaskSlot.class);
        for (Occurrence occurrence : history)
            if (occurrence.kind != OccurrenceKind.FLOW_STEP && task.id.equals(occurrence.taskId))
                existingDates.computeIfAbsent(occurrence.slot, ignored -> new HashSet<>())
                        .add(occurrence.scheduledOn);
        List<TaskSlot> slots = schedule.slots(task.id);
        if (slots.isEmpty())
            throw new IllegalStateException("Active task has no schedule: " + task.id.value);
        LocalDate intervalAnchor = task.cadenceAnchorOn;
        if (!task.archived && !task.conditionDone && hasIntervalCadence(templates)
                && intervalAnchor == null)
            throw new IllegalStateException("Active task with step intervals has no cadence "
                    + "anchor: " + task.id.value);
        while (cursor != null && !cursor.isAfter(today)
                && ScheduleCalculator.withinBound(task, cursor)) {
            List<TaskStepTemplate> daySteps = null;
            for (TaskSlot slot : slots) {
                if (!allowed(task, dues.size())) break;
                if (existingDates.getOrDefault(slot, Collections.emptySet()).contains(cursor)) continue;
                // Cadence depends on the date alone. Share one immutable selection across slots.
                if (daySteps == null) daySteps = applicable(templates, cursor, intervalAnchor);
                dues.add(new PlannedDue(cursor, slot, daySteps));
            }
            cursor = allowed(task, dues.size()) ? ScheduleCalculator.nextDue(task, cursor) : null;
        }
        if (cursor != null && !ScheduleCalculator.withinBound(task, cursor)) cursor = null;
        return new Plan(dues, cursor, !Objects.equals(cursor, task.planningCursor()));
    }

    private static boolean allowed(Task task, int alreadyPlanned) {
        return task.boundKind != TaskBoundKind.N_TIMES
                || task.remainingCount != null && alreadyPlanned < task.remainingCount;
    }

    private static List<TaskStepTemplate> applicable(List<TaskStepTemplate> templates,
                                                      LocalDate date, LocalDate intervalAnchor) {
        if (templates == null) return Collections.emptyList();
        List<TaskStepTemplate> result = new ArrayList<>();
        for (TaskStepTemplate template : templates)
            if (appliesOn(template, date, intervalAnchor)) result.add(template);
        return Collections.unmodifiableList(result);
    }

    private static boolean appliesOn(TaskStepTemplate template, LocalDate date,
                                     LocalDate intervalAnchor) {
        if (template.activationKind == StepActivationKind.FOLLOW_UP) return false;
        if (!ScheduleCalculator.appliesOn(template.weekdayMask, date)) return false;
        if (template.intervalDays == 0) return true;
        long elapsed = ChronoUnit.DAYS.between(intervalAnchor, date);
        return elapsed >= 0 && elapsed % template.intervalDays == 0;
    }

    private static boolean hasIntervalCadence(List<TaskStepTemplate> templates) {
        if (templates == null) return false;
        for (TaskStepTemplate template : templates)
            if (template.intervalDays > 0) return true;
        return false;
    }

    static final class Plan {
        final List<PlannedDue> dues;
        final LocalDate nextDue;
        final boolean nextDueChanged;

        private Plan(List<PlannedDue> dues, LocalDate nextDue, boolean nextDueChanged) {
            this.dues = Collections.unmodifiableList(dues);
            this.nextDue = nextDue;
            this.nextDueChanged = nextDueChanged;
        }
    }

    static final class PlannedDue {
        final LocalDate scheduledOn;
        final TaskSlot slot;
        final List<TaskStepTemplate> templates;

        private PlannedDue(LocalDate scheduledOn, TaskSlot slot, List<TaskStepTemplate> templates) {
            this.scheduledOn = scheduledOn;
            this.slot = slot;
            this.templates = templates;
        }
    }
}

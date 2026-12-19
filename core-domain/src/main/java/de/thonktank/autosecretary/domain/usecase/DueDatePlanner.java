package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/** Resolve date and slot collisions before loading any step payloads. */
final class DueDatePlanner {
    private DueDatePlanner() { }

    static List<Plan> throughToday(List<Task> active, TaskSchedule schedule, LocalDate today,
                                   Map<TaskId, List<Occurrence>> history,
                                   Function<List<TaskId>, List<TaskStepTemplate>> loadTemplates) {
        List<CalendarPlan> calendar = new ArrayList<>(active.size());
        List<TaskId> requested = new ArrayList<>();
        for (Task task : active) {
            CalendarPlan dates = datesFor(task, schedule, today, history.getOrDefault(task.id, Collections.emptyList()));
            calendar.add(dates);
            if (!dates.slots.isEmpty() || dates.needsAnchorCheck()) requested.add(task.id);
        }
        Map<TaskId, List<TaskStepTemplate>> templates = requested.isEmpty() ? Collections.emptyMap()
                : TaskStepTemplate.byTask(loadTemplates.apply(requested));
        List<Plan> plans = new ArrayList<>(calendar.size());
        for (CalendarPlan dates : calendar)
            plans.add(new Plan(dates, templates.getOrDefault(dates.task.id, Collections.emptyList())));
        return plans;
    }

    private static CalendarPlan datesFor(Task task, TaskSchedule schedule, LocalDate today,
                                         List<Occurrence> history) {
        List<DateSlot> dates = new ArrayList<>();
        LocalDate cursor = task.planningCursor();
        if (!allowed(task, 0)) return new CalendarPlan(task, dates, null);
        List<TaskSlot> slots = schedule.slots(task.id);
        if (slots.isEmpty())
            throw new IllegalStateException("Active task has no schedule: " + task.id.value);
        if (!ScheduleCalculator.withinBound(task, cursor)) return new CalendarPlan(task, dates, null);
        if (cursor.isAfter(today)) return new CalendarPlan(task, dates, cursor);

        Map<TaskSlot, Set<LocalDate>> existingDates = new EnumMap<>(TaskSlot.class);
        for (Occurrence occurrence : history)
            if (occurrence.kind != OccurrenceKind.FLOW_STEP && task.id.equals(occurrence.taskId))
                existingDates.computeIfAbsent(occurrence.slot, ignored -> new HashSet<>())
                        .add(occurrence.scheduledOn);
        while (cursor != null && !cursor.isAfter(today)) {
            for (TaskSlot slot : slots) {
                if (!allowed(task, dates.size())) break;
                if (existingDates.getOrDefault(slot, Collections.emptySet()).contains(cursor)) continue;
                dates.add(new DateSlot(cursor, slot));
            }
            cursor = allowed(task, dates.size()) ? ScheduleCalculator.nextDue(task, cursor) : null;
        }
        return new CalendarPlan(task, dates, cursor);
    }

    private static boolean allowed(Task task, int alreadyPlanned) {
        return task.boundKind != TaskBoundKind.N_TIMES
                || task.remainingCount != null && alreadyPlanned < task.remainingCount;
    }

    private static List<TaskStepTemplate> applicable(List<TaskStepTemplate> templates,
                                                      LocalDate date, LocalDate intervalAnchor) {
        if (templates.isEmpty()) return Collections.emptyList();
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

    private static final class DateSlot {
        final LocalDate date;
        final TaskSlot slot;

        DateSlot(LocalDate date, TaskSlot slot) {
            this.date = date;
            this.slot = slot;
        }
    }

    private static final class CalendarPlan {
        final Task task;
        final List<DateSlot> slots;
        final LocalDate nextDue;

        CalendarPlan(Task task, List<DateSlot> slots, LocalDate nextDue) {
            this.task = task;
            this.slots = slots;
            this.nextDue = nextDue;
        }

        // Even on idle days, detect interval steps without an anchor unless the count is exhausted.
        boolean needsAnchorCheck() {
            return task.cadenceAnchorOn == null && !task.archived && !task.conditionDone && allowed(task, 0);
        }
    }

    static final class Plan {
        final Task task;
        final LocalDate nextDue;
        final boolean nextDueChanged;
        final List<TaskStepTemplate> templates;
        private final List<DateSlot> dates;

        private Plan(CalendarPlan calendar, List<TaskStepTemplate> templates) {
            task = calendar.task;
            dates = calendar.slots;
            nextDue = calendar.nextDue;
            nextDueChanged = !Objects.equals(nextDue, task.planningCursor());
            if (calendar.needsAnchorCheck() && templates.stream().anyMatch(step -> step.intervalDays > 0))
                throw new IllegalStateException("Active task with step intervals has no cadence anchor: " + task.id.value);
            this.templates = templates.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(templates);
        }

        int count() { return dates.size(); }
        boolean hasDue(TaskSlot slot) { return dates.stream().anyMatch(date -> date.slot == slot); }

        // Expand only the current task's backlog, not all dates times all steps in the catalog.
        List<PlannedDue> dues() {
            if (dates.isEmpty()) return Collections.emptyList();
            List<PlannedDue> dues = new ArrayList<>(dates.size());
            LocalDate previous = null;
            List<TaskStepTemplate> daySteps = Collections.emptyList();
            for (DateSlot entry : dates) {
                // Slots on the same day share one immutable selection.
                if (!entry.date.equals(previous)) {
                    daySteps = applicable(templates, entry.date, task.cadenceAnchorOn);
                    previous = entry.date;
                }
                dues.add(new PlannedDue(entry.date, entry.slot, daySteps));
            }
            return dues;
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

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** Resolve collisions before loading templates. Replay the same calendar from frozen inputs. */
final class DueDatePlanner {
    private DueDatePlanner() { }

    static List<Plan> throughToday(List<TaskCalendar> active, TaskSchedule schedule, LocalDate today,
                                   Map<TaskId, List<Occurrence>> history,
                                   Function<List<TaskId>, List<TaskStepTemplate>> loadTemplates) {
        List<DueCalendar> calendars = new ArrayList<>(active.size());
        List<TaskId> requested = new ArrayList<>();
        for (TaskCalendar task : active) {
            var calendar = new DueCalendar(task, schedule.slots(task.id), today,
                    history.getOrDefault(task.id, Collections.emptyList()));
            calendars.add(calendar);
            if (calendar.count > 0 || calendar.needsAnchorCheck()) requested.add(task.id);
        }
        Map<TaskId, List<TaskStepTemplate>> templates = requested.isEmpty() ? Collections.emptyMap()
                : TaskStepTemplate.byTask(loadTemplates.apply(requested));
        List<Plan> plans = new ArrayList<>(calendars.size());
        for (var calendar : calendars)
            plans.add(new Plan(calendar, templates.getOrDefault(calendar.task.id, Collections.emptyList())));
        return plans;
    }

    private static boolean appliesOn(TaskStepTemplate template, LocalDate date, LocalDate anchor) {
        if (template.activationKind == StepActivationKind.FOLLOW_UP) return false;
        if (!ScheduleCalculator.appliesOn(template.weekdayMask, date)) return false;
        if (template.intervalDays == 0) return true;
        long elapsed = ChronoUnit.DAYS.between(anchor, date);
        return elapsed >= 0 && elapsed % template.intervalDays == 0;
    }

    /** Keep only collisions and the planning result, independent of the number of new dates. */
    private static final class DueCalendar {
        final TaskCalendar task;
        final List<TaskSlot> slots;
        final LocalDate today;
        final Map<TaskSlot, Set<LocalDate>> occupied = new EnumMap<>(TaskSlot.class);
        final Set<TaskSlot> due = EnumSet.noneOf(TaskSlot.class);
        final LocalDate nextDue;
        int count;

        DueCalendar(TaskCalendar task, List<TaskSlot> slots, LocalDate today, List<Occurrence> history) {
            this.task = task;
            this.slots = slots;
            this.today = today;
            if (task.allows(0) && slots.isEmpty())
                throw new IllegalStateException("Active task has no schedule: " + task.id.value);
            if (ScheduleCalculator.isDue(task, today))
                for (Occurrence row : history)
                    if (row.kind != OccurrenceKind.FLOW_STEP && !row.scheduledOn.isBefore(task.nextDueOn))
                        occupied.computeIfAbsent(row.slot, ignored -> new HashSet<>()).add(row.scheduledOn);
            nextDue = walk((date, free) -> {
                due.addAll(free);
                count += free.size();
            });
        }

        private LocalDate walk(BiConsumer<LocalDate, List<TaskSlot>> visit) {
            LocalDate cursor = task.nextDueOn;
            if (!ScheduleCalculator.withinBound(task, cursor)) return null;
            if (cursor.isAfter(today)) return cursor;
            int planned = 0;
            var free = new ArrayList<TaskSlot>(slots.size());
            while (cursor != null && !cursor.isAfter(today)) {
                free.clear();
                for (TaskSlot slot : slots) {
                    if (!task.allows(planned)) break;
                    if (occupied.getOrDefault(slot, Collections.emptySet()).contains(cursor)) continue;
                    free.add(slot);
                    planned++;
                }
                if (!free.isEmpty()) visit.accept(cursor, free);
                cursor = task.allows(planned) ? ScheduleCalculator.nextDue(task, cursor) : null;
            }
            return cursor;
        }

        // Even on idle days, detect interval steps without an anchor unless the count is exhausted.
        boolean needsAnchorCheck() {
            return task.cadenceAnchorOn == null && task.allows(0);
        }
    }

    static final class Plan {
        final TaskCalendar task;
        final LocalDate nextDue;
        final boolean nextDueChanged;
        final List<TaskStepTemplate> templates;
        private final DueCalendar calendar;

        private Plan(DueCalendar calendar, List<TaskStepTemplate> templates) {
            this.calendar = calendar;
            task = calendar.task;
            nextDue = calendar.nextDue;
            nextDueChanged = !Objects.equals(nextDue, task.nextDueOn);
            if (calendar.needsAnchorCheck() && templates.stream().anyMatch(step -> step.intervalDays > 0))
                throw new IllegalStateException("Active task with step intervals has no cadence anchor: " + task.id.value);
            this.templates = Collections.unmodifiableList(templates);
        }

        int count() { return calendar.count; }
        boolean hasDue(TaskSlot slot) { return calendar.due.contains(slot); }

        void forEachDue(Consumer<PlannedDue> visit) {
            if (count() == 0) return;
            calendar.walk((date, free) -> {
                var selected = new ArrayList<TaskStepTemplate>();
                for (var template : templates)
                    if (appliesOn(template, date, task.cadenceAnchorOn)) selected.add(template);
                var applicable = Collections.unmodifiableList(selected);
                for (var slot : free) visit.accept(new PlannedDue(date, slot, applicable));
            });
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

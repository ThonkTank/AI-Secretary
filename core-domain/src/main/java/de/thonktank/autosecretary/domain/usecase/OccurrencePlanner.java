package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

/** One day's frozen inputs and slot ranks. Compute one task's writes at a time in catalog order. */
final class OccurrencePlanner {
    private final LocalDate day;
    private final TaskSchedule schedule;
    private final Map<TaskSlot, Integer> lastOrder = new EnumMap<>(TaskSlot.class);
    private final Map<String, List<OccurrenceStep>> remaining;
    private final Map<String, List<OpenStepOrder.Entry>> retained;
    private final IdGenerator ids;
    private final StepSnapshotFactory snapshots;

    OccurrencePlanner(LocalDate day, TaskSchedule schedule, List<Occurrence> rows,
                      Map<String, List<OccurrenceStep>> remaining,
                      Map<String, List<OpenStepOrder.Entry>> retained, IdGenerator ids) {
        this.day = day;
        this.schedule = schedule;
        this.remaining = remaining;
        this.retained = retained;
        this.ids = ids;
        snapshots = new StepSnapshotFactory(ids);
        for (Occurrence row : rows) if (row.state == OccurrenceState.OPEN) includeOrder(row);
    }

    /** Emit complete groups of related rows. The caller owns a single transaction across all groups. */
    boolean plan(OccurrenceRollover rollover, Consumer<Changes> emit) {
        var calendar = rollover.calendar;
        Changes writes;
        if (calendar.task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE)
            writes = accumulate(calendar.task.id, calendar.dues(), rollover.pending, emit);
        else
            writes = collapse(calendar.task.id, calendar.dues(), rollover.slots);
        writes.archive = calendar.task.recurrence == Recurrence.ONCE && !calendar.nextDueChanged
                && calendar.count() == 0 && !rollover.hasOpen && writes.created.isEmpty() && !rollover.endedToday;
        if (writes.empty()) return false;
        emit.accept(writes);
        return true;
    }

    private Changes accumulate(TaskId task, List<DueDatePlanner.PlannedDue> dues,
                               List<Occurrence> pending, Consumer<Changes> emit) {
        Changes writes = new Changes();
        for (var due : dues) {
            writes = writes.beforeNextOccurrence(emit);
            Occurrence target = scheduled(task, due.scheduledOn, due.slot, rank(task, due.slot));
            writes.created.add(target);
            int position = 0;
            for (var template : due.templates)
                writes.steps.add(snapshots.fromTemplate(template, target.id, position++));
            writes.bind(due, target);
        }
        for (var origin : pending) {
            if (!remaining.containsKey(origin.id)) continue;
            writes = writes.beforeNextOccurrence(emit);
            Occurrence target = new Occurrence(ids.nextId(), task, origin.scheduledOn, origin.slot,
                    OccurrenceState.OPEN, origin.sortOrder, null, OccurrenceKind.SCHEDULED,
                    Occurrence.carryKey(origin.id), null, 0);
            writes.created.add(target);
            copyUnfinished(writes, origin, target);
        }
        return writes;
    }

    private Changes collapse(TaskId task, List<DueDatePlanner.PlannedDue> dues,
                             Map<TaskSlot, OccurrenceRollover.Slot> slots) {
        Changes writes = new Changes();
        Map<TaskSlot, Occurrence> active = new EnumMap<>(TaskSlot.class);
        Map<TaskSlot, List<DueDatePlanner.PlannedDue>> bySlot = new EnumMap<>(TaskSlot.class);
        for (var due : dues)
            bySlot.computeIfAbsent(due.slot, ignored -> new ArrayList<>()).add(due);

        // A schedule change can leave unfinished work in a slot no longer scheduled.
        Set<TaskSlot> order = new LinkedHashSet<>(schedule.slots(task));
        order.addAll(slots.keySet());
        for (TaskSlot slot : order) {
            var target = collapseSlot(writes, task, slot, slots.get(slot),
                    bySlot.getOrDefault(slot, Collections.emptyList()));
            if (target != null) active.put(slot, target);
        }
        for (var due : dues) {
            Occurrence owner = active.get(due.slot);
            if (owner != null) writes.bind(due, owner);
        }
        return writes;
    }

    private Occurrence collapseSlot(Changes writes, TaskId task, TaskSlot slot,
                                    OccurrenceRollover.Slot state, List<DueDatePlanner.PlannedDue> dues) {
        Occurrence target = state == null ? null : state.retained;
        if (state != null) {
            if (state.expired != null) writes.missed.add(state.expired.missed());
            if (state.endedToday || target != null && !state.appendable) return target;
        }
        Occurrence origin = state == null ? null : state.source(remaining);
        if (origin == null && dues.isEmpty()) return target;

        Set<String> represented = new HashSet<>();
        int position = 0;
        if (target == null) {
            var carried = origin == null ? Collections.<OccurrenceStep>emptyList() : remaining.get(origin.id);
            int sortOrder = carried.isEmpty() ? rank(task, slot) : state.latest.sortOrder;
            target = scheduled(task, day, slot, sortOrder);
            writes.created.add(target);
            if (origin != null) copyUnfinished(writes, origin, target);
            for (var step : carried) represented.add(step.sourceTemplateId);
            position = carried.size();
        } else {
            for (var step : retained.getOrDefault(target.id, Collections.emptyList())) {
                represented.add(step.templateId);
                position = Math.max(position, step.position + 1);
            }
        }
        // Frozen steps win. For repeated templates the first genuine date wins.
        for (var due : dues)
            for (var template : due.templates)
                if (represented.add(template.id))
                    writes.steps.add(snapshots.fromTemplate(template, target.id, position++));
        return target;
    }

    private void copyUnfinished(Changes writes, Occurrence origin, Occurrence target) {
        int position = 0;
        for (var step : remaining.get(origin.id))
            writes.steps.add(snapshots.carryForward(step, target.id, position++, origin.id));
    }

    private Occurrence scheduled(TaskId task, LocalDate date, TaskSlot slot, int order) {
        Occurrence row = new Occurrence(ids.nextId(), task, date, slot, OccurrenceState.OPEN, order, null);
        includeOrder(row);
        return row;
    }

    private int rank(TaskId task, TaskSlot slot) {
        return schedule.ranks(slot).getOrDefault(task, lastOrder.getOrDefault(slot, 0) + 1);
    }

    private void includeOrder(Occurrence row) {
        lastOrder.put(row.slot, Math.max(lastOrder.getOrDefault(row.slot, 0), row.sortOrder));
    }

    static final class Changes {
        final List<Occurrence> missed = new ArrayList<>();
        final List<Occurrence> created = new ArrayList<>();
        final List<OccurrenceStep> steps = new ArrayList<>();
        final List<ComboObligation> obligations = new ArrayList<>();
        boolean archive;

        private boolean empty() {
            return !archive && missed.isEmpty() && created.isEmpty() && steps.isEmpty() && obligations.isEmpty();
        }

        // Bound temporary snapshots for long backlogs. Never split one execution from its children.
        private Changes beforeNextOccurrence(Consumer<Changes> emit) {
            if (created.size() + steps.size() < 512) return this;
            emit.accept(this);
            return new Changes();
        }

        private void bind(DueDatePlanner.PlannedDue due, Occurrence owner) {
            TaskId task = owner.taskId;
            obligations.add(ComboObligation.open(ComboProgress.taskOwner(task), task,
                    ComboProgress.Kind.TASK, due.slot, due.scheduledOn, owner.id));
            for (var template : due.templates)
                obligations.add(ComboObligation.open(ComboProgress.stepOwner(template.id), task,
                        ComboProgress.Kind.STEP, due.slot, due.scheduledOn, owner.id));
        }
    }
}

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

    /** The caller owns a single transaction across all batches, including the final cursor update. */
    boolean plan(OccurrenceRollover rollover, Consumer<Changes> emit) {
        var calendar = rollover.calendar;
        var batches = new Batches(emit);
        if (calendar.task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE)
            accumulate(rollover, batches);
        else
            collapse(rollover, batches);
        batches.current.archive = calendar.task.recurrence == Recurrence.ONCE && !calendar.nextDueChanged
                && calendar.count() == 0 && !rollover.hasOpen && !batches.createdAny() && !rollover.endedToday;
        return batches.finish();
    }

    private void accumulate(OccurrenceRollover rollover, Batches batches) {
        TaskId task = rollover.calendar.task.id;
        rollover.calendar.forEachDue(due -> {
            Changes writes = batches.next();
            Occurrence target = scheduled(task, due.scheduledOn, due.slot, rank(task, due.slot));
            writes.created.add(target);
            int position = 0;
            for (var template : due.templates)
                writes.steps.add(snapshots.fromTemplate(template, target.id, position++));
            writes.bind(due, target);
        });
        for (var origin : rollover.pending) {
            if (!remaining.containsKey(origin.id)) continue;
            Changes writes = batches.next();
            Occurrence target = new Occurrence(ids.nextId(), task, origin.scheduledOn, origin.slot,
                    OccurrenceState.OPEN, origin.sortOrder, null, OccurrenceKind.SCHEDULED,
                    Occurrence.carryKey(origin.id), null, 0);
            writes.created.add(target);
            copyUnfinished(writes, origin, target);
        }
    }

    private void collapse(OccurrenceRollover rollover, Batches batches) {
        TaskId task = rollover.calendar.task.id;
        // The first genuine date fixes each template's position. Even a step-free due needs an owner.
        Map<TaskSlot, Set<TaskStepTemplate>> bySlot = new EnumMap<>(TaskSlot.class);
        rollover.calendar.forEachDue(due ->
                bySlot.computeIfAbsent(due.slot, ignored -> new LinkedHashSet<>()).addAll(due.templates));

        Map<TaskSlot, Occurrence> active = new EnumMap<>(TaskSlot.class);
        // A schedule change can leave unfinished work in a slot no longer scheduled.
        Set<TaskSlot> order = new LinkedHashSet<>(schedule.slots(task));
        order.addAll(rollover.slots.keySet());
        for (TaskSlot slot : order) {
            var target = collapseSlot(batches.current, task, slot, rollover.slots.get(slot), bySlot.get(slot));
            if (target != null) active.put(slot, target);
        }
        // Owners and their frozen steps are ready before the first batch of dated obligations.
        rollover.calendar.forEachDue(due -> {
            Occurrence owner = active.get(due.slot);
            if (owner != null) batches.next().bind(due, owner);
        });
    }

    private Occurrence collapseSlot(Changes writes, TaskId task, TaskSlot slot,
                                    OccurrenceRollover.Slot state, Set<TaskStepTemplate> dueTemplates) {
        Occurrence target = state == null ? null : state.retained;
        if (state != null) {
            if (state.expired != null) writes.missed.add(state.expired.missed());
            if (state.endedToday || target != null && !state.appendable) return target;
        }
        Occurrence origin = state == null ? null : state.source(remaining);
        if (origin == null && dueTemplates == null) return target;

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
        if (dueTemplates != null) {
            for (var template : dueTemplates)
                if (represented.add(template.id))
                    writes.steps.add(snapshots.fromTemplate(template, target.id, position++));
        }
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

    /** Flush only between complete date/slot groups or carries. A single large execution stays together. */
    private static final class Batches {
        private final Consumer<Changes> emit;
        private Changes current = new Changes();
        private boolean created;

        Batches(Consumer<Changes> emit) { this.emit = emit; }

        Changes next() {
            if (current.created.size() + current.steps.size() + current.obligations.size() >= 512) {
                created |= !current.created.isEmpty();
                emit.accept(current);
                current = new Changes();
            }
            return current;
        }

        boolean createdAny() { return created || !current.created.isEmpty(); }

        boolean finish() {
            if (current.empty()) return false;
            emit.accept(current);
            return true;
        }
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

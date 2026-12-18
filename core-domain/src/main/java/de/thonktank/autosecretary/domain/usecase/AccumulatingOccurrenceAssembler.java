package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Materializes every genuine due date as its own open occurrence. */
final class AccumulatingOccurrenceAssembler {
    private final StepRepository steps;
    private final TodayRepository today;
    private final IdGenerator ids;
    private final StepSnapshotFactory snapshots;

    AccumulatingOccurrenceAssembler(StepRepository steps, TodayRepository today,
                                    IdGenerator ids) {
        this.steps = steps;
        this.today = today;
        this.ids = ids;
        snapshots = new StepSnapshotFactory(ids);
    }

    Occurrence assemble(Task task, DueDatePlanner.PlannedDue due,
                        Map<TaskSlot, Integer> globalNextOrders, TaskSchedule schedule) {
        int order = schedule.ranks(due.slot).getOrDefault(task.id,
                globalNextOrders.getOrDefault(due.slot, 0) + 1);
        Occurrence occurrence = new Occurrence(ids.nextId(), task.id, due.scheduledOn,
                due.slot, OccurrenceState.OPEN, order, null);
        today.insertOccurrence(occurrence);
        globalNextOrders.put(due.slot, Math.max(globalNextOrders.getOrDefault(due.slot, 0), order));
        List<OccurrenceStep> materialized = new ArrayList<>();
        for (TaskStepTemplate template : due.templates)
            materialized.add(snapshots.fromTemplate(template, occurrence.id, materialized.size()));
        if (!materialized.isEmpty()) steps.insertOccurrenceSteps(materialized);
        return occurrence;
    }

    boolean carryEndedOccurrences(List<Occurrence> pending,
                                  Map<String, List<OccurrenceStep>> stepsByOccurrence) {
        boolean changed = false;
        for (Occurrence occurrence : pending) {
            String sourceKey = Occurrence.carryKey(occurrence.id);

            List<OccurrenceStep> original = stepsByOccurrence.getOrDefault(
                    occurrence.id, Collections.emptyList());
            if (!original.isEmpty() && original.stream().allMatch(step -> step.done)) continue;

            Occurrence carry = new Occurrence(ids.nextId(), occurrence.taskId, occurrence.scheduledOn,
                    occurrence.slot, OccurrenceState.OPEN, occurrence.sortOrder, null,
                    OccurrenceKind.SCHEDULED, sourceKey, null, 0);
            today.insertOccurrence(carry);
            List<OccurrenceStep> remaining = new ArrayList<>();
            for (OccurrenceStep step : original)
                if (!step.done)
                    remaining.add(snapshots.carryForward(step, carry.id, remaining.size(), occurrence.id));
            if (!remaining.isEmpty()) steps.insertOccurrenceSteps(remaining);
            changed = true;
        }
        return changed;
    }
}

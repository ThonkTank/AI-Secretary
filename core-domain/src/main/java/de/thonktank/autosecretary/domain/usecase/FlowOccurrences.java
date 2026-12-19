package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Maps frozen actions to durable offers inside the graph command's transaction. */
final class FlowOccurrences {
    static final class Offer {
        final Occurrence occurrence;
        final OccurrenceStep step;

        Offer(Occurrence occurrence, OccurrenceStep step) {
            this.occurrence = occurrence;
            this.step = step;
        }
    }

    static final class Available {
        final FlowGraphRunRecord owner;
        final List<FlowGraphRun.Step> steps;
        final long now;

        Available(FlowGraphRunRecord owner, List<FlowGraphRun.Step> steps, long now) {
            this.owner = owner;
            this.steps = steps;
            this.now = now;
        }
    }

    private final StepRepository steps;
    private final TodayRepository today;
    private final FlowRepository flows;
    private final FlowGraphRunRepository runs;
    private final IdGenerator ids;
    private final StepSnapshotFactory snapshots;

    FlowOccurrences(StepRepository steps, TodayRepository today, FlowRepository flows,
                    FlowGraphRunRepository runs, IdGenerator ids) {
        this.steps = steps;
        this.today = today;
        this.flows = flows;
        this.runs = runs;
        this.ids = ids;
        snapshots = new StepSnapshotFactory(ids);
    }

    Offer start(FlowGraphRunRecord owner, LocalDate day, long now) {
        var run = owner.run;
        flows.insertPlacementIfAbsent(new FlowTaskSheetPlacement(
                FlowTaskSheetPlacement.stableId(run.taskId, owner.slot), run.taskId, owner.slot,
                day, fallbackOrder(owner)));
        return create(owner, run.steps.get(run.startStepId), day, now, sortOrder(owner));
    }

    Offer forAction(FlowGraphRunRecord owner, FlowGraphRun.Step action, LocalDate day, long now) {
        var step = steps.openFlowOffers(List.of(action.id)).get(action.id);
        // Repair a missing offer, but retain any existing occurrence and its recorded sets.
        if (step == null) return create(owner, action, day, now, sortOrder(owner));
        return new Offer(today.findOccurrence(step.occurrenceId), step);
    }

    /** Reconcile by runtime identity, including steps offered again after a wait adjustment. */
    boolean ensureOffers(List<Available> pending, LocalDate day) {
        List<String> runtimeIds = new ArrayList<>();
        for (var row : pending)
            for (var action : row.steps) runtimeIds.add(action.id);
        if (runtimeIds.isEmpty()) return false;
        Set<String> open = steps.openFlowOfferIds(runtimeIds);
        boolean created = false;
        for (var row : pending) {
            Integer order = null;
            for (var action : row.steps) {
                if (open.contains(action.id)) continue;
                if (order == null) order = sortOrder(row.owner);
                create(row.owner, action, day, row.now, order);
                created = true;
            }
        }
        return created;
    }

    private Offer create(FlowGraphRunRecord owner, FlowGraphRun.Step action, LocalDate day, long now, int order) {
        var occurrence = insert(owner, day, now, order);
        var step = snapshots.fromFlow(action, occurrence.id, 0);
        steps.insertOccurrenceSteps(List.of(step));
        return new Offer(occurrence, step);
    }

    /** A trailing wait needs an internal ledger occurrence without a visible step. */
    Occurrence forCollection(FlowGraphRunRecord owner, LocalDate day, long now) {
        return insert(owner, day, now, sortOrder(owner));
    }

    private Occurrence insert(FlowGraphRunRecord owner, LocalDate day, long now, int order) {
        int sequence = runs.allocateExecutionSequence(owner.run.id, now);
        var occurrence = Occurrence.flowStep(ids.nextId(), owner.run.taskId, day, owner.slot,
                order, owner.run.id, sequence);
        today.insertOccurrence(occurrence);
        return occurrence;
    }

    private int sortOrder(FlowGraphRunRecord owner) {
        var placement = flows.findFlowTaskSheetPlacement(owner.run.taskId, owner.slot);
        return placement == null ? fallbackOrder(owner) : placement.sortOrder;
    }

    private static int fallbackOrder(FlowGraphRunRecord owner) {
        return (int) Math.min(Integer.MAX_VALUE, owner.queueOrder / 1_000_000_000L);
    }
}

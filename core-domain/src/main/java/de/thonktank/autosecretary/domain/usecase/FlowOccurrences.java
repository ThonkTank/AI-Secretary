package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Allocation;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Demand;

import java.time.LocalDate;
import java.util.*;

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

    private static final class Available {
        final FlowGraphRunRecord owner;
        final List<FlowGraphRun.Step> steps = new ArrayList<>();
        final long now;

        Available(FlowGraphRunRecord owner, long now) {
            this.owner = owner;
            this.now = now;
        }
    }

    private final ExecutionStepRepository steps;
    private final OccurrenceRepository today;
    private final FlowOfferRepository flows;
    private final FlowGraphRunRepository runs;
    private final IdGenerator ids;
    private final StepSnapshotFactory snapshots;

    FlowOccurrences(ExecutionStepRepository steps, OccurrenceRepository today, FlowOfferRepository flows,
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
        return create(owner, run.steps.get(run.startStepId), day, now);
    }

    Offer forAction(FlowGraphRunRecord owner, FlowGraphRun.Step action, LocalDate day, long now) {
        var step = steps.openFlowOffers(List.of(action.id)).get(action.id);
        // Repair a missing offer, but retain any existing occurrence and its recorded sets.
        if (step == null) return create(owner, action, day, now);
        return new Offer(today.findOccurrence(step.occurrenceId), step);
    }

    /** A settle pass can only add available actions. Check each frozen identity once per command. */
    final class Reconciliation {
        private final Set<String> checked = new HashSet<>();
        private final Map<String, Available> pending = new LinkedHashMap<>();

        void include(FlowGraphRunRecord owner, FlowGraphRun current, long now) {
            for (var action : current.availableSteps())
                if (checked.add(action.id))
                    pending.computeIfAbsent(current.id, id -> new Available(owner, now)).steps.add(action);
        }

        boolean flush(LocalDate day) {
            if (pending.isEmpty()) return false;
            List<String> runtimeIds = new ArrayList<>();
            for (var row : pending.values())
                for (var action : row.steps) runtimeIds.add(action.id);
            var open = steps.openFlowOfferIds(runtimeIds);
            Map<String, Demand> missing = new LinkedHashMap<>();
            for (var row : pending.values()) {
                row.steps.removeIf(action -> open.contains(action.id));
                if (!row.steps.isEmpty()) missing.put(row.owner.run.id, new Demand(row.steps.size(), row.now));
            }
            if (!missing.isEmpty()) insertOffers(day, runs.allocateExecutions(missing));
            pending.clear();
            return !missing.isEmpty();
        }

        private void insertOffers(LocalDate day, Map<String, Allocation> allocations) {
            List<Occurrence> parents = new ArrayList<>();
            List<OccurrenceStep> children = new ArrayList<>();
            for (var row : pending.values()) {
                var allocation = allocations.get(row.owner.run.id);
                for (int i = 0; i < row.steps.size(); i++) {
                    var occurrence = occurrence(row.owner, day, allocation, i);
                    parents.add(occurrence);
                    children.add(snapshots.fromFlow(row.steps.get(i), occurrence.id, 0));
                }
            }
            today.insertOccurrences(parents);
            steps.insertOccurrenceSteps(children);
        }
    }

    private Offer create(FlowGraphRunRecord owner, FlowGraphRun.Step action, LocalDate day, long now) {
        var occurrence = insert(owner, day, now);
        var step = snapshots.fromFlow(action, occurrence.id, 0);
        steps.insertOccurrenceSteps(List.of(step));
        return new Offer(occurrence, step);
    }

    /** A trailing wait needs an internal ledger occurrence without a visible step. */
    Occurrence forCollection(FlowGraphRunRecord owner, LocalDate day, long now) {
        return insert(owner, day, now);
    }

    private Occurrence insert(FlowGraphRunRecord owner, LocalDate day, long now) {
        String id = owner.run.id;
        var allocation = runs.allocateExecutions(Collections.singletonMap(id, new Demand(1, now))).get(id);
        var occurrence = occurrence(owner, day, allocation, 0);
        today.insertOccurrence(occurrence);
        return occurrence;
    }

    private Occurrence occurrence(FlowGraphRunRecord owner, LocalDate day, Allocation allocation, int index) {
        int order = allocation.placementOrder == null ? fallbackOrder(owner) : allocation.placementOrder;
        return Occurrence.flowStep(ids.nextId(), owner.run.taskId, day, owner.slot,
                order, owner.run.id, allocation.sequences.get(index));
    }

    private static int fallbackOrder(FlowGraphRunRecord owner) {
        return (int) Math.min(Integer.MAX_VALUE, owner.queueOrder / 1_000_000_000L);
    }
}

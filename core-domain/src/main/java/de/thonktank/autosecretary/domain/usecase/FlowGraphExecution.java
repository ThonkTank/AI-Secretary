package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowGraphDefinition;
import de.thonktank.autosecretary.domain.model.FlowGraphRun;
import de.thonktank.autosecretary.domain.model.FlowGraphRun.Lease;
import de.thonktank.autosecretary.domain.model.FlowGraphRun.State;
import de.thonktank.autosecretary.domain.model.FlowGraphRun.Step;
import de.thonktank.autosecretary.domain.model.FlowResourceState;
import de.thonktank.autosecretary.domain.model.FlowStepDemand;
import de.thonktank.autosecretary.domain.model.FlowTileGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure graph state transitions, evaluated against capacity read inside the caller's transaction.
 * A result is not an admission or a payment until run and ledger have been committed together.
 */
public final class FlowGraphExecution {
    private final IdGenerator ids;

    public FlowGraphExecution(IdGenerator ids) { this.ids = java.util.Objects.requireNonNull(ids); }

    public FlowGraphRun snapshot(FlowGraphDefinition definition, String startTemplateId) {
        if (!definition.graph.isRoot(startTemplateId))
            throw new IllegalArgumentException("Only an explicit start can create a run");
        FlowTileGraph reachable = definition.graph.reachableFrom(startTemplateId);
        String runId = ids.nextId();
        Map<String, String> runtimeIds = new LinkedHashMap<>();
        List<Step> steps = new ArrayList<>();
        for (String sourceId : reachable.topologicalOrder()) {
            String runtimeId = ids.nextId();
            runtimeIds.put(sourceId, runtimeId);
            steps.add(new Step(runtimeId, definition.nodes.get(sourceId), State.BLOCKED,
                    null, null, null, 0L));
        }
        List<FlowTileGraph.Link> links = new ArrayList<>();
        for (FlowTileGraph.Link link : reachable.links)
            links.add(new FlowTileGraph.Link(runtimeIds.get(link.source), runtimeIds.get(link.target)));
        List<Lease> leases = new ArrayList<>();
        for (FlowGraphDefinition.Lease lease : definition.leases)
            if (runtimeIds.containsKey(lease.acquireStepId))
                leases.add(new Lease(ids.nextId(), lease.id, lease.resourceId,
                        runtimeIds.get(lease.acquireStepId), runtimeIds.get(lease.releaseStepId),
                        lease.units, lease.releaseAfterWait, FlowResourceState.PLANNED));
        return new FlowGraphRun(runId, definition.taskId, runtimeIds.get(startTemplateId),
                new FlowTileGraph(new ArrayList<>(runtimeIds.values()), links), steps, leases, 0L, false);
    }

    public FlowGraphRun settle(FlowGraphRun run, long now, Capacity capacity) {
        requireTime(now);
        if (run.cancelled) return run;
        Map<String, Step> steps = new LinkedHashMap<>(run.steps);
        List<Lease> leases = new ArrayList<>(run.leases);
        return settle(run.graph, steps, leases, now, capacity)
                ? copy(run, steps, leases, run.alreadyPaidTau, run.collected) : run;
    }

    /** Complete the command's working state before validating and publishing one immutable run. */
    private boolean settle(FlowTileGraph graph, Map<String, Step> steps, List<Lease> leases,
                           long now, Capacity capacity) {
        boolean changed = false;
        Set<String> elapsed = Collections.emptySet();
        for (var entry : steps.entrySet()) {
            Step step = entry.getValue();
            if (step.state == State.WAITING_TIME && step.readyAtEpochMillis <= now) {
                entry.setValue(new Step(step.id, step.source, State.DONE,
                        step.chosenDelayMillis, null, step.actionAtEpochMillis, step.earnedTau));
                if (elapsed.isEmpty()) elapsed = new HashSet<>();
                elapsed.add(step.id);
                changed = true;
            }
        }
        // Release all elapsed waits before allocating in the graph's stable order.
        Reservations reservations = new Reservations(leases, capacity, elapsed);
        for (String id : graph.topologicalOrder()) {
            Step step = steps.get(id);
            if (step.state != State.BLOCKED && step.state != State.WAITING_RESOURCE) continue;
            boolean ready = true;
            for (String predecessor : graph.predecessors(id))
                if (steps.get(predecessor).state != State.DONE) { ready = false; break; }
            if (!ready) continue;
            State next = reservations.reserve(id) ? State.AVAILABLE : State.WAITING_RESOURCE;
            if (next != step.state) {
                steps.put(id, new Step(id, step.source, next, null, null, null, step.earnedTau));
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Does not auto-settle first: an obsolete visible action must never execute a new offer.
     * earnedTau is this step's final total, not a delta on top of migrated partial set rewards.
     */
    public Change complete(FlowGraphRun run, String stepId, Long enteredDelayMillis,
                           long earnedTau, long now, Capacity capacity) {
        requireTime(now);
        Step step = run.steps.get(stepId);
        if (step == null || step.state != State.AVAILABLE || run.collected || run.cancelled)
            return Change.unchanged(run);
        if (step.source.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST && enteredDelayMillis == null)
            return new Change(run, false, true, 0L, null);
        if (earnedTau < 0L) throw new IllegalArgumentException("Earned reward must not be negative");
        long delay = step.source.waitAfter.choose(enteredDelayMillis);
        Long readyAt = delay == 0L ? null : Math.addExact(now, delay);
        Map<String, Step> steps = new LinkedHashMap<>(run.steps);
        steps.put(stepId, new Step(stepId, step.source, delay == 0L ? State.DONE : State.WAITING_TIME,
                delay, readyAt, now, earnedTau));
        List<Lease> leases = new ArrayList<>(run.leases);
        for (int i = 0; i < leases.size(); i++) {
            Lease lease = leases.get(i);
            if (lease.releaseStepId.equals(stepId) && lease.state.consumesCapacity()
                    && (!lease.releaseAfterWait || delay == 0L))
                leases.set(i, lease.withState(FlowResourceState.RELEASED));
            else if (lease.acquireStepId.equals(stepId) && lease.state == FlowResourceState.RESERVED)
                leases.set(i, lease.withState(FlowResourceState.ACTIVE));
        }
        settle(run.graph, steps, leases, now, capacity);
        // Collect on the last action only if it has no outstanding wait of its own.
        if (steps.values().stream().allMatch(value -> value.state == State.DONE)) {
            long earned = 0L;
            for (Step value : steps.values()) earned = Math.addExact(earned, value.earnedTau);
            return collect(run, steps, leases, earned);
        }
        return new Change(copy(run, steps, leases, run.alreadyPaidTau, false), true, false, 0L, null);
    }

    public Change adjustWait(FlowGraphRun run, String waitId, long readyAt, long now, Capacity capacity) {
        requireTime(now);
        requireTime(readyAt);
        if (run.cancelled || run.collected) return Change.unchanged(run);
        for (Step step : run.steps.values()) {
            if (!step.waitId().equals(waitId) || !run.canAdjustWait(step.id)) continue;
            if (readyAt < step.actionAtEpochMillis)
                throw new IllegalArgumentException("Wait cannot end before its action");
            if (step.readyAtEpochMillis != null && step.readyAtEpochMillis == readyAt)
                return Change.unchanged(run);
            if (step.state == State.DONE && readyAt <= now) return Change.unchanged(run);
            Map<String, Step> steps = new LinkedHashMap<>(run.steps);
            List<Lease> leases = new ArrayList<>(run.leases);
            if (step.state == State.DONE) {
                var descendants = run.graph.reachableIds(step.id);
                for (String id : descendants) if (!id.equals(step.id)) {
                    Step descendant = steps.get(id);
                    steps.put(id, new Step(id, descendant.source, State.BLOCKED,
                            null, null, null, descendant.earnedTau));
                }
                FlowStepDemand required = new FlowStepDemand();
                Map<String, Long> used = new HashMap<>();
                for (int i = 0; i < leases.size(); i++) {
                    Lease lease = leases.get(i);
                    if (lease.state == FlowResourceState.RESERVED
                            && descendants.contains(lease.acquireStepId)
                            && !lease.acquireStepId.equals(step.id)) {
                        lease = lease.withState(FlowResourceState.PLANNED);
                        leases.set(i, lease);
                    }
                    if (lease.state.consumesCapacity())
                        used.merge(lease.resourceId, (long) lease.units, Math::addExact);
                    if (lease.state == FlowResourceState.RELEASED && lease.releaseAfterWait
                            && lease.releaseStepId.equals(step.id)) {
                        required.add(lease.resourceId, lease.units);
                        leases.set(i, lease.withState(FlowResourceState.ACTIVE));
                    }
                }
                if (!capacity.fits(required, used))
                    throw new IllegalArgumentException("Die benötigte Kapazität ist inzwischen belegt.");
            }
            steps.put(step.id, new Step(step.id, step.source, State.WAITING_TIME,
                    step.chosenDelayMillis, readyAt, step.actionAtEpochMillis, step.earnedTau));
            settle(run.graph, steps, leases, now, capacity);
            // Time edits and clock ticks never silently collect rewards.
            return new Change(copy(run, steps, leases, run.alreadyPaidTau, run.collected), true, false, 0L, null);
        }
        return Change.unchanged(run);
    }

    public Change collect(FlowGraphRun run) {
        if (!run.collectionAvailable()) return Change.unchanged(run);
        return collect(run, run.steps, run.leases, run.earnedTau());
    }

    private Change collect(FlowGraphRun run, Map<String, Step> steps, List<Lease> leases, long earned) {
        long paid = Math.max(run.alreadyPaidTau, earned);
        FlowGraphRun next = copy(run, steps, leases, paid, true);
        return new Change(next, true, false, paid - run.alreadyPaidTau, run.collectionKey());
    }

    /** One allocation pass. A step takes all of its planned leases together or none. */
    private static final class Reservations {
        private final List<Lease> leases;
        private final Capacity capacity;
        private final Map<String, Long> used = new HashMap<>();
        private final Map<String, List<Integer>> planned = new HashMap<>();

        Reservations(List<Lease> leases, Capacity capacity, Set<String> elapsed) {
            this.leases = leases;
            this.capacity = capacity;
            for (int i = 0; i < leases.size(); i++) {
                Lease lease = leases.get(i);
                if (lease.state == FlowResourceState.PLANNED) {
                    planned.computeIfAbsent(lease.acquireStepId, ignored -> new ArrayList<>()).add(i);
                } else if (lease.state.consumesCapacity()) {
                    if (lease.releaseAfterWait && elapsed.contains(lease.releaseStepId))
                        leases.set(i, lease.withState(FlowResourceState.RELEASED));
                    else used.merge(lease.resourceId, (long) lease.units, Math::addExact);
                }
            }
        }

        boolean reserve(String stepId) {
            List<Integer> indices = planned.get(stepId);
            if (indices == null) return true;
            FlowStepDemand required = new FlowStepDemand();
            for (int index : indices) {
                Lease lease = leases.get(index);
                required.add(lease.resourceId, lease.units);
            }
            if (!capacity.fits(required, used)) return false;
            required.units().forEach((id, count) -> used.merge(id, count, Math::addExact));
            for (int index : indices)
                leases.set(index, leases.get(index).withState(FlowResourceState.RESERVED));
            return true;
        }
    }

    private static FlowGraphRun copy(FlowGraphRun run, Map<String, Step> steps, List<Lease> leases,
                                     long paid, boolean collected) {
        return new FlowGraphRun(run.id, run.taskId, run.startStepId, run.graph,
                new ArrayList<>(steps.values()), leases, paid, collected, run.cancelled);
    }

    private static void requireTime(long now) {
        if (now < 0L) throw new IllegalArgumentException("Timestamp must not be negative");
    }

    public static final class Capacity {
        private final Map<String, Integer> total;
        /** Consuming claims from other runs only; this run is accounted for by the reducer. */
        private final Map<String, Long> otherRunsUsed;

        boolean fits(FlowStepDemand required, Map<String, Long> held) {
            for (var entry : required.units().entrySet()) {
                String id = entry.getKey();
                long used = Math.addExact(otherRunsUsed.getOrDefault(id, 0L), held.getOrDefault(id, 0L));
                if (entry.getValue() > total.getOrDefault(id, 0) - used) return false;
            }
            return true;
        }

        public Capacity(Map<String, Integer> total, Map<String, Long> otherRunsUsed) {
            this.total = java.util.Collections.unmodifiableMap(new HashMap<>(total));
            this.otherRunsUsed = java.util.Collections.unmodifiableMap(new HashMap<>(otherRunsUsed));
            if (total.values().stream().anyMatch(value -> value == null || value < 0)
                    || otherRunsUsed.values().stream().anyMatch(value -> value == null || value < 0L))
                throw new IllegalArgumentException("Capacity must not be negative");
        }
    }

    public static final class Change {
        public final FlowGraphRun run;
        public final boolean changed;
        public final boolean durationRequired;
        public final long paymentTau;
        public final String paymentKey;

        private Change(FlowGraphRun run, boolean changed, boolean durationRequired,
                       long paymentTau, String paymentKey) {
            this.run = run;
            this.changed = changed;
            this.durationRequired = durationRequired;
            this.paymentTau = paymentTau;
            this.paymentKey = paymentKey;
        }

        static Change unchanged(FlowGraphRun run) { return new Change(run, false, false, 0L, null); }
    }
}

package de.thonktank.autosecretary.domain.model;

import de.thonktank.autosecretary.domain.model.FlowGraphRun.Lease;
import de.thonktank.autosecretary.domain.model.FlowGraphRun.Step;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Changes to an existing execution, relative to the snapshot read in the same transaction. */
public final class FlowRunTransition {
    public final FlowGraphRun before;
    public final FlowGraphRun after;
    public final List<Change<Step>> steps;
    public final List<Change<Lease>> leases;

    public FlowRunTransition(FlowGraphRun before, FlowGraphRun after) {
        if (!before.id.equals(after.id) || !before.taskId.equals(after.taskId)
                || !before.startStepId.equals(after.startStepId) || before.cancelled != after.cancelled
                || after.alreadyPaidTau < before.alreadyPaidTau || (before.collected && !after.collected)
                || before.leases.size() != after.leases.size() || !sameGraph(before.graph, after.graph))
            throw new IllegalArgumentException("Execution cannot replace its frozen snapshot or paid history");
        this.before = before;
        this.after = after;
        steps = changedSteps(before, after);
        leases = changedLeases(before, after);
    }

    private static boolean sameGraph(FlowTileGraph before, FlowTileGraph after) {
        return before == after || (before.stepIds.equals(after.stepIds)
                && new HashSet<>(before.links).equals(new HashSet<>(after.links)));
    }

    private static List<Change<Step>> changedSteps(FlowGraphRun before, FlowGraphRun after) {
        List<Change<Step>> changes = new ArrayList<>();
        for (Step step : after.steps.values()) {
            Step old = before.steps.get(step.id);
            if (old == step) continue;
            var original = old.source;
            if (!original.id.equals(step.source.id) || !original.title.equals(step.source.title)
                    || !original.note.equals(step.source.note) || !original.prescription.equals(step.source.prescription)
                    || !original.waitAfter.equals(step.source.waitAfter))
                throw new IllegalArgumentException("Execution cannot edit its prescription");
            if (old.state != step.state || old.earnedTau != step.earnedTau
                    || !Objects.equals(old.chosenDelayMillis, step.chosenDelayMillis)
                    || !Objects.equals(old.readyAtEpochMillis, step.readyAtEpochMillis)
                    || !Objects.equals(old.actionAtEpochMillis, step.actionAtEpochMillis))
                changes.add(new Change<>(old, step));
        }
        return Collections.unmodifiableList(changes);
    }

    private static List<Change<Lease>> changedLeases(FlowGraphRun before, FlowGraphRun after) {
        if (before.leases.isEmpty()) return Collections.emptyList();
        Map<String, Lease> byId = new HashMap<>();
        for (Lease lease : before.leases) byId.put(lease.id, lease);
        List<Change<Lease>> changes = new ArrayList<>();
        for (Lease lease : after.leases) {
            Lease old = byId.get(lease.id);
            if (old == lease) continue;
            if (old == null || !old.sourceLeaseId.equals(lease.sourceLeaseId) || !old.resourceId.equals(lease.resourceId)
                    || !old.acquireStepId.equals(lease.acquireStepId) || !old.releaseStepId.equals(lease.releaseStepId)
                    || old.units != lease.units || old.releaseAfterWait != lease.releaseAfterWait)
                throw new IllegalArgumentException("Execution cannot edit capacity bindings");
            if (old.state != lease.state) changes.add(new Change<>(old, lease));
        }
        return Collections.unmodifiableList(changes);
    }

    public static final class Change<T> {
        public final T before;
        public final T after;

        private Change(T before, T after) {
            this.before = before;
            this.after = after;
        }
    }
}

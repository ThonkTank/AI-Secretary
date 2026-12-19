package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowGraphRun;
import de.thonktank.autosecretary.domain.model.FlowGraphRunRecord;
import de.thonktank.autosecretary.domain.model.FlowRunTransition;
import de.thonktank.autosecretary.domain.model.TaskId;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** All calls share the enclosing admission/action/ledger transaction. */
public interface FlowGraphRunRepository {
    FlowGraphRunRecord find(String runId);
    FlowGraphRunRecord findBySourceKey(String sourceKey);
    FlowGraphRunRecord findByStepId(String runtimeStepId);
    List<FlowGraphRunRecord> active();
    List<FlowGraphRunRecord> active(TaskId taskId);
    /** Active runs that may advance or need an offer repaired at this instant, in queue order.
     * Capacity usage still includes runs outside this selection. */
    List<FlowGraphRunRecord> activationCandidates(long now);
    Long nextReadyAtEpochMillis();
    /** All reserved and active units for the requested IDs, even after resource deletion. */
    Map<String, Long> consumingUnitsFor(Set<String> resourceIds);
    /** Same scope as active(), including claims held by hidden runs, for start previews. */
    Map<String, Long> activeUnitsFor(Set<String> resourceIds);
    FlowGraphRunRecord insert(FlowCandidate candidate, FlowGraphRun run, long now);
    /** Apply only changes from the current transaction's run, preserving scheduling metadata. */
    void update(FlowRunTransition transition, long now);
    /** Only ordering metadata changes, never step state, waits, capacity or rewards. */
    boolean reorder(String runId, long queueOrder, long now);
    /** Reserve distinct occurrence identities for each active run, in offer order, in this writer. */
    Map<String, Allocation> allocateExecutions(Map<String, Demand> byRun);

    final class Demand {
        public final int count;
        public final long now;

        public Demand(int count, long now) {
            if (count < 1 || now < 0) throw new IllegalArgumentException("Invalid flow execution demand");
            this.count = count;
            this.now = now;
        }
    }

    final class Allocation {
        public final Integer placementOrder;
        public final List<Integer> sequences;

        public Allocation(Integer placementOrder, List<Integer> sequences) {
            if (placementOrder != null && placementOrder < 0)
                throw new IllegalArgumentException("Negative sheet position");
            this.placementOrder = placementOrder;
            this.sequences = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(sequences));
        }
    }
}

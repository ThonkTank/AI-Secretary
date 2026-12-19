package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowGraphRun;
import de.thonktank.autosecretary.domain.model.FlowGraphRunRecord;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Transaction-local occupancy. A reducer sees only other runs' claims on its own resources. */
final class FlowCapacity {
    private final Map<String, Integer> totals = new HashMap<>();
    private final Map<String, Long> used = new HashMap<>();

    private FlowCapacity(Collection<CapacityResource> resources) {
        for (var resource : resources) totals.put(resource.id, resource.capacity);
    }

    /** Sheets already hold all active runs, including those hidden from the user. */
    static FlowGraphExecution.Capacity preview(Collection<CapacityResource> resources,
                                               List<FlowGraphRunRecord> active) {
        FlowCapacity capacity = new FlowCapacity(resources);
        for (var record : active) capacity.count(record.run, 1);
        return new FlowGraphExecution.Capacity(capacity.totals, capacity.used);
    }

    /** The queue needs only aggregate occupancy of resources demanded by candidate roots. */
    static FlowGraphExecution.Capacity preview(Collection<CapacityResource> resources, FlowGraphRunRepository runs) {
        FlowCapacity capacity = new FlowCapacity(resources);
        if (!resources.isEmpty()) capacity.used.putAll(runs.activeUnitsFor(capacity.totals.keySet()));
        return new FlowGraphExecution.Capacity(capacity.totals, capacity.used);
    }

    static FlowCapacity load(FlowRepository flows, FlowGraphRunRepository runs,
                             Collection<FlowGraphRun> affected) {
        Set<String> ids = new HashSet<>();
        for (var run : affected)
            for (var lease : run.leases) ids.add(lease.resourceId);
        FlowCapacity capacity = new FlowCapacity(flows.capacityResourcesFor(new ArrayList<>(ids)));
        if (!ids.isEmpty()) capacity.used.putAll(runs.consumingUnitsFor(ids));
        return capacity;
    }

    FlowGraphExecution.Capacity forRun(FlowGraphRun run) {
        Map<String, Integer> limits = new HashMap<>();
        Map<String, Long> others = new HashMap<>();
        for (var lease : run.leases) {
            String id = lease.resourceId;
            limits.put(id, totals.getOrDefault(id, 0));
            others.putIfAbsent(id, used.getOrDefault(id, 0L));
            if (lease.state.consumesCapacity()) others.merge(id, -(long) lease.units, Math::addExact);
        }
        return new FlowGraphExecution.Capacity(limits, others);
    }

    /** A later run in this pass must see the earlier run's releases and reservations. */
    void replace(FlowGraphRun before, FlowGraphRun after) {
        count(before, -1);
        count(after, 1);
    }

    private void count(FlowGraphRun run, int direction) {
        for (var lease : run.leases)
            if (lease.state.consumesCapacity())
                used.merge(lease.resourceId, direction * (long) lease.units, Math::addExact);
    }
}

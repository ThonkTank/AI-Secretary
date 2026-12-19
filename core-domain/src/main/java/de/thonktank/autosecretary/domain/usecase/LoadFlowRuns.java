package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowGraphRunRecord;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import de.thonktank.autosecretary.domain.repository.CapacityReader;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Monitor snapshot in queue order. Proposed starts and today's placements belong to the sheets. */
public final class LoadFlowRuns {
    private final FlowGraphRunRepository runs;
    private final CatalogRepository catalog;
    private final CapacityReader capacities;
    private final TransactionRunner transactions;

    public LoadFlowRuns(FlowGraphRunRepository runs, CatalogRepository catalog,
                        CapacityReader capacities, TransactionRunner transactions) {
        this.runs = runs;
        this.catalog = catalog;
        this.capacities = capacities;
        this.transactions = transactions;
    }

    public List<FlowRunSummary> execute() {
        return transactions.inTransaction(this::read);
    }

    private List<FlowRunSummary> read() {
        List<FlowGraphRunRecord> active = runs.active();
        if (active.isEmpty()) return Collections.emptyList();

        Set<TaskId> taskIds = new HashSet<>();
        Set<String> resourceIds = new HashSet<>();
        for (var record : active) {
            taskIds.add(record.run.taskId);
            for (var lease : record.run.leases) resourceIds.add(lease.resourceId);
        }

        Map<TaskId, Task> tasks = new HashMap<>();
        for (Task task : catalog.tasksFor(new ArrayList<>(taskIds))) tasks.put(task.id, task);
        Map<String, CapacityResource> resources = new HashMap<>();
        for (var resource : capacities.capacityResourcesFor(resourceIds))
            resources.put(resource.id, resource);

        List<FlowRunSummary> summaries = new ArrayList<>();
        for (var record : active) {
            Task task = tasks.get(record.run.taskId);
            if (FlowRunSummary.isVisible(record.run, task))
                summaries.add(FlowRunSummary.from(record, task, resources));
        }
        return Collections.unmodifiableList(summaries);
    }
}

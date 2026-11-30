package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;
import java.util.function.Function;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Loads current definitions and fingerprints for the requested normal-task IDs. */
public final class LoadAgentTaskCatalog {
    private final Function<List<TaskId>, TaskCatalog> catalog;

    public LoadAgentTaskCatalog(Function<List<TaskId>, TaskCatalog> catalog) {
        if (catalog == null) throw new IllegalArgumentException("Task catalog is required");
        this.catalog = catalog;
    }

    public List<AgentTaskSnapshot> execute(List<TaskId> ids) {
        if (ids.isEmpty()) return java.util.Collections.emptyList();
        TaskCatalog value = catalog.apply(ids);
        return AgentTaskSnapshot.from(value);
    }

    Map<TaskId, AgentTaskSnapshot> snapshotsById(List<TaskId> ids) {
        Map<TaskId, AgentTaskSnapshot> snapshots = new HashMap<>();
        for (AgentTaskSnapshot task : execute(ids)) snapshots.put(task.id, task);
        return snapshots;
    }
}

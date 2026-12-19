package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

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

    /** Retain the source rows for confirmation. A flow and a missing task are different rejections. */
    Map<TaskId, TaskCatalog.Item> itemsById(List<TaskId> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<TaskId, TaskCatalog.Item> items = new HashMap<>();
        for (TaskCatalog.Item item : catalog.apply(ids).items) items.put(item.task.id, item);
        return items;
    }
}

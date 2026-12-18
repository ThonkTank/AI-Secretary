package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Catalog order across definitions. TaskSchedule and TodayQueue own their separate placements. */
public final class TaskOrdering {
    private static final long STEP = 1_024L;

    private TaskOrdering() {}

    public static long nextCatalogOrder(long maxOrder) {
        return Math.max(0, maxOrder) + STEP;
    }

    /** Returns only changed definitions. The positions occupied by other priorities stay in order. */
    public static List<Task> moveWithinPriority(List<Task> tasks, TaskId sourceId, TaskId targetId, boolean after) {
        List<Task> ordered = new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingLong((Task task) -> task.catalogOrder).thenComparing(task -> task.id.value));
        int source = indexOf(ordered, sourceId), target = indexOf(ordered, targetId);
        if (source < 0 || target < 0 || source == target) return List.of();
        TaskPriority priority = ordered.get(source).priority;
        if (ordered.get(target).priority != priority) return List.of();
        List<Task> group = new ArrayList<>();
        for (Task task : ordered) if (task.priority == priority) group.add(task);
        int from = indexOf(group, sourceId);
        Task moving = group.remove(from);
        int to = indexOf(group, targetId) + (after ? 1 : 0);
        if (from == to) return List.of();
        group.add(to, moving);
        // Older or imported definitions can share an order. Normalize ties on an actual move.
        boolean tied = ordered.stream().map(task -> task.catalogOrder).distinct().count() != ordered.size();
        List<Task> changes = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < ordered.size(); i++) {
            Task slot = ordered.get(i);
            Task task = slot.priority == priority ? group.get(next++) : slot;
            long rank = tied ? (i + 1L) * STEP : slot.catalogOrder;
            if (task.catalogOrder != rank) changes.add(task.withCatalogOrder(rank));
        }
        return changes;
    }

    private static int indexOf(List<Task> tasks, TaskId id) {
        for (int i = 0; i < tasks.size(); i++) if (tasks.get(i).id.equals(id)) return i;
        return -1;
    }
}

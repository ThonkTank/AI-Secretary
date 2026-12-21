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

    public static final class Entry {
        public final TaskId id;
        public final TaskPriority priority;
        public final long catalogOrder;

        public Entry(TaskId id, TaskPriority priority, long catalogOrder) {
            this.id = id;
            this.priority = priority;
            this.catalogOrder = catalogOrder;
        }
    }

    /** Returns only changed ranks. The positions occupied by other priorities stay in order. */
    public static List<Entry> moveWithinPriority(List<Entry> tasks, TaskId sourceId, TaskId targetId, boolean after) {
        List<Entry> ordered = new ArrayList<>(tasks);
        ordered.sort(Comparator.comparingLong((Entry task) -> task.catalogOrder).thenComparing(task -> task.id.value));
        int source = indexOf(ordered, sourceId), target = indexOf(ordered, targetId);
        if (source < 0 || target < 0 || source == target) return List.of();
        TaskPriority priority = ordered.get(source).priority;
        if (ordered.get(target).priority != priority) return List.of();
        List<Entry> group = new ArrayList<>();
        for (Entry task : ordered) if (task.priority == priority) group.add(task);
        int from = indexOf(group, sourceId);
        Entry moving = group.remove(from);
        int to = indexOf(group, targetId) + (after ? 1 : 0);
        if (from == to) return List.of();
        group.add(to, moving);
        // Older or imported definitions can share an order. Normalize ties on an actual move.
        boolean tied = ordered.stream().map(task -> task.catalogOrder).distinct().count() != ordered.size();
        List<Entry> changes = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < ordered.size(); i++) {
            Entry slot = ordered.get(i);
            Entry task = slot.priority == priority ? group.get(next++) : slot;
            long rank = tied ? (i + 1L) * STEP : slot.catalogOrder;
            if (task.catalogOrder != rank) changes.add(new Entry(task.id, task.priority, rank));
        }
        return changes;
    }

    private static int indexOf(List<Entry> tasks, TaskId id) {
        for (int i = 0; i < tasks.size(); i++) if (tasks.get(i).id.equals(id)) return i;
        return -1;
    }
}

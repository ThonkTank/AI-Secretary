package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Stable global ordering changed only by explicit create, move and defer commands. */
public final class TaskOrdering {
    private static final long STEP = 1_024L;

    public List<Task> insertAtEndOfSlot(List<Task> current, Task inserted) {
        List<Task> ordered = sorted(current);
        ordered.add(inserted);
        return resequence(ordered);
    }

    public List<Task> moveToEndOfSlot(List<Task> current, TaskId taskId, TaskSlot slot, String title) {
        List<Task> remaining = new ArrayList<>();
        Task moving = null;
        for (Task task : current) {
            if (task.id.equals(taskId)) moving = task.edit(title, 0);
            else remaining.add(task);
        }
        return moving == null ? sorted(current) : insertAtEndOfSlot(remaining, moving);
    }

    public List<Task> swap(List<Task> current, TaskId firstId, TaskId secondId) {
        List<Task> ordered = sorted(current);
        int first = indexOf(ordered, firstId);
        int second = indexOf(ordered, secondId);
        if (first < 0 || second < 0) return ordered;
        Task value = ordered.get(first);
        ordered.set(first, ordered.get(second));
        ordered.set(second, value);
        return resequence(ordered);
    }

    /** Returns only changed definitions. The positions occupied by other priorities stay in order. */
    public List<Task> moveWithinPriority(List<Task> tasks, TaskId sourceId, TaskId targetId, boolean after) {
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

    public List<Task> sorted(List<Task> tasks) {
        List<Task> result = new ArrayList<>(tasks);
        result.sort(Comparator.comparingLong(task -> task.catalogOrder));
        return result;
    }

    private List<Task> resequence(List<Task> ordered) {
        List<Task> result = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++)
            result.add(ordered.get(i).withCatalogOrder((i + 1L) * STEP));
        return result;
    }

    private static int indexOf(List<Task> tasks, TaskId id) {
        for (int i = 0; i < tasks.size(); i++) if (tasks.get(i).id.equals(id)) return i;
        return -1;
    }
}

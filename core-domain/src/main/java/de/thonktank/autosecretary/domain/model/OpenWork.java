package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Facts across all open executions before planning, including flows and former placements. */
public final class OpenWork {
    private final Set<TaskId> tasks = new HashSet<>();
    private final Map<TaskSlot, Integer> lastOrders = new EnumMap<>(TaskSlot.class);
    private LocalDate oldest = LocalDate.MAX;

    /** A task and slot can contribute one execution or an entire backlog. */
    public void include(TaskId task, TaskSlot slot, LocalDate firstDate, int lastOrder) {
        tasks.add(task);
        lastOrders.merge(slot, Math.max(0, lastOrder), Math::max);
        if (firstDate.isBefore(oldest)) oldest = firstDate;
    }

    public boolean contains(TaskId task) { return tasks.contains(task); }
    public boolean startedBefore(LocalDate day) { return oldest.isBefore(day); }
    public int lastOrder(TaskSlot slot) { return lastOrders.getOrDefault(slot, 0); }
}

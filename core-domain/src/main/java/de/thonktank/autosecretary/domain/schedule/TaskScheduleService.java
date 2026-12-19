package de.thonktank.autosecretary.domain.schedule;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** The sole application service allowed to mutate persisted task placements. */
public final class TaskScheduleService {
    private final CatalogRepository catalog;
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final IdGenerator ids;

    public TaskScheduleService(CatalogRepository catalog, TodayRepository today,
                               TransactionRunner transactions,
                               IdGenerator ids) {
        this.catalog = catalog;
        this.today = today;
        this.transactions = transactions;
        this.ids = ids;
    }

    /** Uses the task snapshot already read in the caller's create/edit transaction. */
    public void sync(TaskId id, List<TaskScheduleEntry> current, TaskDefinition definition) {
        Map<TaskSlot, TaskScheduleEntry> existing = new EnumMap<>(TaskSlot.class);
        for (TaskScheduleEntry entry : current) {
            if (!entry.taskId.equals(id)) throw new IllegalArgumentException("Foreign placement");
            existing.put(entry.slot, entry);
        }
        List<TaskScheduleEntry> additions = new ArrayList<>();
        for (TaskSlot slot : TaskSchedule.desiredSlots(definition)) {
            if (existing.remove(slot) == null)
                additions.add(new TaskScheduleEntry(ids.nextId(), id, slot,
                        TaskSchedule.nextOrder(catalog.maxScheduleOrder(slot))));
        }
        for (TaskScheduleEntry removed : existing.values())
            catalog.deleteScheduleEntry(removed.id);
        if (!additions.isEmpty()) catalog.putScheduleEntries(additions);
    }

    public ScheduleMoveResult move(ScheduleMoveRequest request) {
        return transactions.inTransaction(() -> moveInsideTransaction(
                catalog.findScheduleEntry(request.entryId.value), request.targetSlot,
                request.beforeEntryId.map(value -> value.value).orElse(null)));
    }

    ScheduleMoveResult moveToEnd(TaskId id, TaskSlot sourceSlot, TaskSlot targetSlot) {
        return transactions.inTransaction(() -> {
            TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntries(id));
            for (TaskScheduleEntry entry : schedule.placements(id))
                if (sourceSlot == null || entry.slot == sourceSlot)
                    return moveInsideTransaction(entry, targetSlot, null);
            return ScheduleMoveResult.NOT_FOUND;
        });
    }

    private ScheduleMoveResult moveInsideTransaction(TaskScheduleEntry moving, TaskSlot targetSlot,
                                                     String beforeId) {
        if (moving == null) return ScheduleMoveResult.NOT_FOUND;
        List<TaskScheduleEntry> affected = new ArrayList<>(catalog.scheduleEntries(moving.slot));
        if (moving.slot != targetSlot)
            affected.addAll(catalog.scheduleEntries(targetSlot));
        TaskSchedule schedule = new TaskSchedule(affected);
        Task task = catalog.findTask(moving.taskId);
        if (task == null || task.archived || task.conditionDone)
            return ScheduleMoveResult.REJECTED_INACTIVE_TASK;
        if (moving.slot != targetSlot && schedule.contains(moving.taskId, targetSlot))
            return ScheduleMoveResult.REJECTED_DUPLICATE_SLOT;

        Occurrence open = today.openOccurrence(moving.taskId, moving.slot);
        if (open != null && moving.slot != targetSlot
                && today.findOccurrence(moving.taskId, open.scheduledOn, targetSlot) != null)
            return ScheduleMoveResult.REJECTED_TODAY_SLOT_OCCUPIED;

        TaskSchedule.Mutation mutation = schedule.move(moving.id, targetSlot, beforeId);
        if (!mutation.found) return ScheduleMoveResult.NOT_FOUND;
        if (!mutation.writes.isEmpty()) catalog.putScheduleEntries(mutation.writes);
        if (open != null && mutation.sourceSlot != mutation.targetSlot)
            today.updateOccurrence(open.moveTo(mutation.targetSlot, open.sortOrder));
        reconcileOpenOrders(mutation.schedule, mutation.sourceSlot, mutation.targetSlot);
        return ScheduleMoveResult.MOVED;
    }

    private void reconcileOpenOrders(TaskSchedule schedule, TaskSlot first, TaskSlot second) {
        reconcileOpenOrders(schedule, first);
        if (second != first) reconcileOpenOrders(schedule, second);
    }

    private void reconcileOpenOrders(TaskSchedule schedule, TaskSlot slot) {
        Map<TaskId, Integer> ranks = schedule.ranks(slot);
        int tail = ranks.size();
        for (Occurrence occurrence : today.openOccurrences(slot)) {
            Integer rank = ranks.get(occurrence.taskId);
            int value = rank == null ? ++tail : rank;
            if (occurrence.sortOrder != value)
                today.updateOccurrence(occurrence.moveTo(value));
        }
    }
}

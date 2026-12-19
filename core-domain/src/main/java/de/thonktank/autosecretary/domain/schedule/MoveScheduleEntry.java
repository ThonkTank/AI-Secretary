package de.thonktank.autosecretary.domain.schedule;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ScheduleExecutions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Moves existing placements and reconciles their open executions. */
public final class MoveScheduleEntry {
    private final CatalogRepository catalog;
    private final ScheduleExecutions executions;
    private final TransactionRunner transactions;

    public MoveScheduleEntry(CatalogRepository catalog, ScheduleExecutions executions,
                             TransactionRunner transactions) {
        this.catalog = catalog;
        this.executions = executions;
        this.transactions = transactions;
    }

    public ScheduleMoveResult execute(ScheduleMoveRequest request) {
        return transactions.inTransaction(() -> moveInsideTransaction(
                catalog.findScheduleEntry(request.entryId.value), request.targetSlot,
                request.beforeEntryId.map(value -> value.value).orElse(null)));
    }

    public ScheduleMoveResult moveToEnd(TaskId id, TaskSlot sourceSlot, TaskSlot targetSlot) {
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

        var open = moving.slot == targetSlot ? null : executions.moveSource(moving.taskId, moving.slot, targetSlot);
        if (open != null && open.occupied)
            return ScheduleMoveResult.REJECTED_TODAY_SLOT_OCCUPIED;

        TaskSchedule.Mutation mutation = schedule.move(moving.id, targetSlot, beforeId);
        if (!mutation.found) return ScheduleMoveResult.NOT_FOUND;
        if (!mutation.writes.isEmpty()) catalog.putScheduleEntries(mutation.writes);
        if (open != null)
            executions.moveOpenOccurrence(open.id, targetSlot, mutation.schedule.ranks(targetSlot).get(moving.taskId));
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
        for (var order : executions.openOrders(slot)) {
            if (order.unplacedId != null) {
                tail++;
                if (order.min != tail) executions.rankOpenOccurrence(order.unplacedId, tail);
            } else {
                int rank = ranks.get(order.task);
                if (order.min != rank || order.max != rank)
                    executions.rankOpenTask(order.task, slot, rank);
            }
        }
    }
}

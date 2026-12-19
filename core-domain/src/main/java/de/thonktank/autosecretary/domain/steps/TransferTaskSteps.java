package de.thonktank.autosecretary.domain.steps;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.StepTransferRepository;
import de.thonktank.autosecretary.domain.repository.StepRewardTransfer;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.util.function.Function;

import static de.thonktank.autosecretary.domain.steps.StepTransferResult.*;

/** Moves and swaps share one transaction over definitions, open executions and their accounts. */
public final class TransferTaskSteps {
    private final Function<TaskId, Task> findTask;
    private final StepTransferRepository steps;
    private final StepRewardTransfer rewards;
    private final TransactionRunner transactions;

    public TransferTaskSteps(Function<TaskId, Task> findTask, StepTransferRepository steps,
                             StepRewardTransfer rewards, TransactionRunner transactions) {
        this.findTask = findTask;
        this.steps = steps;
        this.rewards = rewards;
        this.transactions = transactions;
    }

    public StepTransferResult execute(StepMoveRequest request) {
        return transactions.inTransaction(() -> {
            TemplatePlacement moving = steps.placement(request.stepId.value);
            if (moving == null) return NOT_FOUND;
            Task source = active(moving.taskId);
            Task target = moving.taskId.equals(request.targetTaskId) ? source : active(request.targetTaskId);
            if (source == null || target == null) return REJECTED_ARCHIVED_TASK;
            TemplatePlacement before = null;
            if (request.beforeStepId.isPresent()) {
                String id = request.beforeStepId.get().value;
                if (moving.id.equals(id)) return UNCHANGED;
                before = steps.placement(id);
                if (before == null) return NOT_FOUND;
                if (!before.taskId.equals(target.id)) return REJECTED_OCCUPIED_TARGET;
            }
            return apply(source, target, moving, before, false);
        });
    }

    public StepTransferResult execute(StepSwapRequest request) {
        return transactions.inTransaction(() -> {
            TemplatePlacement first = steps.placement(request.stepId.value);
            TemplatePlacement second = steps.placement(request.targetStepId.value);
            if (first == null || second == null) return NOT_FOUND;
            if (first.id.equals(second.id)) return UNCHANGED;
            Task source = active(first.taskId);
            Task target = first.taskId.equals(second.taskId) ? source : active(second.taskId);
            if (source == null || target == null) return REJECTED_ARCHIVED_TASK;
            return apply(source, target, first, second, true);
        });
    }

    private Task active(TaskId id) {
        Task task = findTask.apply(id);
        return task == null || task.archived || task.conditionDone ? null : task;
    }

    private StepTransferResult apply(Task source, Task target, TemplatePlacement first,
                                     TemplatePlacement anchor, boolean swap) {
        var plan = StepTransferPlan.prepare(source, target, first, anchor, swap,
                steps.placements(source.id, target.id), steps.openStepOrders(source.id, target.id));
        if (plan.templates.isEmpty()) return plan.result;

        for (var change : plan.templates) steps.placeTemplate(change);
        if (!swap || !source.id.equals(target.id)) {
            rewards.moveStepAccount(first.id, target.id);
            if (swap) rewards.moveStepAccount(anchor.id, source.id);
        }
        for (var change : plan.positions) {
            steps.relocateOccurrenceStep(change.stepId, change.occurrenceId, change.position);
            if (change.transferred) rewards.assignRewardBookings(change.stepId, change.occurrenceId);
        }
        return plan.result;
    }
}

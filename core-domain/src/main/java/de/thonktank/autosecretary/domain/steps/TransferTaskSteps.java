package de.thonktank.autosecretary.domain.steps;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.StepRewardTransfer;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.util.List;

import static de.thonktank.autosecretary.domain.steps.StepTransferResult.*;

/** Moves and swaps share one transaction over definitions, open executions and their accounts. */
public final class TransferTaskSteps {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final StepRewardTransfer rewards;
    private final TransactionRunner transactions;

    public TransferTaskSteps(CatalogRepository catalog, StepRepository steps,
                             StepRewardTransfer rewards, TransactionRunner transactions) {
        this.catalog = catalog;
        this.steps = steps;
        this.rewards = rewards;
        this.transactions = transactions;
    }

    public StepTransferResult execute(StepMoveRequest request) {
        return transactions.inTransaction(() -> {
            TaskStepTemplate moving = steps.findTemplate(request.stepId.value);
            if (moving == null) return NOT_FOUND;
            Task source = active(moving.taskId);
            Task target = moving.taskId.equals(request.targetTaskId) ? source : active(request.targetTaskId);
            if (source == null || target == null) return REJECTED_ARCHIVED_TASK;
            TaskStepTemplate before = null;
            if (request.beforeStepId.isPresent()) {
                String id = request.beforeStepId.get().value;
                if (moving.id.equals(id)) return UNCHANGED;
                before = steps.findTemplate(id);
                if (before == null) return NOT_FOUND;
                if (!before.taskId.equals(target.id)) return REJECTED_OCCUPIED_TARGET;
            }
            return apply(source, target, moving, before, false);
        });
    }

    public StepTransferResult execute(StepSwapRequest request) {
        return transactions.inTransaction(() -> {
            TaskStepTemplate first = steps.findTemplate(request.stepId.value);
            TaskStepTemplate second = steps.findTemplate(request.targetStepId.value);
            if (first == null || second == null) return NOT_FOUND;
            if (first.id.equals(second.id)) return UNCHANGED;
            Task source = active(first.taskId);
            Task target = first.taskId.equals(second.taskId) ? source : active(second.taskId);
            if (source == null || target == null) return REJECTED_ARCHIVED_TASK;
            return apply(source, target, first, second, true);
        });
    }

    private Task active(TaskId id) {
        Task task = catalog.findTask(id);
        return task == null || task.archived || task.conditionDone ? null : task;
    }

    private StepTransferResult apply(Task source, Task target, TaskStepTemplate first,
                                     TaskStepTemplate anchor, boolean swap) {
        List<TaskId> ids = source.id.equals(target.id) ? List.of(source.id) : List.of(source.id, target.id);
        var plan = StepTransferPlan.prepare(source, target, first, anchor, swap,
                steps.templatesFor(ids), steps.openStepOrders(source.id, target.id));
        if (plan.templates.isEmpty()) return plan.result;

        steps.updateTemplates(plan.templates);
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

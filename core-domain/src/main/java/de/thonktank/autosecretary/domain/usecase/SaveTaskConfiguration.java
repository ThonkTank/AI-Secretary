package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import java.util.List;

/** Saves the scheduled task fields and steps owned by the normal task editor. */
public final class SaveTaskConfiguration {
    private final TransactionRunner transactions;
    private final CreateTask create;
    private final UpdateTask update;

    private final TaskWriteReceipts receipts;

    public SaveTaskConfiguration(TransactionRunner transactions, CreateTask create, UpdateTask update,
                                 TaskWriteReceipts receipts) {
        this.receipts = receipts;
        this.transactions = transactions;
        this.create = create;
        this.update = update;
    }

    public TaskId execute(TaskId taskId, TaskDefinition definition) {
        return save(taskId, definition, null);
    }

    public TaskId createOnce(String requestId, TaskDefinition definition) {
        if (requestId == null || requestId.isEmpty()) throw new IllegalArgumentException("Missing creation request");
        return save(null, definition, requestId);
    }

    public boolean alreadyCreated(String requestId) {
        return receipts.find(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId) != null;
    }

    public void updateOnce(String sessionId, TaskId taskId, TaskDefinition definition) {
        if (sessionId == null || sessionId.isEmpty() || taskId == null)
            throw new IllegalArgumentException("Missing editor update identity");
        save(taskId, definition, sessionId);
    }

    public boolean alreadyUpdated(String sessionId) {
        return receipts.find(TaskWriteReceipts.Scope.EDITOR_UPDATE, sessionId) != null;
    }

    private TaskId save(TaskId taskId, TaskDefinition definition, String requestId) {
        if (definition == null) throw new IllegalArgumentException("Aufgabenentwurf fehlt.");
        if (definition.steps.stream().anyMatch(step -> step.activationKind == StepActivationKind.FOLLOW_UP))
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
        return transactions.inTransaction(() -> {
            if (taskId == null) {
                if (requestId == null) return create.executeInsideTransaction(definition);
                List<TaskId> prior = receipts.find(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId);
                if (prior != null) return prior.get(0);
                TaskId created = create.executeInsideTransaction(definition);
                receipts.record(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId, List.of(created));
                return created;
            }
            if (requestId != null && alreadyUpdated(requestId)) return taskId;
            update.executeInsideTransaction(taskId, definition);
            if (requestId != null) receipts.record(TaskWriteReceipts.Scope.EDITOR_UPDATE, requestId, List.of());
            return taskId;
        });
    }
}

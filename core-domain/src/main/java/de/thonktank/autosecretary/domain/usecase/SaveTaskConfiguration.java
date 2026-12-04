package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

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

    public TaskId createOnce(String requestId, TaskDefinition definition) {
        if (requestId == null || requestId.isEmpty()) throw new IllegalArgumentException("Missing creation request");
        return transactions.inTransaction(() -> {
            List<TaskId> prior = receipts.find(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId);
            if (prior != null) return prior.get(0);
            requireNormalDraft(definition);
            TaskId created = create.executeInsideTransaction(definition);
            receipts.record(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId, List.of(created));
            return created;
        });
    }

    public boolean alreadyCreated(String requestId) {
        return receipts.find(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId) != null;
    }

    public void updateOnce(String sessionId, TaskId taskId, TaskDefinition baseline, TaskDefinition draft) {
        if (sessionId == null || sessionId.isEmpty() || taskId == null)
            throw new IllegalArgumentException("Missing editor update identity");
        transactions.inTransaction(() -> {
            if (alreadyUpdated(sessionId)) return null;
            requireNormalDraft(draft);
            if (baseline == null) throw new IllegalArgumentException("Ausgangsstand der Aufgabe fehlt.");
            update.editInsideTransaction(taskId, baseline, draft);
            receipts.record(TaskWriteReceipts.Scope.EDITOR_UPDATE, sessionId, List.of());
            return null;
        });
    }

    public boolean alreadyUpdated(String sessionId) {
        return receipts.find(TaskWriteReceipts.Scope.EDITOR_UPDATE, sessionId) != null;
    }

    private static void requireNormalDraft(TaskDefinition definition) {
        if (definition == null) throw new IllegalArgumentException("Aufgabenentwurf fehlt.");
        if (definition.steps.stream().anyMatch(step -> step.activationKind == StepActivationKind.FOLLOW_UP))
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
    }
}

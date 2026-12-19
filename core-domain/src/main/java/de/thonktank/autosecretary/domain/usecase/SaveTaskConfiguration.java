package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;

import java.util.List;

/** Saves the scheduled task fields and steps owned by the normal task editor. */
public final class SaveTaskConfiguration {
    private final TaskDefinitions definitions;
    private final TaskWriteReceipts receipts;

    public SaveTaskConfiguration(TaskDefinitions definitions, TaskWriteReceipts receipts) {
        this.receipts = receipts;
        this.definitions = definitions;
    }

    public TaskId createOnce(String requestId, TaskDefinition definition) {
        if (requestId == null || requestId.isEmpty()) throw new IllegalArgumentException("Missing creation request");
        return definitions.onCurrentDay(day -> {
            List<TaskId> prior = receipts.find(TaskWriteReceipts.Scope.EDITOR_CREATE, requestId);
            if (prior != null) return prior.get(0);
            requireNormalDraft(definition);
            TaskId created = definitions.createInsideTransaction(definition, day);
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
        definitions.onCurrentDay(day -> {
            if (alreadyUpdated(sessionId)) return null;
            requireNormalDraft(draft);
            if (baseline == null) throw new IllegalArgumentException("Ausgangsstand der Aufgabe fehlt.");
            definitions.editInsideTransaction(taskId, baseline, draft, day);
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

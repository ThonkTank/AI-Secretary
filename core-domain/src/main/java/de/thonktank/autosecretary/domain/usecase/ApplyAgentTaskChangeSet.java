package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.model.AgentTaskOperation;
import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Applies one confirmed agent proposal atomically through the normal task use cases. */
public final class ApplyAgentTaskChangeSet {
    private final DatedCommands commands;
    private final CreateTask create;
    private final UpdateTask update;
    private final DeleteTask delete;
    private final TaskWriteReceipts receipts;
    private final LoadAgentTaskCatalog agentCatalog;

    public ApplyAgentTaskChangeSet(TransactionRunner transactions, Clock clock,
                                   CreateTask create, UpdateTask update, DeleteTask delete,
                                   LoadAgentTaskCatalog agentCatalog, TaskWriteReceipts receipts) {
        if (delete == null || transactions == null || clock == null || create == null || update == null
                || agentCatalog == null || receipts == null)
            throw new IllegalArgumentException("Agent task dependencies are required");
        this.receipts = receipts;
        this.commands = new DatedCommands(transactions, clock);
        this.create = create;
        this.update = update;
        this.delete = delete;
        this.agentCatalog = agentCatalog;
    }

    public AgentTaskChangeResult execute(AgentTaskChangeSet changeSet) {
        if (changeSet == null) return AgentTaskChangeResult.rejected("Vorschlag fehlt.");
        try {
            return commands.run(day -> applyInsideTransaction(changeSet, day));
        } catch (IllegalArgumentException invalid) {
            return AgentTaskChangeResult.rejected(invalid.getMessage());
        } catch (RuntimeException failure) {
            return AgentTaskChangeResult.rejected("Änderungen konnten nicht gespeichert werden.");
        }
    }

    private AgentTaskChangeResult applyInsideTransaction(AgentTaskChangeSet changeSet, LocalDate day) {
        List<TaskId> prior = receipts.find(TaskWriteReceipts.Scope.AGENT_PROPOSAL, changeSet.id);
        if (prior != null) return AgentTaskChangeResult.applied(prior);
        List<TaskId> targets = new ArrayList<>();
        for (AgentTaskOperation operation : changeSet.operations)
            if (operation.taskId != null) targets.add(operation.taskId);
        Map<TaskId, TaskCatalog.Item> items = agentCatalog.itemsById(targets);
        // Each task occurs at most once. Validate every target before the first write.
        List<TaskId> created = new ArrayList<>();
        List<Runnable> writes = new ArrayList<>();
        for (AgentTaskOperation operation : changeSet.operations) {
            if (operation.kind == AgentTaskOperation.Kind.CREATE) {
                writes.add(() -> created.add(create.executeInsideTransaction(operation.definition, day)));
                continue;
            }
            TaskCatalog.Item item = items.get(operation.taskId);
            if (item == null)
                return AgentTaskChangeResult.stale("Eine Aufgabe existiert nicht mehr.");
            if (item.task.kind != TaskKind.TASK)
                return AgentTaskChangeResult.rejected("Abläufe können nicht im Chat geändert werden.");
            AgentTaskSnapshot snapshot = AgentTaskSnapshot.from(item);
            if (!snapshot.fingerprint.equals(operation.expectedFingerprint))
                return AgentTaskChangeResult.stale("Eine Aufgabe wurde seit dem Vorschlag geändert.");
            if (operation.kind == AgentTaskOperation.Kind.UPDATE) {
                if (snapshot.archived) return AgentTaskChangeResult.rejected("Archivierte Aufgaben sind nur lesbar.");
                writes.add(() -> update.applyInsideTransaction(item, snapshot.definition, operation.definition, day));
            } else {
                writes.add(() -> delete.execute(item.task.id));
            }
        }
        for (Runnable write : writes) write.run();
        receipts.record(TaskWriteReceipts.Scope.AGENT_PROPOSAL, changeSet.id, created);
        return AgentTaskChangeResult.applied(created);
    }
}

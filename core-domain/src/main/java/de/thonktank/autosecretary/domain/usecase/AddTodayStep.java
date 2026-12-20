package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import de.thonktank.autosecretary.domain.repository.OccurrenceReader;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.util.Collections;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** Appends a reusable step and its selected execution once, in the same transaction. */
public final class AddTodayStep {
    /** The editable context is loaded without reserving or writing any step. */
    public static final class Context {
        public final boolean once;
        private final TaskId taskId;
        private final String occurrenceId;

        private Context(Task task, Occurrence occurrence) {
            once = task.calendar.recurrence == Recurrence.ONCE;
            taskId = task.id;
            occurrenceId = occurrence.id;
        }
    }

    private final CatalogRepository catalog;
    private final StepTemplateRepository templates;
    private final ExecutionStepRepository steps;
    private final OccurrenceReader today;
    private final TransactionRunner transactions;
    private final IdGenerator ids;
    private final StepSnapshotFactory snapshots;
    private final TaskWriteReceipts receipts;

    public AddTodayStep(CatalogRepository catalog, StepTemplateRepository templates, ExecutionStepRepository steps,
                        OccurrenceReader today, TransactionRunner transactions, IdGenerator ids,
                        TaskWriteReceipts receipts) {
        this.catalog = catalog;
        this.templates = templates;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.ids = ids;
        this.snapshots = new StepSnapshotFactory(ids);
        this.receipts = receipts;
    }

    /** Missing or no longer editable targets return null; storage failures remain errors. */
    public Context loadIfAvailable(String occurrenceId) {
        return transactions.inTransaction(() -> available(occurrenceId));
    }

    public boolean wasApplied(String requestId) {
        requireRequest(requestId);
        return transactions.inTransaction(() -> applied(requestId));
    }

    /**
     * Returns false when the selected execution can no longer receive a step.
     * A committed request remains successful after its task or result has been deleted.
     */
    public boolean executeOnce(String requestId, String occurrenceId, TaskStepDefinition input) {
        return executeOnce(requestId, occurrenceId, input, () -> true);
    }

    /** A withdrawn request must be rejected inside the same transaction used by receipt reads. */
    public boolean executeOnce(String requestId, String occurrenceId, TaskStepDefinition input,
                               BooleanSupplier canCommit) {
        requireRequest(requestId);
        Objects.requireNonNull(canCommit, "canCommit");
        return transactions.inTransaction(() -> {
            if (applied(requestId)) return true;
            if (!canCommit.getAsBoolean()) return false;
            if (input == null || input.id != null || input.activationKind != StepActivationKind.SCHEDULED)
                throw new IllegalArgumentException("Ein neuer normaler Schritt ohne Vorlagen-ID ist erforderlich.");
            Context target = available(occurrenceId);
            if (target == null) return false;
            int templatePosition = templates.nextTemplatePosition(target.taskId);
            int executionPosition = steps.nextExecutionPosition(target.occurrenceId);
            TaskStepTemplate template = new TaskStepTemplate(ids.nextId(), target.taskId,
                    templatePosition, input.text, target.once ? 0 : input.weekdayMask,
                    target.once ? 0 : input.intervalDays, input.prescription, input.note,
                    StepActivationKind.SCHEDULED);
            templates.insertTemplates(Collections.singletonList(template));
            // This explicit addition is immediate; cadence affects future materializations only.
            steps.insertOccurrenceSteps(Collections.singletonList(
                    snapshots.fromTemplate(template, target.occurrenceId, executionPosition)));
            receipts.record(TaskWriteReceipts.Scope.TODAY_STEP_ADD, requestId, Collections.emptyList());
            return true;
        });
    }

    private Context available(String occurrenceId) {
        Occurrence occurrence = today.findOccurrence(occurrenceId);
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN
                || occurrence.kind == OccurrenceKind.FLOW_STEP) return null;
        Task task = catalog.findTask(occurrence.taskId);
        if (task == null || task.archived || task.conditionDone || task.kind == TaskKind.FLOW)
            return null;
        return new Context(task, occurrence);
    }

    private boolean applied(String requestId) {
        return receipts.find(TaskWriteReceipts.Scope.TODAY_STEP_ADD, requestId) != null;
    }

    private static void requireRequest(String requestId) {
        if (requestId == null || requestId.trim().isEmpty())
            throw new IllegalArgumentException("Missing step creation request");
    }
}

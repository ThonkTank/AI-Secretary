package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.StepEditRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Removes a reusable normal step and its selected, untouched execution in one transaction. */
public final class RemoveTodayStep {
    public enum Result { REMOVED, PROTECTED, UNAVAILABLE }

    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final StepEditRepository edits;
    private final TodayRepository today;
    private final TransactionRunner transactions;

    public RemoveTodayStep(CatalogRepository catalog, StepRepository steps, StepEditRepository edits,
                           TodayRepository today, TransactionRunner transactions) {
        this.catalog = catalog;
        this.steps = steps;
        this.edits = edits;
        this.today = today;
        this.transactions = transactions;
    }

    public Result execute(String stepId) {
        return transactions.inTransaction(() -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null || step.sourceTemplateId == null || step.flowRunStepId != null)
                return Result.UNAVAILABLE;
            Occurrence occurrence = today.findOccurrence(step.occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN
                    || occurrence.kind == OccurrenceKind.FLOW_STEP) return Result.UNAVAILABLE;
            Task task = catalog.findTask(occurrence.taskId);
            if (task == null || task.archived || task.conditionDone || task.kind == TaskKind.FLOW)
                return Result.UNAVAILABLE;
            EditableStep editable = edits.findEditable(stepId);
            if (editable == null || !editable.source.id.equals(step.sourceTemplateId)
                    || !editable.source.taskId.equals(task.id)) return Result.UNAVAILABLE;
            if (step.done || editable.prescriptionProtected) return Result.PROTECTED;
            // Do not touch other materialized occurrences, their results, timers or XP.
            steps.deleteOccurrenceStep(step.id);
            steps.deleteTemplate(editable.source.id);
            steps.compactTemplatePositions(task.id);
            if (occurrence.flowRunId == null) steps.compactOccurrenceStepPositions(occurrence.id);
            return Result.REMOVED;
        });
    }
}

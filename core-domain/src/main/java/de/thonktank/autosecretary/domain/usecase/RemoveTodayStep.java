package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.StepEditRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.util.List;

/** Removes a reusable normal step and its selected, untouched execution in one transaction. */
public final class RemoveTodayStep {
    public enum Result { REMOVED, PROTECTED, UNAVAILABLE }

    private final StepRepository steps;
    private final StepEditRepository edits;
    private final TransactionRunner transactions;

    public RemoveTodayStep(StepRepository steps, StepEditRepository edits, TransactionRunner transactions) {
        this.steps = steps;
        this.edits = edits;
        this.transactions = transactions;
    }

    public Result execute(String stepId) {
        return transactions.inTransaction(() -> {
            var target = edits.removalTarget(stepId);
            if (target == null) return Result.UNAVAILABLE;
            if (target.started) return Result.PROTECTED;
            // Do not touch other materialized occurrences, their results, timers or XP.
            steps.deleteOccurrenceStep(stepId);
            steps.deleteTemplates(List.of(target.source.id));
            steps.compactTemplatePositions(target.source.taskId);
            if (!target.hasRun) steps.compactOccurrenceStepPositions(target.occurrenceId);
            return Result.REMOVED;
        });
    }
}

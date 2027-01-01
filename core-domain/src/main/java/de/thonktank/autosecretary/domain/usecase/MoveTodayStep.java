package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceReader;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Persists an execution-only step order without changing reusable templates. */
public final class MoveTodayStep {
    private final ExecutionStepRepository steps;
    private final OccurrenceReader today;
    private final TransactionRunner transactions;

    public MoveTodayStep(ExecutionStepRepository steps, OccurrenceReader today,
                         TransactionRunner transactions) {
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
    }

    public TodayStepMoveResult execute(String stepId, String beforeStepId) {
        if (stepId == null || stepId.isEmpty())
            throw new IllegalArgumentException("Step identity is required");
        return transactions.inTransaction(() -> {
            String owner = steps.occurrenceIdForStep(stepId);
            if (owner == null) return TodayStepMoveResult.missingStep();
            Occurrence occurrence = today.findOccurrence(owner);
            var order = steps.stepOrder(owner);
            String targetOwner = owner;
            if (beforeStepId != null && !order.containsStep(beforeStepId))
                targetOwner = steps.occurrenceIdForStep(beforeStepId);
            TodayStepMoveResult result = order.move(occurrence, stepId, beforeStepId, targetOwner);
            if (result.moved()) steps.updateOccurrenceStepPositions(result.positionUpdates);
            return result;
        });
    }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Idempotently closes and harvests positive work left open across a day boundary. */
public final class SettlePreviousPartialOccurrences {
    private final StepRepository steps;
    private final TodayRepository today;
    private final TodayPlacementRepository placements;
    private final Clock clock;
    private final TransactionRunner transactions;
    private final StepExecutionService execution;
    private final OccurrenceCompletionService completion;

    SettlePreviousPartialOccurrences(StepRepository steps,
            TodayRepository today, TodayPlacementRepository placements,
            TransactionRunner transactions, Clock clock,
            StepExecutionService execution, OccurrenceCompletionService completion) {
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.clock = clock;
        this.transactions = transactions;
        this.execution = execution;
        this.completion = completion;
    }

    public boolean execute() {
        return execute(clock.today());
    }

    public boolean execute(java.time.LocalDate planningDay) {
        boolean changed = false;
        for (Occurrence candidate : today.openOccurrences()) {
            if (candidate.kind == OccurrenceKind.FLOW_STEP
                    || !candidate.scheduledOn.isBefore(planningDay)) continue;
            changed |= transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, candidate.id,
                    () -> settle(candidate.id, planningDay));
        }
        return changed;
    }

    private boolean settle(String occurrenceId, java.time.LocalDate planningDay) {
        Occurrence occurrence = today.findOccurrence(occurrenceId);
        if (occurrence == null || occurrence.kind == OccurrenceKind.FLOW_STEP || occurrence.state != OccurrenceState.OPEN
                || !occurrence.scheduledOn.isBefore(planningDay)
                || placements.preservesOccurrence(occurrenceId))
            return false;
        boolean changed = false;
        for (OccurrenceStep step : steps.occurrenceSteps(occurrenceId)) {
            if (step.hasPositivePartialResult())
                changed |= !execution.finishStepForToday(step.id).bookings.isEmpty();
        }
        if (new RewardLedger(today.rewardBookings(occurrenceId)).netVesselXp() > 0)
            changed |= !completion.harvestOccurrence(occurrenceId).bookings.isEmpty();
        return changed;
    }
}

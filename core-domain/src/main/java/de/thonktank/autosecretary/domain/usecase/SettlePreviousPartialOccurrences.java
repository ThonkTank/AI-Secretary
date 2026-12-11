package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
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
    private final FinishStepForToday finishStep;
    private final OccurrenceCompletionService completion;

    public SettlePreviousPartialOccurrences(CatalogRepository catalog, StepRepository steps,
            TodayRepository today, TodayPlacementRepository placements,
            TransactionRunner transactions, Clock clock,
            ComboPolicySource policies) {
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.clock = clock;
        this.transactions = transactions;
        finishStep = new FinishStepForToday(catalog, steps, today, transactions, clock, policies);
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock,
                policies);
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
            if (!step.done && positivePartial(step))
                changed |= !finishStep.execute(step.id).bookings.isEmpty();
        }
        if (vesselXp(occurrenceId) > 0)
            changed |= !completion.harvestOccurrence(occurrenceId).bookings.isEmpty();
        return changed;
    }

    private static boolean positivePartial(OccurrenceStep step) {
        if (step.repetitionProgress == null || step.repetitionProgress.results.isEmpty())
            return false;
        int total = 0;
        for (de.thonktank.autosecretary.domain.model.SetResult value
                : step.repetitionProgress.results) total += value.repetitions;
        return total > 0;
    }

    private int vesselXp(String occurrenceId) {
        int total = 0;
        for (RewardBooking booking : today.rewardBookings(occurrenceId))
            if (booking.target == RewardBooking.Target.VESSEL) total += booking.xpDelta;
        return total;
    }
}

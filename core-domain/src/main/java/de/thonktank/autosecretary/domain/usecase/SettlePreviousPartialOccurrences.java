package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;

/** Idempotently closes and harvests positive work left open across a day boundary. */
public final class SettlePreviousPartialOccurrences {
    private final CatalogRepository catalog;
    private final TodayRepository today;
    private final TodayPlacementRepository placements;
    private final Clock clock;
    private final TransactionRunner transactions;
    private final OccurrenceCompletionService completion;

    SettlePreviousPartialOccurrences(CatalogRepository catalog,
            TodayRepository today, TodayPlacementRepository placements,
            TransactionRunner transactions, Clock clock,
            OccurrenceCompletionService completion) {
        this.catalog = catalog;
        this.today = today;
        this.placements = placements;
        this.clock = clock;
        this.transactions = transactions;
        this.completion = completion;
    }

    public boolean execute() {
        return execute(clock.today());
    }

    public boolean execute(LocalDate planningDay) {
        boolean changed = false;
        for (String id : today.settlementCandidates(planningDay)) {
            changed |= transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, id,
                    () -> settle(id, planningDay));
        }
        return changed;
    }

    private boolean settle(String occurrenceId, LocalDate planningDay) {
        Occurrence occurrence = today.findOccurrence(occurrenceId);
        if (occurrence == null || occurrence.kind == OccurrenceKind.FLOW_STEP || occurrence.state != OccurrenceState.OPEN
                || !occurrence.scheduledOn.isBefore(planningDay)
                || placements.preservesOccurrence(occurrenceId))
            return false;
        RewardLedger ledger = new RewardLedger(today.rewardBookings(occurrenceId));
        // A backlog item keeps its original due date even when the user works on it today.
        // COLLAPSE still settles a last-minute widget write before replacing the old execution.
        var task = catalog.findTask(occurrence.taskId);
        if (ledger.hasActiveStepBookingOn(planningDay) && task != null
                && task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE) return false;
        return completion.settlePrevious(occurrence, task, ledger, planningDay);
    }
}

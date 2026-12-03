package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

public final class HarvestOccurrence {
    private final OccurrenceCompletionService completion;
    public HarvestOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions, Clock clock) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock);
    }
    public HarvestOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions, Clock clock,
                      ComboPolicySource policies) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock,
                policies);
    }
    public HarvestOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions, Clock clock,
                      ComboPolicySource policies,
                      FlowProgression flows) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock,
                policies, flows);
    }
    public OccurrenceCompletionService.EndForTodayResult endForToday(
            String occurrenceId, java.time.LocalDate requestedDay) {
        return completion.endForToday(occurrenceId, requestedDay);
    }

    public RewardReceipt collectReady(String occurrenceId) {
        return completion.collectReadyOccurrence(occurrenceId);
    }

    public RewardReceipt execute(String occurrenceId) {
        return completion.harvestOccurrence(occurrenceId);
    }
}

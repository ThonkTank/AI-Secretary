package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

public final class CompleteOccurrence {
    private final OccurrenceCompletionService completion;
    public CompleteOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions,
                       Clock clock) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock);
    }
    public CompleteOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions, Clock clock,
                       ComboPolicySource policies) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock,
                policies);
    }
    public CompleteOccurrence(CatalogRepository catalog, StepRepository steps, TodayRepository today, TodayPlacementRepository placements, TransactionRunner transactions, Clock clock,
                       ComboPolicySource policies,
                       FlowProgression flows) {
        completion = new OccurrenceCompletionService(catalog, steps, today, placements, transactions, clock,
                policies, flows);
    }
    public RewardReceipt execute(String occurrenceId) {
        return completion.completeOccurrence(occurrenceId);
    }
}

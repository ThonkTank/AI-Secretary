package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Wires interactive commands and day rollover to the same transaction and reward rules. */
public final class TodayExecution {
    public final StepExecutionService steps;
    public final OccurrenceCompletionService occurrences;
    public final SettlePreviousPartialOccurrences settlePreviousPartialOccurrences;

    public TodayExecution(CatalogRepository catalog, StepRepository steps, TodayRepository today,
                          TodayPlacementRepository placements, TransactionRunner transactions,
                          Clock clock, ComboPolicySource policies, FlowProgression flows,
                          StepExecutionService.RestPause restPause) {
        RewardCalculator rewards = new RewardCalculator(policies);
        CompletionStateMachine states = new CompletionStateMachine();
        this.steps = new StepExecutionService(catalog, steps, today, transactions, clock,
                rewards, states, flows, restPause);
        occurrences = new OccurrenceCompletionService(catalog, steps, today, placements,
                transactions, clock, rewards, states, flows, this.steps);
        settlePreviousPartialOccurrences = new SettlePreviousPartialOccurrences(catalog, steps, today,
                placements, transactions, clock, this.steps, occurrences);
    }
}

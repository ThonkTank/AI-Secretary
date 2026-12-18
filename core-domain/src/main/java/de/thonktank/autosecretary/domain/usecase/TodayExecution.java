package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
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
                          Clock clock, RewardAccounting rewards, FlowProgression flows,
                          StepExecutionService.RestPause restPause) {
        CompletionStateMachine states = new CompletionStateMachine();
        var commands = new DatedCommands(transactions, clock);
        this.steps = new StepExecutionService(catalog, steps, today, commands,
                rewards, states, flows, restPause);
        occurrences = new OccurrenceCompletionService(catalog, steps, today, placements,
                commands, rewards, states, flows, this.steps);
        settlePreviousPartialOccurrences = new SettlePreviousPartialOccurrences(catalog, today,
                placements, transactions, clock, occurrences);
    }
}

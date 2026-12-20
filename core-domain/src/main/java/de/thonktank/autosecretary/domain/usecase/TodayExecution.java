package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Wires interactive commands and day rollover to the same transaction and reward rules. */
public final class TodayExecution {
    public final StepExecutionService steps;
    public final OccurrenceCompletionService occurrences;
    public final SettlePreviousPartialOccurrences settlePreviousPartialOccurrences;

    public TodayExecution(CatalogRepository catalog, ExecutionStepRepository steps, OccurrenceRepository today,
                          TodayPlacementRepository placements, TransactionRunner transactions,
                          Clock clock, RewardAccounting rewards, FlowProgression flows,
                          StepExecutionService.RestPause restPause) {
        CompletionStateMachine states = new CompletionStateMachine();
        var commands = new DatedCommands(transactions, clock);
        occurrences = new OccurrenceCompletionService(catalog, steps, today, placements,
                commands, rewards, states, flows);
        this.steps = new StepExecutionService(occurrences, steps, today, commands,
                rewards, states, flows, restPause);
        settlePreviousPartialOccurrences = new SettlePreviousPartialOccurrences(catalog, steps, today,
                rewards.balances(), transactions, commands, occurrences);
    }
}

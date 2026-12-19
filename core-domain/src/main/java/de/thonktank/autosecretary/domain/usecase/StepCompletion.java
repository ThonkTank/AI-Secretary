package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;

/** Shared by direct and graph commands. Only an actual transition may advance the graph. */
final class StepCompletion {
    private final StepRepository steps;
    private final TodayRepository today;
    private final RewardAccounting rewards;
    private final CompletionStateMachine states;

    StepCompletion(StepRepository steps, TodayRepository today, RewardAccounting rewards,
                   CompletionStateMachine states) {
        this.steps = steps;
        this.today = today;
        this.rewards = rewards;
        this.states = states;
    }

    static final class Result {
        final OccurrenceStep completed;
        final RewardReceipt receipt;

        Result(OccurrenceStep completed, RewardReceipt receipt) {
            this.completed = completed;
            this.receipt = receipt;
        }
    }

    Result complete(Occurrence occurrence, OccurrenceStep step, String transactionId, LocalDate day) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || step == null || step.done)
            return new Result(null, RewardReceipt.none());
        if (step.repetitionProgress == null && today.activeStepOriginal(step) != null)
            return new Result(null, RewardReceipt.none());
        OccurrenceStep completed = states.completeStep(occurrence, step);
        steps.updateExecutionProgress(step, completed);
        RewardReceipt receipt = rewards.recordStep(occurrence, completed, transactionId,
                day, RewardAccounting.ResultAction.CONFIRM);
        return new Result(completed, receipt);
    }
}

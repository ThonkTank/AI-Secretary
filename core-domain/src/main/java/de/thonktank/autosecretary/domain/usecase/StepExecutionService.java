package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting.ResultAction;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;
import de.thonktank.autosecretary.domain.today.AdvanceTodayStepResult;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;
import de.thonktank.autosecretary.domain.today.TodayOccurrenceSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Transactional owner of step progress, step completion rewards and execution ordering. */
public final class StepExecutionService {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final RewardAccounting rewards;
    private final CompletionStateMachine states;
    private final FlowProgression flows;
    private final RestPause restPause;

    /** The persisted pause belongs to the same transaction as the recorded set. */
    public interface RestPause {
        boolean blocks(String stepId);
        boolean startAfterRecordedSet(OccurrenceStep step);

        RestPause NONE = new RestPause() {
            public boolean blocks(String stepId) { return false; }
            public boolean startAfterRecordedSet(OccurrenceStep step) { return false; }
        };
    }

    StepExecutionService(CatalogRepository catalog, StepRepository steps,
                         TodayRepository today, TransactionRunner transactions,
                         Clock clock, RewardAccounting rewards, CompletionStateMachine states,
                         FlowProgression flows, RestPause restPause) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.clock = clock;
        this.rewards = rewards;
        this.states = states;
        this.flows = java.util.Objects.requireNonNull(flows);
        this.restPause = java.util.Objects.requireNonNull(restPause);
    }

    public RewardReceipt toggleStep(String stepId) {
        return toggleStep(stepId, null);
    }

    public RewardReceipt toggleStep(String stepId, Long chosenDelayMillis) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId, () -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null || step.repetitionProgress != null)
                return RewardReceipt.none();
            Occurrence occurrence = today.findOccurrence(step.occurrenceId);
            return step.done ? undoStep(occurrence, step) : completeStep(
                    occurrence, step, newId(), chosenDelayMillis);
        });
    }

    /** Ends a quantitative step with exactly the results recorded so far. */
    public RewardReceipt finishStepForToday(String stepId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId, () -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null || step.repetitionProgress == null || step.done)
                return RewardReceipt.none();
            return completeStep(today.findOccurrence(step.occurrenceId), step, newId());
        });
    }

    public StepExecutionResult recordRepetitionResult(String stepId, int repetitions) {
        return recordSetResult(stepId, SetResult.repetitions(repetitions));
    }

    public StepExecutionResult recordSetResult(String stepId, SetResult value) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId,
                () -> recordSetResultInsideTransaction(stepId, value));
    }

    private StepExecutionResult recordSetResultInsideTransaction(String stepId, SetResult value) {
        OccurrenceStep step = steps.findOccurrenceStep(stepId);
        if (step == null)
            return result(StepExecutionResult.Status.INVALID_STEP, null, RewardReceipt.none());
        Occurrence occurrence = today.findOccurrence(step.occurrenceId);
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
            return result(StepExecutionResult.Status.OCCURRENCE_CLOSED, step,
                    RewardReceipt.none());
        if (step.done || step.repetitionProgress == null)
            return result(StepExecutionResult.Status.UNSUPPORTED, step, RewardReceipt.none());
        if (restPause.blocks(stepId))
            return result(StepExecutionResult.Status.REST_ACTIVE, step, RewardReceipt.none());
        OccurrenceStep changed = step.recordSetResult(value);
        steps.updateExecutionProgress(changed);
        RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CONFIRM);
        if (changed.done) {
            flows.onStepCompleted(occurrence, changed, null);
            finalizeZeroOccurrenceIfComplete(occurrence);
            return result(StepExecutionResult.Status.COMPLETED,
                    steps.findOccurrenceStep(stepId), reward);
        }
        return new StepExecutionResult(StepExecutionResult.Status.RECORDED, changed, reward,
                restPause.startAfterRecordedSet(changed));
    }

    public StepExecutionResult correctRepetitionResult(String stepId, int index, int repetitions) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId, () -> {
            OccurrenceStep current = steps.findOccurrenceStep(stepId);
            if (current == null)
                return result(StepExecutionResult.Status.INVALID_STEP, null,
                        RewardReceipt.none());
            return correctSetResultInsideTransaction(current, index, new SetResult(repetitions));
        });
    }

    public StepExecutionResult correctSetResult(String stepId, int index, SetResult value) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId,
                () -> correctSetResultInsideTransaction(steps.findOccurrenceStep(stepId), index, value));
    }

    private StepExecutionResult correctSetResultInsideTransaction(OccurrenceStep current, int index,
                                                                  SetResult value) {
        if (current == null)
            return result(StepExecutionResult.Status.INVALID_STEP, null, RewardReceipt.none());
        Occurrence occurrence = today.findOccurrence(current.occurrenceId);
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
            return result(StepExecutionResult.Status.OCCURRENCE_CLOSED, current,
                    RewardReceipt.none());
        if (current.repetitionProgress == null)
            return result(StepExecutionResult.Status.UNSUPPORTED, current,
                    RewardReceipt.none());
        OccurrenceStep changed = current.correctSetResult(index, value);
        if (current.done && !changed.done && !flows.canReopenStep(occurrence, current))
            return result(StepExecutionResult.Status.UNSUPPORTED, current,
                    RewardReceipt.none());
        steps.updateExecutionProgress(changed);
        RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CORRECT);
        if (!current.done && changed.done) flows.onStepCompleted(occurrence, changed, null);
        if (changed.done) finalizeZeroOccurrenceIfComplete(occurrence);
        return result(StepExecutionResult.Status.CORRECTED, changed, reward);
    }

    public AdvanceTodayStepResult advanceStepWithPlannedResult(String stepId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId, () -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null)
                return advance(AdvanceTodayStepResult.Status.INVALID_STEP, null,
                        Collections.emptyList(), RewardReceipt.none());
            if (step.done)
                return advance(AdvanceTodayStepResult.Status.STEP_ALREADY_DONE, null,
                        openIds(step.occurrenceId), RewardReceipt.none());
            Occurrence occurrence = today.findOccurrence(step.occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return advance(AdvanceTodayStepResult.Status.OCCURRENCE_CLOSED, null,
                        openIds(step.occurrenceId), RewardReceipt.none());
            if (step.repetitionProgress == null) {
                RewardReceipt reward = completeStep(occurrence, step, newId());
                return advance(AdvanceTodayStepResult.Status.STEP_COMPLETED, null,
                        openIds(step.occurrenceId), reward);
            }

            Integer planned = plannedValue(step.prescription.amount);
            if (planned == null)
                return advance(AdvanceTodayStepResult.Status.NO_PLANNED_VALUE, null,
                        openIds(step.occurrenceId), RewardReceipt.none());
            OccurrenceStep changed = step.recordRepetitionResult(planned);
            steps.updateExecutionProgress(changed);
            RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CONFIRM);
            if (changed.done) {
                flows.onStepCompleted(occurrence, changed, null);
                return advance(AdvanceTodayStepResult.Status.STEP_COMPLETED, planned,
                        openIds(step.occurrenceId), reward);
            }
            moveToFirstOpen(occurrence, changed.id);
            return advance(AdvanceTodayStepResult.Status.PROGRESS_RECORDED, planned,
                    openIds(step.occurrenceId), reward);
        });
    }

    private RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step,
                                       String transactionId) {
        return completeStep(occurrence, step, transactionId, null);
    }

    RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step,
                               String transactionId, Long chosenDelayMillis) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || step == null)
            return RewardReceipt.none();
        return completeStep(occurrence, step, transactionId, chosenDelayMillis, true,
                new RewardLedger(today.rewardBookings(occurrence.id)));
    }

    void settleRecordedStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                            RewardLedger before) {
        completeStep(occurrence, step, transactionId, null, false, before);
    }

    private RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                                       Long chosenDelayMillis, boolean finalizeZero, RewardLedger before) {
        if (step.repetitionProgress != null) {
            OccurrenceStep completed = step.done ? step : step.complete();
            steps.updateExecutionProgress(completed);
            RewardReceipt receipt = rewards.adjustRecorded(occurrence, completed, transactionId,
                    before, clock.today(), ResultAction.CONFIRM);
            if (!step.done && completed.done)
                flows.onStepCompleted(occurrence, completed, chosenDelayMillis);
            if (finalizeZero) finalizeZeroOccurrenceIfComplete(occurrence);
            return receipt;
        }
        if (before.activeStepOriginal(step.id) != null)
            return RewardReceipt.none();
        RewardReceipt receipt = rewards.earnStep(occurrence, step, transactionId, clock.today());
        OccurrenceStep completed = states.completeStep(occurrence, step);
        steps.updateExecutionProgress(completed);
        flows.onStepCompleted(occurrence, completed, chosenDelayMillis);
        return receipt;
    }

    RewardReceipt completeWithPlannedResults(Occurrence occurrence, OccurrenceStep step,
                                             String transactionId, RewardLedger before) {
        Integer planned = plannedValue(step.prescription.amount);
        if (step.repetitionProgress == null || planned == null)
            return completeStep(occurrence, step, transactionId, null, true, before);
        OccurrenceStep changed = step;
        while (!changed.done) changed = changed.recordRepetitionResult(planned);
        steps.updateExecutionProgress(changed);
        RewardReceipt receipt = rewards.adjustRecorded(occurrence, changed, transactionId,
                before, clock.today(), ResultAction.CONFIRM);
        flows.onStepCompleted(occurrence, changed, null);
        return receipt;
    }

    private RewardReceipt recordReward(Occurrence occurrence, OccurrenceStep step, ResultAction action) {
        return rewards.adjustRecorded(occurrence, step, newId(),
                new RewardLedger(today.rewardBookings(occurrence.id)), clock.today(), action);
    }

    private void finalizeZeroOccurrenceIfComplete(Occurrence occurrence) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN) return;
        for (OccurrenceStep value : steps.occurrenceSteps(occurrence.id))
            if (!value.done) return;
        if (new RewardLedger(today.rewardBookings(occurrence.id)).netVesselXp() != 0) return;
        if (occurrence.kind == OccurrenceKind.FLOW_STEP) return;
        de.thonktank.autosecretary.domain.model.Task task =
                catalog.findTask(occurrence.taskId);
        if (task == null) return;
        rewards.resolveTask(task, occurrence, clock.today());
        today.updateOccurrence(states.completeOccurrence(occurrence, clock.today()));
        catalog.updateTask(new ScheduleProjector().project(task, new ScheduleProjector.Input(
                today.earliestOpenOccurrence(task.id),
                today.latestCompletedOccurrence(task.id))));
    }

    private RewardReceipt undoStep(Occurrence occurrence, OccurrenceStep step) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || !step.done)
            return RewardReceipt.none();
        if (!flows.canReopenStep(occurrence, step)) return RewardReceipt.none();
        RewardBooking original = new RewardLedger(today.rewardBookings(occurrence.id)).activeStepOriginal(step.id);
        if (original == null) return RewardReceipt.none();
        RewardReceipt receipt = rewards.reverse(occurrence, original, clock.today());
        steps.updateExecutionProgress(states.reopenStep(occurrence, step));
        return receipt;
    }

    private void moveToFirstOpen(Occurrence occurrence, String stepId) {
        List<OccurrenceStep> all = steps.occurrenceSteps(occurrence.id);
        OccurrenceStep moving = null;
        OccurrenceStep first = null;
        for (OccurrenceStep value : all) {
            if (value.id.equals(stepId)) moving = value;
            else if (!value.done && first == null) first = value;
        }
        if (moving == null || first == null) return;
        TodayStepMoveResult move = TodayStepOrder.move(
                new TodayOccurrenceSnapshot(occurrence, all, first), stepId, first.id);
        if (move.moved()) steps.updateOccurrenceStepPositions(move.positionUpdates);
    }

    private List<String> openIds(String occurrenceId) {
        List<String> result = new ArrayList<>();
        for (OccurrenceStep value : steps.occurrenceSteps(occurrenceId))
            if (!value.done) result.add(value.id);
        return result;
    }

    private static Integer plannedValue(StepAmount amount) {
        if (amount instanceof StepAmount.SetsReps)
            return ((StepAmount.SetsReps) amount).repetitions;
        if (amount instanceof StepAmount.Repetitions)
            return ((StepAmount.Repetitions) amount).repetitions;
        return null;
    }

    private static StepExecutionResult result(StepExecutionResult.Status status,
                                              OccurrenceStep step, RewardReceipt reward) {
        return new StepExecutionResult(status, step, reward);
    }

    private static AdvanceTodayStepResult advance(AdvanceTodayStepResult.Status status,
                                                  Integer planned, List<String> open,
                                                  RewardReceipt reward) {
        return new AdvanceTodayStepResult(status, planned, open, reward);
    }

    private static String newId() { return UUID.randomUUID().toString(); }
}

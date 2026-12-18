package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;
import de.thonktank.autosecretary.domain.today.AdvanceTodayStepResult;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.domain.today.TodayOccurrenceSnapshot;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting.ResultAction;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** Transactional owner of step progress, step completion rewards and execution ordering. */
public final class StepExecutionService {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final DatedCommands commands;
    private final RewardAccounting rewards;
    private final CompletionStateMachine states;
    private final FlowProgression flows;
    private final RestPause restPause;
    private final StepCompletion completion;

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
                         TodayRepository today, DatedCommands commands,
                         RewardAccounting rewards, CompletionStateMachine states,
                         FlowProgression flows, RestPause restPause) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.commands = commands;
        this.rewards = rewards;
        this.states = states;
        this.completion = new StepCompletion(steps, today, rewards, states);
        this.flows = java.util.Objects.requireNonNull(flows);
        this.restPause = java.util.Objects.requireNonNull(restPause);
    }

    public RewardReceipt toggleStep(String stepId) {
        return toggleStep(stepId, null);
    }

    public RewardReceipt toggleStep(String stepId, Long chosenDelayMillis) {
        return commands.run(TransactionRunner.Owner.STEP, stepId, day -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null || step.repetitionProgress != null)
                return RewardReceipt.none();
            Occurrence occurrence = today.findOccurrence(step.occurrenceId);
            return step.done ? undoStep(occurrence, step, day) : completeStep(
                    occurrence, step, chosenDelayMillis, day);
        });
    }

    /** Ends a quantitative step with exactly the results recorded so far. */
    public RewardReceipt finishStepForToday(String stepId) {
        return commands.run(TransactionRunner.Owner.STEP, stepId, day -> {
            OccurrenceStep step = steps.findOccurrenceStep(stepId);
            if (step == null || step.repetitionProgress == null || step.done)
                return RewardReceipt.none();
            return completeStep(today.findOccurrence(step.occurrenceId), step, null, day);
        });
    }

    public StepExecutionResult recordRepetitionResult(String stepId, int repetitions) {
        return recordSetResult(stepId, SetResult.repetitions(repetitions));
    }

    public StepExecutionResult recordSetResult(String stepId, SetResult value) {
        return commands.run(TransactionRunner.Owner.STEP, stepId,
                day -> recordSetResultInsideTransaction(stepId, value, day));
    }

    private StepExecutionResult recordSetResultInsideTransaction(String stepId, SetResult value, LocalDate day) {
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
        steps.updateExecutionProgress(step, changed);
        RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CONFIRM, day);
        if (changed.done) {
            flows.onStepCompleted(occurrence, changed, null, day);
            finalizeZeroOccurrenceIfComplete(occurrence, day);
            return result(StepExecutionResult.Status.COMPLETED,
                    steps.findOccurrenceStep(stepId), reward);
        }
        return new StepExecutionResult(StepExecutionResult.Status.RECORDED, changed, reward,
                restPause.startAfterRecordedSet(changed));
    }

    public StepExecutionResult correctRepetitionResult(String stepId, int index, int repetitions) {
        return commands.run(TransactionRunner.Owner.STEP, stepId, day -> {
            OccurrenceStep current = steps.findOccurrenceStep(stepId);
            if (current == null)
                return result(StepExecutionResult.Status.INVALID_STEP, null,
                        RewardReceipt.none());
            return correctSetResultInsideTransaction(current, index, new SetResult(repetitions), day);
        });
    }

    public StepExecutionResult correctSetResult(String stepId, int index, SetResult value) {
        return commands.run(TransactionRunner.Owner.STEP, stepId,
                day -> correctSetResultInsideTransaction(steps.findOccurrenceStep(stepId), index, value, day));
    }

    private StepExecutionResult correctSetResultInsideTransaction(OccurrenceStep current, int index,
                                                                  SetResult value, LocalDate day) {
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
        steps.updateExecutionProgress(current, changed);
        RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CORRECT, day);
        if (!current.done && changed.done) flows.onStepCompleted(occurrence, changed, null, day);
        if (changed.done) finalizeZeroOccurrenceIfComplete(occurrence, day);
        return result(StepExecutionResult.Status.CORRECTED, changed, reward);
    }

    public AdvanceTodayStepResult advanceStepWithPlannedResult(String stepId) {
        return commands.run(TransactionRunner.Owner.STEP, stepId, day -> {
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
                RewardReceipt reward = completeStep(occurrence, step, null, day);
                return advance(AdvanceTodayStepResult.Status.STEP_COMPLETED, null,
                        openIds(step.occurrenceId), reward);
            }

            Integer planned = step.prescribedRepetitions();
            if (planned == null)
                return advance(AdvanceTodayStepResult.Status.NO_PLANNED_VALUE, null,
                        openIds(step.occurrenceId), RewardReceipt.none());
            OccurrenceStep changed = step.recordRepetitionResult(planned);
            steps.updateExecutionProgress(step, changed);
            RewardReceipt reward = recordReward(occurrence, changed, ResultAction.CONFIRM, day);
            if (changed.done) {
                flows.onStepCompleted(occurrence, changed, null, day);
                return advance(AdvanceTodayStepResult.Status.STEP_COMPLETED, planned,
                        openIds(step.occurrenceId), reward);
            }
            moveToFirstOpen(occurrence, changed.id);
            return advance(AdvanceTodayStepResult.Status.PROGRESS_RECORDED, planned,
                    openIds(step.occurrenceId), reward);
        });
    }

    private RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step,
                                       Long chosenDelayMillis, LocalDate day) {
        var result = completion.complete(occurrence, step, newId(), day);
        if (result.completed != null) {
            flows.onStepCompleted(occurrence, result.completed, chosenDelayMillis, day);
            if (step.repetitionProgress != null) finalizeZeroOccurrenceIfComplete(occurrence, day);
        }
        return result.receipt;
    }

    enum CompletionInput { FILL_PLANNED, POSITIVE_ACTUALS }

    /** Final snapshots for harvest and the ordered receipts from this command only. */
    static final class Batch {
        final List<OccurrenceStep> steps;
        final List<RewardBooking> bookings;

        private Batch(List<OccurrenceStep> steps, List<RewardBooking> bookings) {
            this.steps = Collections.unmodifiableList(steps);
            this.bookings = Collections.unmodifiableList(bookings);
        }
    }

    Batch completeBatch(CompletionSnapshot before, CompletionInput input, Set<String> held,
                        Supplier<String> transactionIds) {
        Occurrence occurrence = before.occurrence;
        if (occurrence.kind == OccurrenceKind.FLOW_STEP)
            throw new IllegalArgumentException("Graph steps require their runtime transition");
        List<OccurrenceStep> after = new ArrayList<>(before.steps.size());
        List<OccurrenceStep> completed = new ArrayList<>();
        for (OccurrenceStep step : before.steps) {
            if (step.done || held.contains(step.id)
                    || (input == CompletionInput.POSITIVE_ACTUALS && !step.hasPositivePartialResult())
                    || (step.repetitionProgress == null && before.ledger.activeStepOriginal(step.id) != null)) {
                after.add(step);
                continue;
            }
            OccurrenceStep next = input == CompletionInput.FILL_PLANNED && step.repetitionProgress != null
                    ? step.fillPlannedResults() : states.completeStep(occurrence, step);
            steps.updateExecutionProgress(step, next);
            completed.add(next);
            after.add(next);
        }
        // Each ID is visited once, so a sibling's posting cannot alter its prior step balance.
        return new Batch(after, rewards.confirmCompleted(before, completed, transactionIds));
    }

    private RewardReceipt recordReward(Occurrence occurrence, OccurrenceStep step, ResultAction action, LocalDate day) {
        return rewards.recordStep(occurrence, step, newId(),
                new RewardLedger(today.rewardBookings(occurrence.id)), day, action);
    }

    private void finalizeZeroOccurrenceIfComplete(Occurrence occurrence, LocalDate day) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN) return;
        if (occurrence.kind == OccurrenceKind.FLOW_STEP) return;
        var current = steps.occurrenceSteps(occurrence.id);
        if (current.stream().anyMatch(step -> !step.done)) return;
        if (new RewardLedger(today.rewardBookings(occurrence.id)).netVesselXp() != 0) return;
        closeZeroOccurrence(occurrence, catalog.findTask(occurrence.taskId), day);
    }

    void closeZeroOccurrence(Occurrence occurrence, Task task, LocalDate day) {
        if (task == null) return;
        rewards.resolveTask(task, occurrence, day);
        today.updateOccurrence(states.completeOccurrence(occurrence, day));
        catalog.updateTask(new ScheduleProjector().project(task, new ScheduleProjector.Input(
                today.earliestOpenOccurrence(task.id),
                today.latestCompletedOccurrence(task.id))));
    }

    private RewardReceipt undoStep(Occurrence occurrence, OccurrenceStep step, LocalDate day) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || !step.done)
            return RewardReceipt.none();
        if (!flows.canReopenStep(occurrence, step)) return RewardReceipt.none();
        RewardBooking original = new RewardLedger(today.rewardBookings(occurrence.id)).activeStepOriginal(step.id);
        if (original == null) return RewardReceipt.none();
        RewardReceipt receipt = rewards.reverse(occurrence, original, day);
        steps.updateExecutionProgress(step, states.reopenStep(occurrence, step));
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

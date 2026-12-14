package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.ComboProgress;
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
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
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
    private final RewardCalculator rewards;
    private final CompletionStateMachine states;
    private final ComboObligationResolver obligationResolver;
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
                         TodayRepository today,
                         TransactionRunner transactions,
                         Clock clock) {
        this(catalog, steps, today, transactions, clock, new RewardCalculator(),
                new CompletionStateMachine(), FlowProgression.NONE);
    }

    StepExecutionService(CatalogRepository catalog, StepRepository steps,
                         TodayRepository today,
                         TransactionRunner transactions, Clock clock,
                         ComboPolicySource policies) {
        this(catalog, steps, today, transactions, clock,
                new RewardCalculator(policies),
                new CompletionStateMachine(), FlowProgression.NONE);
    }

    public StepExecutionService(CatalogRepository catalog, StepRepository steps,
                                TodayRepository today, TransactionRunner transactions,
                                Clock clock, ComboPolicySource policies, FlowProgression flows) {
        this(catalog, steps, today, transactions, clock, policies, flows, RestPause.NONE);
    }

    public StepExecutionService(CatalogRepository catalog, StepRepository steps,
                                TodayRepository today, TransactionRunner transactions,
                                Clock clock, ComboPolicySource policies, FlowProgression flows,
                                RestPause restPause) {
        this(catalog, steps, today, transactions, clock, new RewardCalculator(policies),
                new CompletionStateMachine(), flows, restPause);
    }

    StepExecutionService(CatalogRepository catalog, StepRepository steps,
                         TodayRepository today,
                         TransactionRunner transactions,
                         Clock clock, RewardCalculator rewards,
                         CompletionStateMachine states, FlowProgression flows) {
        this(catalog, steps, today, transactions, clock, rewards, states, flows, RestPause.NONE);
    }

    private StepExecutionService(CatalogRepository catalog, StepRepository steps,
                                 TodayRepository today, TransactionRunner transactions,
                                 Clock clock, RewardCalculator rewards, CompletionStateMachine states,
                                 FlowProgression flows, RestPause restPause) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.clock = clock;
        this.rewards = rewards;
        this.states = states;
        this.obligationResolver = new ComboObligationResolver(today);
        this.flows = flows == null ? FlowProgression.NONE : flows;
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
        RewardReceipt reward = adjustQuantitativeReward(occurrence, changed, newId());
        if (changed.done) {
            obligationResolver.resolve(changed.comboOwnerId,
                    catalog.findTask(occurrence.taskId), occurrence, clock.today());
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
            return correctSetResultInsideTransaction(stepId, index,
                    new SetResult(repetitions));
        });
    }

    public StepExecutionResult correctSetResult(String stepId, int index, SetResult value) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.STEP, stepId,
                () -> correctSetResultInsideTransaction(stepId, index, value));
    }

    private StepExecutionResult correctSetResultInsideTransaction(String stepId, int index,
                                                                  SetResult value) {
        OccurrenceStep current = steps.findOccurrenceStep(stepId);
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
        RewardReceipt reward = adjustQuantitativeReward(occurrence, changed, newId());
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
            RewardReceipt reward = adjustQuantitativeReward(occurrence, changed, newId());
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

    RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step,
                               String transactionId) {
        return completeStep(occurrence, step, transactionId, null);
    }

    RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step,
                               String transactionId, Long chosenDelayMillis) {
        return completeStep(occurrence, step, transactionId, chosenDelayMillis, true);
    }

    void settleRecordedStep(Occurrence occurrence, OccurrenceStep step, String transactionId) {
        completeStep(occurrence, step, transactionId, null, false);
    }

    private RewardReceipt completeStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                                       Long chosenDelayMillis, boolean finalizeZero) {
        if (step != null && step.repetitionProgress != null) {
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            OccurrenceStep completed = step.done ? step : step.complete();
            steps.updateExecutionProgress(completed);
            RewardReceipt receipt = adjustQuantitativeReward(occurrence, completed, transactionId);
            obligationResolver.resolve(completed.comboOwnerId,
                    catalog.findTask(occurrence.taskId), occurrence, clock.today());
            if (!step.done && completed.done)
                flows.onStepCompleted(occurrence, completed, chosenDelayMillis);
            if (finalizeZero) finalizeZeroOccurrenceIfComplete(occurrence);
            return receipt;
        }
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || step == null
                || new RewardLedger(today.rewardBookings(occurrence.id)).activeStepOriginal(step.id) != null)
            return RewardReceipt.none();
        ComboProgress settled = combo(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP);
        RewardCalculator.StepReward calculated = rewards.step(settled,
                occurrence.scheduledOn.equals(clock.today()));
        ComboProgress.Change change = settled.change(calculated.requestedComboDelta, clock.today());
        RewardBooking booking = new RewardBooking(newId(), transactionId, occurrence.id, step.id,
                step.comboOwnerId, RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL,
                calculated.xp, change.appliedDelta, clock.today(), null);
        today.putCombo(change.progress);
        today.insertRewardBooking(booking);
        OccurrenceStep completed = states.completeStep(occurrence, step);
        steps.updateExecutionProgress(completed);
        obligationResolver.resolve(step.comboOwnerId, catalog.findTask(occurrence.taskId),
                occurrence, clock.today());
        flows.onStepCompleted(occurrence, completed, chosenDelayMillis);
        return RewardReceipt.of(transactionId, Collections.singletonList(booking),
                RewardReceipt.Target.VESSEL);
    }

    RewardReceipt completeWithPlannedResults(Occurrence occurrence, OccurrenceStep step,
                                             String transactionId) {
        if (step == null || step.repetitionProgress == null)
            return completeStep(occurrence, step, transactionId);
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || step.done)
            return RewardReceipt.none();
        Integer planned = plannedValue(step.prescription.amount);
        if (planned == null) return completeStep(occurrence, step, transactionId);
        OccurrenceStep changed = step;
        while (!changed.done) changed = changed.recordRepetitionResult(planned);
        steps.updateExecutionProgress(changed);
        RewardReceipt receipt = adjustQuantitativeReward(occurrence, changed, transactionId);
        obligationResolver.resolve(changed.comboOwnerId,
                catalog.findTask(occurrence.taskId), occurrence, clock.today());
        flows.onStepCompleted(occurrence, changed, null);
        return receipt;
    }

    private RewardReceipt adjustQuantitativeReward(Occurrence occurrence, OccurrenceStep step,
                                                    String transactionId) {
        if (step.repetitionProgress == null) return RewardReceipt.none();
        RewardLedger ledger = new RewardLedger(today.rewardBookings(occurrence.id));
        int currentXp = ledger.stepVesselXp(step.id);
        int currentCombo = ledger.stepVesselCombo(step.id);
        Integer frozenPlan = ledger.stepVesselPlan(step.id);
        boolean hasPlanBooking = frozenPlan != null;
        ComboProgress settled = combo(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP);
        RewardCalculator.StepReward calculated = rewards.step(settled,
                occurrence.scheduledOn.equals(clock.today()));
        int plannedXp = frozenPlan == null ? calculated.xp : frozenPlan;
        long numerator = 0;
        for (SetResult actual : step.repetitionProgress.results) numerator += actual.repetitions;
        long denominator = plannedTotal(step.prescription.amount);
        int desiredXp = numerator == 0 || denominator <= 0 ? 0
                : Math.toIntExact((plannedXp * numerator + denominator - 1) / denominator);
        int desiredCombo = desiredXp <= 0 ? 0
                : hasPlanBooking ? currentCombo : calculated.requestedComboDelta;
        int xpDelta = desiredXp - currentXp;
        int requestedComboDelta = desiredCombo - currentCombo;
        if (xpDelta == 0 && requestedComboDelta == 0) {
            if (desiredXp > 0) obligationResolver.resolve(step.comboOwnerId,
                    catalog.findTask(occurrence.taskId), occurrence, clock.today());
            else obligationResolver.reopen(step.comboOwnerId, occurrence, clock.today());
            return RewardReceipt.none();
        }
        ComboProgress.Change comboChange = settled.change(requestedComboDelta, clock.today());
        RewardBooking booking = new RewardBooking(newId(), transactionId, occurrence.id, step.id,
                step.comboOwnerId, hasPlanBooking ? RewardBooking.Kind.STEP_ADJUSTMENT
                : RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL,
                xpDelta, comboChange.appliedDelta, clock.today(), null, plannedXp);
        today.putCombo(comboChange.progress);
        today.insertRewardBooking(booking);
        if (desiredXp > 0) obligationResolver.resolve(step.comboOwnerId,
                catalog.findTask(occurrence.taskId), occurrence, clock.today());
        else obligationResolver.reopen(step.comboOwnerId, occurrence, clock.today());
        return RewardReceipt.of(transactionId, Collections.singletonList(booking),
                RewardReceipt.Target.VESSEL);
    }

    private static long plannedTotal(StepAmount amount) {
        if (amount instanceof StepAmount.SetsReps) {
            StepAmount.SetsReps value = (StepAmount.SetsReps) amount;
            return (long) value.sets * value.repetitions;
        }
        if (amount instanceof StepAmount.Repetitions)
            return ((StepAmount.Repetitions) amount).repetitions;
        return 0;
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
        obligationResolver.resolve(ComboProgress.taskOwner(task.id), task, occurrence,
                clock.today());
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
        String transactionId = newId();
        RewardBooking reversal = original.reverse(newId(), transactionId, clock.today());
        ComboProgress current = combo(original.ownerId, occurrence.taskId, ComboProgress.Kind.STEP);
        today.putCombo(current.undo(original.comboPointDelta, clock.today()));
        today.insertRewardBooking(reversal);
        OccurrenceStep reopened = states.reopenStep(occurrence, step);
        steps.updateExecutionProgress(reopened);
        obligationResolver.reopen(original.ownerId, occurrence, clock.today());
        return RewardReceipt.of(transactionId, Collections.singletonList(reversal),
                RewardReceipt.Target.VESSEL);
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

    private ComboProgress combo(String owner, de.thonktank.autosecretary.domain.model.TaskId taskId,
                                ComboProgress.Kind kind) {
        ComboProgress combo = today.combo(owner);
        if (combo != null) return combo;
        combo = ComboProgress.fresh(owner, taskId, kind);
        today.putCombo(combo);
        return combo;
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

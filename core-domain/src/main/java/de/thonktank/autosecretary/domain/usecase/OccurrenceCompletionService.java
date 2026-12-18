package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Transactional orchestrator for completion, reward projection, undo and scheduling. */
public final class OccurrenceCompletionService {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TodayPlacementRepository placements;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final RewardCalculator rewards;
    private final CompletionStateMachine states;
    private final ScheduleProjector schedules;
    private final StepExecutionService stepExecution;
    private final ComboObligationResolver obligationResolver;
    private final FlowProgression flows;

    OccurrenceCompletionService(CatalogRepository catalog, StepRepository steps,
                                TodayRepository today, TodayPlacementRepository placements,
                                TransactionRunner transactions, Clock clock, RewardCalculator rewards,
                                CompletionStateMachine states, FlowProgression flows,
                                StepExecutionService stepExecution) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.transactions = transactions;
        this.clock = clock;
        this.rewards = rewards;
        this.states = states;
        this.schedules = new ScheduleProjector();
        this.flows = flows;
        this.stepExecution = stepExecution;
        this.obligationResolver = new ComboObligationResolver(today);
    }

    public RewardReceipt completeRemainingSteps(String occurrenceId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) return RewardReceipt.none();
            String transactionId = newId();
            return RewardReceipt.of(transactionId, completeOpenSteps(occurrence, transactionId,
                    placements.stepResumptions(occurrenceId)),
                    RewardReceipt.Target.VESSEL);
        });
    }

    public RewardReceipt completeOccurrence(String occurrenceId) {
        if (occurrenceId == null || occurrenceId.isEmpty()) return RewardReceipt.none();
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) return RewardReceipt.none();
            Task task = catalog.findTask(occurrence.taskId);
            if (task == null) return RewardReceipt.none();
            String transactionId = newId();
            var markers = placements.stepResumptions(occurrenceId);
            List<RewardBooking> bookings = completeOpenSteps(occurrence, transactionId, markers);
            bookings.addAll(harvest(today.findOccurrence(occurrenceId), task,
                    transactionId, markers, HarvestMode.STANDARD).bookings);
            return RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD);
        });
    }

    private List<RewardBooking> completeOpenSteps(Occurrence occurrence, String transactionId,
                                                   List<TaskResumption> markers) {
        List<RewardBooking> bookings = new ArrayList<>();
        LocalDate day = clock.today();
        Set<String> unavailable = resumptionStepIds(markers, row -> row.isHeldOn(day));
        // Each step ID is visited once. Its prior balance cannot change when a sibling
        // is booked. Harvest reads the new occurrence-wide balance after the writes.
        RewardLedger before = null;
        for (OccurrenceStep step : steps.occurrenceSteps(occurrence.id)) {
            if (step.done || unavailable.contains(step.id)) continue;
            if (before == null) before = new RewardLedger(today.rewardBookings(occurrence.id));
            bookings.addAll(stepExecution.completeWithPlannedResults(
                    occurrence, step, transactionId, before).bookings);
        }
        return bookings;
    }

    public RewardReceipt harvestOccurrence(String occurrenceId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            if (task == null || occurrence.state != OccurrenceState.OPEN) return RewardReceipt.none();
            return harvest(occurrence, task, newId(), placements.stepResumptions(occurrenceId), HarvestMode.STANDARD);
        });
    }

    private static Set<String> resumptionStepIds(List<TaskResumption> markers, Predicate<TaskResumption> matches) {
        Set<String> ids = new HashSet<>();
        for (TaskResumption row : markers) if (matches.test(row)) ids.add(row.stepId());
        return ids;
    }

    public RewardReceipt collectReadyOccurrence(String occurrenceId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.kind != OccurrenceKind.SCHEDULED
                    || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();

            Task task = catalog.findTask(occurrence.taskId);
            if (task == null || task.archived || task.conditionDone
                    || (task.ongoing && !task.conditionText.isEmpty()))
                return RewardReceipt.none();

            return harvest(occurrence, task, newId(), placements.stepResumptions(occurrenceId), HarvestMode.READY_ONLY);
        });
    }

    public RewardReceipt endForToday(String occurrenceId, java.time.LocalDate requestedDay) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            java.time.LocalDate day = clock.today();
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            if (!day.equals(requestedDay) || task == null || task.archived || task.conditionDone
                    || (task.ongoing && !task.conditionText.isEmpty())
                    || occurrence.kind != OccurrenceKind.SCHEDULED
                    || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            List<OccurrenceStep> current = steps.occurrenceSteps(occurrenceId);
            if (!current.isEmpty() && current.stream().allMatch(step -> step.done))
                return RewardReceipt.none();

            String transactionId = newId();
            var markers = placements.stepResumptions(occurrenceId);
            Set<String> held = resumptionStepIds(markers, row -> row.isDeferredStepOn(day));
            Set<String> skipped = resumptionStepIds(markers, TaskResumption::isSkippedStep);
            List<TaskResumption> newSkips = new ArrayList<>();
            boolean continuing = current.stream().anyMatch(step -> !step.done && held.contains(step.id));
            RewardLedger before = null;
            for (OccurrenceStep step : current) {
                if (continuing && held.contains(step.id)) continue;
                if (step.hasPositivePartialResult()) {
                    if (before == null) before = new RewardLedger(today.rewardBookings(occurrenceId));
                    stepExecution.settleRecordedStep(occurrence, step, transactionId, before);
                } else if (continuing && !step.done && !skipped.contains(step.id))
                    newSkips.add(TaskResumption.skipOccurrenceStep(occurrenceId, step.id));
            }
            if (!newSkips.isEmpty()) placements.putResumptions(newSkips, day);
            int collected = new RewardLedger(today.rewardBookings(occurrenceId)).remainingVesselXp();
            List<RewardBooking> bookings = collected > 0
                    ? bookHarvest(task, occurrence, true, collected, transactionId, day, continuing, rewards)
                    : Collections.emptyList();
            if (!continuing) today.updateOccurrence(occurrence.endForToday(day));
            return RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD);
        });
    }

    public RewardReceipt undoOccurrence(String occurrenceId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.OCCURRENCE, occurrenceId, () -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            return undoHarvest(occurrence, task);
        });
    }

    public RewardReceipt closeCondition(TaskId taskId) {
        return transactions.inExecutionTransaction(TransactionRunner.Owner.TASK, taskId.value, () -> {
            Task task = catalog.findTask(taskId);
            if (task == null || !task.ongoing || task.conditionText.isEmpty()
                    || task.conditionDone) return RewardReceipt.none();
            Occurrence open = today.openOccurrence(task.id);
            if (open == null) {
                de.thonktank.autosecretary.domain.model.TaskSlot slot = new TaskSchedule(
                        catalog.scheduleEntries(task.id)).primary(task.id).slot;
                open = new Occurrence("condition:" + task.id.value + ":" + clock.today(),
                        task.id, clock.today(), slot, OccurrenceState.OPEN,
                        Integer.MAX_VALUE, null, OccurrenceKind.CONDITION);
                today.insertOccurrence(open);
            } else if (open.kind != OccurrenceKind.CONDITION) {
                open = new Occurrence(open.id, open.taskId, open.scheduledOn, open.slot,
                        open.state, open.sortOrder, open.completedOn, OccurrenceKind.CONDITION);
            }
            RewardReceipt receipt = harvest(open, task, newId(), placements.stepResumptions(open.id),
                    HarvestMode.CONDITION);
            Task projected = catalog.findTask(task.id);
            catalog.updateTask(projected.closeCondition(clock.today()));
            return receipt;
        });
    }

    private enum HarvestMode { STANDARD, READY_ONLY, CONDITION }

    private RewardReceipt harvest(Occurrence occurrence, Task task, String transactionId,
                                  List<TaskResumption> markers, HarvestMode mode) {
        if (occurrence == null || task == null || occurrence.state != OccurrenceState.OPEN)
            return RewardReceipt.none();
        RewardLedger ledger = new RewardLedger(today.rewardBookings(occurrence.id));
        if (ledger.activeCompletionOriginal() != null || !flows.canHarvestOccurrence(occurrence))
            return RewardReceipt.none();
        List<OccurrenceStep> occurrenceSteps = steps.occurrenceSteps(occurrence.id);
        LocalDate day = clock.today();
        Set<String> deferred = resumptionStepIds(markers, row -> row.isDeferredStepOn(day));
        if (occurrenceSteps.stream().anyMatch(step -> !step.done && deferred.contains(step.id)))
            return RewardReceipt.none();
        int collected = ledger.remainingVesselXp();
        boolean routine = !occurrenceSteps.isEmpty();
        boolean hasMissedSteps = false;
        for (OccurrenceStep step : occurrenceSteps) if (!step.done) {
            hasMissedSteps = true;
            break;
        }
        if (hasMissedSteps && (mode == HarvestMode.READY_ONLY || collected <= 0)) {
            Set<String> skipped = resumptionStepIds(markers, TaskResumption::isSkippedStep);
            if (occurrenceSteps.stream().anyMatch(step -> !step.done && !skipped.contains(step.id)))
                return RewardReceipt.none();
        }
        // Explicit condition closure historically awards the default combo gain.
        RewardCalculator calculator = mode == HarvestMode.CONDITION ? new RewardCalculator() : rewards;
        List<RewardBooking> bookings = bookHarvest(task, occurrence, routine, collected, transactionId, day, false, calculator);
        Occurrence harvested = hasMissedSteps
                ? states.harvestWithMissedSteps(occurrence, day)
                : states.completeOccurrence(occurrence, day);
        today.updateOccurrence(harvested);
        if (occurrence.kind != OccurrenceKind.FLOW_STEP) projectSchedule(task.id);
        return RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD);
    }

    private List<RewardBooking> bookHarvest(Task task, Occurrence occurrence, boolean routine,
                                             int collected, String transactionId,
                                             LocalDate day, boolean partial, RewardCalculator calculator) {
        ComboProgress settled = combo(ComboProgress.taskOwner(task.id), task.id,
                ComboProgress.Kind.TASK);
        RewardCalculator.HarvestReward calculated = calculator.harvest(task, occurrence, routine,
                collected, settled, day);
        ComboProgress.Change change = settled.change(calculated.requestedComboDelta, day);
        if (calculated.xp == 0 && change.appliedDelta == 0) return Collections.emptyList();
        RewardBooking booking = new RewardBooking(newId(), transactionId, occurrence.id, null,
                ComboProgress.taskOwner(task.id), partial ? RewardBooking.Kind.PARTIAL_HARVEST : calculated.kind, RewardBooking.Target.HEAD,
                calculated.xp, change.appliedDelta, day, null, partial ? collected : null);
        today.putCombo(change.progress);
        today.setXp(today.xp() + booking.xpDelta);
        today.insertRewardBooking(booking);
        obligationResolver.resolve(ComboProgress.taskOwner(task.id), task, occurrence, day);
        return Collections.singletonList(booking);
    }

    private RewardReceipt undoHarvest(Occurrence occurrence, Task task) {
        if (occurrence == null || task == null || !occurrence.state.isClosedForHistory()
                || !clock.today().equals(occurrence.completedOn)) return RewardReceipt.none();
        if (!flows.canReopenOccurrence(occurrence)) return RewardReceipt.none();
        boolean blocked = switch (UndoQueueConflict.scope(occurrence, task)) {
            case NONE -> false;
            case TASK -> today.earliestOpenOccurrence(task.id) != null;
            case SLOT -> today.openOccurrence(task.id, occurrence.slot) != null;
            case SLOT_INCLUDING_FLOW -> today.hasOpenOccurrenceIncludingFlow(task.id, occurrence.slot);
        };
        if (blocked) return RewardReceipt.none();
        boolean endedToday = occurrence.state == OccurrenceState.ENDED_FOR_TODAY;
        RewardLedger ledger = new RewardLedger(today.rewardBookings(occurrence.id));
        RewardBooking original = ledger.activeCompletionOriginal();
        if (original == null) {
            boolean completedWithZeroXp = occurrence.state.isHarvested()
                    && !steps.occurrenceSteps(occurrence.id).isEmpty()
                    && ledger.remainingVesselXp() == 0;
            if (!endedToday && !completedWithZeroXp) return RewardReceipt.none();
            reopenOccurrence(occurrence, task);
            if (!endedToday) projectSchedule(task.id);
            return RewardReceipt.none();
        }
        String transactionId = newId();
        RewardBooking reversal = original.reverse(newId(), transactionId, clock.today());
        ComboProgress current = combo(original.ownerId, task.id, ComboProgress.Kind.TASK);
        today.putCombo(current.undo(original.comboPointDelta, clock.today()));
        today.setXp(today.xp() + reversal.xpDelta);
        today.insertRewardBooking(reversal);
        obligationResolver.reopen(original.ownerId, occurrence, clock.today());
        reopenOccurrence(occurrence, task);
        if (task.ongoing && task.conditionDone) catalog.updateTask(task.reopenCondition());
        if (!endedToday && occurrence.kind != OccurrenceKind.FLOW_STEP) projectSchedule(task.id);
        return RewardReceipt.of(transactionId, Collections.singletonList(reversal),
                RewardReceipt.Target.HEAD);
    }

    private void reopenOccurrence(Occurrence occurrence, Task task) {
        today.updateOccurrence(states.reopenOccurrence(occurrence));
        if (task.kind == TaskKind.TASK && occurrence.kind != OccurrenceKind.FLOW_STEP
                && occurrence.flowRunId == null)
            steps.compactOccurrenceStepPositions(occurrence.id);
    }

    private void projectSchedule(TaskId taskId) {
        Task task = catalog.findTask(taskId);
        if (task == null) return;
        catalog.updateTask(schedules.project(task, new ScheduleProjector.Input(
                today.earliestOpenOccurrence(taskId),
                today.latestCompletedOccurrence(taskId))));
    }

    private ComboProgress combo(String owner, TaskId taskId, ComboProgress.Kind kind) {
        ComboProgress combo = today.combo(owner);
        if (combo != null) return combo;
        combo = ComboProgress.fresh(owner, taskId, kind);
        today.putCombo(combo);
        return combo;
    }

    private static String newId() { return UUID.randomUUID().toString(); }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.CompletionBatch.CompletionInput;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/** Transactional orchestrator for completion, reward projection, undo and scheduling. */
public final class OccurrenceCompletionService {
    private final CatalogRepository catalog;
    private final ExecutionStepRepository steps;
    private final OccurrenceRepository today;
    private final TodayPlacementRepository placements;
    private final DatedCommands commands;
    private final RewardAccounting rewards;
    private final CompletionStateMachine states;
    private final FlowProgression flows;

    OccurrenceCompletionService(CatalogRepository catalog, ExecutionStepRepository steps,
                                OccurrenceRepository today, TodayPlacementRepository placements,
                                DatedCommands commands, RewardAccounting rewards,
                                CompletionStateMachine states, FlowProgression flows) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.commands = commands;
        this.rewards = rewards;
        this.states = states;
        this.flows = flows;
    }

    private <T> T inBatch(Function<CompletionBatch, T> operation) {
        return rewards.inBatch(accounts -> {
            var writes = new CompletionBatch(today, steps, accounts, states);
            T result = operation.apply(writes);
            writes.projectSchedules(catalog);
            return result;
        });
    }

    void finalizeZeroIfComplete(Occurrence occurrence, LocalDate day) {
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN
                || occurrence.kind == OccurrenceKind.FLOW_STEP) return;
        if (steps.hasOpenSteps(occurrence.id) || rewards.balances().vesselXp(occurrence.id) != 0) return;
        inBatch(writes -> {
            writes.closeZero(occurrence, catalog.findTask(occurrence.taskId), day);
            return null;
        });
    }

    public RewardReceipt completeRemainingSteps(String occurrenceId) {
        return complete(occurrenceId, RewardReceipt.Target.VESSEL);
    }

    public RewardReceipt completeOccurrence(String occurrenceId) {
        if (occurrenceId == null || occurrenceId.isEmpty()) return RewardReceipt.none();
        return complete(occurrenceId, RewardReceipt.Target.HEAD);
    }

    private RewardReceipt complete(String occurrenceId, RewardReceipt.Target target) {
        return commands.run(TransactionRunner.Owner.OCCURRENCE, occurrenceId, day -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN
                    || occurrence.kind == OccurrenceKind.FLOW_STEP) return RewardReceipt.none();
            Task task = catalog.findTask(occurrence.taskId);
            if (task == null && target == RewardReceipt.Target.HEAD) return RewardReceipt.none();
            String transactionId = newId();
            var markers = placements.stepResumptions(occurrenceId);
            var held = resumptionStepIds(markers, row -> row.isHeldOn(day));
            var before = snapshot(occurrence, task, day);
            return inBatch(writes -> {
                var result = writes.completeSteps(before, CompletionInput.FILL_PLANNED, held, () -> transactionId);
                if (target == RewardReceipt.Target.VESSEL)
                    return RewardReceipt.of(transactionId, result.bookings, target);
                List<RewardBooking> bookings = new ArrayList<>(result.bookings);
                bookings.addAll(harvest(writes, result, transactionId, markers, HarvestMode.STANDARD).bookings);
                return RewardReceipt.of(transactionId, bookings, target);
            });
        });
    }

    private CompletionSnapshot.Result forHarvest(Occurrence occurrence, Task task, LocalDate day) {
        return new CompletionSnapshot.Result(occurrence, task, day, steps.occurrenceSteps(occurrence.id),
                rewards.balances().harvestBalance(occurrence.id));
    }

    private CompletionSnapshot.Before snapshot(Occurrence occurrence, Task task, LocalDate day) {
        return new CompletionSnapshot.Before(occurrence, task, day, steps.occurrenceSteps(occurrence.id),
                rewards.balances().completionLedger(occurrence.id));
    }

    /** The caller has excluded every occurrence with a whole or step resumption. */
    boolean settlePrevious(List<CompletionSnapshot.Before> candidates) {
        return inBatch(writes -> {
            writes.accounts.prepareSettlement(candidates);
            boolean changed = false;
            for (var before : candidates) {
                var result = writes.completeSteps(before, CompletionInput.POSITIVE_ACTUALS,
                        Collections.emptySet(), OccurrenceCompletionService::newId);
                changed |= !result.bookings.isEmpty();
                if (result.balance.netVesselXp() == 0 && result.steps.stream().allMatch(step -> step.done)
                        && before.steps.stream().anyMatch(OccurrenceStep::hasPositivePartialResult))
                    writes.closeZero(before.occurrence, before.task, before.day);
                if (result.balance.netVesselXp() > 0 && before.task != null)
                    changed |= !harvest(writes, result, newId(), Collections.emptyList(),
                            HarvestMode.STANDARD).bookings.isEmpty();
            }
            return changed;
        });
    }

    public RewardReceipt harvestOccurrence(String occurrenceId) {
        return commands.run(TransactionRunner.Owner.OCCURRENCE, occurrenceId, day -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            if (task == null || occurrence.state != OccurrenceState.OPEN) return RewardReceipt.none();
            return harvest(forHarvest(occurrence, task, day), newId(),
                    placements.stepResumptions(occurrenceId), HarvestMode.STANDARD);
        });
    }

    private static Set<String> resumptionStepIds(List<TaskResumption> markers, Predicate<TaskResumption> matches) {
        Set<String> ids = new HashSet<>();
        for (TaskResumption row : markers) if (matches.test(row)) ids.add(row.stepId());
        return ids;
    }

    public RewardReceipt collectReadyOccurrence(String occurrenceId) {
        return commands.run(TransactionRunner.Owner.OCCURRENCE, occurrenceId, day -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.kind != OccurrenceKind.SCHEDULED
                    || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();

            Task task = catalog.findTask(occurrence.taskId);
            if (task == null || task.archived || task.conditionDone
                    || (task.ongoing && !task.conditionText.isEmpty()))
                return RewardReceipt.none();

            return harvest(forHarvest(occurrence, task, day), newId(),
                    placements.stepResumptions(occurrenceId), HarvestMode.READY_ONLY);
        });
    }

    public RewardReceipt endForToday(String occurrenceId, LocalDate requestedDay) {
        return commands.run(TransactionRunner.Owner.OCCURRENCE, occurrenceId, day -> {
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
            var before = new CompletionSnapshot.Before(occurrence, task, day, current,
                    rewards.balances().completionLedger(occurrence.id));
            return inBatch(writes -> {
                var result = writes.completeSteps(before, CompletionInput.POSITIVE_ACTUALS, held, () -> transactionId);
                if (continuing) for (OccurrenceStep step : result.steps) {
                    if (!step.done && !held.contains(step.id) && !skipped.contains(step.id))
                        newSkips.add(TaskResumption.skipOccurrenceStep(occurrenceId, step.id));
                }
                if (!newSkips.isEmpty()) placements.putResumptions(newSkips, day);
                int collected = result.balance.harvestBasisXp();
                RewardReceipt receipt = collected > 0
                        ? writes.accounts.harvest(task, occurrence, true, collected, transactionId, day,
                                continuing ? RewardAccounting.Harvest.PARTIAL : RewardAccounting.Harvest.STANDARD)
                        : RewardReceipt.none();
                if (!continuing) today.updateOccurrenceState(occurrence.endForToday(day));
                return receipt;
            });
        });
    }

    public RewardReceipt undoOccurrence(String occurrenceId) {
        return commands.run(TransactionRunner.Owner.OCCURRENCE, occurrenceId, day -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            return inBatch(writes -> undoHarvest(writes, occurrence, task, day));
        });
    }

    public RewardReceipt closeCondition(TaskId taskId) {
        return commands.run(TransactionRunner.Owner.TASK, taskId.value, day -> {
            Task task = catalog.findTask(taskId);
            if (task == null || !task.ongoing || task.conditionText.isEmpty()
                    || task.conditionDone) return RewardReceipt.none();
            Occurrence open = today.openOccurrence(task.id);
            if (open == null) {
                de.thonktank.autosecretary.domain.model.TaskSlot slot = new TaskSchedule(
                        catalog.scheduleEntries(task.id)).primary(task.id).slot;
                open = new Occurrence("condition:" + task.id.value + ":" + day,
                        task.id, day, slot, OccurrenceState.OPEN,
                        Integer.MAX_VALUE, null, OccurrenceKind.CONDITION);
                today.insertOccurrence(open);
            } else if (open.kind != OccurrenceKind.CONDITION) {
                open = new Occurrence(open.id, open.taskId, open.scheduledOn, open.slot,
                        open.state, open.sortOrder, open.completedOn, OccurrenceKind.CONDITION);
            }
            RewardReceipt receipt = harvest(forHarvest(open, task, day), newId(),
                    placements.stepResumptions(open.id), HarvestMode.CONDITION);
            Task projected = catalog.findTask(task.id);
            catalog.updateCompletion(projected.closeCondition(day));
            return receipt;
        });
    }

    private enum HarvestMode { STANDARD, READY_ONLY, CONDITION }

    private RewardReceipt harvest(CompletionSnapshot.Result result, String transactionId,
                                  List<TaskResumption> markers, HarvestMode mode) {
        return inBatch(writes -> harvest(writes, result, transactionId, markers, mode));
    }

    private RewardReceipt harvest(CompletionBatch writes, CompletionSnapshot.Result result, String transactionId,
                                  List<TaskResumption> markers, HarvestMode mode) {
        var occurrence = result.occurrence;
        var task = result.task;
        var occurrenceSteps = result.steps;
        var day = result.day;
        if (task == null || occurrence.state != OccurrenceState.OPEN) return RewardReceipt.none();
        if (result.balance.activeCompletionId != null || !flows.canHarvestOccurrence(occurrence))
            return RewardReceipt.none();
        Set<String> deferred = resumptionStepIds(markers, row -> row.isDeferredStepOn(day));
        if (occurrenceSteps.stream().anyMatch(step -> !step.done && deferred.contains(step.id)))
            return RewardReceipt.none();
        int collected = result.balance.harvestBasisXp();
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
        RewardReceipt receipt = writes.accounts.harvest(task, occurrence, routine, collected, transactionId, day,
                mode == HarvestMode.CONDITION ? RewardAccounting.Harvest.CONDITION : RewardAccounting.Harvest.STANDARD);
        Occurrence harvested = hasMissedSteps
                ? states.harvestWithMissedSteps(occurrence, day)
                : states.completeOccurrence(occurrence, day);
        if (mode == HarvestMode.CONDITION) writes.harvestCondition(task, harvested);
        else writes.update(task, harvested);
        return receipt;
    }

    private RewardReceipt undoHarvest(CompletionBatch writes, Occurrence occurrence, Task task, LocalDate day) {
        if (occurrence == null || task == null || !occurrence.state.isClosedForHistory()
                || !day.equals(occurrence.completedOn)) return RewardReceipt.none();
        if (!flows.canReopenOccurrence(occurrence)) return RewardReceipt.none();
        boolean blocked = switch (UndoQueueConflict.scope(occurrence, task)) {
            case NONE -> false;
            case TASK -> today.earliestOpenOccurrence(task.id) != null;
            case SLOT -> today.openOccurrence(task.id, occurrence.slot) != null;
            case SLOT_INCLUDING_FLOW -> today.hasOpenOccurrenceIncludingFlow(task.id, occurrence.slot);
        };
        if (blocked) return RewardReceipt.none();
        boolean endedToday = occurrence.state == OccurrenceState.ENDED_FOR_TODAY;
        var balance = rewards.balances().harvestBalance(occurrence.id);
        RewardReceipt receipt = RewardReceipt.none();
        boolean reopenCondition = false;
        if (balance.activeCompletionId == null) {
            boolean completedWithZeroXp = occurrence.state.isHarvested()
                    && !steps.occurrenceSteps(occurrence.id).isEmpty()
                    && balance.remaining() == 0;
            if (!endedToday && !completedWithZeroXp) return receipt;
        } else {
            RewardBooking original = rewards.balances().findRewardBooking(balance.activeCompletionId);
            receipt = writes.accounts.reverse(occurrence, original, day);
            reopenCondition = task.ongoing && task.conditionDone;
            if (reopenCondition) task = task.reopenCondition();
        }

        Occurrence reopened = states.reopenOccurrence(occurrence);
        if (endedToday || occurrence.kind == OccurrenceKind.FLOW_STEP) {
            today.updateOccurrenceState(reopened);
            if (reopenCondition) catalog.updateCompletion(task);
        } else {
            writes.update(task, reopened);
        }
        if (task.kind == TaskKind.TASK && occurrence.kind != OccurrenceKind.FLOW_STEP
                && occurrence.flowRunId == null)
            steps.compactOccurrenceStepPositions(occurrence.id);
        return receipt;
    }

    private static String newId() { return UUID.randomUUID().toString(); }
}

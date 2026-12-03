package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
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
                                TransactionRunner transactions, Clock clock) {
        this(catalog, steps, today, placements, transactions, clock, new RewardCalculator(),
                new CompletionStateMachine(), new ScheduleProjector(),
                FlowProgression.NONE);
    }

    OccurrenceCompletionService(CatalogRepository catalog, StepRepository steps,
                                TodayRepository today, TodayPlacementRepository placements,
                                TransactionRunner transactions, Clock clock,
                                ComboPolicySource policies) {
        this(catalog, steps, today, placements, transactions, clock,
                new RewardCalculator(policies),
                new CompletionStateMachine(), new ScheduleProjector(),
                FlowProgression.NONE);
    }

    OccurrenceCompletionService(CatalogRepository catalog, StepRepository steps,
                                TodayRepository today, TodayPlacementRepository placements,
                                TransactionRunner transactions, Clock clock,
                                ComboPolicySource policies,
                                FlowProgression flows) {
        this(catalog, steps, today, placements, transactions, clock,
                new RewardCalculator(policies),
                new CompletionStateMachine(), new ScheduleProjector(), flows);
    }

    OccurrenceCompletionService(CatalogRepository catalog, StepRepository steps,
                      TodayRepository today, TodayPlacementRepository placements,
                      TransactionRunner transactions,
                      Clock clock, RewardCalculator rewards,
                      CompletionStateMachine states, ScheduleProjector schedules,
                      FlowProgression flows) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.transactions = transactions;
        this.clock = clock;
        this.rewards = rewards;
        this.states = states;
        this.schedules = schedules;
        this.flows = flows == null ? FlowProgression.NONE : flows;
        this.stepExecution = new StepExecutionService(catalog, steps, today,
                transactions, clock, rewards, states, this.flows);
        this.obligationResolver = new ComboObligationResolver(today);
    }

    public RewardReceipt completeRemainingSteps(String occurrenceId) {
        return transactions.inTransaction(() -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) return RewardReceipt.none();
            String transactionId = newId();
            return RewardReceipt.of(transactionId, completeOpenSteps(occurrence, transactionId),
                    RewardReceipt.Target.VESSEL);
        });
    }

    public RewardReceipt completeOccurrence(String occurrenceId) {
        if (occurrenceId == null || occurrenceId.isEmpty()) return RewardReceipt.none();
        return transactions.inTransaction(() -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) return RewardReceipt.none();
            Task task = catalog.findTask(occurrence.taskId);
            if (task == null) return RewardReceipt.none();
            String transactionId = newId();
            List<RewardBooking> bookings = completeOpenSteps(occurrence, transactionId);
            bookings.addAll(harvest(today.findOccurrence(occurrenceId), task,
                    transactionId).bookings);
            return RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD);
        });
    }

    private List<RewardBooking> completeOpenSteps(Occurrence occurrence, String transactionId) {
        List<RewardBooking> bookings = new ArrayList<>();
        LocalDate day = clock.today();
        Set<String> unavailable = resumptionStepIds(occurrence.id, row -> row.isHeldOn(day));
        for (OccurrenceStep step : steps.occurrenceSteps(occurrence.id)) {
            if (!step.done && !unavailable.contains(step.id))
                bookings.addAll(stepExecution.completeWithPlannedResults(occurrence, step, transactionId).bookings);
        }
        return bookings;
    }

    public RewardReceipt harvestOccurrence(String occurrenceId) {
        return transactions.inTransaction(() -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            return harvest(occurrence, task, newId());
        });
    }

    private Set<String> resumptionStepIds(String occurrenceId, Predicate<TaskResumption> matches) {
        Set<String> ids = new HashSet<>();
        for (TaskResumption row : placements.resumptions()) {
            if (row.belongsTo(TodayPlacement.Kind.OCCURRENCE, occurrenceId)
                    && !row.isWholeExecution() && matches.test(row))
                ids.add(row.stepId());
        }
        return ids;
    }

    public RewardReceipt collectReadyOccurrence(String occurrenceId) {
        return transactions.inTransaction(() -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            if (occurrence == null || occurrence.kind != OccurrenceKind.SCHEDULED
                    || occurrence.state != OccurrenceState.OPEN)
                return RewardReceipt.none();

            Task task = catalog.findTask(occurrence.taskId);
            Set<String> skipped = resumptionStepIds(occurrenceId, TaskResumption::isSkippedStep);
            if (task == null || task.archived || task.conditionDone
                    || (task.ongoing && !task.conditionText.isEmpty())
                    || steps.occurrenceSteps(occurrenceId).stream().anyMatch(step -> !step.done && !skipped.contains(step.id)))
                return RewardReceipt.none();

            return harvest(occurrence, task, newId());
        });
    }

    public EndForTodayResult endForToday(String occurrenceId, java.time.LocalDate requestedDay) {
        return transactions.inTransaction(() -> {
            java.time.LocalDate day = clock.today();
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            if (!day.equals(requestedDay) || task == null || task.archived || task.conditionDone
                    || (task.ongoing && !task.conditionText.isEmpty())
                    || occurrence.kind != OccurrenceKind.SCHEDULED
                    || occurrence.state != OccurrenceState.OPEN)
                return new EndForTodayResult(RewardReceipt.none(), Collections.emptyList());
            List<OccurrenceStep> current = steps.occurrenceSteps(occurrenceId);
            if (!current.isEmpty() && current.stream().allMatch(step -> step.done))
                return new EndForTodayResult(RewardReceipt.none(), Collections.emptyList());

            String transactionId = newId();
            List<String> timerSteps = new ArrayList<>();
            Set<String> held = resumptionStepIds(occurrenceId, row -> row.isDeferredStepOn(day));
            boolean continuing = current.stream().anyMatch(step -> !step.done && held.contains(step.id));
            for (OccurrenceStep step : current) {
                if (continuing && held.contains(step.id)) continue;
                timerSteps.add(step.id);
                if (!step.done && step.repetitionProgress != null
                        && step.repetitionProgress.results.stream().anyMatch(value -> value.repetitions > 0))
                    stepExecution.settleRecordedStep(occurrence, step, transactionId);
                else if (continuing && !step.done)
                    placements.putResumption(TaskResumption.skipOccurrenceStep(occurrenceId, step.id), day);
            }
            int collected = uncollectedXp(today.rewardBookings(occurrenceId));
            List<RewardBooking> bookings = collected > 0
                    ? bookHarvest(task, occurrence, true, collected, transactionId, day, continuing)
                    : Collections.emptyList();
            if (!continuing) today.updateOccurrence(occurrence.endForToday(day));
            return new EndForTodayResult(
                    RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD), timerSteps);
        });
    }

    public static final class EndForTodayResult {
        public final RewardReceipt reward;
        public final List<String> timerSteps;

        EndForTodayResult(RewardReceipt reward, List<String> timerSteps) {
            this.reward = reward;
            this.timerSteps = Collections.unmodifiableList(timerSteps);
        }
    }

    public RewardReceipt undoOccurrence(String occurrenceId) {
        return transactions.inTransaction(() -> {
            Occurrence occurrence = today.findOccurrence(occurrenceId);
            Task task = occurrence == null ? null : catalog.findTask(occurrence.taskId);
            return undoHarvest(occurrence, task);
        });
    }

    public RewardReceipt closeCondition(TaskId taskId) {
        return transactions.inTransaction(() -> {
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
            RewardReceipt receipt = harvest(open, task, newId());
            Task projected = catalog.findTask(task.id);
            catalog.updateTask(projected.closeCondition(clock.today()));
            return receipt;
        });
    }

    private RewardReceipt harvest(Occurrence occurrence, Task task, String transactionId) {
        if (occurrence == null || task == null || occurrence.state != OccurrenceState.OPEN
                || activeOriginal(occurrence.id, null, RewardBooking.Target.HEAD) != null)
            return RewardReceipt.none();
        if (!flows.canHarvestOccurrence(occurrence)) return RewardReceipt.none();
        List<OccurrenceStep> occurrenceSteps = steps.occurrenceSteps(occurrence.id);
        LocalDate day = clock.today();
        Set<String> deferred = resumptionStepIds(occurrence.id, row -> row.isDeferredStepOn(day));
        if (occurrenceSteps.stream().anyMatch(step -> !step.done && deferred.contains(step.id)))
            return RewardReceipt.none();
        int collected = uncollectedXp(today.rewardBookings(occurrence.id));
        boolean routine = !occurrenceSteps.isEmpty();
        boolean hasMissedSteps = false;
        for (OccurrenceStep step : occurrenceSteps) if (!step.done) {
            hasMissedSteps = true;
            break;
        }
        if (routine && collected <= 0 && hasMissedSteps) {
            Set<String> skipped = resumptionStepIds(occurrence.id, TaskResumption::isSkippedStep);
            if (occurrenceSteps.stream().anyMatch(step -> !step.done && !skipped.contains(step.id)))
                return RewardReceipt.none();
        }
        List<RewardBooking> bookings = bookHarvest(task, occurrence, routine, collected, transactionId, day, false);
        Occurrence harvested = hasMissedSteps
                ? states.harvestWithMissedSteps(occurrence, day)
                : states.completeOccurrence(occurrence, day);
        today.updateOccurrence(harvested);
        if (occurrence.kind != OccurrenceKind.FLOW_STEP) projectSchedule(task.id);
        return RewardReceipt.of(transactionId, bookings, RewardReceipt.Target.HEAD);
    }

    private List<RewardBooking> bookHarvest(Task task, Occurrence occurrence, boolean routine,
                                             int collected, String transactionId,
                                             java.time.LocalDate day, boolean partial) {
        ComboProgress settled = combo(ComboProgress.taskOwner(task.id), task.id,
                ComboProgress.Kind.TASK);
        RewardCalculator.HarvestReward calculated = rewards.harvest(task, occurrence, routine,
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
        Occurrence otherOpen = today.earliestOpenOccurrence(task.id);
        boolean endedToday = occurrence.state == OccurrenceState.ENDED_FOR_TODAY;
        if (!endedToday && occurrence.kind != OccurrenceKind.FLOW_STEP && otherOpen != null
                && !otherOpen.id.equals(occurrence.id)) return RewardReceipt.none();
        if (endedToday && task.missedOccurrenceMode
                != de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE
                && today.occurrences(task.id).stream().anyMatch(value ->
                        value.state == OccurrenceState.OPEN && value.slot == occurrence.slot))
            return RewardReceipt.none();
        RewardBooking original = activeOriginal(occurrence.id, null, RewardBooking.Target.HEAD);
        if (original == null) {
            boolean completedWithZeroXp = occurrence.state.isHarvested()
                    && !steps.occurrenceSteps(occurrence.id).isEmpty()
                    && uncollectedXp(today.rewardBookings(occurrence.id)) == 0;
            if (!endedToday && !completedWithZeroXp) return RewardReceipt.none();
            today.updateOccurrence(states.reopenOccurrence(occurrence));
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
        Occurrence reopened = states.reopenOccurrence(occurrence);
        today.updateOccurrence(reopened);
        if (task.ongoing && task.conditionDone) catalog.updateTask(task.reopenCondition());
        if (!endedToday && occurrence.kind != OccurrenceKind.FLOW_STEP) projectSchedule(task.id);
        return RewardReceipt.of(transactionId, Collections.singletonList(reversal),
                RewardReceipt.Target.HEAD);
    }

    private void projectSchedule(TaskId taskId) {
        Task task = catalog.findTask(taskId);
        if (task == null) return;
        catalog.updateTask(schedules.project(task, new ScheduleProjector.Input(
                today.earliestOpenOccurrence(taskId),
                today.latestCompletedOccurrence(taskId))));
    }

    private RewardBooking activeOriginal(String occurrenceId, String stepId,
                                         RewardBooking.Target target) {
        List<RewardBooking> bookings = today.rewardBookings(occurrenceId);
        Set<String> reversed = new HashSet<>();
        for (RewardBooking booking : bookings)
            if (booking.reversesBookingId != null) reversed.add(booking.reversesBookingId);
        RewardBooking match = null;
        for (RewardBooking booking : bookings) {
            if (booking.reversesBookingId != null || reversed.contains(booking.id)
                    || booking.kind == RewardBooking.Kind.PARTIAL_HARVEST || booking.kind == RewardBooking.Kind.COMBO_DECAY
                    || booking.target != target || !same(stepId, booking.occurrenceStepId)) continue;
            match = booking;
        }
        return match;
    }

    private static int uncollectedXp(List<RewardBooking> bookings) {
        int remaining = netXp(bookings, RewardBooking.Target.VESSEL);
        for (RewardBooking booking : bookings)
            if (booking.kind == RewardBooking.Kind.PARTIAL_HARVEST && booking.plannedXp != null)
                remaining -= booking.plannedXp;
        return Math.max(0, remaining);
    }

    private static int netXp(List<RewardBooking> bookings, RewardBooking.Target target) {
        int total = 0;
        for (RewardBooking booking : bookings) if (booking.target == target) total += booking.xpDelta;
        return total;
    }

    private static boolean same(String left, String right) {
        return left == null ? right == null : left.equals(right);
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

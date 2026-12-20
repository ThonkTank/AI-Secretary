package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertNull;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.usecase.CompletionStateMachine;
import de.thonktank.autosecretary.domain.usecase.RewardCalculator;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import org.junit.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class CompletionArchitectureTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 18);

    @Test public void amplifiedRoutineKeepsDisplayReadableButCannotPostWrappedXp() {
        Task task = task(Recurrence.DAILY);
        var combo = new ComboProgress("owner", task.id, ComboProgress.Kind.TASK, 3, TODAY);
        assertEquals(Integer.MAX_VALUE, RewardPolicy.routine(Integer.MAX_VALUE, combo).resultXp);
        assertThrows(ArithmeticException.class, () -> RewardPolicy.routineXp(Integer.MAX_VALUE, combo));
    }

    @Test public void vesselDoesNotReadGlobalXpAndDecayCannotMasqueradeAsCompletion() {
        Task task = task(Recurrence.DAILY);
        var combo = new ComboProgress("owner", task.id, ComboProgress.Kind.STEP, 2, TODAY);
        var step = new RewardBooking("step", "tx", "run", "step-id", "owner",
                RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, 10, 2, TODAY, null);
        var posting = new RewardSettlement(List.of(step), Map.of(), Map.of("owner", combo),
                () -> { throw new AssertionError(); });
        assertNull(posting.totalXp);
        var other = ComboProgress.fresh("other", task.id, ComboProgress.Kind.STEP);
        assertThrows(IllegalArgumentException.class, () ->
                new RewardSettlement(List.of(step), Map.of(), Map.of("other", other), () -> 0));
        var decay = new RewardBooking("loss", "tx", "run", null, "owner",
                RewardBooking.Kind.COMBO_DECAY, RewardBooking.Target.VESSEL, 0, -1, TODAY, null);
        assertThrows(IllegalArgumentException.class, () ->
                new RewardSettlement(List.of(decay), Map.of(), Map.of("owner", combo), () -> 0));
        assertEquals(decay.id, ComboDecayEvent.evaluated("owner", TODAY, decay).bookingId);
        assertThrows(IllegalArgumentException.class, () -> ComboDecayEvent.evaluated("owner", TODAY, step));
        assertThrows(IllegalArgumentException.class, () -> ComboDecayEvent.evaluated("owner", TODAY.plusDays(1), decay));
    }

    @Test public void headPostingsUseOneStartingBalanceButApplyBoundsInLedgerOrder() {
        var task = task(Recurrence.DAILY);
        var combo = new ComboProgress("owner", task.id, ComboProgress.Kind.TASK, 2, TODAY);
        var credit = new RewardBooking("credit", "tx", "run", null, "owner",
                RewardBooking.Kind.SINGLE_COMPLETION, RewardBooking.Target.HEAD, 10, 2, TODAY, null);
        var reversal = credit.reverse("reversal", "undo", TODAY);
        var balances = Map.of(combo.ownerId, combo);
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var settlement = new RewardSettlement(List.of(reversal, credit), balances, balances, reads::getAndIncrement);
        assertEquals(1, reads.get());
        assertEquals(Integer.valueOf(10), settlement.totalXp);
        assertEquals(List.of(reversal, credit), settlement.bookings);
        assertEquals(List.of(combo), settlement.updated);
        assertTrue(settlement.opened.isEmpty());
        assertThrows(ArithmeticException.class, () -> new RewardSettlement(
                List.of(credit, reversal), balances, balances, () -> Integer.MAX_VALUE));
    }

    @Test public void stateMachineTransitionsWithoutPersistenceOrRewardKnowledge() {
        Occurrence occurrence = occurrence("occurrence", OccurrenceState.OPEN, null,
                OccurrenceKind.SCHEDULED, TODAY);
        OccurrenceStep step = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence("step", occurrence.id, 0, "Schritt", false);
        CompletionStateMachine states = new CompletionStateMachine();

        OccurrenceStep done = states.completeStep(occurrence, step);
        assertTrue(done.done);
        assertFalse(states.reopenStep(occurrence, done).done);
        Occurrence completed = states.completeOccurrence(occurrence, TODAY);
        assertEquals(OccurrenceState.COMPLETED, completed.state);
        assertEquals(OccurrenceState.OPEN, states.reopenOccurrence(completed).state);
    }

    @Test public void calculatorIsPureAndClassifiesConditionExplicitly() {
        Task task = task(Recurrence.ONCE);
        ComboProgress combo = new ComboProgress(ComboProgress.taskOwner(task.id), task.id,
                ComboProgress.Kind.TASK, 3, TODAY);
        Occurrence condition = occurrence("legacy-compatible-id", OccurrenceState.OPEN, null,
                OccurrenceKind.CONDITION, TODAY);
        RewardCalculator calculator = new RewardCalculator();

        RewardCalculator.StepReward step = calculator.step(combo);
        RewardCalculator.HarvestReward reward = calculator.harvest(task, condition, false,
                0, combo, TODAY);

        assertEquals(20, step.xp);
        assertEquals(2, step.requestedComboDelta);
        assertEquals(RewardBooking.Kind.CONDITION_COMPLETION, reward.kind);
        assertEquals(20, reward.xp);
        assertEquals(2, reward.requestedComboDelta);
        assertEquals(3, combo.points);
    }

    @Test public void partialHarvestHasDistinctReopenableState() {
        Occurrence occurrence = occurrence("partial", OccurrenceState.OPEN, null,
                OccurrenceKind.SCHEDULED, TODAY);
        CompletionStateMachine states = new CompletionStateMachine();

        Occurrence harvested = states.harvestWithMissedSteps(occurrence, TODAY);
        assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS, harvested.state);
        assertTrue(harvested.state.isHarvested());
        assertEquals(OccurrenceState.OPEN, states.reopenOccurrence(harvested).state);
    }

    @Test public void scheduleProjectorDoesNotChangePlanningCursor() {
        Task task = task(Recurrence.DAILY);
        Occurrence latest = occurrence("done", OccurrenceState.COMPLETED, TODAY,
                OccurrenceKind.SCHEDULED, TODAY.minusDays(1));
        ScheduleProjector projector = new ScheduleProjector();

        Task afterCompletion = projector.project(task, new ScheduleProjector.Input(false, latest.scheduledOn, latest.completedOn));
        assertEquals(TODAY, afterCompletion.calendar.nextDueOn);
        assertFalse(afterCompletion.archived);
        Task afterUndo = projector.project(afterCompletion,
                new ScheduleProjector.Input(true, null, null));
        assertEquals(TODAY, afterUndo.calendar.nextDueOn);
    }

    private static Task task(Recurrence recurrence) {
        return Task.restore(TaskId.of("task"), "Aufgabe", recurrence, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, 1_024L, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
    }

    private static Occurrence occurrence(String id, OccurrenceState state, LocalDate completed,
                                         OccurrenceKind kind, LocalDate scheduled) {
        return new Occurrence(id, TaskId.of("task"), scheduled, TaskSlot.MORNING, state,
                1, completed, kind);
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.room.Room;
import androidx.sqlite.db.SimpleSQLiteQuery;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.testing.StepTestFixtures;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class StepExecutionReadTest {
    private final LocalDate day = LocalDate.of(2026, 8, 18);
    private final List<SimpleSQLiteQuery> reads = java.util.Collections.synchronizedList(new ArrayList<>());
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private TodayUseCases commands;
    private Occurrence occurrence;
    private OccurrenceStep plain, sets, reps;
    private int id;

    @Before public void setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (sql.startsWith("SELECT") && (sql.contains("reward_bookings")
                            || sql.contains("occurrence_steps") || sql.contains("repetition_results")))
                        reads.add(new SimpleSQLiteQuery("EXPLAIN QUERY PLAN " + sql, args.toArray()));
                }, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        var app = new ApplicationUseCaseComposition(database, new Clock() {
            public LocalDate today() { return day; }
            public java.time.LocalTime time() { return java.time.LocalTime.NOON; }
        }, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
        var task = app.catalog.create.execute(new TaskDefinition("Routine", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(
                        StepTestFixtures.definition(null, 0, "A", 0, StepAmount.none(), ""),
                        StepTestFixtures.definition(null, 1, "B", 0, StepAmount.setsReps(2, 5), ""),
                        StepTestFixtures.definition(null, 2, "C", 0, StepAmount.repetitions(5), ""))));
        commands.materializeDue.execute();
        occurrence = repository.today.openOccurrence(task);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        plain = steps.get(0);
        sets = steps.get(1);
        reps = steps.get(2);
    }

    @After public void tearDown() { database.close(); }

    @Test public void singleCommandsReadOneStepAndUseItsIndexEvenWithLongSiblingHistory() {
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("WITH RECURSIVE seq(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM seq WHERE i<2000) "
                + "INSERT INTO reward_bookings(id,transactionId,occurrenceId,effectiveOccurrenceId,"
                + "occurrenceStepId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn) "
                + "SELECT 'old-'||i,'tx',?,?,?,?,'STEP_ADJUSTMENT','VESSEL',1,0,'2026-01-01' FROM seq",
                new Object[]{occurrence.id, occurrence.id, reps.id, reps.comboOwnerId});
        reads.clear();
        assertEquals(10, commands.steps.toggleStep(plain.id).xp);
        assertEquals(-10, commands.steps.toggleStep(plain.id).xp);
        assertEquals(5, commands.steps.recordRepetitionResult(sets.id, 5).xp);
        assertEquals(-2, commands.steps.correctRepetitionResult(sets.id, 0, 3).xp);
        var last = commands.steps.recordRepetitionResult(sets.id, 5);
        assertTrue(last.step.done);
        assertEquals(List.of(3, 5), last.step.repetitionProgress.repetitions());
        assertEquals(5, last.xp);
        var measured = List.copyOf(reads);
        assertEquals(5, measured.stream().filter(q -> q.getSql().contains("SELECT * FROM occurrence_steps")).count());
        assertEquals(5, measured.stream().filter(q -> q.getSql().contains("SELECT * FROM repetition_results")).count());
        var ledgerReads = measured.stream().filter(q -> q.getSql().contains("FROM reward_bookings")).toList();
        assertEquals(5, ledgerReads.size());
        for (var query : ledgerReads) {
            var plan = new ArrayList<String>();
            try (var rows = db.query(query)) {
                while (rows.moveToNext()) plan.add(rows.getString(3));
            }
            assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_occurrenceStepId")));
            assertFalse(plan.toString(), plan.stream().anyMatch(line -> line.contains("SCAN b")
                    || line.contains("SCAN r") || line.contains("index_reward_bookings_effectiveOccurrenceId")));
        }
    }

    @Test public void signedBalancesPlansAndOriginalsMatchFullLedgerAcrossTransfersAndReversals() {
        var other = new Occurrence("other", occurrence.taskId, day.minusDays(1), OccurrenceState.OPEN, 2, null);
        repository.today.insertOccurrence(other);
        var original = new RewardBooking("z", "tx", other.id, occurrence.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, 4, 2, day, null, 10);
        repository.insertBookingRow(original);
        repository.insertBookingRow(original.reverse("a", "undo", day));
        repository.insertBookingRow(new RewardBooking("orphan", "old", occurrence.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.REVERSAL, RewardBooking.Target.VESSEL, -2, -1, day, "gone", 8));
        repository.insertBookingRow(new RewardBooking("head", "partial", occurrence.id, null, "task",
                RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 10, 1, day, null, 5));
        assertNull(repository.today.activeStepOriginal(sets));
        assertEquals(-2, repository.today.vesselXp(occurrence.id));
        assertMatchesLedger(sets);
        var retained = new RewardBooking("retained", "tx", occurrence.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.STEP_ADJUSTMENT, RewardBooking.Target.VESSEL, 6, 1, day.plusDays(1), null, 12);
        repository.insertBookingRow(retained);
        repository.insertBookingRow(new RewardBooking("elsewhere", "tx", other.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.REVERSAL, RewardBooking.Target.VESSEL, -6, -1, day.plusDays(2), retained.id, 17));
        assertMatchesLedger(sets);
        assertEquals(retained.id, repository.today.activeStepOriginal(sets).id);
        assertEquals(Integer.valueOf(12), repository.today.stepBalance(sets).plannedXp);
        assertMatchesLedger(plain);
    }

    private void assertMatchesLedger(OccurrenceStep step) {
        var ledger = new RewardLedger(repository.today.rewardBookings(step.occurrenceId));
        var actual = repository.today.stepBalance(step);
        assertEquals(ledger.stepVesselXp(step.id), actual.xp);
        assertEquals(ledger.stepVesselCombo(step.id), actual.combo);
        assertEquals(ledger.stepVesselPlan(step.id), actual.plannedXp);
        var original = ledger.activeStepOriginal(step.id);
        var selected = repository.today.activeStepOriginal(step);
        assertEquals(original == null ? null : original.id, selected == null ? null : selected.id);
    }

    @Test public void zeroClosureUsesCanonicalOpenSlotsIncludingLegacyFlagsAndGaps() {
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE occurrence_steps SET done=1 WHERE id=?", new Object[]{plain.id});
        db.execSQL("INSERT INTO repetition_results VALUES(?,0,0),(?,2,0)", new Object[]{sets.id, sets.id});
        assertEquals(List.of(sets.id, reps.id), repository.steps.stepOrder(occurrence.id).openStepIds());
        commands.steps.recordRepetitionResult(reps.id, 0);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        db.execSQL("UPDATE occurrence_steps SET done=0 WHERE id=?", new Object[]{reps.id});
        assertEquals(List.of(sets.id), repository.steps.stepOrder(occurrence.id).openStepIds());
        commands.steps.recordRepetitionResult(sets.id, 0);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertFalse(repository.steps.hasOpenSteps(occurrence.id));
        assertEquals(0, repository.today.xp());
    }

    @Test public void moveAndPlannedAdvanceReadOnlyPositionsOutsideTheChosenStep() {
        reads.clear();
        var moved = commands.moveTodayStep.execute(reps.id, plain.id);
        assertEquals(List.of(reps.id, plain.id, sets.id), moved.openStepIds);
        var advanced = commands.steps.advanceStepWithPlannedResult(sets.id);
        assertEquals(List.of(sets.id, reps.id, plain.id), advanced.openStepIds);
        var measured = List.copyOf(reads);
        assertEquals(2, measured.stream().filter(q -> q.getSql().contains("SELECT s.id, s.position")).count());
        assertEquals(1, measured.stream().filter(q -> q.getSql().contains("SELECT * FROM occurrence_steps")).count());
        assertEquals(1, measured.stream().filter(q -> q.getSql().contains("SELECT * FROM repetition_results")).count());
        assertEquals(advanced.openStepIds, repository.steps.occurrenceSteps(occurrence.id).stream()
                .map(step -> step.id).toList());
    }

    @Test public void advanceReturnsThePersistedPermutationAndKeepsSiblingEarningsOpen() {
        var result = commands.steps.advanceStepWithPlannedResult(sets.id);
        assertEquals(List.of(sets.id, plain.id, reps.id), result.openStepIds);
        assertEquals(repository.steps.stepOrder(occurrence.id).openStepIds(), result.openStepIds);
        commands.steps.finishStepForToday(sets.id);
        assertEquals(List.of(reps.id), commands.steps.advanceStepWithPlannedResult(plain.id).openStepIds);
        commands.steps.recordRepetitionResult(reps.id, 0);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(15, commands.occurrences.collectReadyOccurrence(occurrence.id).xp);
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.net.Uri;
import android.content.Intent;

import androidx.room.Room;
import androidx.sqlite.db.SimpleSQLiteQuery;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.RewardPosting;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.SettlePreviousPartialOccurrences;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.DashboardTexts;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.timer.AndroidTimerClock;
import de.thonktank.autosecretary.timer.AndroidTimerScheduler;
import de.thonktank.autosecretary.timer.RoomTimerSessionStore;
import de.thonktank.autosecretary.timer.TimerAlarmReceiver;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerNotificationPublisher;
import de.thonktank.autosecretary.timer.TimerSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import de.thonktank.autosecretary.agent.AgentConversationStore;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.agent.AssistantDay;
import de.thonktank.autosecretary.agent.BundledAssistant;
import de.thonktank.autosecretary.agent.RoomAssistantTaskLookup;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class XpComboRobolectricTest {
    private final LocalDate today = LocalDate.of(2026, 8, 18);
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private TodayUseCases commands;
    private ApplicationUseCaseComposition app;
    private MutableClock clock;
    private int id;
    private final List<Integer> decayReadBinds = new java.util.ArrayList<>();
    private final AtomicInteger comboWrites = new AtomicInteger();
    private final List<Integer> comboReadBinds = Collections.synchronizedList(new java.util.ArrayList<>());
    private final AtomicInteger occurrenceReads = new AtomicInteger();
    private final List<SimpleSQLiteQuery> obligationWrites = Collections.synchronizedList(new java.util.ArrayList<>());
    private final AtomicInteger ledgerReads = new AtomicInteger();
    private final List<SimpleSQLiteQuery> obligationReads = Collections.synchronizedList(new java.util.ArrayList<>());

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if ((sql.startsWith("SELECT") || sql.startsWith("WITH")) && sql.contains("combo_decay_events"))
                        decayReadBinds.add(args.size());
                    if (sql.startsWith("INSERT") && sql.contains("combo_progress"))
                        comboWrites.incrementAndGet();
                    if (sql.startsWith("SELECT") && sql.contains("FROM combo_progress"))
                        comboReadBinds.add(args.size());
                    if (sql.startsWith("SELECT") && sql.contains("FROM reward_bookings WHERE effectiveOccurrenceId"))
                        ledgerReads.incrementAndGet();
                    if ((sql.startsWith("SELECT") || sql.startsWith("WITH")) && sql.contains("FROM occurrences"))
                        occurrenceReads.incrementAndGet();
                    if (sql.startsWith("UPDATE") && sql.contains("combo_obligations"))
                        obligationWrites.add(new SimpleSQLiteQuery("EXPLAIN QUERY PLAN " + sql, args.toArray()));
                    if (sql.startsWith("SELECT") && sql.contains("FROM combo_obligations"))
                        obligationReads.add(new SimpleSQLiteQuery("EXPLAIN QUERY PLAN " + sql, args.toArray()));
                }, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        clock = new MutableClock(today);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
    }

    @After public void tearDown() { database.close(); }

    @Test public void movingThenDeferringKeepsBothScheduledSlotsBoundToTheRetainedExecution() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        commands.materializeDue.execute();
        var original = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(original.id).get(0);
        var entry = repository.catalog.scheduleEntries(task).get(0);
        new MoveScheduleEntry(repository.catalog, repository.today, repository.transactions)
                .execute(new ScheduleMoveRequest(ScheduleEntryId.of(entry.id), TaskSlot.MIDDAY, java.util.Optional.empty()));
        assertTrue(commands.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, original.id, ""));
        clock.date = today.plusDays(1);
        commands.materializeDue.execute();
        assertEquals(original.id, repository.today.openOccurrence(task, TaskSlot.MIDDAY).id);
        assertEquals(4, repository.today.openComboObligations().size());
        commands.occurrences.completeOccurrence(original.id);
        assertTrue(repository.today.openComboObligations().isEmpty());
        commands.occurrences.undoOccurrence(original.id);
        commands.steps.toggleStep(step.id);
        assertEquals(4, repository.today.openComboObligations().size());
        commands.occurrences.completeOccurrence(original.id);
        assertFalse(commands.applyComboDecay.execute(clock.date.plusDays(1)));
    }

    @Test public void repeatedPositiveResultsNeverSettleAnotherAccumulatedDate() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var step = repository.steps.occurrenceSteps(first.id).get(0);
        var owner = step.comboOwnerId;
        assertEquals(2, repository.openComboObligations(owner, first.slot).size());
        commands.steps.recordRepetitionResult(step.id, 5);
        commands.steps.correctRepetitionResult(step.id, 0, 4);
        commands.steps.recordRepetitionResult(step.id, 5);
        assertEquals(1, repository.resolvedComboObligations(owner, first.slot, first.id, clock.date).size());
        var remaining = new RoomRepositoryFixture(database).openComboObligations(owner, first.slot);
        assertEquals(1, remaining.size());
        assertEquals(clock.date, remaining.get(0).scheduledOn);
    }

    @Test public void carriedAccumulatedStepKeepsItsOwnDateAcrossRepeatedAttendance() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        commands.occurrences.endForToday(first.id, clock.date);
        clock.date = clock.date.plusDays(1);
        commands.materializeDue.execute();
        var carry = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotEquals(first.id, carry.id);
        assertEquals(first.scheduledOn, carry.scheduledOn);
        var step = repository.steps.occurrenceSteps(carry.id).get(0);
        commands.steps.recordRepetitionResult(step.id, 5);
        commands.steps.recordRepetitionResult(step.id, 5);
        var remaining = repository.openComboObligations(step.comboOwnerId, first.slot);
        assertEquals(2, remaining.size());
        assertTrue(remaining.stream().allMatch(row -> row.scheduledOn.isAfter(first.scheduledOn)));
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId,
                first.slot, first.id, clock.date).size());
    }

    @Test public void collapsedBacklogUsesOneTransitionPerActionIncludingUndo() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        clock.date = today.plusDays(999);
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertEquals(1000, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        obligationReads.clear();
        commands.steps.toggleStep(step.id);
        assertEquals(1, obligationWrites.size());
        assertTrue(obligationReads.isEmpty());
        assertEquals(1000, repository.resolvedComboObligations(step.comboOwnerId,
                occurrence.slot, occurrence.id, clock.date).size());
        obligationReads.clear();
        commands.steps.toggleStep(step.id);
        assertEquals(2, obligationWrites.size());
        assertTrue(obligationReads.isEmpty());
        assertEquals(1000, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
    }

    @Test public void longCarryChainResolvesAndReopensOnlyItsOriginalDate() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        commands.occurrences.endForToday(first.id, clock.date);
        clock.date = clock.date.plusDays(1);
        commands.materializeDue.execute();
        var carry = repository.today.openOccurrence(task, first.slot);
        var step = repository.steps.occurrenceSteps(carry.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:prior-1000' WHERE id=?", new Object[]{carry.id});
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<1000) "
                + "INSERT INTO occurrences(id,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,sourceKey) "
                + "SELECT 'prior-'||n,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,"
                + "'carry:'||CASE WHEN n=1 THEN id ELSE 'prior-'||(n-1) END FROM occurrences,seq WHERE id=?",
                new Object[]{first.id});
        obligationWrites.clear();
        occurrenceReads.set(0);
        commands.steps.recordRepetitionResult(step.id, 5);
        assertEquals(2, occurrenceReads.get());
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId, first.slot, first.id, clock.date).size());
        occurrenceReads.set(0);
        commands.steps.correctRepetitionResult(step.id, 0, 0);
        assertEquals(2, occurrenceReads.get());
        assertEquals(3, repository.openComboObligations(step.comboOwnerId, first.slot).size());
        assertEquals(2, obligationWrites.size());
        // A lookup by account alone would also visit every other open date of this step.
        for (var query : obligationWrites) {
            try (var plan = sql.query(query)) {
                assertTrue(plan.moveToFirst());
                assertTrue(plan.getString(3), plan.getString(3).contains("occurrenceId=?"));
            }
        }
    }

    @Test public void brokenCarryLinksNeverFallBackToAnotherExecution() {
        var task = accumulatedTraining();
        var original = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var other = app.catalog.create.execute(TaskDefinition.basic("Andere Aufgabe", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:missing' WHERE id=?", new Object[]{original.id});
        assertNull(repository.today.carrySource(original.id, task, original.scheduledOn));
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:'||id WHERE id=?", new Object[]{original.id});
        assertNull(repository.today.carrySource(original.id, task, original.scheduledOn));
        sql.execSQL("UPDATE occurrences SET sourceKey='CARRY:opaque' WHERE id=?", new Object[]{original.id});
        assertNull(repository.today.carrySource(original.id, other, original.scheduledOn));
        assertNull(repository.today.carrySource(original.id, task, clock.date));
        assertEquals(original.id, repository.today.carrySource(original.id, task, original.scheduledOn).id);
    }

    @Test public void failedAttendanceRollsBackStepAccountAndBookingTogetherAndCanRetry() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER reject_attendance BEFORE UPDATE ON combo_obligations "
                + "BEGIN SELECT RAISE(ABORT, 'reject attendance'); END");
        assertThrows(android.database.sqlite.SQLiteException.class, () -> commands.steps.toggleStep(step.id));
        sql.execSQL("DROP TRIGGER reject_attendance");
        assertFalse(repository.steps.findOccurrenceStep(step.id).done);
        assertNull(repository.today.combo(step.comboOwnerId));
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());
        assertEquals(1, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        commands.steps.toggleStep(step.id);
        assertEquals(1, repository.today.rewardBookings(occurrence.id).size());
        assertTrue(repository.openComboObligations(step.comboOwnerId, occurrence.slot).isEmpty());
    }

    private TaskId accumulatedTraining() {
        var step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "Sätze", 0, StepAmount.setsReps(2, 5), "");
        var task = app.catalog.create.execute(new TaskDefinition("Training", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", MissedOccurrenceMode.ACCUMULATE, List.of(step)));
        clock.date = today.plusDays(1);
        commands.materializeDue.execute();
        return task;
    }

    @Test public void rewardProjectionsRequireATransactionAndRollbackWithTheLedgerInsert() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Termin", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var original = commands.occurrences.completeOccurrence(occurrence.id).bookings.get(0);
        var combo = repository.today.combo(original.ownerId);
        int xp = repository.today.xp();
        var duplicate = new RewardPosting(original, combo.change(2, today).progress, repository.today::xp);
        assertThrows(IllegalStateException.class, () -> repository.today.postReward(duplicate));
        assertThrows(IllegalStateException.class, () -> repository.today.recordDecay(original.ownerId, today, null));
        assertThrows(android.database.sqlite.SQLiteConstraintException.class, () ->
                database.runInTransaction(() -> repository.today.postReward(duplicate)));
        assertEquals(xp, repository.today.xp());
        assertEquals(combo.points, repository.today.combo(original.ownerId).points);
        assertEquals(1, repository.today.rewardBookings(occurrence.id).size());
        assertNull(repository.today.comboDecayEvent(original.ownerId, today));
    }

    @Test public void overflowRollsBackTheEntireCompletionAndRetryCreditsOnlyOnce() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        database.today().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(Integer.MAX_VALUE - 9));

        assertThrows(ArithmeticException.class, () -> commands.occurrences.completeOccurrence(occurrence.id));
        var after = new RoomRepositoryFixture(database);
        assertEquals(Integer.MAX_VALUE - 9, after.today.xp());
        assertEquals(OccurrenceState.OPEN, after.today.findOccurrence(occurrence.id).state);
        assertFalse(after.steps.findOccurrenceStep(step.id).done);
        assertTrue(after.today.rewardBookings(occurrence.id).isEmpty());
        assertNull(after.today.combo(step.comboOwnerId));
        assertNull(after.today.combo(ComboProgress.taskOwner(task)));
        assertEquals(2, after.today.openComboObligations().size());

        database.today().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(Integer.MAX_VALUE - 10));
        assertEquals(10, commands.occurrences.completeOccurrence(occurrence.id).xp);
        assertTrue(commands.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
        assertEquals(Integer.MAX_VALUE, after.today.xp());
        assertEquals(-10, commands.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(Integer.MAX_VALUE - 10, after.today.xp());
    }

    @Test public void firstEarningWritesOnlyTheFinalComboForEachBooking() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        comboWrites.set(0);
        var receipt = commands.occurrences.completeOccurrence(occurrence.id);
        assertEquals(2, receipt.bookings.size());
        assertEquals(2, comboWrites.get());
        assertEquals(10, repository.today.xp());
        for (var booking : receipt.bookings)
            assertEquals(booking.comboPointDelta, repository.today.combo(booking.ownerId).points);
    }

    @Test public void bulkCompletionHarvestsFromOneLedgerAndItsOwnPostings() {
        var definitions = new java.util.ArrayList<TaskStepDefinition>();
        for (int i = 0; i < 40; i++) {
            var amount = i % 2 == 0 ? StepAmount.none() : StepAmount.setsReps(2, 5);
            definitions.add(de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                    null, i, "Schritt " + i, 0, amount, ""));
        }
        var task = new TaskDefinition("Routine", 10, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", definitions);
        var taskId = app.catalog.create.execute(task);
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(taskId);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        commands.steps.toggleStep(steps.get(0).id);
        commands.steps.toggleStep(steps.get(0).id);
        commands.steps.recordRepetitionResult(steps.get(1).id, 3);

        ledgerReads.set(0);
        var receipt = commands.occurrences.completeOccurrence(occurrence.id);
        assertEquals(1, ledgerReads.get());
        assertEquals(41, receipt.bookings.size());
        assertEquals(398, receipt.xp);
        assertEquals(1, receipt.bookings.stream().map(row -> row.transactionId).distinct().count());
        assertEquals(8, vesselXp(occurrence.id, steps.get(1).id));
        assertEquals(10, vesselXp(occurrence.id, steps.get(0).id));
        assertTrue(commands.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
    }

    @Test public void stepAndRoutineUseTheirOwnFactorsAndTodayUndoIsExact() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Collections.singletonList("Schritt")));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        repository.today.putCombo(new ComboProgress(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 6, today));
        repository.today.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 3, today));

        RewardReceipt stepReceipt = commands.steps.toggleStep(step.id);
        assertEquals(2, stepReceipt.comboPointDelta);
        assertFalse(stepReceipt.transactionId.isEmpty());
        assertEquals(1, stepReceipt.bookings.size());
        assertEquals(RewardBooking.Target.VESSEL, stepReceipt.bookings.get(0).target);
        assertEquals(25, repository.today.rewardBookings(occurrence.id).stream()
                .filter(value -> step.id.equals(value.occurrenceStepId))
                .mapToInt(value -> value.xpDelta).sum());
        RewardReceipt harvest = commands.occurrences.harvestOccurrence(occurrence.id);
        assertEquals(2, harvest.comboPointDelta);
        assertEquals(50, harvest.xp);
        assertEquals(50, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).nextDueOn);

        RewardReceipt undo = commands.occurrences.undoOccurrence(occurrence.id);
        assertEquals(-2, undo.comboPointDelta);
        assertEquals(-50, undo.xp);
        assertEquals(RewardBooking.Kind.REVERSAL, undo.bookings.get(0).kind);
        assertEquals(harvest.bookings.get(0).id, undo.bookings.get(0).reversesBookingId);
        assertEquals(0, repository.today.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).nextDueOn);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        int afterOccurrenceUndo = repository.today.rewardBookings(occurrence.id).size();
        assertEquals(0, commands.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(afterOccurrenceUndo, repository.today.rewardBookings(occurrence.id).size());
        RewardReceipt stepUndo = commands.steps.toggleStep(step.id);
        assertEquals(-2, stepUndo.comboPointDelta);
        assertEquals(-25, stepUndo.xp);
        assertEquals(false, repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(6, repository.today.combo(step.comboOwnerId).points);
        assertEquals(3, repository.today.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
        assertThrows(RuntimeException.class, () -> repository.insertBookingRow(
                stepReceipt.bookings.get(0).reverse("duplicate-reversal", "duplicate-transaction",
                        today)));

        RewardReceipt recompleted = commands.steps.toggleStep(step.id);
        assertEquals(25, recompleted.xp);
        assertNotEquals(stepReceipt.transactionId, recompleted.transactionId);
        assertEquals(25, new RoomRepositoryFixture(database).today.rewardBookings(occurrence.id).stream()
                .filter(value -> value.target == RewardBooking.Target.VESSEL)
                .mapToInt(value -> value.xpDelta).sum());
        assertEquals(25, repository.dashboard()
                .execute(today).tasks.get(0).earnedXp(step.id));
    }

    @Test public void signedLedgerBalanceMatchesProjectionHarvestAndUndo() {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "signed-ledger-reopen";
        database.close();
        context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
        app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Arrays.asList("Altbestand", "Neu")));
        commands.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        var first = steps.get(0);
        var second = steps.get(1);
        assertEquals(10, commands.steps.toggleStep(first.id).xp);
        assertEquals(10, commands.steps.toggleStep(second.id).xp);
        // Model the supported legacy case with a missing original, not a new user action.
        repository.insertBookingRow(new RewardBooking("legacy-counter", "legacy-tx",
                occurrence.id, first.id, first.comboOwnerId, RewardBooking.Kind.REVERSAL,
                RewardBooking.Target.VESSEL, -12, 0, today, "missing-legacy-original"));
        var evidence = repository.today.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).collect(java.util.stream.Collectors.toSet());
        assertEquals(-2, repository.today.rewardBookings(occurrence.id).stream()
                .filter(booking -> first.id.equals(booking.occurrenceStepId))
                .mapToInt(booking -> booking.xpDelta).sum());
        assertEquals(10, repository.today.rewardBookings(occurrence.id).stream()
                .filter(booking -> second.id.equals(booking.occurrenceStepId))
                .mapToInt(booking -> booking.xpDelta).sum());

        var mapper = DashboardTexts.projection((key, args) -> "Test");
        var before = mapper.mapOverview(repository.dashboard().execute(today), today)
                .openTasks.stream().filter(row -> occurrence.id.equals(row.row.itemId))
                .findFirst().orElseThrow();
        assertEquals(8, commands.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(8, repository.today.xp());
        assertEquals(-8, commands.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(0, repository.today.xp());
        database.close();
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
        var reloaded = mapper.mapOverview(repository.dashboard().execute(today), today).openTasks.stream()
                .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
        assertEquals(8, commands.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(0, commands.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(8, repository.today.xp());
        assertTrue(repository.today.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).collect(java.util.stream.Collectors.toSet()).containsAll(evidence));
        assertEquals("visible water level retains nonnegative step display", 10, before.detail.vessel.earnedXp);
        assertEquals(10, reloaded.detail.vessel.earnedXp);
        assertEquals("focus and timeline must use the signed overall balance before and after undo",
                List.of(8, 8, 8, 8), List.of(before.detail.reward.baseXp, before.row.reward.baseXp,
                        reloaded.detail.reward.baseXp, reloaded.row.reward.baseXp));
    }

    @Test public void restCompletionOnlyFillsBeforeSeparateHarvest() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Arrays.asList("Eins", "Zwei")));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt fill = commands.occurrences.completeRemainingSteps(occurrence.id);

        assertEquals(20, fill.xp);
        assertEquals(0, repository.today.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        for (OccurrenceStep step : repository.steps.occurrenceSteps(occurrence.id)) assertTrue(step.done);

        commands.occurrences.harvestOccurrence(occurrence.id);
        assertEquals(20, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
    }

    @Test public void widgetStyleCompletionFillsAndHarvestsAtomically() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Arrays.asList("Eins", "Zwei")));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt receipt = commands.occurrences.completeOccurrence(occurrence.id);

        assertEquals(20, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(3, receipt.bookings.size());
        assertEquals(1, receipt.bookings.stream().map(value -> value.transactionId).distinct().count());
        assertEquals(receipt.transactionId, receipt.bookings.get(0).transactionId);
    }

    @Test public void lateCompletionKeepsXpPolicyAndEarnsTheSameComboGain() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        clock.date = today.minusDays(6);
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Verspätet", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        clock.date = today;
        repository.today.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 5, clock.date));

        RewardReceipt receipt = commands.occurrences.completeOccurrence(occurrence.id);

        assertEquals(60, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(7, repository.today.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
    }

    @Test public void lateRoutineStepEarnsTheSameComboGain() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        clock.date = today.minusDays(1);
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Collections.singletonList("Schritt")));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        clock.date = today;

        RewardReceipt receipt = commands.steps.toggleStep(step.id);

        assertEquals(10, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(2, repository.today.combo(step.comboOwnerId).points);
    }

    @Test public void onTimeSingleTaskUsesOneFactorAndConfiguredDefaultGain() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Heute", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt receipt = commands.occurrences.completeOccurrence(occurrence.id);

        assertEquals(10, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(2, repository.today.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
    }

    @Test public void repetitionXpTracksActualRatioAndCorrectionsAgainstFrozenPlan() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertQuantitativeBookings(occurrence, step);
    }

    @Test public void decayBatchesOverdueOwnersAndReadsOnlyAccountsWithMissingDays() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        commands.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        database.runInTransaction(() -> {
            var obligations = new java.util.ArrayList<ComboObligation>();
            for (int i = 0; i < 1200; i++) {
                String owner = ComboProgress.stepOwner("step-" + i);
                obligations.add(ComboObligation.open(owner, task, ComboProgress.Kind.STEP,
                        TaskSlot.MORNING, today, occurrence.id));
                if (i % 3 == 0) repository.today.recordDecay(owner, today.plusDays(1), null);
                if (i % 3 != 2) repository.today.putCombo(
                        new ComboProgress(owner, task, ComboProgress.Kind.STEP, 3, today));
            }
            repository.today.insertComboObligations(obligations);
        });
        clock.date = today.plusDays(1);
        decayReadBinds.clear();
        comboReadBinds.clear();
        comboWrites.set(0);
        assertTrue(commands.applyComboDecay.execute());
        assertEquals(List.of(999, 999, 999, 606), decayReadBinds);
        assertEquals(List.of(801), comboReadBinds);
        assertEquals(400, comboWrites.get());
        assertEquals(400, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(3, repository.today.combo("step:step-0").points);
        assertEquals(2, repository.today.combo("step:step-1").points);
        assertNull(repository.today.combo("step:step-2"));
        assertNotNull(repository.today.comboDecayEvent("step:step-1199", clock.date));

        decayReadBinds.clear();
        comboReadBinds.clear();
        comboWrites.set(0);
        assertFalse(commands.applyComboDecay.execute());
        assertEquals(0, comboReadBinds.size());
        assertEquals(0, comboWrites.get());
        assertEquals(List.of(999, 999, 999, 606), decayReadBinds);
    }

    @Test public void sparseDecayKeepsSlotsNeutralDaysAndZeroPointReceiptsAcrossPolicyChanges() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Intervall", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        commands.materializeDue.execute();
        String owner = ComboProgress.taskOwner(task);
        var occurrence = repository.today.openOccurrence(task);
        repository.today.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 5, today));
        var obligations = new java.util.ArrayList<ComboObligation>();
        for (int day : List.of(0, 3, 4, 7, 10)) {
            for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.EVENING))
                obligations.add(ComboObligation.open(owner, task, ComboProgress.Kind.TASK,
                        slot, today.plusDays(day), occurrence.id));
        }
        repository.today.insertComboObligations(obligations);
        clock.date = today.plusDays(7);
        var missed = new ApplyComboDecay(repository.today, repository.transactions, clock,
                () -> new ComboPolicy(2, 0, ComboDecayTrigger.MISSED_OCCURRENCE));
        comboReadBinds.clear();
        comboWrites.set(0);
        assertTrue(missed.execute());
        assertEquals(0, comboReadBinds.size());
        assertEquals(0, comboWrites.get());
        assertEquals(List.of(6), decayReadBinds); // day 1 and days 4–5
        var next = new ApplyComboDecay(repository.today, repository.transactions, clock,
                () -> new ComboPolicy(2, 1, ComboDecayTrigger.NEXT_SCHEDULED_OCCURRENCE));
        assertTrue(next.execute());
        assertFalse(next.execute());
        assertEquals(1, comboWrites.get());
        assertEquals(3, repository.today.combo(owner).points);
        assertEquals(List.of(today.plusDays(3), today.plusDays(7)),
                repository.today.rewardBookings(occurrence.id).stream().map(row -> row.bookedOn).toList());
        for (int day = 0; day <= 11; day++)
            assertEquals("day " + day, List.of(1, 3, 4, 5, 7).contains(day),
                    repository.today.comboDecayEvent(owner, today.plusDays(day)) != null);
    }

    @Test public void decayChecksALongPeriodOnceAndFillsOnlyMissingDays() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        commands.materializeDue.execute();
        String owner = ComboProgress.taskOwner(task);
        var occurrence = repository.today.openOccurrence(task);
        repository.today.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 1, today));
        var sql = database.getOpenHelper().getWritableDatabase();
        // Days 2 and 999 are settled for another owner only. Zero-point events also count.
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<1001) "
                + "INSERT INTO combo_decay_events(ownerId,eventOn) "
                + "SELECT CASE WHEN n IN (2,999) THEN 'other' ELSE ? END, date(?, '+'||n||' days') FROM seq",
                new Object[]{owner, today.toString()});
        clock.date = today.plusDays(1001);

        decayReadBinds.clear();
        comboReadBinds.clear();
        assertTrue(commands.applyComboDecay.execute());
        assertEquals(List.of(3), decayReadBinds);
        assertEquals(1, comboReadBinds.size());
        var progress = repository.today.combo(owner);
        assertEquals(0, progress.points);
        assertEquals(today.plusDays(999), progress.settledThroughOn);
        var bookings = repository.today.rewardBookings(occurrence.id);
        assertEquals(1, bookings.size());
        assertEquals(today.plusDays(2), bookings.get(0).bookedOn);
        assertEquals(-1, bookings.get(0).comboPointDelta);
        assertEquals(bookings.get(0).id, repository.today.comboDecayEvent(owner, today.plusDays(2)).bookingId);
        assertNull(repository.today.comboDecayEvent(owner, today.plusDays(999)).bookingId);

        decayReadBinds.clear();
        comboReadBinds.clear();
        assertFalse(commands.applyComboDecay.execute());
        assertEquals(List.of(3), decayReadBinds);
        assertEquals(0, comboReadBinds.size());
    }

    @Test public void failedComboWriteRollsBackAllDecayEventsAndBookingsBeforeRetry() {
        var task = app.catalog.create.execute(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        commands.materializeDue.execute();
        String owner = ComboProgress.taskOwner(task);
        var occurrence = repository.today.openOccurrence(task);
        repository.today.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 3, today));
        clock.date = today.plusDays(2);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER reject_decay BEFORE INSERT ON combo_progress "
                + "BEGIN SELECT RAISE(ABORT, 'reject decay'); END");
        assertThrows(android.database.sqlite.SQLiteException.class, () -> commands.applyComboDecay.execute());
        sql.execSQL("DROP TRIGGER reject_decay");

        assertEquals(3, repository.today.combo(owner).points);
        assertNull(repository.today.comboDecayEvent(owner, today.plusDays(1)));
        assertNull(repository.today.comboDecayEvent(owner, today.plusDays(2)));
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());

        assertTrue(commands.applyComboDecay.execute());
        assertEquals(1, repository.today.combo(owner).points);
        assertEquals(2, repository.today.rewardBookings(occurrence.id).size());
        assertFalse(commands.applyComboDecay.execute());
    }

    @Test public void oldResolvedObligationsDoNotEnterCompletionCorrectionUndoOrDecay() {
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<25000) "
                + "INSERT INTO combo_obligations(id,ownerId,taskId,kind,slot,scheduledOn,occurrenceId,state,resolvedOn) "
                + "SELECT 'history-'||n,?,?,'STEP','MORNING','2025-01-01',?,'RESOLVED','2025-01-01' FROM seq",
                new Object[]{step.comboOwnerId, occurrence.taskId.value, occurrence.id});
        assertEquals(1, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        assertQuantitativeBookings(occurrence, step);
        clock.date = today.plusDays(1);
        assertTrue(commands.applyComboDecay.execute());
        assertFalse(commands.applyComboDecay.execute());
        assertFalse(obligationReads.isEmpty());
        assertFalse(obligationWrites.isEmpty());
        var plans = new java.util.ArrayList<>(obligationReads);
        plans.addAll(obligationWrites);
        for (var query : plans) {
            try (var plan = sql.query(query)) {
                assertTrue(plan.moveToFirst());
                assertTrue(plan.getString(3), plan.getString(3).contains("SEARCH"));
            }
        }
        try (var rows = sql.query("SELECT count(*) FROM combo_obligations WHERE resolvedOn='2025-01-01'")) {
            assertTrue(rows.moveToFirst());
            assertEquals(25000, rows.getInt(0));
        }
    }

    private void assertQuantitativeBookings(Occurrence occurrence, OccurrenceStep step) {

        assertEquals(5, commands.steps.recordRepetitionResult(step.id, 5).xp);
        assertEquals(2, repository.today.combo(step.comboOwnerId).points);
        assertEquals(10, repository.today.rewardBookings(occurrence.id).get(0).plannedXp.intValue());

        assertEquals(10, commands.steps.correctRepetitionResult(step.id, 0, 15).xp);
        assertEquals(15, vesselXp(occurrence.id, step.id));
        assertTrue(repository.today.rewardBookings(occurrence.id).stream()
                .anyMatch(value -> value.kind == RewardBooking.Kind.STEP_ADJUSTMENT));

        assertEquals(-15, commands.steps.correctRepetitionResult(step.id, 0, 0).xp);
        assertEquals(0, vesselXp(occurrence.id, step.id));
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
    }

    @Test public void setXpUsesSumOfActualsAndMayExceedFullPlan() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        assertEquals(2, commands.steps.recordRepetitionResult(step.id, 5).xp);
        assertEquals(3, commands.steps.recordRepetitionResult(step.id, 10).xp);
        assertEquals(7, commands.steps.recordRepetitionResult(step.id, 20).xp);
        assertEquals(12, vesselXp(occurrence.id, step.id));
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        de.thonktank.autosecretary.presentation.today.FocusTaskUiModel focus =
                de.thonktank.autosecretary.presentation.DashboardTexts.projection(
                        new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(
                                ApplicationProvider.getApplicationContext()))
                        .map(repository.dashboard()
                                .execute(today), today).focus;
        assertEquals(12, focus.reward.resultXp);
        assertEquals(12, focus.vessel.earnedXp);
        assertEquals(10, focus.vessel.plannedXp);
    }

    @Test public void correctionKeepsTheComboPolicyOfTheFirstPositiveBooking() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        // Two sets with the same total plan keep the occurrence open after a zero correction.
        createQuantitativeTask(ids, StepAmount.setsReps(2, 5));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        ComboPolicy[] selected = {new ComboPolicy(0, 1,
                ComboDecayTrigger.DAILY_OVERDUE)};
        ComboPolicySource source = () -> selected[0];
        var execution = repository.execution(clock, source);

        assertEquals(5, execution.steps.recordRepetitionResult(step.id, 5).xp);
        selected[0] = new ComboPolicy(4, 1, ComboDecayTrigger.DAILY_OVERDUE);
        assertEquals(1, execution.steps.correctRepetitionResult(step.id, 0, 6).xp);
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
        assertEquals(6, vesselXp(occurrence.id, step.id));

        assertEquals(-6, execution.steps.correctRepetitionResult(step.id, 0, 0).xp);
        assertEquals(0, vesselXp(occurrence.id, step.id));
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);

        // Controlled fixture change: a fresh reward would now have a different full XP plan.
        var changedCombo = new ComboProgress(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 3, clock.date);
        repository.today.putCombo(changedCombo);
        assertEquals(20, de.thonktank.autosecretary.domain.model.RewardPolicy.stepXp(changedCombo));
        var resumed = execution.steps.correctRepetitionResult(step.id, 0, 5);
        assertEquals(5, resumed.xp);
        assertEquals(5, vesselXp(occurrence.id, step.id));
        assertEquals(3, repository.today.combo(step.comboOwnerId).points);
        assertEquals(1, resumed.rewardReceipt.bookings.size());
        assertEquals(RewardBooking.Kind.STEP_ADJUSTMENT, resumed.rewardReceipt.bookings.get(0).kind);
        assertEquals(Integer.valueOf(10), resumed.rewardReceipt.bookings.get(0).plannedXp);
    }

    @Test public void explicitZeroCompletesWithoutXpButResolvesTheScheduledObligation() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        assertEquals(0, commands.steps.recordRepetitionResult(step.id, 0).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(OccurrenceState.COMPLETED,
                repository.today.findOccurrence(occurrence.id).state);
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId,
                occurrence.slot, occurrence.id, today).size());
        assertEquals(1, repository.resolvedComboObligations(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.slot, occurrence.id, today).size());

        OccurrenceStep restored = new RoomRepositoryFixture(database).steps.findOccurrenceStep(step.id);
        assertTrue(restored.done);
        assertEquals(Collections.singletonList(0), restored.repetitionProgress.repetitions());
        assertEquals(0, commands.steps.recordRepetitionResult(step.id, 1).xp);
        assertEquals(0, commands.steps.toggleStep(step.id).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());
    }

    @Test public void finishForTodayPreservesPartialActualsAndRestFillsOnlyMissingSlots() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        commands.steps.recordRepetitionResult(step.id, 5);

        commands.steps.finishStepForToday(step.id);
        OccurrenceStep early = repository.steps.findOccurrenceStep(step.id);
        assertTrue(early.done);
        assertEquals(Collections.singletonList(5),
                early.repetitionProgress.repetitions());

        commands.steps.correctRepetitionResult(step.id, 0, 6);
        assertEquals(2, vesselXp(occurrence.id, step.id));

        // A fresh occurrence proves that "Rest erledigen" retains real input and fills the rest.
        commands.occurrences.harvestOccurrence(occurrence.id);
        clock.date = today.plusDays(1);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence next = repository.today.openOccurrences().stream()
                .filter(value -> value.scheduledOn.equals(clock.date)).findFirst().get();
        OccurrenceStep nextStep = repository.steps.occurrenceSteps(next.id).get(0);
        commands.steps.recordRepetitionResult(nextStep.id, 5);
        commands.occurrences.completeRemainingSteps(next.id);
        assertEquals(Arrays.asList(5, 10, 10), repository.steps.findOccurrenceStep(nextStep.id)
                .repetitionProgress.repetitions());
        assertEquals(13, vesselXp(next.id, nextStep.id));
    }

    @Test public void nextDayAutoHarvestsPositivePartialWorkExactlyOnce() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        clock.date = today.minusDays(1);
        createQuantitativeTask(ids, StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        commands.steps.recordRepetitionResult(step.id, 5);
        assertEquals(0, repository.today.xp());

        clock.date = today;
        SettlePreviousPartialOccurrences settle = commands.settlePreviousPartialOccurrences;
        assertTrue(settle.execute());
        assertEquals(2, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(Collections.singletonList(5), repository.steps.findOccurrenceStep(step.id)
                .repetitionProgress.repetitions());
        assertFalse(settle.execute());
        assertEquals(2, repository.today.xp());
    }

    @Test public void midnightAtMaterializationEntryPreservesPositivePartialHarvest() {
        RolloverSnapshot reference = exerciseRollover(false, false);
        assertHarvestedReference(reference);
        resetRolloverFixture();
        RolloverSnapshot actual = exerciseRollover(true, false);
        assertEquals("HEAD harvest XP", reference.harvestXp(), actual.harvestXp());
        assertEquals("HEAD harvest count", reference.harvestCount(), actual.harvestCount());
        assertEquals(reference, actual);
    }

    @Test public void coldWidgetActionPreservesUnrelatedPositivePartialHarvest() {
        RolloverSnapshot reference = exerciseRollover(false, true);
        assertHarvestedReference(reference);
        resetRolloverFixture();
        RolloverSnapshot actual = exerciseRollover(true, true);
        assertEquals("HEAD harvest XP", reference.harvestXp(), actual.harvestXp());
        assertEquals("HEAD harvest count", reference.harvestCount(), actual.harvestCount());
        assertEquals(reference, actual);
    }

    @Test public void concurrentCurrentDayConsumersAcrossMidnightPreserveHarvestAndQueue() throws Exception {
        RolloverSnapshot reference = exerciseRollover(false, true);
        assertHarvestedReference(reference);
        resetRolloverFixture();

        Context context = ApplicationProvider.getApplicationContext();
        ShadowAlarmManager alarms = Shadow.extract(context.getSystemService(AlarmManager.class));
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        TimerManager timers = new TimerManager(new RoomTimerSessionStore(database),
                new AndroidTimerScheduler(context), new TimerNotificationPublisher(context),
                new AndroidTimerClock(context), Runnable::run, new AndroidAppLogger());
        app = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "id-" + ++id, ComboPolicySource.defaults(), timers, () -> 3600);
        commands = app.today;
        clock.date = today.minusDays(1);
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        commands.steps.recordRepetitionResult(step.id, 5);
        assertTrue(vesselXp(source.id, step.id) > 0);
        TimerSession previousTimer = timers.snapshot().forStep(step.id);
        assertNotNull(previousTimer);
        PendingIntent previousAlarm = timerAlarm(context, previousTimer);
        assertTrue(hasAlarm(alarms, previousAlarm));
        assertNotNull(database.timers().find(previousTimer.id));
        TaskId other = app.catalog.create.execute(TaskDefinition.basic("Widget-Ziel",
                TaskSlot.EVENING, Recurrence.ONCE, 1, 0, List.of()));
        commands.materializeDue.execute();
        String widgetId = repository.today.openOccurrence(other, TaskSlot.EVENING).id;

        CountDownLatch todayWaiting = new CountDownLatch(1);
        CountDownLatch widgetWaiting = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger materializationEntries = new AtomicInteger();
        AtomicInteger wakeups = new AtomicInteger();
        // Hold the first two callers before acquiring the shared Room writer.
        // Chat can finish the same preparation while both earlier callers are still pending.
        TransactionRunner boundary = new TransactionRunner() {
            @Override public <T> T inTransaction(Transaction<T> operation) {
                int entry = materializationEntries.incrementAndGet();
                if (entry <= 2) {
                    (entry == 1 ? todayWaiting : widgetWaiting).countDown();
                    awaitRolloverBarrier(release);
                }
                return app.transactions.inTransaction(operation);
            }
            @Override public void trackExecution(Owner owner, String ownerId) {
                app.transactions.trackExecution(owner, ownerId);
            }
        };
        var materialization = new MaterializeDueOccurrences(repository.catalog,
                new de.thonktank.autosecretary.data.local.RoomStepRepository(database, app.transactions),
                repository.today, repository.placements, repository.flows, boundary,
                clock, () -> "id-" + ++id);
        var preparation = new CurrentDayPreparation(clock, commands.loadDashboard, materialization,
                commands.settlePreviousPartialOccurrences, commands.applyComboDecay,
                app.flows.activateReadyFlows, () -> {
                    assertNull(database.timers().find(previousTimer.id));
                    assertFalse(hasAlarm(alarms, previousAlarm));
                    wakeups.incrementAndGet();
                });
        var presenter = new DashboardPresenter(clock, commands.loadDashboard,
                DashboardTexts.projection(new AndroidUiTextProvider(context)), preparation);
        var assistant = new BundledAssistant(context,
                new RoomAssistantTaskLookup(database.catalog(), app.catalog.loadAgentTaskCatalog));
        var workers = Executors.newFixedThreadPool(3);
        try {
            var todayRead = workers.submit(presenter::prepareDate);
            awaitRolloverBarrier(todayWaiting);
            clock.date = today;
            var widget = workers.submit(() -> new TaskActionHandler(commands, preparation::prepare)
                    .handle(new Intent(TaskActionReceiver.COMPLETE)
                            .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, widgetId)));
            awaitRolloverBarrier(widgetWaiting);
            var chat = workers.submit(() -> assistant.turn(List.of(new AgentConversationStore.Message(
                    "question", 1, "user", "Was steht heute noch an?", 0)), () -> {
                var snapshot = preparation.readCurrent();
                assertEquals(today, snapshot.date());
                return AssistantDay.from(snapshot.dashboard(), snapshot.date(), null);
            }));
            String reply = new AgentJsonCodec().response(chat.get(10, TimeUnit.SECONDS)).message;
            assertFalse(todayRead.isDone());
            assertFalse(widget.isDone());
            release.countDown();
            assertEquals(today, todayRead.get(10, TimeUnit.SECONDS));
            widget.get(10, TimeUnit.SECONDS);
            assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(widgetId).state);
            assertEquals(reference, rolloverSnapshot(source, step));
            assertEquals(3, wakeups.get());
            assertNull(timers.snapshot().forStep(step.id));

            String currentStep = repository.steps.occurrenceSteps(
                    repository.today.openOccurrence(source.taskId).id).get(0).id;
            assertNotEquals(step.id, currentStep);
            timers.start(currentStep, "Neue Satzpause", TimerSession.Kind.REST, 3600);
            TimerSession currentTimer = timers.snapshot().forStep(currentStep);
            assertNotNull(currentTimer);
            PendingIntent currentAlarm = timerAlarm(context, currentTimer);
            assertTrue(hasAlarm(alarms, currentAlarm));

            var queue = AssistantDay.from(commands.loadDashboard.execute(today), today, null);
            assertFalse(queue.items.isEmpty());
            StringBuilder expected = new StringBuilder("Heute ist noch offen:");
            for (var item : queue.items) {
                expected.append("\n• ").append(item.title);
                if (!item.openSteps.isEmpty()) expected.append(" · ").append(String.join(", ", item.openSteps));
            }
            assertEquals(expected.toString(), reply);
            List<String> bookings = allBookingIds();
            assertEquals(today, preparation.prepareDate());
            assertEquals(4, wakeups.get());
            assertNotNull(database.timers().find(currentTimer.id));
            assertTrue(hasAlarm(alarms, currentAlarm));
            timers.reset(currentTimer.id);
            assertFalse(hasAlarm(alarms, currentAlarm));
            assertEquals(bookings, allBookingIds());
            assertEquals(reference, rolloverSnapshot(source, step));
        } finally {
            release.countDown();
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        }
    }

    @Test public void widgetProgressAtRolloverWriterEntryMatchesWidgetFirst() throws Exception {
        BinarySource first = binaryRolloverSource();
        CurrentDayPreparation firstPreparation = app.currentDay(() -> { });
        new TaskActionHandler(commands, firstPreparation::prepare).handle(toggle(first));
        BinaryOutcome expected = binaryOutcome(first);
        assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS, expected.state());
        assertTrue(expected.done());
        assertFalse(expected.secondDone());
        assertTrue(expected.vessel() > 0);
        assertTrue(expected.head() > 0);
        assertEquals(expected.head(), expected.total());

        resetRolloverFixture();
        BinarySource racing = binaryRolloverSource();
        CountDownLatch preparing = new CountDownLatch(1);
        CountDownLatch enterWriter = new CountDownLatch(1);
        CountDownLatch booked = new CountDownLatch(1);
        CountDownLatch refreshWidget = new CountDownLatch(1);
        AtomicInteger entries = new AtomicInteger();
        TransactionRunner boundary = new TransactionRunner() {
            @Override public <T> T inTransaction(Transaction<T> operation) {
                if (entries.incrementAndGet() == 1) {
                    preparing.countDown();
                    awaitRolloverBarrier(enterWriter);
                }
                return app.transactions.inTransaction(operation);
            }
            @Override public void trackExecution(Owner owner, String ownerId) {
                app.transactions.trackExecution(owner, ownerId);
            }
        };
        var materialization = new MaterializeDueOccurrences(repository.catalog,
                new de.thonktank.autosecretary.data.local.RoomStepRepository(database, app.transactions),
                repository.today, repository.placements, repository.flows, boundary,
                clock, () -> "id-" + ++id);
        var preparation = new CurrentDayPreparation(clock, commands.loadDashboard, materialization,
                commands.settlePreviousPartialOccurrences, commands.applyComboDecay,
                app.flows.activateReadyFlows, () -> { });
        var workers = Executors.newFixedThreadPool(2);
        try {
            var todayRead = workers.submit(preparation::prepareDate);
            awaitRolloverBarrier(preparing);
            var widget = workers.submit(() -> new TaskActionHandler(commands, () -> {
                booked.countDown();
                awaitRolloverBarrier(refreshWidget);
                preparation.prepare();
            }).handle(toggle(racing)));
            awaitRolloverBarrier(booked);
            assertTrue(repository.steps.findOccurrenceStep(racing.stepId()).done);
            assertEquals(0, repository.today.xp());
            enterWriter.countDown();
            assertEquals(today, todayRead.get(10, TimeUnit.SECONDS));
            // The first preparation, not the later widget refresh, must harvest the accepted work.
            assertEquals(expected, binaryOutcome(racing));
            List<String> bookings = allBookingIds();
            refreshWidget.countDown();
            widget.get(10, TimeUnit.SECONDS);
            preparation.prepare();
            assertEquals(expected, binaryOutcome(racing));
            assertEquals(bookings, allBookingIds());
        } finally {
            enterWriter.countDown();
            refreshWidget.countDown();
            workers.shutdownNow();
            assertTrue(workers.awaitTermination(10, TimeUnit.SECONDS));
        }

        resetRolloverFixture();
        BinarySource stale = binaryRolloverSource();
        CurrentDayPreparation todayFirst = app.currentDay(() -> { });
        todayFirst.prepare();
        BinaryOutcome closed = binaryOutcome(stale);
        assertEquals(OccurrenceState.MISSED, closed.state());
        assertFalse(closed.done());
        assertFalse(closed.secondDone());
        assertEquals(0, closed.vessel());
        assertEquals(0, closed.head());
        List<String> bookings = allBookingIds();
        new TaskActionHandler(commands, todayFirst::prepare).handle(toggle(stale));
        assertEquals(closed, binaryOutcome(stale));
        assertEquals(bookings, allBookingIds());
    }

    private BinarySource binaryRolloverSource() {
        clock.date = today.minusDays(1);
        TaskId task = app.catalog.create.execute(TaskDefinition.basic("Binär",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Erster", "Zweiter")));
        commands.materializeDue.execute();
        Occurrence source = repository.today.openOccurrence(task);
        List<OccurrenceStep> originalSteps = repository.steps.occurrenceSteps(source.id);
        clock.date = today;
        return new BinarySource(source, originalSteps.get(0).id, originalSteps.get(1).id);
    }

    private Intent toggle(BinarySource source) {
        return new Intent(TaskActionReceiver.TOGGLE_STEP)
                .putExtra(TaskActionReceiver.EXTRA_STEP_ID, source.stepId());
    }

    private BinaryOutcome binaryOutcome(BinarySource source) {
        Occurrence persisted = repository.today.findOccurrence(source.occurrence().id);
        List<RewardBooking> bookings = repository.today.rewardBookings(persisted.id);
        int head = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .mapToInt(b -> b.xpDelta).sum();
        return new BinaryOutcome(persisted.state, repository.steps.findOccurrenceStep(source.stepId()).done,
                repository.steps.findOccurrenceStep(source.secondStepId()).done,
                vesselXp(persisted.id, source.stepId()), head, repository.today.xp(),
                repository.occurrences(persisted.taskId).stream()
                        .filter(row -> !row.id.equals(persisted.id))
                        .map(row -> row.id + "|" + row.sourceKey + "|" + row.state).sorted().toList(),
                bookings.stream().map(b -> b.target + "|" + b.kind + "|" + b.xpDelta
                        + "|" + b.occurrenceStepId).sorted().toList());
    }

    private record BinarySource(Occurrence occurrence, String stepId, String secondStepId) {}
    private record BinaryOutcome(OccurrenceState state, boolean done, boolean secondDone,
                                 int vessel, int head, int total,
                                 List<String> followUps, List<String> bookings) {}

    @Test public void failedMaterializationRollsBackHarvestAndRetainsTimerUntilCommit() {
        Context context = ApplicationProvider.getApplicationContext();
        ShadowAlarmManager alarms = Shadow.extract(context.getSystemService(AlarmManager.class));
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        TimerManager timers = new TimerManager(new RoomTimerSessionStore(database),
                new AndroidTimerScheduler(context), new TimerNotificationPublisher(context),
                new AndroidTimerClock(context), Runnable::run, new AndroidAppLogger());
        var failPlanning = new java.util.concurrent.atomic.AtomicBoolean();
        app = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(), () -> {
            if (failPlanning.get()) throw new IllegalStateException("planned materialization failure");
            return "id-" + ++id;
        }, ComboPolicySource.defaults(), timers, () -> 3600);
        commands = app.today;
        clock.date = today.minusDays(1);
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        commands.steps.recordRepetitionResult(step.id, 5);
        TimerSession timer = timers.snapshot().forStep(step.id);
        assertNotNull(timer);
        PendingIntent alarm = timerAlarm(context, timer);
        assertTrue(hasAlarm(alarms, alarm));
        RolloverSnapshot before = rolloverSnapshot(source, step);
        List<String> beforeBookings = allBookingIds();
        AtomicInteger wakeups = new AtomicInteger();
        var preparation = app.currentDay(wakeups::incrementAndGet);
        clock.date = today;
        failPlanning.set(true);
        assertEquals("planned materialization failure",
                assertThrows(IllegalStateException.class, preparation::prepare).getMessage());
        assertEquals(before, rolloverSnapshot(source, step));
        assertEquals(beforeBookings, allBookingIds());
        assertNotNull(database.timers().find(timer.id));
        assertNotNull(timers.snapshot().forStep(step.id));
        assertTrue(hasAlarm(alarms, alarm));
        assertEquals(0, wakeups.get());

        failPlanning.set(false);
        assertTrue(preparation.prepare());
        RolloverSnapshot committed = rolloverSnapshot(source, step);
        assertHarvestedReference(committed);
        assertNull(database.timers().find(timer.id));
        assertNull(timers.snapshot().forStep(step.id));
        assertFalse(hasAlarm(alarms, alarm));
        assertEquals(1, wakeups.get());
        List<String> committedBookings = allBookingIds();
        preparation.prepare();
        assertEquals(committedBookings, allBookingIds());
        assertEquals(committed, rolloverSnapshot(source, step));
    }

    private static PendingIntent timerAlarm(Context context, TimerSession timer) {
        PendingIntent alarm = PendingIntent.getBroadcast(context, timer.notificationId,
                new Intent(context, TimerAlarmReceiver.class)
                        .setAction(TimerAlarmReceiver.ACTION_FINISH)
                        .setData(Uri.parse("autosecretary://timer/" + Uri.encode(timer.id))),
                PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        assertNotNull(alarm);
        return alarm;
    }

    private static boolean hasAlarm(ShadowAlarmManager alarms, PendingIntent expected) {
        return alarms.getScheduledAlarms().stream().anyMatch(alarm -> expected.equals(alarm.operation));
    }

    private static void awaitRolloverBarrier(CountDownLatch latch) {
        try {
            assertTrue("Rollover barrier timed out", latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    private void resetRolloverFixture() {
        database.close();
        id = 0;
        obligationReads.clear();
        setUp();
    }

    private RolloverSnapshot exerciseRollover(boolean counterexample, boolean widget) {
        clock.date = today.minusDays(1);
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        assertEquals(OccurrenceState.OPEN, source.state);
        commands.steps.recordRepetitionResult(step.id, 5);
        assertEquals(0, repository.today.xp());
        assertTrue(vesselXp(source.id, step.id) > 0);

        String widgetId = null;
        if (widget) {
            TaskId other = app.catalog.create.execute(TaskDefinition.basic("Widget-Ziel",
                    TaskSlot.EVENING, Recurrence.ONCE, 1, 0, List.of()));
            commands.materializeDue.execute();
            widgetId = repository.today.openOccurrence(other, TaskSlot.EVENING).id;
        }

        MaterializeDueOccurrences materialization = commands.materializeDue;
        if (!widget && counterexample) {
            // Move the day at entry to the shared settlement/materialization writer.
            TransactionRunner boundary = new TransactionRunner() {
                private boolean crossed;
                @Override public <T> T inTransaction(Transaction<T> operation) {
                    return app.transactions.inTransaction(() -> {
                        if (!crossed) {
                            crossed = true;
                            assertEquals(today.minusDays(1), clock.date);
                            clock.date = today;
                        }
                        return operation.execute();
                    });
                }
                @Override public void trackExecution(Owner owner, String ownerId) {
                    app.transactions.trackExecution(owner, ownerId);
                }
            };
            materialization = new MaterializeDueOccurrences(repository.catalog,
                    new de.thonktank.autosecretary.data.local.RoomStepRepository(database, app.transactions),
                    repository.today, repository.placements, repository.flows, boundary,
                    clock, () -> "id-" + ++id);
        } else {
            clock.date = today;
        }

        DashboardPresenter presenter = new DashboardPresenter(clock, commands.loadDashboard,
                DashboardTexts.projection(new AndroidUiTextProvider(ApplicationProvider.getApplicationContext())),
                new CurrentDayPreparation(clock, commands.loadDashboard, materialization,
                        commands.settlePreviousPartialOccurrences, commands.applyComboDecay,
                        app.flows.activateReadyFlows, () -> { }));
        if (widget) {
            if (counterexample) {
                new TaskActionHandler(commands, presenter::prepare).handle(new Intent()
                        .setAction(TaskActionReceiver.COMPLETE)
                        .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, widgetId));
            } else {
                // Reference: same user action, then the regular stable-day preparation.
                commands.occurrences.completeOccurrence(widgetId);
            }
            assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(widgetId).state);
            if (counterexample) assertHarvestedReference(rolloverSnapshot(source, step));
        }
        presenter.prepare();
        assertEquals(today, clock.date);
        RolloverSnapshot first = rolloverSnapshot(source, step);
        List<String> bookingIds = allBookingIds();
        presenter.prepare();
        assertEquals(bookingIds, allBookingIds());
        assertEquals(first, rolloverSnapshot(source, step));
        return first;
    }

    private void assertHarvestedReference(RolloverSnapshot reference) {
        assertEquals(OccurrenceState.COMPLETED, reference.sourceState());
        assertEquals(Collections.singletonList(5), reference.actuals());
        assertTrue(reference.harvestXp() > 0);
        assertEquals(1L, reference.harvestCount());
        assertEquals(1, reference.followUps().size());
    }

    private List<String> allBookingIds() {
        return repository.today.rewardBookings(repository.allOccurrences().stream()
                        .map(row -> row.id).toList()).stream()
                .map(booking -> booking.id).sorted().toList();
    }

    private RolloverSnapshot rolloverSnapshot(Occurrence source, OccurrenceStep step) {
        Occurrence persisted = repository.today.findOccurrence(source.id);
        OccurrenceStep persistedStep = repository.steps.findOccurrenceStep(step.id);
        List<RewardBooking> bookings = repository.today.rewardBookings(source.id);
        int harvestXp = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .mapToInt(b -> b.xpDelta).sum();
        long harvestCount = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .count();
        return new RolloverSnapshot(persisted.state, persisted.completedOn,
                persistedStep.done, persistedStep.repetitionProgress.repetitions(),
                harvestXp, harvestCount, repository.today.xp(),
                repository.occurrences(source.taskId).stream()
                        .filter(row -> !row.id.equals(source.id))
                        .map(row -> row.id + "|" + row.sourceKey + "|" + row.state)
                        .sorted().toList(),
                bookings.stream().map(b -> b.target + "|" + b.kind + "|" + b.occurrenceStepId
                        + "|" + b.xpDelta + "|" + b.comboPointDelta + "|" + b.bookedOn
                        + "|" + b.plannedXp).sorted().toList(),
                database.today().allCombos().stream().map(c -> c.ownerId + "|" + c.points
                        + "|" + c.settledThroughOn).sorted().toList(),
                repository.today.openComboObligations().stream()
                        .map(o -> o.id + "|" + o.occurrenceId).sorted().toList());
    }

    private record RolloverSnapshot(OccurrenceState sourceState, LocalDate completedOn,
                                    boolean stepDone, List<Integer> actuals, int harvestXp,
                                    long harvestCount, int totalXp, List<String> followUps,
                                    List<String> bookings, List<String> combos,
                                    List<String> openObligations) {}

    private void createQuantitativeTask(
            de.thonktank.autosecretary.domain.usecase.IdGenerator ids, StepAmount amount) {
        TaskStepDefinition step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Menge", 0, amount, "");
        TaskDefinition task = new TaskDefinition("Quantitativ", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.singletonList(step));
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(task);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
    }

    private int vesselXp(String occurrenceId, String stepId) {
        return repository.today.rewardBookings(occurrenceId).stream()
                .filter(value -> stepId.equals(value.occurrenceStepId)
                        && value.target == RewardBooking.Target.VESSEL)
                .mapToInt(value -> value.xpDelta).sum();
    }

    private static final class MutableClock implements Clock {
        volatile LocalDate date;
        MutableClock(LocalDate date) { this.date = date; }
        @Override public LocalDate today() { return date; }
        @Override public LocalTime time() { return LocalTime.NOON; }
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.today.TaskListScope;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.net.Uri;
import android.content.Intent;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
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
import de.thonktank.autosecretary.agent.AssistantDay;
import de.thonktank.autosecretary.agent.BundledAssistant;
import de.thonktank.autosecretary.agent.RoomAssistantTaskLookup;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class XpComboRobolectricTest {
    private final LocalDate today = LocalDate.of(2026, 8, 18);
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private MutableClock clock;
    private int id;
    private final RoomTrace trace = RoomTrace.scoped();

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        clock = new MutableClock(today);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
    }

    @After public void tearDown() { database.close(); }

    @Test public void movingThenDeferringKeepsBothScheduledSlotsBoundToTheRetainedExecution() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        app.today.materializeDue.execute();
        var original = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(original.id).get(0);
        var entry = repository.catalog.scheduleEntries(task).get(0);
        app.catalog.moveScheduleEntry
                .execute(new ScheduleMoveRequest(ScheduleEntryId.of(entry.id), TaskSlot.MIDDAY, java.util.Optional.empty()));
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, original.id, ""));
        clock.date = today.plusDays(1);
        app.today.materializeDue.execute();
        assertEquals(original.id, repository.today.openOccurrence(task, TaskSlot.MIDDAY).id);
        assertEquals(4, repository.rewards.openComboObligations().size());
        app.today.occurrences.completeOccurrence(original.id);
        assertTrue(repository.rewards.openComboObligations().isEmpty());
        app.today.occurrences.undoOccurrence(original.id);
        app.today.steps.toggleStep(step.id);
        assertEquals(4, repository.rewards.openComboObligations().size());
        app.today.occurrences.completeOccurrence(original.id);
        assertFalse(app.today.applyComboDecay.execute(clock.date.plusDays(1)));
    }

    @Test public void repeatedPositiveResultsNeverSettleAnotherAccumulatedDate() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var step = repository.steps.occurrenceSteps(first.id).get(0);
        var owner = step.comboOwnerId;
        assertEquals(2, repository.openComboObligations(owner, first.slot).size());
        app.today.steps.recordRepetitionResult(step.id, 5);
        app.today.steps.correctRepetitionResult(step.id, 0, 4);
        app.today.steps.recordRepetitionResult(step.id, 5);
        assertEquals(1, repository.resolvedComboObligations(owner, first.slot, first.id, clock.date).size());
        var remaining = new RoomRepositoryFixture(database).openComboObligations(owner, first.slot);
        assertEquals(1, remaining.size());
        assertEquals(clock.date, remaining.get(0).scheduledOn);
    }

    @Test public void carriedAccumulatedStepKeepsItsOwnDateAcrossRepeatedAttendance() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        app.today.occurrences.endForToday(first.id, clock.date);
        clock.date = clock.date.plusDays(1);
        app.today.materializeDue.execute();
        var carry = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotEquals(first.id, carry.id);
        assertEquals(first.scheduledOn, carry.scheduledOn);
        var step = repository.steps.occurrenceSteps(carry.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);
        app.today.steps.recordRepetitionResult(step.id, 5);
        var remaining = repository.openComboObligations(step.comboOwnerId, first.slot);
        assertEquals(2, remaining.size());
        assertTrue(remaining.stream().allMatch(row -> row.scheduledOn.isAfter(first.scheduledOn)));
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId,
                first.slot, first.id, clock.date).size());
    }

    private List<RoomTrace.Statement> obligationWrites() {
        var writes = trace.writesTo("combo_obligations");
        assertTrue(writes.stream().allMatch(q -> q.sql().startsWith("UPDATE")));
        return writes;
    }

    private List<RoomTrace.Statement> obligationReads() {
        return trace.reads().stream().filter(q -> q.sql().contains("FROM combo_obligations")).toList();
    }

    @Test public void collapsedBacklogUsesOneTransitionPerActionIncludingUndo() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        clock.date = today.plusDays(999);
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertEquals(1000, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        trace.run(() -> app.today.steps.toggleStep(step.id));
        assertEquals(1, obligationWrites().size());
        assertTrue(obligationReads().isEmpty());
        assertEquals(1000, repository.resolvedComboObligations(step.comboOwnerId,
                occurrence.slot, occurrence.id, clock.date).size());
        trace.run(() -> app.today.steps.toggleStep(step.id));
        assertEquals(1, obligationWrites().size());
        assertTrue(obligationReads().isEmpty());
        assertEquals(1000, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
    }

    @Test public void longCarryChainResolvesAndReopensOnlyItsOriginalDate() {
        var task = accumulatedTraining();
        var first = repository.today.openOccurrence(task, TaskSlot.MORNING);
        app.today.occurrences.endForToday(first.id, clock.date);
        clock.date = clock.date.plusDays(1);
        app.today.materializeDue.execute();
        var carry = repository.today.openOccurrence(task, first.slot);
        var step = repository.steps.occurrenceSteps(carry.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:prior-1000' WHERE id=?", new Object[]{carry.id});
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<1000) "
                + "INSERT INTO occurrences(id,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,sourceKey) "
                + "SELECT 'prior-'||n,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,"
                + "'carry:'||CASE WHEN n=1 THEN id ELSE 'prior-'||(n-1) END FROM occurrences,seq WHERE id=?",
                new Object[]{first.id});
        trace.run(() -> app.today.steps.recordRepetitionResult(step.id, 5));
        assertSingleTransition();
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId, first.slot, first.id, clock.date).size());
        trace.run(() -> app.today.steps.correctRepetitionResult(step.id, 0, 0));
        assertSingleTransition();
        assertEquals(3, repository.openComboObligations(step.comboOwnerId, first.slot).size());
    }

    private void assertSingleTransition() {
        assertEquals(2, trace.readSql().stream().filter(sql -> sql.contains("FROM occurrences")).count());
        var writes = obligationWrites();
        assertEquals(1, writes.size());
        // A lookup by account alone would also visit every other open date of this step.
        var plan = writes.get(0).plan(database);
        assertTrue(plan.toString(), plan.get(0).contains("occurrenceId=?"));
    }

    @Test public void brokenCarryLinksNeverFallBackToAnotherExecution() {
        var task = accumulatedTraining();
        var original = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var other = app.catalog.definitions.create(TaskDefinition.basic("Andere Aufgabe", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:missing' WHERE id=?", new Object[]{original.id});
        assertTrue(repository.rewards.scheduledOrigins(List.of(original.id)).isEmpty());
        sql.execSQL("UPDATE occurrences SET sourceKey='carry:'||id WHERE id=?", new Object[]{original.id});
        assertTrue(repository.rewards.scheduledOrigins(List.of(original.id)).isEmpty());
        sql.execSQL("UPDATE occurrences SET sourceKey='CARRY:opaque' WHERE id=?", new Object[]{original.id});
        var child = new Occurrence("child", other, original.scheduledOn, TaskSlot.MORNING,
                OccurrenceState.OPEN, 1, null, OccurrenceKind.SCHEDULED, "carry:" + original.id, null, 0);
        repository.today.insertOccurrence(child);
        assertTrue(repository.rewards.scheduledOrigins(List.of(child.id)).isEmpty());
        sql.execSQL("UPDATE occurrences SET taskId=?,scheduledOn=? WHERE id='child'",
                new Object[]{task.value, clock.date.toString()});
        assertTrue(repository.rewards.scheduledOrigins(List.of(child.id)).isEmpty());
        sql.execSQL("UPDATE occurrences SET scheduledOn=? WHERE id='child'", new Object[]{original.scheduledOn.toString()});
        assertEquals(original.id, repository.rewards.scheduledOrigins(List.of(child.id)).get(child.id).id);
    }

    @Test public void failedAttendanceRollsBackStepAccountAndBookingTogetherAndCanRetry() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER reject_attendance BEFORE UPDATE ON combo_obligations "
                + "BEGIN SELECT RAISE(ABORT, 'reject attendance'); END");
        assertThrows(android.database.sqlite.SQLiteException.class, () -> app.today.steps.toggleStep(step.id));
        sql.execSQL("DROP TRIGGER reject_attendance");
        assertFalse(repository.steps.findOccurrenceStep(step.id).done);
        assertNull(repository.rewards.combo(step.comboOwnerId));
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());
        assertEquals(1, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        app.today.steps.toggleStep(step.id);
        assertEquals(1, repository.rewards.rewardBookings(occurrence.id).size());
        assertTrue(repository.openComboObligations(step.comboOwnerId, occurrence.slot).isEmpty());
    }

    private TaskId accumulatedTraining() {
        var step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "Sätze", 0, StepAmount.setsReps(2, 5), "");
        var task = app.catalog.definitions.create(new TaskDefinition("Training", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", MissedOccurrenceMode.ACCUMULATE, List.of(step)));
        clock.date = today.plusDays(1);
        app.today.materializeDue.execute();
        return task;
    }

    @Test public void rewardProjectionsRequireATransactionAndRollbackWithTheLedgerInsert() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Termin", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var original = app.today.occurrences.completeOccurrence(occurrence.id).bookings.get(0);
        var combo = repository.rewards.combo(original.ownerId);
        int xp = repository.rewards.xp();
        var duplicate = new RewardSettlement(List.of(original), java.util.Map.of(combo.ownerId, combo),
                java.util.Map.of(combo.ownerId, combo.change(2, today).progress), repository.rewards::xp);
        assertThrows(IllegalStateException.class, () -> repository.rewards.settle(duplicate));
        assertThrows(IllegalStateException.class, () -> repository.rewards.recordDecay(original.ownerId, today, null));
        assertThrows(android.database.sqlite.SQLiteConstraintException.class, () ->
                database.runInTransaction(() -> repository.rewards.settle(duplicate)));
        assertEquals(xp, repository.rewards.xp());
        assertEquals(combo.points, repository.rewards.combo(original.ownerId).points);
        assertEquals(1, repository.rewards.rewardBookings(occurrence.id).size());
        assertNull(repository.rewards.comboDecayEvent(original.ownerId, today));
    }

    @Test public void overflowRollsBackTheEntireCompletionAndRetryCreditsOnlyOnce() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        database.rewards().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(Integer.MAX_VALUE - 9));

        assertThrows(ArithmeticException.class, () -> app.today.occurrences.completeOccurrence(occurrence.id));
        var after = new RoomRepositoryFixture(database);
        assertEquals(Integer.MAX_VALUE - 9, after.rewards.xp());
        assertEquals(OccurrenceState.OPEN, after.today.findOccurrence(occurrence.id).state);
        assertFalse(after.steps.findOccurrenceStep(step.id).done);
        assertTrue(after.rewards.rewardBookings(occurrence.id).isEmpty());
        assertNull(after.rewards.combo(step.comboOwnerId));
        assertNull(after.rewards.combo(ComboProgress.taskOwner(task)));
        assertEquals(2, after.rewards.openComboObligations().size());

        database.rewards().putStats(new de.thonktank.autosecretary.data.local.StatsEntity(Integer.MAX_VALUE - 10));
        assertEquals(10, app.today.occurrences.completeOccurrence(occurrence.id).xp);
        assertTrue(app.today.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
        assertEquals(Integer.MAX_VALUE, after.rewards.xp());
        assertEquals(-10, app.today.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(Integer.MAX_VALUE - 10, after.rewards.xp());
    }

    @Test public void firstEarningWritesOnlyTheFinalComboForEachBooking() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var receipt = trace.measure(() -> app.today.occurrences.completeOccurrence(occurrence.id));
        assertEquals(2, receipt.bookings.size());
        assertEquals(2, trace.writesTo("combo_progress").size());
        assertTrue(trace.writesTo("combo_progress").stream().allMatch(q -> q.sql().startsWith("INSERT")));
        assertEquals(10, repository.rewards.xp());
        for (var booking : receipt.bookings)
            assertEquals(booking.comboPointDelta, repository.rewards.combo(booking.ownerId).points);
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
        var taskId = app.catalog.definitions.create(task);
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(taskId);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        app.today.steps.toggleStep(steps.get(0).id);
        app.today.steps.toggleStep(steps.get(0).id);
        app.today.steps.recordRepetitionResult(steps.get(1).id, 3);

        var receipt = trace.measure(() -> app.today.occurrences.completeOccurrence(occurrence.id));
        assertEquals(1, trace.readSql().stream().filter(sql -> sql.contains("FROM reward_bookings")).count());
        assertEquals(41, receipt.bookings.size());
        assertEquals(398, receipt.xp);
        assertEquals(1, receipt.bookings.stream().map(row -> row.transactionId).distinct().count());
        assertEquals(8, vesselXp(occurrence.id, steps.get(1).id));
        assertEquals(10, vesselXp(occurrence.id, steps.get(0).id));
        assertTrue(app.today.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
    }

    @Test public void stepAndRoutineUseTheirOwnFactorsAndTodayUndoIsExact() {
        app.catalog.definitions.create(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Collections.singletonList("Schritt")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        repository.rewards.putCombo(new ComboProgress(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 6, today));
        repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 3, today));

        RewardReceipt stepReceipt = app.today.steps.toggleStep(step.id);
        assertEquals(2, stepReceipt.comboPointDelta);
        assertFalse(stepReceipt.transactionId.isEmpty());
        assertEquals(1, stepReceipt.bookings.size());
        assertEquals(RewardBooking.Target.VESSEL, stepReceipt.bookings.get(0).target);
        assertEquals(25, repository.rewards.rewardBookings(occurrence.id).stream()
                .filter(value -> step.id.equals(value.occurrenceStepId))
                .mapToInt(value -> value.xpDelta).sum());
        RewardReceipt harvest = app.today.occurrences.harvestOccurrence(occurrence.id);
        assertEquals(2, harvest.comboPointDelta);
        assertEquals(50, harvest.xp);
        assertEquals(50, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).calendar.nextDueOn);

        RewardReceipt undo = app.today.occurrences.undoOccurrence(occurrence.id);
        assertEquals(-2, undo.comboPointDelta);
        assertEquals(-50, undo.xp);
        assertEquals(RewardBooking.Kind.REVERSAL, undo.bookings.get(0).kind);
        assertEquals(harvest.bookings.get(0).id, undo.bookings.get(0).reversesBookingId);
        assertEquals(0, repository.rewards.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).calendar.nextDueOn);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        int afterOccurrenceUndo = repository.rewards.rewardBookings(occurrence.id).size();
        assertEquals(0, app.today.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(afterOccurrenceUndo, repository.rewards.rewardBookings(occurrence.id).size());
        RewardReceipt stepUndo = app.today.steps.toggleStep(step.id);
        assertEquals(-2, stepUndo.comboPointDelta);
        assertEquals(-25, stepUndo.xp);
        assertEquals(false, repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(6, repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(3, repository.rewards.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
        assertThrows(RuntimeException.class, () -> repository.insertBookingRow(
                stepReceipt.bookings.get(0).reverse("duplicate-reversal", "duplicate-transaction",
                        today)));

        RewardReceipt recompleted = app.today.steps.toggleStep(step.id);
        assertEquals(25, recompleted.xp);
        assertNotEquals(stepReceipt.transactionId, recompleted.transactionId);
        assertEquals(25, new RoomRepositoryFixture(database).rewards.rewardBookings(occurrence.id).stream()
                .filter(value -> value.target == RewardBooking.Target.VESSEL)
                .mapToInt(value -> value.xpDelta).sum());
        assertEquals(25, app.today.loadDashboard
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
        app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Arrays.asList("Altbestand", "Neu")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        var first = steps.get(0);
        var second = steps.get(1);
        assertEquals(10, app.today.steps.toggleStep(first.id).xp);
        assertEquals(10, app.today.steps.toggleStep(second.id).xp);
        // Model the supported legacy case with a missing original, not a new user action.
        repository.insertBookingRow(new RewardBooking("legacy-counter", "legacy-tx",
                occurrence.id, first.id, first.comboOwnerId, RewardBooking.Kind.REVERSAL,
                RewardBooking.Target.VESSEL, -12, 0, today, "missing-legacy-original"));
        var evidence = repository.rewards.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).collect(java.util.stream.Collectors.toSet());
        assertEquals(-2, repository.rewards.rewardBookings(occurrence.id).stream()
                .filter(booking -> first.id.equals(booking.occurrenceStepId))
                .mapToInt(booking -> booking.xpDelta).sum());
        assertEquals(10, repository.rewards.rewardBookings(occurrence.id).stream()
                .filter(booking -> second.id.equals(booking.occurrenceStepId))
                .mapToInt(booking -> booking.xpDelta).sum());

        var mapper = DashboardTexts.projection((key, args) -> "Test");
        var overview = mapper.mapOverview(app.today.loadDashboard.execute(today), today);
        var before = overview.openTasks.stream().filter(row -> occurrence.id.equals(row.row.itemId))
                .findFirst().orElseThrow();
        for (var scope : TaskListScope.values()) {
            var day = overview.select(before.key(), scope);
            var header = TaskListProjection.header(day, TaskListCatalog.empty(), before.key());
            assertNotNull(header);
            assertEquals(occurrence.id, header.itemId);
            assertEquals(8, header.vessel.reward.resultXp);
            assertEquals(10, header.vessel.earnedXp);
            assertEquals(header.vessel.reward.resultXp, day.focus.vessel.reward.resultXp);
            assertEquals(header.vessel.earnedXp, day.focus.vessel.earnedXp);
        }
        assertEquals(8, app.today.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(8, repository.rewards.xp());
        assertEquals(-8, app.today.occurrences.undoOccurrence(occurrence.id).xp);
        assertEquals(0, repository.rewards.xp());
        database.close();
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        var reloaded = mapper.mapOverview(app.today.loadDashboard.execute(today), today).openTasks.stream()
                .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
        assertEquals(8, app.today.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(0, app.today.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(8, repository.rewards.xp());
        assertTrue(repository.rewards.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).collect(java.util.stream.Collectors.toSet()).containsAll(evidence));
        assertEquals("visible water level retains nonnegative step display", 10, before.detail.vessel.earnedXp);
        assertEquals(10, reloaded.detail.vessel.earnedXp);
        assertEquals("focus and timeline must use the signed overall balance before and after undo",
                List.of(8, 8, 8, 8), List.of(before.detail.reward.baseXp, before.row.reward.baseXp,
                        reloaded.detail.reward.baseXp, reloaded.row.reward.baseXp));
    }

    @Test public void restCompletionOnlyFillsBeforeSeparateHarvest() {
        app.catalog.definitions.create(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Arrays.asList("Eins", "Zwei")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt fill = app.today.occurrences.completeRemainingSteps(occurrence.id);

        assertEquals(20, fill.xp);
        assertEquals(0, repository.rewards.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        for (OccurrenceStep step : repository.steps.occurrenceSteps(occurrence.id)) assertTrue(step.done);

        app.today.occurrences.harvestOccurrence(occurrence.id);
        assertEquals(20, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
    }

    @Test public void widgetStyleCompletionFillsAndHarvestsAtomically() {
        app.catalog.definitions.create(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Arrays.asList("Eins", "Zwei")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt receipt = app.today.occurrences.completeOccurrence(occurrence.id);

        assertEquals(20, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(3, receipt.bookings.size());
        assertEquals(1, receipt.bookings.stream().map(value -> value.transactionId).distinct().count());
        assertEquals(receipt.transactionId, receipt.bookings.get(0).transactionId);
    }

    @Test public void lateCompletionKeepsXpPolicyAndEarnsTheSameComboGain() {
        clock.date = today.minusDays(6);
        app.catalog.definitions.create(
                TaskDefinition.basic("Verspätet", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        clock.date = today;
        repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 5, clock.date));

        RewardReceipt receipt = app.today.occurrences.completeOccurrence(occurrence.id);

        assertEquals(60, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(7, repository.rewards.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
    }

    @Test public void lateRoutineStepEarnsTheSameComboGain() {
        clock.date = today.minusDays(1);
        app.catalog.definitions.create(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Collections.singletonList("Schritt")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        clock.date = today;

        RewardReceipt receipt = app.today.steps.toggleStep(step.id);

        assertEquals(10, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(2, repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void onTimeSingleTaskUsesOneFactorAndConfiguredDefaultGain() {
        app.catalog.definitions.create(
                TaskDefinition.basic("Heute", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt receipt = app.today.occurrences.completeOccurrence(occurrence.id);

        assertEquals(10, receipt.xp);
        assertEquals(2, receipt.comboPointDelta);
        assertEquals(2, repository.rewards.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
    }

    @Test public void repetitionXpTracksActualRatioAndCorrectionsAgainstFrozenPlan() {
        createQuantitativeTask(StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertQuantitativeBookings(occurrence, step);
    }

    @Test public void oldResolvedObligationsDoNotEnterCompletionCorrectionUndoOrDecay() {
        createQuantitativeTask(StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<25000) "
                + "INSERT INTO combo_obligations(id,ownerId,taskId,kind,slot,scheduledOn,occurrenceId,state,resolvedOn) "
                + "SELECT 'history-'||n,?,?,'STEP','MORNING','2025-01-01',?,'RESOLVED','2025-01-01' FROM seq",
                new Object[]{step.comboOwnerId, occurrence.taskId.value, occurrence.id});
        assertEquals(1, repository.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        trace.run(() -> assertQuantitativeBookings(occurrence, step));
        var plans = new java.util.ArrayList<>(obligationWrites());
        assertFalse(plans.isEmpty());
        clock.date = today.plusDays(1);
        trace.run(() -> {
            assertTrue(app.today.applyComboDecay.execute());
            assertFalse(app.today.applyComboDecay.execute());
        });
        assertFalse(obligationReads().isEmpty());
        plans.addAll(obligationReads());
        plans.addAll(obligationWrites());
        for (var query : plans) {
            boolean indexed = false;
            for (String detail : query.plan(database)) {
                // Scanning the grouped first days is fine. Both reads of the stored rows need an index.
                if (detail.contains("combo_obligations") || detail.matches(".*\\b(SCAN|SEARCH) (TABLE )?o\\b.*")) {
                    assertTrue(detail, detail.contains("SEARCH"));
                    indexed = true;
                }
            }
            assertTrue(query.sql(), indexed);
        }
        try (var rows = sql.query("SELECT count(*) FROM combo_obligations WHERE resolvedOn='2025-01-01'")) {
            assertTrue(rows.moveToFirst());
            assertEquals(25000, rows.getInt(0));
        }
    }

    private void assertQuantitativeBookings(Occurrence occurrence, OccurrenceStep step) {

        assertEquals(5, app.today.steps.recordRepetitionResult(step.id, 5).xp);
        assertEquals(2, repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(10, repository.rewards.rewardBookings(occurrence.id).get(0).plannedXp.intValue());

        assertEquals(10, app.today.steps.correctRepetitionResult(step.id, 0, 15).xp);
        assertEquals(15, vesselXp(occurrence.id, step.id));
        assertTrue(repository.rewards.rewardBookings(occurrence.id).stream()
                .anyMatch(value -> value.kind == RewardBooking.Kind.STEP_ADJUSTMENT));

        assertEquals(-15, app.today.steps.correctRepetitionResult(step.id, 0, 0).xp);
        assertEquals(0, vesselXp(occurrence.id, step.id));
        assertEquals(0, repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void setXpUsesSumOfActualsAndMayExceedFullPlan() {
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        assertEquals(2, app.today.steps.recordRepetitionResult(step.id, 5).xp);
        assertEquals(3, app.today.steps.recordRepetitionResult(step.id, 10).xp);
        assertEquals(7, app.today.steps.recordRepetitionResult(step.id, 20).xp);
        assertEquals(12, vesselXp(occurrence.id, step.id));
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        de.thonktank.autosecretary.presentation.today.FocusTaskUiModel focus =
                de.thonktank.autosecretary.presentation.DashboardTexts.projection(
                        new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(
                                ApplicationProvider.getApplicationContext()))
                        .mapOverview(app.today.loadDashboard
                                .execute(today), today).openTasks.get(0).detail;
        assertEquals(12, focus.reward.resultXp);
        assertEquals(12, focus.vessel.earnedXp);
        assertEquals(10, focus.vessel.plannedXp);
    }

    @Test public void correctionKeepsTheComboPolicyOfTheFirstPositiveBooking() {
        // Two sets with the same total plan keep the occurrence open after a zero correction.
        createQuantitativeTask(StepAmount.setsReps(2, 5));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        ComboPolicy[] selected = {new ComboPolicy(0, 1,
                ComboDecayTrigger.DAILY_OVERDUE)};
        ComboPolicySource source = () -> selected[0];
        var execution = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id, source).today;

        assertEquals(5, execution.steps.recordRepetitionResult(step.id, 5).xp);
        selected[0] = new ComboPolicy(4, 1, ComboDecayTrigger.DAILY_OVERDUE);
        assertEquals(1, execution.steps.correctRepetitionResult(step.id, 0, 6).xp);
        assertEquals(0, repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(6, vesselXp(occurrence.id, step.id));

        assertEquals(-6, execution.steps.correctRepetitionResult(step.id, 0, 0).xp);
        assertEquals(0, vesselXp(occurrence.id, step.id));
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);

        // Controlled fixture change: a fresh reward would now have a different full XP plan.
        var changedCombo = new ComboProgress(step.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 3, clock.date);
        repository.rewards.putCombo(changedCombo);
        assertEquals(20, de.thonktank.autosecretary.domain.model.RewardPolicy.stepXp(changedCombo));
        var resumed = execution.steps.correctRepetitionResult(step.id, 0, 5);
        assertEquals(5, resumed.xp);
        assertEquals(5, vesselXp(occurrence.id, step.id));
        assertEquals(3, repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(1, resumed.rewardReceipt.bookings.size());
        assertEquals(RewardBooking.Kind.STEP_ADJUSTMENT, resumed.rewardReceipt.bookings.get(0).kind);
        assertEquals(Integer.valueOf(10), resumed.rewardReceipt.bookings.get(0).plannedXp);
    }

    @Test public void explicitZeroCompletesWithoutXpButResolvesTheScheduledObligation() {
        createQuantitativeTask(StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        assertEquals(0, app.today.steps.recordRepetitionResult(step.id, 0).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(OccurrenceState.COMPLETED,
                repository.today.findOccurrence(occurrence.id).state);
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());
        assertEquals(0, repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(1, repository.resolvedComboObligations(step.comboOwnerId,
                occurrence.slot, occurrence.id, today).size());
        assertEquals(1, repository.resolvedComboObligations(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.slot, occurrence.id, today).size());

        OccurrenceStep restored = new RoomRepositoryFixture(database).steps.findOccurrenceStep(step.id);
        assertTrue(restored.done);
        assertEquals(Collections.singletonList(0), restored.repetitionProgress.repetitions());
        assertEquals(0, app.today.steps.recordRepetitionResult(step.id, 1).xp);
        assertEquals(0, app.today.steps.toggleStep(step.id).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());
    }

    @Test public void finishForTodayPreservesPartialActualsAndRestFillsOnlyMissingSlots() {
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);

        app.today.steps.finishStepForToday(step.id);
        OccurrenceStep early = repository.steps.findOccurrenceStep(step.id);
        assertTrue(early.done);
        assertEquals(Collections.singletonList(5),
                early.repetitionProgress.repetitions());

        app.today.steps.correctRepetitionResult(step.id, 0, 6);
        assertEquals(2, vesselXp(occurrence.id, step.id));

        // A fresh occurrence proves that "Rest erledigen" retains real input and fills the rest.
        app.today.occurrences.harvestOccurrence(occurrence.id);
        clock.date = today.plusDays(1);
        app.today.materializeDue.execute();
        Occurrence next = repository.today.openOccurrences().stream()
                .filter(value -> value.scheduledOn.equals(clock.date)).findFirst().get();
        OccurrenceStep nextStep = repository.steps.occurrenceSteps(next.id).get(0);
        app.today.steps.recordRepetitionResult(nextStep.id, 5);
        app.today.occurrences.completeRemainingSteps(next.id);
        assertEquals(Arrays.asList(5, 10, 10), repository.steps.findOccurrenceStep(nextStep.id)
                .repetitionProgress.repetitions());
        assertEquals(13, vesselXp(next.id, nextStep.id));
    }

    @Test public void nextDayAutoHarvestsPositivePartialWorkExactlyOnce() {
        clock.date = today.minusDays(1);
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);
        assertEquals(0, repository.rewards.xp());

        clock.date = today;
        SettlePreviousPartialOccurrences settle = app.today.settlePreviousPartialOccurrences;
        assertTrue(settle.execute());
        assertEquals(2, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(Collections.singletonList(5), repository.steps.findOccurrenceStep(step.id)
                .repetitionProgress.repetitions());
        assertFalse(settle.execute());
        assertEquals(2, repository.rewards.xp());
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
        clock.date = today.minusDays(1);
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);
        assertTrue(vesselXp(source.id, step.id) > 0);
        TimerSession previousTimer = timers.snapshot().forStep(step.id);
        assertNotNull(previousTimer);
        PendingIntent previousAlarm = timerAlarm(context, previousTimer);
        assertTrue(hasAlarm(alarms, previousAlarm));
        assertNotNull(database.timers().find(previousTimer.id));
        TaskId other = app.catalog.definitions.create(TaskDefinition.basic("Widget-Ziel",
                TaskSlot.EVENING, Recurrence.ONCE, 1, 0, List.of()));
        app.today.materializeDue.execute();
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
        var preparation = preparationAt(boundary, () -> {
            assertNull(database.timers().find(previousTimer.id));
            assertFalse(hasAlarm(alarms, previousAlarm));
            wakeups.incrementAndGet();
        });
        var presenter = new DashboardPresenter(app.today.loadDashboard,
                DashboardTexts.projection(new AndroidUiTextProvider(context)), preparation);
        var assistant = new BundledAssistant(context,
                new RoomAssistantTaskLookup(database.catalog(), app.catalog.loadAgentTaskCatalog));
        var workers = Executors.newFixedThreadPool(3);
        try {
            var todayRead = workers.submit(presenter::prepareDate);
            awaitRolloverBarrier(todayWaiting);
            clock.date = today;
            var widget = workers.submit(() -> new TaskActionHandler(app.today, preparation::prepare)
                    .handle(new Intent(TaskActionReceiver.COMPLETE)
                            .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, widgetId)));
            awaitRolloverBarrier(widgetWaiting);
            var chat = workers.submit(() -> assistant.turn(List.of(new AgentConversationStore.Message(
                    "question", 1, "user", "Was steht heute noch an?", 0)), () -> {
                var snapshot = preparation.readCurrent();
                assertEquals(today, snapshot.date());
                return AssistantDay.from(snapshot, null);
            }));
            String reply = chat.get(10, TimeUnit.SECONDS);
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

            var queue = AssistantDay.from(AgendaReference.all(app.today.loadDashboard.execute(today), today), null);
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
        new TaskActionHandler(app.today, firstPreparation::prepare).handle(toggle(first));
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
        var preparation = preparationAt(boundary, () -> { });
        var workers = Executors.newFixedThreadPool(2);
        try {
            var todayRead = workers.submit(preparation::prepareDate);
            awaitRolloverBarrier(preparing);
            var widget = workers.submit(() -> new TaskActionHandler(app.today, () -> {
                booked.countDown();
                awaitRolloverBarrier(refreshWidget);
                preparation.prepare();
            }).handle(toggle(racing)));
            awaitRolloverBarrier(booked);
            assertTrue(repository.steps.findOccurrenceStep(racing.stepId()).done);
            assertEquals(0, repository.rewards.xp());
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
        new TaskActionHandler(app.today, todayFirst::prepare).handle(toggle(stale));
        assertEquals(closed, binaryOutcome(stale));
        assertEquals(bookings, allBookingIds());
    }

    private BinarySource binaryRolloverSource() {
        clock.date = today.minusDays(1);
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic("Binär",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Erster", "Zweiter")));
        app.today.materializeDue.execute();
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
        List<RewardBooking> bookings = repository.rewards.rewardBookings(persisted.id);
        int head = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .mapToInt(b -> b.xpDelta).sum();
        return new BinaryOutcome(persisted.state, repository.steps.findOccurrenceStep(source.stepId()).done,
                repository.steps.findOccurrenceStep(source.secondStepId()).done,
                vesselXp(persisted.id, source.stepId()), head, repository.rewards.xp(),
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
        clock.date = today.minusDays(1);
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);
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

    /** Only the planning transaction is intercepted. Settlement and timer tracking share the app writer. */
    private CurrentDayPreparation preparationAt(TransactionRunner boundary, Runnable reschedule) {
        var planning = new MaterializeDueOccurrences(repository.catalog,
                new de.thonktank.autosecretary.data.local.RoomExecutionStepRepository(database, app.transactions),
                repository.today, repository.placements, repository.flows, boundary,
                clock, () -> "id-" + ++id);
        return new CurrentDayPreparation(clock, app.today.loadDashboard, planning,
                app.today.settlePreviousPartialOccurrences, app.today.applyComboDecay,
                app.flows.activateReadyFlows, reschedule);
    }

    private void resetRolloverFixture() {
        database.close();
        id = 0;
        setUp();
    }

    private RolloverSnapshot exerciseRollover(boolean counterexample, boolean widget) {
        clock.date = today.minusDays(1);
        createQuantitativeTask(StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        assertEquals(OccurrenceState.OPEN, source.state);
        app.today.steps.recordRepetitionResult(step.id, 5);
        assertEquals(0, repository.rewards.xp());
        assertTrue(vesselXp(source.id, step.id) > 0);

        String widgetId = null;
        if (widget) {
            TaskId other = app.catalog.definitions.create(TaskDefinition.basic("Widget-Ziel",
                    TaskSlot.EVENING, Recurrence.ONCE, 1, 0, List.of()));
            app.today.materializeDue.execute();
            widgetId = repository.today.openOccurrence(other, TaskSlot.EVENING).id;
        }

        CurrentDayPreparation preparation;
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
            preparation = preparationAt(boundary, () -> { });
        } else {
            clock.date = today;
            preparation = app.currentDay(() -> { });
        }

        DashboardPresenter presenter = new DashboardPresenter(app.today.loadDashboard,
                DashboardTexts.projection(new AndroidUiTextProvider(ApplicationProvider.getApplicationContext())),
                preparation);
        if (widget) {
            if (counterexample) {
                new TaskActionHandler(app.today, presenter::prepare).handle(new Intent()
                        .setAction(TaskActionReceiver.COMPLETE)
                        .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, widgetId));
            } else {
                // Reference: same user action, then the regular stable-day preparation.
                app.today.occurrences.completeOccurrence(widgetId);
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
        return repository.rewards.rewardBookings(repository.allOccurrences().stream()
                        .map(row -> row.id).toList()).stream()
                .map(booking -> booking.id).sorted().toList();
    }

    private RolloverSnapshot rolloverSnapshot(Occurrence source, OccurrenceStep step) {
        Occurrence persisted = repository.today.findOccurrence(source.id);
        OccurrenceStep persistedStep = repository.steps.findOccurrenceStep(step.id);
        List<RewardBooking> bookings = repository.rewards.rewardBookings(source.id);
        int harvestXp = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .mapToInt(b -> b.xpDelta).sum();
        long harvestCount = bookings.stream().filter(b -> b.target == RewardBooking.Target.HEAD)
                .count();
        return new RolloverSnapshot(persisted.state, persisted.completedOn,
                persistedStep.done, persistedStep.repetitionProgress.repetitions(),
                harvestXp, harvestCount, repository.rewards.xp(),
                repository.occurrences(source.taskId).stream()
                        .filter(row -> !row.id.equals(source.id))
                        .map(row -> row.id + "|" + row.sourceKey + "|" + row.state)
                        .sorted().toList(),
                bookings.stream().map(b -> b.target + "|" + b.kind + "|" + b.occurrenceStepId
                        + "|" + b.xpDelta + "|" + b.comboPointDelta + "|" + b.bookedOn
                        + "|" + b.plannedXp).sorted().toList(),
                database.rewards().allCombos().stream().map(c -> c.ownerId + "|" + c.points
                        + "|" + c.settledThroughOn).sorted().toList(),
                repository.rewards.openComboObligations().stream()
                        .map(o -> o.id + "|" + o.occurrenceId).sorted().toList());
    }

    private record RolloverSnapshot(OccurrenceState sourceState, LocalDate completedOn,
                                    boolean stepDone, List<Integer> actuals, int harvestXp,
                                    long harvestCount, int totalXp, List<String> followUps,
                                    List<String> bookings, List<String> combos,
                                    List<String> openObligations) {}

    private void createQuantitativeTask(StepAmount amount) {
        TaskStepDefinition step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Menge", 0, amount, "");
        TaskDefinition task = new TaskDefinition("Quantitativ", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.singletonList(step));
        app.catalog.definitions.create(task);
        app.today.materializeDue.execute();
    }

    private int vesselXp(String occurrenceId, String stepId) {
        return repository.rewards.rewardBookings(occurrenceId).stream()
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

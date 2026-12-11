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
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.ToggleStep;
import de.thonktank.autosecretary.domain.usecase.RecordRepetitionResult;
import de.thonktank.autosecretary.domain.usecase.CorrectRepetitionResult;
import de.thonktank.autosecretary.domain.usecase.FinishStepForToday;
import de.thonktank.autosecretary.domain.usecase.SettlePreviousPartialOccurrences;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.DashboardUiMapper;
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
    private final java.util.List<androidx.sqlite.db.SimpleSQLiteQuery> obligationReads = Collections.synchronizedList(new java.util.ArrayList<>());

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (sql.startsWith("SELECT") && sql.contains("FROM combo_obligations"))
                        obligationReads.add(new androidx.sqlite.db.SimpleSQLiteQuery("EXPLAIN QUERY PLAN " + sql, args.toArray()));
                }, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        clock = new MutableClock(today);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
    }

    @After public void tearDown() { database.close(); }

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

        RewardReceipt stepReceipt = new ToggleStep(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id);
        assertEquals(2, stepReceipt.comboPointDelta);
        assertFalse(stepReceipt.transactionId.isEmpty());
        assertEquals(1, stepReceipt.bookings.size());
        assertEquals(RewardBooking.Target.VESSEL, stepReceipt.bookings.get(0).target);
        assertEquals(25, repository.today.rewardBookings(occurrence.id).stream()
                .filter(value -> step.id.equals(value.occurrenceStepId))
                .mapToInt(value -> value.xpDelta).sum());
        RewardReceipt harvest = commands.harvest.execute(occurrence.id);
        assertEquals(2, harvest.comboPointDelta);
        assertEquals(50, harvest.xp);
        assertEquals(50, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).nextDueOn);

        RewardReceipt undo = commands.undoOccurrence.execute(occurrence.id);
        assertEquals(-2, undo.comboPointDelta);
        assertEquals(-50, undo.xp);
        assertEquals(RewardBooking.Kind.REVERSAL, undo.bookings.get(0).kind);
        assertEquals(harvest.bookings.get(0).id, undo.bookings.get(0).reversesBookingId);
        assertEquals(0, repository.today.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(today.plusDays(1), repository.catalog.findTask(occurrence.taskId).nextDueOn);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        int afterOccurrenceUndo = repository.today.rewardBookings(occurrence.id).size();
        assertEquals(0, commands.undoOccurrence.execute(occurrence.id).xp);
        assertEquals(afterOccurrenceUndo, repository.today.rewardBookings(occurrence.id).size());
        RewardReceipt stepUndo = new ToggleStep(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id);
        assertEquals(-2, stepUndo.comboPointDelta);
        assertEquals(-25, stepUndo.xp);
        assertEquals(false, repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(6, repository.today.combo(step.comboOwnerId).points);
        assertEquals(3, repository.today.combo(ComboProgress.taskOwner(occurrence.taskId)).points);
        assertThrows(RuntimeException.class, () -> repository.today.insertRewardBooking(
                stepReceipt.bookings.get(0).reverse("duplicate-reversal", "duplicate-transaction",
                        today)));

        RewardReceipt recompleted = new ToggleStep(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id);
        assertEquals(25, recompleted.xp);
        assertNotEquals(stepReceipt.transactionId, recompleted.transactionId);
        assertEquals(25, new RoomRepositoryFixture(database).today.rewardBookings(occurrence.id).stream()
                .filter(value -> value.target == RewardBooking.Target.VESSEL)
                .mapToInt(value -> value.xpDelta).sum());
        assertEquals(25, repository.dashboard()
                .execute(today).tasks.get(0).earnedXp(step.id));
    }

    @Test public void restCompletionOnlyFillsBeforeSeparateHarvest() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                TaskDefinition.basic("Routine", TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, Arrays.asList("Eins", "Zwei")));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        RewardReceipt fill = commands.completeRemainingSteps.execute(occurrence.id);

        assertEquals(20, fill.xp);
        assertEquals(0, repository.today.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        for (OccurrenceStep step : repository.steps.occurrenceSteps(occurrence.id)) assertTrue(step.done);

        commands.harvest.execute(occurrence.id);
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

        RewardReceipt receipt = commands.complete.execute(occurrence.id);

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

        RewardReceipt receipt = commands.complete.execute(occurrence.id);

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

        RewardReceipt receipt = new ToggleStep(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id);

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

        RewardReceipt receipt = commands.complete.execute(occurrence.id);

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

    @Test public void oldResolvedObligationsDoNotEnterCompletionCorrectionUndoOrDecay() {
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<25000) "
                + "INSERT INTO combo_obligations(id,ownerId,taskId,kind,slot,scheduledOn,occurrenceId,state,resolvedOn) "
                + "SELECT 'history-'||n,?,?,'STEP','MORNING','2025-01-01',?,'RESOLVED','2025-01-01' FROM seq",
                new Object[]{step.comboOwnerId, occurrence.taskId.value, occurrence.id});
        assertEquals(1, repository.today.openComboObligations(step.comboOwnerId, occurrence.slot).size());
        assertQuantitativeBookings(occurrence, step);
        clock.date = today.plusDays(1);
        assertTrue(commands.applyComboDecay.execute());
        assertFalse(commands.applyComboDecay.execute());
        assertFalse(obligationReads.isEmpty());
        for (var query : obligationReads) {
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
        RecordRepetitionResult record = new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock);
        CorrectRepetitionResult correct = new CorrectRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock);

        assertEquals(5, record.execute(step.id, 5).xp);
        assertEquals(2, repository.today.combo(step.comboOwnerId).points);
        assertEquals(10, repository.today.rewardBookings(occurrence.id).get(0).plannedXp.intValue());

        assertEquals(10, correct.execute(step.id, 0, 15).xp);
        assertEquals(15, vesselXp(occurrence.id, step.id));
        assertTrue(repository.today.rewardBookings(occurrence.id).stream()
                .anyMatch(value -> value.kind == RewardBooking.Kind.STEP_ADJUSTMENT));

        assertEquals(-15, correct.execute(step.id, 0, 0).xp);
        assertEquals(0, vesselXp(occurrence.id, step.id));
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
    }

    @Test public void setXpUsesSumOfActualsAndMayExceedFullPlan() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        RecordRepetitionResult record = new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock);

        assertEquals(2, record.execute(step.id, 5).xp);
        assertEquals(3, record.execute(step.id, 10).xp);
        assertEquals(7, record.execute(step.id, 20).xp);
        assertEquals(12, vesselXp(occurrence.id, step.id));
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        de.thonktank.autosecretary.presentation.today.FocusTaskUiModel focus =
                new de.thonktank.autosecretary.presentation.DashboardUiMapper(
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
        createQuantitativeTask(ids, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        ComboPolicy[] selected = {new ComboPolicy(0, 1,
                ComboDecayTrigger.DAILY_OVERDUE)};
        ComboPolicySource source = () -> selected[0];

        assertEquals(5, new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock, source)
                .execute(step.id, 5).xp);
        selected[0] = new ComboPolicy(4, 1, ComboDecayTrigger.DAILY_OVERDUE);
        assertEquals(1, new CorrectRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock, source)
                .execute(step.id, 0, 6).xp);
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
        assertEquals(6, vesselXp(occurrence.id, step.id));
    }

    @Test public void explicitZeroCompletesWithoutXpButResolvesTheScheduledObligation() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.repetitions(10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        assertEquals(0, new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id, 0).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(OccurrenceState.COMPLETED,
                repository.today.findOccurrence(occurrence.id).state);
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());
        assertEquals(0, repository.today.combo(step.comboOwnerId).points);
        assertEquals(1, repository.today.resolvedComboObligations(step.comboOwnerId,
                occurrence.slot, occurrence.id, today).size());
        assertEquals(1, repository.today.resolvedComboObligations(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.slot, occurrence.id, today).size());

        OccurrenceStep restored = new RoomRepositoryFixture(database).steps.findOccurrenceStep(step.id);
        assertTrue(restored.done);
        assertEquals(Collections.singletonList(0), restored.repetitionProgress.repetitions());
        assertEquals(0, new RecordRepetitionResult(repository.catalog, repository.steps, repository.today,
                repository.transactions, clock).execute(step.id, 1).xp);
        assertEquals(0, new ToggleStep(repository.catalog, repository.steps, repository.today,
                repository.transactions, clock).execute(step.id).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertTrue(repository.today.rewardBookings(occurrence.id).isEmpty());
    }

    @Test public void finishForTodayPreservesPartialActualsAndRestFillsOnlyMissingSlots() {
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        createQuantitativeTask(ids, StepAmount.setsReps(3, 10));
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id, 5);

        new FinishStepForToday(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ComboPolicySource.defaults()).execute(step.id);
        OccurrenceStep early = repository.steps.findOccurrenceStep(step.id);
        assertTrue(early.done);
        assertEquals(Collections.singletonList(5),
                early.repetitionProgress.repetitions());

        new CorrectRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id, 0, 6);
        assertEquals(2, vesselXp(occurrence.id, step.id));

        // A fresh occurrence proves that "Rest erledigen" retains real input and fills the rest.
        commands.harvest.execute(occurrence.id);
        clock.date = today.plusDays(1);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence next = repository.today.openOccurrences().stream()
                .filter(value -> value.scheduledOn.equals(clock.date)).findFirst().get();
        OccurrenceStep nextStep = repository.steps.occurrenceSteps(next.id).get(0);
        new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(nextStep.id, 5);
        commands.completeRemainingSteps.execute(next.id);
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
        new RecordRepetitionResult(repository.catalog, repository.steps, repository.today, repository.transactions, clock).execute(step.id, 5);
        assertEquals(0, repository.today.xp());

        clock.date = today;
        SettlePreviousPartialOccurrences settle = new SettlePreviousPartialOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.transactions, clock, ComboPolicySource.defaults());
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
        TimerManager timers = new TimerManager(new RoomTimerSessionStore(database),
                new AndroidTimerScheduler(context), new TimerNotificationPublisher(context),
                new AndroidTimerClock(), Runnable::run, new AndroidAppLogger());
        app = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "id-" + ++id, ComboPolicySource.defaults(), timers);
        commands = app.today;
        clock.date = today.minusDays(1);
        createQuantitativeTask(() -> "id-" + ++id, StepAmount.setsReps(3, 10));
        Occurrence source = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(source.id).get(0);
        commands.recordRepetitionResult.execute(step.id, 5);
        assertTrue(vesselXp(source.id, step.id) > 0);
        timers.start(step.id, "Satzpause", TimerSession.Kind.REST, 3600);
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
        // Hold the first two callers after settlement but before acquiring the Room writer.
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
        var materialization = new MaterializeDueOccurrences(repository.catalog, repository.steps,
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
                new DashboardUiMapper(new AndroidUiTextProvider(context)), preparation);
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
        commands.recordRepetitionResult.execute(step.id, 5);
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
            // Only the materialization transaction gets this wrapper. The presenter has
            // already returned from settlement when the real Room write is entered.
            TransactionRunner boundary = new TransactionRunner() {
                private boolean crossed;
                @Override public <T> T inTransaction(Transaction<T> operation) {
                    return repository.transactions.inTransaction(() -> {
                        if (!crossed) {
                            crossed = true;
                            assertEquals(today.minusDays(1), clock.date);
                            clock.date = today;
                        }
                        return operation.execute();
                    });
                }
                @Override public void trackExecution(Owner owner, String ownerId) {
                    repository.transactions.trackExecution(owner, ownerId);
                }
            };
            materialization = new MaterializeDueOccurrences(repository.catalog, repository.steps,
                    repository.today, repository.placements, repository.flows, boundary,
                    clock, () -> "id-" + ++id);
        } else {
            clock.date = today;
        }

        DashboardPresenter presenter = new DashboardPresenter(clock, commands.loadDashboard,
                materialization, new DashboardUiMapper(new AndroidUiTextProvider(
                        ApplicationProvider.getApplicationContext())), commands.applyComboDecay,
                commands.settlePreviousPartialOccurrences, app.flows.activateReadyFlows, () -> { });
        if (widget) {
            if (counterexample) {
                new TaskActionHandler(commands, presenter::prepare).handle(new Intent()
                        .setAction(TaskActionReceiver.COMPLETE)
                        .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, widgetId));
            } else {
                // Reference: same user action, then the regular stable-day preparation.
                commands.complete.execute(widgetId);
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
        return repository.today.rewardBookings(repository.today.allOccurrences().stream()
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
                repository.today.occurrences(source.taskId).stream()
                        .filter(row -> !row.id.equals(source.id))
                        .map(row -> row.id + "|" + row.sourceKey + "|" + row.state)
                        .sorted().toList(),
                bookings.stream().map(b -> b.target + "|" + b.kind + "|" + b.occurrenceStepId
                        + "|" + b.xpDelta + "|" + b.comboPointDelta + "|" + b.bookedOn
                        + "|" + b.plannedXp).sorted().toList(),
                repository.today.combos().stream().map(c -> c.ownerId + "|" + c.points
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

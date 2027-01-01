package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.agent.AssistantDay;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.testing.ReferenceLedger;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepNote;
import de.thonktank.autosecretary.domain.usecase.RemoveTodayStep;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.testing.StepTestFixtures;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class StepExecutionReadTest {
    private final LocalDate day = LocalDate.of(2026, 8, 18);
    private final RoomTrace trace = RoomTrace.allThreads();
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private TodayUseCases commands;
    private Occurrence occurrence;
    private OccurrenceStep plain, sets, reps;
    private int id;

    private List<RoomTrace.Statement> reads() {
        return trace.reads().stream().filter(q -> q.sql().contains("reward_bookings")
                || q.sql().contains("task_steps") || q.sql().contains("occurrence_steps")
                || q.sql().contains("repetition_results")).toList();
    }

    @Before public void setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        var app = new ApplicationUseCaseComposition(database, new Clock() {
            public LocalDate today() { return day; }
            public java.time.LocalTime time() { return java.time.LocalTime.NOON; }
        }, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        commands = app.today;
        var task = app.catalog.definitions.create(new TaskDefinition("Routine", 10, TaskSlot.MORNING,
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

    @Test public void appendReadsOnlyIndependentPositionMaximaAndReplaySkipsBoth() {
        var db = database.getOpenHelper().getWritableDatabase();
        commands.steps.recordRepetitionResult(sets.id, 4);
        db.execSQL("UPDATE task_steps SET position=12 WHERE id=?", new Object[]{plain.sourceTemplateId});
        db.execSQL("UPDATE occurrence_steps SET position=7 WHERE id=?", new Object[]{sets.id});
        var input = StepTestFixtures.definition(null, 0, "Neu", 0, StepAmount.none(), "");
        trace.clear();
        assertTrue(commands.addTodayStep.executeOnce("append", occurrence.id, input));
        var measured = reads().stream().map(RoomTrace.Statement::sql).toList();
        assertEquals(2, measured.size());
        assertTrue(measured.toString(), measured.stream().allMatch(sql -> sql.contains("MAX(position)")));
        assertEquals(13, repository.stepTemplates.templates(occurrence.taskId).get(3).position);
        assertEquals(8, repository.steps.occurrenceSteps(occurrence.id).get(3).position);

        trace.clear();
        assertTrue(commands.addTodayStep.executeOnce("append", occurrence.id, input));
        assertTrue(reads().isEmpty());
    }

    @Test public void editorChecksProgressAndTimersWithIndexedExistenceInOneReadEvenForOrphans() {
        var db = database.getOpenHelper().getWritableDatabase();
        // A non-contiguous result still protects a prescription, even if restoration ignores it.
        db.execSQL("INSERT INTO repetition_results(stepId,slotIndex,actualRepetitions) VALUES (?,7,0)",
                new Object[]{sets.id});
        assertTrue(repository.steps.occurrenceSteps(occurrence.id).get(1).repetitionProgress.results.isEmpty());
        trace.clear();
        assertTrue(commands.editStep.load(sets.id).prescriptionProtected);
        assertEquals(1, reads().size());
        var plan = reads().get(0).plan(database);
        assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_occurrence_steps_flowRunStepId")));
        assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_timer_sessions_stepId")));
        assertFalse(plan.toString(), plan.stream().anyMatch(line -> line.contains("SCAN r ")
                || line.contains("SCAN s ") || line.contains("SCAN timer ")));
        trace.clear();
        assertEquals(RemoveTodayStep.Result.PROTECTED, commands.removeTodayStep.execute(sets.id));
        assertEquals(1, reads().size());
        database.stepTemplates().deleteTemplate(sets.sourceTemplateId);
        trace.clear();
        assertTrue(commands.editStep.open(sets.id) instanceof StepNote);
        assertEquals(1, reads().size());
    }

    @Test public void resultsOnlyChangeTheStoredFlagOnCompletionOrLegacyRepair() {
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("CREATE TRIGGER reject_same_flag BEFORE UPDATE OF done ON occurrence_steps "
                + "WHEN OLD.done=NEW.done BEGIN SELECT RAISE(ABORT,'unchanged flag'); END");
        commands.steps.recordRepetitionResult(sets.id, 4);
        commands.steps.correctRepetitionResult(sets.id, 0, 3);
        assertFalse(database.steps().occurrenceStep(sets.id).done);
        commands.steps.recordRepetitionResult(sets.id, 5);
        assertTrue(database.steps().occurrenceStep(sets.id).done);
        commands.steps.correctRepetitionResult(sets.id, 1, 6);
        db.execSQL("UPDATE occurrence_steps SET done=0 WHERE id=?", new Object[]{sets.id});
        assertTrue(repository.steps.findOccurrenceStep(sets.id).done);
        commands.steps.correctRepetitionResult(sets.id, 0, 7);
        assertTrue(database.steps().occurrenceStep(sets.id).done);
        assertEquals(List.of(7, 6), repository.steps.findOccurrenceStep(sets.id).repetitionProgress.repetitions());
    }

    @Test public void singleCommandsReadOneStepAndUseItsIndexEvenWithLongSiblingHistory() {
        seedCorrections();
        trace.clear();
        assertEquals(10, commands.steps.toggleStep(plain.id).xp);
        assertEquals(-10, commands.steps.toggleStep(plain.id).xp);
        assertEquals(5, commands.steps.recordRepetitionResult(sets.id, 5).xp);
        assertEquals(-2, commands.steps.correctRepetitionResult(sets.id, 0, 3).xp);
        var last = commands.steps.recordRepetitionResult(sets.id, 5);
        assertTrue(last.step.done);
        assertEquals(List.of(3, 5), last.step.repetitionProgress.repetitions());
        assertEquals(5, last.xp);
        var measured = reads();
        assertEquals(5, measured.stream().filter(q -> q.sql().contains("SELECT * FROM occurrence_steps")).count());
        assertEquals(5, measured.stream().filter(q -> q.sql().contains("SELECT * FROM repetition_results")).count());
        var ledgerReads = measured.stream().filter(q -> q.sql().contains("FROM reward_bookings")).toList();
        assertEquals(5, ledgerReads.size());
        for (var query : ledgerReads) {
            var plan = query.plan(database);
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
        assertNull(repository.rewards.activeStepOriginal(sets));
        assertEquals(-2, repository.rewards.vesselXp(occurrence.id));
        assertMatchesLedger(sets);
        var retained = new RewardBooking("retained", "tx", occurrence.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.STEP_ADJUSTMENT, RewardBooking.Target.VESSEL, 6, 1, day.plusDays(1), null, 12);
        repository.insertBookingRow(retained);
        repository.insertBookingRow(new RewardBooking("elsewhere", "tx", other.id, sets.id, sets.comboOwnerId,
                RewardBooking.Kind.REVERSAL, RewardBooking.Target.VESSEL, -6, -1, day.plusDays(2), retained.id, 17));
        assertMatchesLedger(sets);
        assertEquals(retained.id, repository.rewards.activeStepOriginal(sets).id);
        assertEquals(Integer.valueOf(12), repository.rewards.stepBalance(sets).plannedXp);
        assertMatchesLedger(plain);
    }

    @Test public void completionAndHarvestReadOneGroupForTwoThousandCorrectionsAndUndoOnlyItsOriginal() {
        seedCorrections();
        trace.clear();
        assertEquals(1, database.rewards().completionLedgers(List.of(occurrence.id)).size());
        assertEquals(2000L, database.rewards().harvestBalance(occurrence.id).vessel);
        assertEquals(2, reads().size());
        for (var query : reads()) {
            var plan = query.plan(database);
            assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_effectiveOccurrenceId")));
            assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_reversesBookingId")));
            assertFalse(plan.toString(), plan.stream().anyMatch(line -> line.startsWith("SCAN ")));
        }
        assertMatchesLedger(reps);
        trace.clear();
        var harvest = commands.occurrences.harvestOccurrence(occurrence.id);
        assertEquals(2000, harvest.xp);
        var undo = commands.occurrences.undoOccurrence(occurrence.id);
        assertEquals(-2000, undo.xp);
        assertEquals(harvest.bookings.get(0).id, undo.bookings.get(0).reversesBookingId);
        var queries = reads().stream().map(RoomTrace.Statement::sql)
                .filter(sql -> sql.contains("FROM reward_bookings")).toList();
        assertEquals(3, queries.size());
        assertEquals(2, queries.stream().filter(sql -> sql.contains(" AS completionId")).count());
        assertEquals(1, queries.stream().filter(sql -> sql.contains("FROM reward_bookings WHERE id")).count());
    }

    @Test public void settlementUsesLastSurvivorPerStepAndUndoExcludesPartialHarvestAndDecay() {
        assertMatchesLedger(plain);
        for (String id : List.of("b", "c", "z")) {
            var original = new RewardBooking(id, "tx", occurrence.id, null, "task",
                    RewardBooking.Kind.LEGACY_COMPLETION, RewardBooking.Target.HEAD, 1, 0, day, null);
            repository.insertBookingRow(original);
            if (id.equals("z")) repository.insertBookingRow(original.reverse("a", "undo", day));
        }
        repository.insertBookingRow(new RewardBooking("partial", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 3, 0, day.plusDays(1), null, 2));
        repository.insertBookingRow(new RewardBooking("decay", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.COMBO_DECAY, RewardBooking.Target.HEAD, 0, -1, day.plusDays(1), null));
        for (int i = 0; i <= 2; i++) {
            var step = new RewardBooking("step-" + i, "tx", occurrence.id, plain.id, plain.comboOwnerId,
                    RewardBooking.Kind.STEP_ADJUSTMENT, RewardBooking.Target.VESSEL, 4, 1, day.plusDays(i), null, 8 + i);
            repository.insertBookingRow(step);
            if (i == 2) repository.insertBookingRow(step.reverse("cancel", "undo", day.plusDays(i)));
        }
        var ledger = repository.rewards.completionLedger(occurrence.id);
        assertEquals("c", ledger.balance.activeCompletionId);
        assertFalse(ledger.hasActiveStepBookingOn(day));
        assertTrue(ledger.hasActiveStepBookingOn(day.plusDays(1)));
        assertFalse(ledger.hasActiveStepBookingOn(day.plusDays(2)));
        assertMatchesLedger(plain);
        repository.insertBookingRow(new RewardBooking("legacy", "tx", occurrence.id, null, "old",
                RewardBooking.Kind.LEGACY_STEP, RewardBooking.Target.VESSEL, 1, 0, day, null));
        assertMatchesLedger(plain);
    }

    private void seedCorrections() {
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("WITH RECURSIVE seq(i) AS (VALUES(1) UNION ALL SELECT i+1 FROM seq WHERE i<2000) "
                + "INSERT INTO reward_bookings(id,transactionId,occurrenceId,effectiveOccurrenceId,"
                + "occurrenceStepId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn,plannedXp) "
                + "SELECT 'old-'||i,'tx',?,?,?,?,'STEP_ADJUSTMENT','VESSEL',1,0,'2026-01-01',7 FROM seq",
                new Object[]{occurrence.id, occurrence.id, reps.id, reps.comboOwnerId});
    }

    @Test public void dashboardReturnsOneGroupForTwoThousandCorrectionsAndUsesOwnerAndPlanIndexes() {
        seedCorrections();
        trace.clear();
        var card = commands.loadDashboard.execute(day).tasks.get(0);
        assertEquals(2000, card.earnedXp(reps.id));
        assertEquals(2000, card.remainingVesselXp);
        assertEquals(7, card.plannedXp(reps.id, 42));
        var rewards = reads().stream().filter(q -> q.sql().contains("reward_bookings")).toList();
        assertEquals(1, rewards.size());
        var plan = rewards.get(0).plan(database);
        assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_effectiveOccurrenceId")));
        assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_occurrenceStepId")));
        assertFalse(plan.toString(), plan.stream().anyMatch(line -> line.contains("SCAN b") || line.contains("SCAN p")));
        assertEquals(1, database.rewards().displayRewards(List.of(occurrence.id)).size());
        trace.clear();
        assertEquals(1, database.rewards().stepPreviews(List.of(reps.id)).size());
        plan = reads().get(0).plan(database);
        assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("index_reward_bookings_reversesBookingId")));
        assertFalse(plan.toString(), plan.stream().anyMatch(line -> line.contains("SCAN b") || line.contains("SCAN r")));
    }

    @Test public void cardAndOfferMatchLedgerWithWideHarvestAndDistinctDisplayAndVesselPlans() {
        repository.insertBookingRow(new RewardBooking("step", "tx", occurrence.id, plain.id, plain.comboOwnerId,
                RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, Integer.MAX_VALUE, 2, day, null, 10));
        repository.insertBookingRow(new RewardBooking("extra", "tx", occurrence.id, null, "legacy",
                RewardBooking.Kind.LEGACY_STEP, RewardBooking.Target.VESSEL, 15, 0, day, null));
        repository.insertBookingRow(new RewardBooking("partial", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 23, 1, day, null, 20));
        repository.insertBookingRow(new RewardBooking("z", "tx", occurrence.id, plain.id, plain.comboOwnerId,
                RewardBooking.Kind.LEGACY_COMPLETION, RewardBooking.Target.HEAD, 2, 0, day, null, 14));
        repository.insertBookingRow(new RewardBooking("later", "tx", occurrence.id, plain.id, plain.comboOwnerId,
                RewardBooking.Kind.STEP_ADJUSTMENT, RewardBooking.Target.VESSEL, -1, 0, day.plusDays(1), null));
        var card = commands.loadDashboard.execute(day).tasks.get(0);
        assertEquals(Integer.MAX_VALUE - 6, card.remainingVesselXp);
        assertEquals(14, card.plannedXp(plain.id, 42));
        assertEquals(42, card.plannedXp(sets.id, 42));
        assertEquals(10, repository.rewards.stepPreviews(List.of(plain.id)).get(plain.id).balance.plannedXp.intValue());
        assertMatchesLedger(plain);
    }

    @Test public void historyReadsOnlyNetHeadXpEvenWithResultsAndTwoThousandCorrections() {
        commands.steps.recordRepetitionResult(sets.id, 4);
        seedCorrections();
        var original = new RewardBooking("original", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.ROUTINE_HARVEST, RewardBooking.Target.HEAD, 40, 0, day, null);
        repository.insertBookingRow(original);
        repository.insertBookingRow(original.reverse("undo", "undo-tx", day));
        repository.insertBookingRow(new RewardBooking("partial", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 7, 0, day.minusDays(1), null, 5));
        repository.insertBookingRow(new RewardBooking("moved", "tx", "source", occurrence.id, plain.id,
                plain.comboOwnerId, RewardBooking.Kind.LEGACY_COMPLETION, RewardBooking.Target.HEAD, 12, 0, day, null, 9));
        repository.today.updateOccurrenceState(occurrence.endForToday(day));

        trace.clear();
        var dashboard = commands.loadDashboard.execute(day);
        assertTrue(dashboard.tasks.isEmpty());
        assertTrue(dashboard.combos.isEmpty());
        assertEquals(1, dashboard.history.size());
        var row = dashboard.history.get(0);
        assertEquals(occurrence.id, row.occurrence.id);
        assertEquals(19, row.awardedXp);
        assertTrue(row.undoAvailable);
        assertEquals(1, reads().size());
        var query = reads().get(0);
        assertTrue(query.sql().contains("SUM(xpDelta)"));
        assertFalse(query.sql().contains("occurrenceStepId"));
        var plan = query.plan(database);
        assertTrue(plan.toString(), plan.stream().anyMatch(line ->
                line.contains("SEARCH") && line.contains("index_reward_bookings_effectiveOccurrenceId")));
    }

    @Test public void historyGroupsByExecutionAcrossBindLimitAndBoundsOnlyTheFinalSum() {
        repository.today.updateOccurrenceState(occurrence.complete(day));
        for (int i = 1; i <= 1000; i++)
            repository.today.insertOccurrence(new Occurrence("past-" + i, occurrence.taskId, day.minusDays(i),
                    OccurrenceState.COMPLETED, i, day));
        for (int i = 0; i < 2; i++)
            repository.insertBookingRow(new RewardBooking("large-" + i, "tx", "past-1000", null, "task",
                    RewardBooking.Kind.LEGACY_COMPLETION, RewardBooking.Target.HEAD, Integer.MAX_VALUE, 0, day, null));
        repository.insertBookingRow(new RewardBooking("negative", "tx", "past-999", null, "task",
                RewardBooking.Kind.REVERSAL, RewardBooking.Target.HEAD, -5, 0, day, "gone"));
        repository.insertBookingRow(new RewardBooking("current", "tx", occurrence.id, null, "task",
                RewardBooking.Kind.SINGLE_COMPLETION, RewardBooking.Target.HEAD, 17, 0, day, null));

        trace.clear();
        var history = commands.loadDashboard.execute(day).history;
        assertEquals(1001, history.size());
        assertEquals(Integer.MAX_VALUE, history.get(0).awardedXp);
        assertEquals(0, history.get(1).awardedXp);
        assertEquals(0, history.get(2).awardedXp);
        assertEquals(17, history.get(1000).awardedXp);
        assertEquals(2, reads().size());
        assertTrue(reads().stream().allMatch(q -> q.bindCount() <= 999));
    }

    @Test public void displayAndOfferBatchesDeduplicateAcrossTheSqliteLimit() {
        commands.steps.toggleStep(plain.id);
        var ids = new ArrayList<String>();
        for (int i = 0; i < 1000; i++) ids.add("absent-" + i);
        ids.addAll(List.of(occurrence.id, plain.id, occurrence.id, plain.id));
        trace.clear();
        assertTrue(repository.rewards.completionLedgers(List.of()).isEmpty());
        assertTrue(repository.rewards.displayRewards(List.of()).isEmpty());
        assertTrue(repository.rewards.stepPreviews(List.of()).isEmpty());
        assertTrue(reads().isEmpty());
        assertEquals(10, repository.rewards.displayRewards(ids).get(occurrence.id).earnedXp(plain.id));
        assertTrue(repository.rewards.stepPreviews(ids).get(plain.id).hasActiveOriginal);
        assertEquals(10, repository.rewards.completionLedgers(ids).get(occurrence.id).balance.harvestBasisXp());
        assertEquals(6, reads().size());
        assertTrue(reads().stream().allMatch(q -> q.bindCount() <= 999));
    }

    private void assertMatchesLedger(OccurrenceStep step) {
        var ledger = new ReferenceLedger(repository.rewards.rewardBookings(step.occurrenceId));
        var completion = repository.rewards.completionLedger(step.occurrenceId);
        for (var balance : List.of(completion.balance, repository.rewards.harvestBalance(step.occurrenceId))) {
            assertEquals(ledger.netVesselXp(), balance.netVesselXp());
            assertEquals(ledger.remainingVesselXp(), balance.harvestBasisXp());
            var original = ledger.activeCompletionOriginal();
            assertEquals(original == null ? null : original.id, balance.activeCompletionId);
        }
        for (int i = 0; i <= 2; i++)
            assertEquals(ledger.hasActiveStepBookingOn(day.plusDays(i)), completion.hasActiveStepBookingOn(day.plusDays(i)));
        assertEquals(ledger.activeStepOriginal(step.id) != null, completion.hasActiveStep(step.id));
        assertEquals(ledger.stepVesselXp(step.id), completion.stepBalance(step.id).xp);
        assertEquals(ledger.stepVesselCombo(step.id), completion.stepBalance(step.id).combo);
        assertEquals(ledger.stepVesselPlan(step.id), completion.stepBalance(step.id).plannedXp);
        var card = commands.loadDashboard.execute(day).tasks.stream()
                .filter(row -> row.occurrence.id.equals(step.occurrenceId)).findFirst().orElseThrow();
        assertEquals(ledger.netHeadXp(), repository.rewards.historyXp(List.of(step.occurrenceId))
                .getOrDefault(step.occurrenceId, 0L).longValue());
        assertEquals(ledger.collectedStepXp(), card.collectedStepXp);
        assertEquals(ledger.remainingVesselXp(), card.remainingVesselXp);
        assertEquals(Math.max(0, ledger.stepVesselXp(step.id)), card.earnedXp(step.id));
        assertEquals(ledger.display().plannedXp(step.id, 42), card.plannedXp(step.id, 42));
        var preview = repository.rewards.stepPreviews(List.of(step.id)).getOrDefault(step.id, RewardLedger.StepPreview.EMPTY);
        assertEquals(ledger.activeStepOriginal(step.id) != null, preview.hasActiveOriginal);
        assertEquals(ledger.stepVesselXp(step.id), preview.balance.xp);
        assertEquals(ledger.stepVesselCombo(step.id), preview.balance.combo);
        assertEquals(ledger.stepVesselPlan(step.id), preview.balance.plannedXp);
        var actual = repository.rewards.stepBalance(step);
        assertEquals(ledger.stepVesselXp(step.id), actual.xp);
        assertEquals(ledger.stepVesselCombo(step.id), actual.combo);
        assertEquals(ledger.stepVesselPlan(step.id), actual.plannedXp);
        var original = ledger.activeStepOriginal(step.id);
        var selected = repository.rewards.activeStepOriginal(step);
        assertEquals(original == null ? null : original.id, selected == null ? null : selected.id);
    }

    @Test public void assistantOmitsCompletedResultsDespiteStaleFlagAfterPartialDeferral() {
        assertTrue(commands.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, plain.id));
        database.getOpenHelper().getWritableDatabase().execSQL(
                "INSERT INTO repetition_results VALUES(?,0,0)", new Object[]{reps.id});
        assertFalse(database.steps().occurrenceStep(reps.id).done);

        var agenda = commands.loadDashboard.agenda(day);
        assertEquals(1, agenda.items.size());
        var visible = agenda.items.get(0).steps;
        assertEquals(List.of(sets.id, reps.id), visible.stream().map(step -> step.id).toList());
        assertFalse(visible.get(0).done);
        assertTrue(visible.get(1).done);
        assertEquals(List.of("B"), AssistantDay.from(agenda, null).items.get(0).openSteps);
    }

    @Test public void zeroClosureUsesCanonicalOpenSlotsIncludingLegacyFlagsAndGaps() {
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE occurrence_steps SET done=1 WHERE id=?", new Object[]{plain.id});
        db.execSQL("INSERT INTO repetition_results VALUES(?,0,0),(?,2,0)", new Object[]{sets.id, sets.id});
        var initial = repository.steps.occurrenceSteps(occurrence.id);
        assertEquals(List.of(0), initial.get(1).repetitionProgress.repetitions());
        assertTrue(initial.get(2).repetitionProgress.results.isEmpty());
        assertTrue(ShadowLog.getLogsForTag("RoomExecutionStepRepository").stream().anyMatch(log ->
                log.type == android.util.Log.WARN && log.msg.equals(
                        "Ignoring non-contiguous result for " + sets.id + " at slot 2")));
        assertEquals(List.of(sets.id, reps.id), repository.steps.stepOrder(occurrence.id).openStepIds());
        commands.steps.recordRepetitionResult(reps.id, 0);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        db.execSQL("UPDATE occurrence_steps SET done=0 WHERE id=?", new Object[]{reps.id});
        assertEquals(List.of(sets.id), repository.steps.stepOrder(occurrence.id).openStepIds());
        commands.steps.recordRepetitionResult(sets.id, 0);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertFalse(repository.steps.hasOpenSteps(occurrence.id));
        assertEquals(0, repository.rewards.xp());
        assertEquals(List.of(0, 1), database.steps().repetitionResults(sets.id).stream()
                .map(row -> row.slotIndex).toList());
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());

        trace.clear();
        var undo = commands.occurrences.undoOccurrence(occurrence.id);
        assertTrue(undo.bookings.isEmpty());
        assertTrue(trace.writesTo("reward_bookings").isEmpty());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertFalse(database.steps().occurrenceStep(reps.id).done);
        var restored = repository.steps.occurrenceSteps(occurrence.id);
        assertTrue(restored.stream().allMatch(step -> step.done));
        assertEquals(List.of(0, 0), restored.get(1).repetitionProgress.repetitions());
        assertEquals(List.of(0), restored.get(2).repetitionProgress.repetitions());
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());
    }

    @Test public void moveAndPlannedAdvanceReadOnlyPositionsOutsideTheChosenStep() {
        trace.clear();
        var moved = commands.moveTodayStep.execute(reps.id, plain.id);
        assertEquals(List.of(reps.id, plain.id, sets.id), moved.openStepIds);
        var advanced = commands.steps.advanceStepWithPlannedResult(sets.id);
        assertEquals(List.of(sets.id, reps.id, plain.id), advanced.openStepIds);
        var measured = reads();
        assertEquals(2, measured.stream().filter(q -> q.sql().contains("SELECT s.id, s.position")).count());
        assertEquals(1, measured.stream().filter(q -> q.sql().contains("SELECT * FROM occurrence_steps")).count());
        assertEquals(1, measured.stream().filter(q -> q.sql().contains("SELECT * FROM repetition_results")).count());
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

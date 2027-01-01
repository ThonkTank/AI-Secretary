package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory.Count;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.testing.StepTestFixtures;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveResult;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.domain.steps.TransferTaskSteps;
import de.thonktank.autosecretary.domain.steps.StepMoveRequest;
import de.thonktank.autosecretary.domain.steps.StepTransferResult;
import de.thonktank.autosecretary.domain.steps.StepSwapRequest;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TaskManagementFeatureRobolectricTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 20);
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private TransferTaskSteps transfers;
    private SequenceIds ids;

    private final RoomTrace trace = RoomTrace.scoped();

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        ids = new SequenceIds();
        Clock clock = new Clock() {
            @Override public LocalDate today() { return TODAY; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock, ids, ComboPolicySource.defaults());
        transfers = app.catalog.transferTaskSteps;
    }

    @After public void tearDown() { database.close(); }

    @Test public void movingOneMultiTimePlacementKeepsTheOtherAndMovesOpenTodayRow() {
        create("Routine", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Schritt"));
        Task task = repository.catalog.allTasks().get(0);
        repository.catalog.insertScheduleEntries(Arrays.asList(
                new TaskScheduleEntry(ids.nextId(), task.id, TaskSlot.EVENING, 2_048)));
        app.today.materializeDue.execute();
        TaskScheduleEntry morning = repository.catalog.scheduleEntries(task.id).stream()
                .filter(value -> value.slot == TaskSlot.MORNING).findFirst().orElseThrow();

        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER no_replacement BEFORE INSERT ON task_schedule_entries "
                + "BEGIN SELECT RAISE(ABORT,'replacement'); END");
        sql.execSQL("CREATE TRIGGER same_owner BEFORE UPDATE OF id, taskId ON task_schedule_entries "
                + "BEGIN SELECT RAISE(ABORT,'identity write'); END");
        app.catalog.moveScheduleEntry
                .execute(move(morning.id, TaskSlot.MIDDAY, null));

        assertTrue(repository.catalog.scheduleEntries(task.id).stream()
                .anyMatch(value -> value.slot == TaskSlot.MIDDAY));
        assertTrue(repository.catalog.scheduleEntries(task.id).stream()
                .anyMatch(value -> value.slot == TaskSlot.EVENING));
        assertTrue(repository.today.openOccurrences().stream()
                .anyMatch(value -> value.slot == TaskSlot.MIDDAY));
        assertEquals(ScheduleMoveResult.REJECTED_DUPLICATE_SLOT,
                app.catalog.moveScheduleEntry.execute(
                        move(morning.id, TaskSlot.EVENING, null)));

        var moved = repository.today.openOccurrence(task.id, TaskSlot.MIDDAY);
        var step = repository.steps.occurrenceSteps(moved.id).get(0);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER protect_placement BEFORE UPDATE OF id, taskId, scheduledOn, slot, sortOrder, "
                        + "kind, sourceKey, flowRunId, flowExecutionSequence ON occurrences "
                        + "BEGIN SELECT RAISE(ABORT,'status change only'); END");
        var execution = app.today;
        var owner = ComboProgress.taskOwner(task.id);
        for (int attempt = 0; attempt < 2; attempt++) {
            execution.occurrences.completeOccurrence(moved.id);
            for (String account : List.of(owner, step.comboOwnerId)) {
                assertTrue(repository.openComboObligations(account, TaskSlot.MORNING).isEmpty());
                assertEquals(1, repository.resolvedComboObligations(account, TaskSlot.MORNING,
                        moved.id, TODAY).size());
            }
            if (attempt == 0) {
                execution.occurrences.undoOccurrence(moved.id);
                execution.steps.toggleStep(step.id);
                for (String account : List.of(owner, step.comboOwnerId))
                    assertEquals(1, repository.openComboObligations(account, TaskSlot.MORNING).size());
            }
        }
        app.today.applyComboDecay.execute(TODAY.plusDays(1));
        assertTrue(repository.rewards.openComboObligations().stream().allMatch(row -> row.slot == TaskSlot.EVENING));
    }

    @Test public void newPlacementCannotReplaceAnOccupiedSlotOrAnotherTasksIdentity() {
        var definitions = app.catalog.definitions;
        var task = definitions.create(TaskDefinition.basic("Erste", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        var other = definitions.create(TaskDefinition.basic("Zweite", TaskSlot.EVENING, Recurrence.DAILY, 1, 0, List.of()));
        var original = repository.catalog.scheduleEntries(task).get(0);
        for (var duplicate : List.of(new TaskScheduleEntry("duplicate", task, original.slot, 10),
                new TaskScheduleEntry(original.id, other, TaskSlot.MIDDAY, 20))) {
            org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException.class,
                    () -> repository.catalog.insertScheduleEntries(List.of(duplicate)));
            assertEquals(task, repository.catalog.findScheduleEntry(original.id).taskId);
            assertEquals(original.displayOrder, repository.catalog.findScheduleEntry(original.id).displayOrder);
            assertEquals(2, repository.catalog.scheduleEntries().size());
        }
    }

    @Test public void orderReconciliationGroupsBacklogsAndOnlyWritesChangedOpenRanks() {
        var definitions = app.catalog.definitions;
        var first = definitions.create(TaskDefinition.basic("Erste", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        var second = definitions.create(TaskDefinition.basic("Zweite", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        var rows = new java.util.ArrayList<Occurrence>();
        for (int i = 0; i < 1_100; i++)
            rows.add(new Occurrence("old-" + i, first, TODAY.minusDays(i), OccurrenceState.OPEN,
                    i == 0 ? 2 : 1, null));
        rows.add(new Occurrence("second", second, TODAY, OccurrenceState.OPEN, 2, null));
        rows.add(new Occurrence("history", first, TODAY.minusDays(1200), OccurrenceState.COMPLETED, 7, TODAY));
        repository.today.insertOccurrences(rows);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER keep_identity BEFORE UPDATE OF id, taskId, scheduledOn, slot, kind, "
                + "sourceKey, flowRunId, flowExecutionSequence, state, completedOn ON occurrences "
                + "BEGIN SELECT RAISE(ABORT,'rank only'); END");
        sql.execSQL("CREATE TRIGGER keep_correct BEFORE UPDATE ON occurrences "
                + "WHEN OLD.id IN ('old-0','history') BEGIN SELECT RAISE(ABORT,'unnecessary write'); END");
        var request = move(repository.catalog.scheduleEntries(second).get(0).id, TaskSlot.MORNING,
                repository.catalog.scheduleEntries(first).get(0).id);
        var command = app.catalog.moveScheduleEntry;
        for (int attempt = 0; attempt < 2; attempt++) {
            assertEquals(ScheduleMoveResult.MOVED, trace.measure(() -> command.execute(request)));
            assertEquals(attempt == 0 ? 2 : 0, trace.writesTo("occurrences").size());
            assertTrue(trace.writesTo("occurrences").stream().allMatch(q -> q.sql().startsWith("UPDATE")));
            assertEquals(2, repository.today.openOrders(TaskSlot.MORNING).size());
            assertEquals(1, repository.today.findOccurrence("second").sortOrder);
            assertEquals(7, repository.today.findOccurrence("history").sortOrder);
            assertEquals(1_100, repository.occurrences(first).stream().filter(row -> row.sortOrder == 2).count());
        }
    }

    @Test public void movingOldestLeavesAnOrderedTailAndRollsBackOnFailure() {
        var task = app.catalog.definitions.create(TaskDefinition.basic(
                "Routine", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        var entry = repository.catalog.scheduleEntries(task).get(0);
        var command = app.catalog.moveScheduleEntry;
        var request = move(entry.id, TaskSlot.EVENING, null);
        var oldest = new Occurrence("oldest", task, TODAY.minusDays(3), OccurrenceState.OPEN, 7, null);
        repository.today.insertOccurrences(List.of(oldest,
                new Occurrence("newer", task, TODAY, OccurrenceState.OPEN, 8, null),
                new Occurrence("older", task, TODAY.minusDays(1), OccurrenceState.OPEN, 8, null),
                Occurrence.flowStep("flow", task, TODAY, TaskSlot.MORNING, 8, "run", 2)));
        var conflict = new Occurrence("conflict", task, oldest.scheduledOn, TaskSlot.EVENING,
                OccurrenceState.COMPLETED, 2, TODAY);
        repository.today.insertOccurrence(conflict);
        assertEquals(ScheduleMoveResult.REJECTED_TODAY_SLOT_OCCUPIED, command.execute(request));
        assertEquals(TaskSlot.MORNING, repository.catalog.findScheduleEntry(entry.id).slot);
        database.occurrences().deleteOccurrence(conflict.id);

        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER stop_tail BEFORE UPDATE ON occurrences WHEN OLD.id='newer' "
                + "BEGIN SELECT RAISE(ABORT,'stop tail'); END");
        org.junit.Assert.assertThrows(RuntimeException.class, () -> command.execute(request));
        assertEquals(TaskSlot.MORNING, repository.catalog.findScheduleEntry(entry.id).slot);
        assertEquals(TaskSlot.MORNING, repository.today.findOccurrence(oldest.id).slot);
        assertTrue(repository.occurrences(task).stream().allMatch(row -> row.sortOrder >= 7));
        sql.execSQL("DROP TRIGGER stop_tail");
        assertEquals(ScheduleMoveResult.MOVED, command.execute(request));
        var moved = repository.today.findOccurrence(oldest.id);
        assertEquals(TaskSlot.EVENING, moved.slot);
        assertEquals(1, moved.sortOrder);
        assertEquals(oldest.sourceKey, moved.sourceKey);
        assertEquals(1, repository.today.findOccurrence("older").sortOrder);
        assertEquals(2, repository.today.findOccurrence("flow").sortOrder);
        assertEquals(3, repository.today.findOccurrence("newer").sortOrder);
    }

    @Test public void reorderingOneSlotAlsoReordersItsOpenTodayRows() {
        create("Erste", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("A"));
        create("Zweite", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("B"));
        app.today.materializeDue.execute();
        Task first = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Erste")).findFirst().orElseThrow();
        Task second = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Zweite")).findFirst().orElseThrow();
        TaskScheduleEntry firstEntry = repository.catalog.scheduleEntries(first.id).get(0);
        TaskScheduleEntry secondEntry = repository.catalog.scheduleEntries(second.id).get(0);

        app.catalog.moveScheduleEntry.execute(
                move(secondEntry.id, TaskSlot.MORNING, firstEntry.id));

        assertTrue(repository.catalog.scheduleEntries(second.id).get(0).displayOrder
                < repository.catalog.scheduleEntries(first.id).get(0).displayOrder);
        assertTrue(occurrence(second.id).sortOrder < occurrence(first.id).sortOrder);
    }

    @Test public void crossTaskStepMoveCarriesDoneStateRewardAndComboToMatchingOpenSheet() {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Erledigt", "Bleibt"));
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Zielschritt"));
        app.today.materializeDue.execute();
        Task source = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Quelle")).findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Ziel")).findFirst().orElseThrow();
        TaskStepTemplate moving = repository.stepTemplates.templates(source.id).get(0);
        Occurrence sourceOccurrence = occurrence(source.id);
        Occurrence targetOccurrence = occurrence(target.id);
        OccurrenceStep snapshot = repository.steps.occurrenceSteps(sourceOccurrence.id).stream()
                .filter(value -> moving.id.equals(value.sourceTemplateId)).findFirst().orElseThrow();
        de.thonktank.autosecretary.domain.model.RewardReceipt receipt =
                app.today.steps.toggleStep(snapshot.id);
        String bookingId = receipt.bookings.get(0).id;
        int xpBefore = repository.rewards.xp();
        var comboBefore = repository.rewards.combo(snapshot.comboOwnerId);
        var history = app.catalog.loadTaskHistory;
        var nextMonday = LocalDate.of(2026, 8, 24);
        assertEquals(new Count(1, 2), history.load(source.id, nextMonday).lastWeek.steps);
        assertEquals(new Count(0, 1), history.load(target.id, nextMonday).lastWeek.steps);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_step_content BEFORE UPDATE OF id,text,note,activationKind,"
                + "amountKind,plannedSets,plannedReps,plannedDurationSeconds,restTimerMode,restTimerSeconds "
                + "ON task_steps BEGIN SELECT RAISE(ABORT,'transfer cannot edit content'); END");
        sql.execSQL("CREATE TRIGGER reject_account_replacement BEFORE INSERT ON combo_progress "
                + "BEGIN SELECT RAISE(ABORT,'transfer cannot recreate accounts'); END");
        sql.execSQL("CREATE TRIGGER reject_balance_update BEFORE UPDATE OF ownerId,kind,points,settledThroughOn "
                + "ON combo_progress BEGIN SELECT RAISE(ABORT,'transfer cannot change balances'); END");

        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED,
                transfers.execute(new StepMoveRequest(
                        TaskStepId.of(moving.id), target.id, java.util.Optional.empty())));

        TaskStepTemplate moved = repository.stepTemplates.templates(target.id).stream()
                .filter(value -> value.id.equals(moving.id)).findFirst().orElseThrow();
        assertNotNull(moved);
        assertEquals(target.id, repository.rewards.combo("step:" + moving.id).taskId);
        OccurrenceStep movedSnapshot = repository.steps.findOccurrenceStep(snapshot.id);
        assertEquals(targetOccurrence.id, movedSnapshot.occurrenceId);
        assertTrue(movedSnapshot.done);
        var resolved = repository.resolvedComboObligations(snapshot.comboOwnerId,
                TaskSlot.MORNING, sourceOccurrence.id, TODAY);
        assertEquals(1, resolved.size());
        assertEquals(source.id, resolved.get(0).taskId);
        assertEquals(TODAY, resolved.get(0).scheduledOn);
        // The obligation stays behind, so neither history counts the moved completion.
        assertEquals(new Count(0, 2), history.load(source.id, nextMonday).lastWeek.steps);
        assertEquals(new Count(0, 1), history.load(target.id, nextMonday).lastWeek.steps);
        assertEquals(targetOccurrence.id,
                repository.rewards.findRewardBooking(bookingId).effectiveOccurrenceId);
        assertTrue(repository.rewards.rewardBookings(targetOccurrence.id).stream()
                .anyMatch(value -> snapshot.id.equals(value.occurrenceStepId)));
        assertEquals("The immutable ledger row keeps its original occurrence",
                sourceOccurrence.id, database.rewards().ledgerRewardBooking(bookingId).occurrenceId);
        assertEquals(xpBefore, repository.rewards.xp());
        var comboAfter = repository.rewards.combo(snapshot.comboOwnerId);
        assertEquals(comboBefore.points, comboAfter.points);
        assertEquals(comboBefore.settledThroughOn, comboAfter.settledThroughOn);
        assertEquals(comboBefore.kind, comboAfter.kind);
        assertEquals(comboBefore.ownerId, comboAfter.ownerId);
    }

    @Test public void deletingFormerSourcePreservesTransferredRewardUntilActualOwnerIsDeleted() {
        verifyTransferredRewardsSurviveFormerOwnerDeletion(false, false);
    }

    @Test public void deletingFormerSourcePreservesOriginalAndReversalTogether() {
        verifyTransferredRewardsSurviveFormerOwnerDeletion(true, false);
    }

    @Test public void deletingBothFormerOwnersPreservesTwiceTransferredOriginalAndReversal() {
        verifyTransferredRewardsSurviveFormerOwnerDeletion(true, true);
    }

    private void verifyTransferredRewardsSurviveFormerOwnerDeletion(boolean undo, boolean moveAgain) {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Transfer", "Bleibt"));
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Zielschritt"));
        if (moveAgain)
            create("Endziel", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Endschritt"));
        app.today.materializeDue.execute();
        Task source = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Quelle")).findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Ziel")).findFirst().orElseThrow();
        TaskStepTemplate moving = repository.stepTemplates.templates(source.id).get(0);
        Occurrence sourceOccurrence = occurrence(source.id);
        OccurrenceStep snapshot = repository.steps.occurrenceSteps(sourceOccurrence.id).stream()
                .filter(value -> moving.id.equals(value.sourceTemplateId)).findFirst().orElseThrow();
        var toggle = app.today.steps;
        RewardBooking earned = toggle.toggleStep(snapshot.id).bookings.get(0);
        assertTrue(earned.xpDelta > 0);
        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED, transfers.execute(
                new StepMoveRequest(TaskStepId.of(moving.id), target.id, java.util.Optional.empty())));
        String reversalOrigin = occurrence(target.id).id;
        RewardBooking reversal = undo ? toggle.toggleStep(snapshot.id).bookings.get(0) : null;
        if (undo) {
            assertEquals(earned.id, reversal.reversesBookingId);
            assertEquals(-earned.xpDelta, reversal.xpDelta);
            assertEquals(-earned.comboPointDelta, reversal.comboPointDelta);
        }
        Task owner = target;
        if (moveAgain) {
            owner = repository.catalog.allTasks().stream()
                    .filter(value -> value.title.equals("Endziel")).findFirst().orElseThrow();
            assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED, transfers.execute(
                    new StepMoveRequest(TaskStepId.of(moving.id), owner.id, java.util.Optional.empty())));
        }
        Occurrence effective = occurrence(owner.id);
        List<RewardBooking> before = repository.rewards.rewardBookings(effective.id);
        assertEquals(undo ? 2 : 1, before.size());
        assertTrue(before.stream().anyMatch(value -> value.id.equals(earned.id)));
        if (undo) assertTrue(before.stream().anyMatch(value -> value.id.equals(reversal.id)));
        for (RewardBooking booking : before) {
            assertEquals(booking.id.equals(earned.id) ? sourceOccurrence.id : reversalOrigin,
                    booking.originOccurrenceId);
            assertEquals(effective.id, booking.effectiveOccurrenceId);
        }

        var definitions = app.catalog.definitions;
        definitions.delete(source.id);
        if (moveAgain) definitions.delete(target.id);
        assertEquals(null, repository.catalog.findTask(source.id));
        assertEquals(effective.id, repository.steps.findOccurrenceStep(snapshot.id).occurrenceId);
        assertEquals(!undo, repository.steps.findOccurrenceStep(snapshot.id).done);
        List<RewardBooking> after = repository.rewards.rewardBookings(effective.id);
        assertEquals("Former owner deletion must not erase transferred ledger evidence",
                before.size(), after.size());
        for (RewardBooking expected : before) {
            RewardBooking actual = after.stream().filter(value -> value.id.equals(expected.id))
                    .findFirst().orElseThrow();
            assertEquals(expected.transactionId, actual.transactionId);
            assertEquals(expected.originOccurrenceId, actual.originOccurrenceId);
            assertEquals(effective.id, actual.effectiveOccurrenceId);
            assertEquals(expected.occurrenceStepId, actual.occurrenceStepId);
            assertEquals(expected.ownerId, actual.ownerId);
            assertEquals(expected.kind, actual.kind);
            assertEquals(expected.target, actual.target);
            assertEquals(expected.xpDelta, actual.xpDelta);
            assertEquals(expected.comboPointDelta, actual.comboPointDelta);
            assertEquals(expected.bookedOn, actual.bookedOn);
            assertEquals(expected.reversesBookingId, actual.reversesBookingId);
            assertEquals(expected.plannedXp, actual.plannedXp);
            RewardBooking byId = repository.rewards.findRewardBooking(expected.id);
            assertNotNull(byId);
            assertEquals(actual.originOccurrenceId, byId.originOccurrenceId);
            assertEquals(actual.effectiveOccurrenceId, byId.effectiveOccurrenceId);
        }
        assertEquals(before.stream().map(value -> value.id).collect(java.util.stream.Collectors.toList()),
                repository.rewards.rewardBookings(Arrays.asList(effective.id)).stream()
                        .map(value -> value.id).collect(java.util.stream.Collectors.toList()));

        definitions.delete(owner.id);
        assertEquals(null, repository.rewards.findRewardBooking(earned.id));
        if (undo) assertEquals(null, repository.rewards.findRewardBooking(reversal.id));
    }

    @Test public void localTemplateMoveReordersDoneStepsAndPreservesPartialSets() {
        var task = app.catalog.definitions.create(new TaskDefinition("Routine", 10, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(
                        StepTestFixtures.definition("first", 0, "Erster", 0, StepAmount.none(), ""),
                        StepTestFixtures.definition("done", 1, "Fertig", 0, StepAmount.none(), ""),
                        StepTestFixtures.definition("sets", 2, "Sätze", 0, StepAmount.setsReps(3, 12), ""),
                        StepTestFixtures.definition("last", 3, "Letzter", 0, StepAmount.none(), ""))));
        app.today.materializeDue.execute();
        var sheet = occurrence(task);
        var rows = repository.steps.occurrenceSteps(sheet.id);
        app.today.steps.toggleStep(rows.get(1).id);
        app.today.steps.advanceStepWithPlannedResult(rows.get(2).id);
        assertEquals(List.of("sets", "done", "first", "last"), repository.steps.occurrenceSteps(sheet.id)
                .stream().map(s -> s.sourceTemplateId).toList());
        var booking = repository.rewards.rewardBookings(sheet.id).stream()
                .filter(b -> rows.get(2).id.equals(b.occurrenceStepId)).findFirst().orElseThrow();

        var move = new StepMoveRequest(TaskStepId.of("first"), task, java.util.Optional.of(TaskStepId.of("sets")));
        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED, trace.measure(() -> transfers.execute(move)));

        var after = repository.steps.occurrenceSteps(sheet.id);
        assertMatchesTemplateOrder(task, after);
        assertEquals(List.of("done", "first", "sets", "last"), after.stream().map(s -> s.sourceTemplateId).toList());
        assertTrue(after.get(0).done);
        assertFalse(after.get(2).done);
        assertEquals(List.of(12), after.get(2).repetitionProgress.repetitions());
        assertEquals(after.get(2).id, repository.rewards.findRewardBooking(booking.id).occurrenceStepId);
        assertTrue(trace.writesTo("reward_bookings").isEmpty());
    }

    @Test public void editAfterUnpairedMoveRenamesTargetTemplateAndOriginalExecution() {
        var source = app.catalog.definitions.create(TaskDefinition.basic("Quelle", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "B", "C")));
        var target = app.catalog.definitions.create(TaskDefinition.basic("Ziel", TaskSlot.EVENING,
                Recurrence.DAILY, 1, 0, List.of("D", "E", "F")));
        app.today.materializeDue.execute();
        var morning = occurrence(source);
        var evening = occurrence(target);
        var first = repository.stepTemplates.templates(source).get(0);
        var step = manuallyReordered(morning).stream()
                .filter(s -> first.id.equals(s.sourceTemplateId)).findFirst().orElseThrow();
        var before = manuallyReordered(evening);
        var bookingId = app.today.steps.toggleStep(step.id).bookings.get(0).id;
        var original = app.today.editStep.load(step.id).definition();

        assertEquals(StepTransferResult.DEFINITION_ONLY_FOR_FUTURE, transfers.execute(
                new StepMoveRequest(TaskStepId.of(first.id), target, java.util.Optional.empty())));
        assertEquals(target, repository.rewards.combo(step.comboOwnerId).taskId);
        var booking = repository.rewards.findRewardBooking(bookingId);
        assertEquals(morning.id, booking.originOccurrenceId);
        assertEquals(morning.id, booking.effectiveOccurrenceId);

        var renamed = new TaskStepDefinition(original.id, original.position, "Neu", original.weekdayMask,
                original.intervalDays, original.prescription, original.note, original.activationKind);
        assertFalse(app.today.editStep.save(step.id, original, renamed));
        var template = repository.findTemplate(first.id);
        var execution = repository.steps.findOccurrenceStep(step.id);
        assertEquals(target, template.taskId);
        assertEquals("Neu", template.text);
        assertEquals(morning.id, execution.occurrenceId);
        assertEquals("Neu", execution.text);
        assertSnapshotUnchanged(evening, before);
    }

    @Test public void swappingStepsInsideOneTaskKeepsIdsAndReordersTheOpenSnapshot() {
        create("Routine", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Erster", "Zweiter"));
        app.today.materializeDue.execute();
        Task task = repository.catalog.allTasks().get(0);
        TaskStepTemplate first = repository.stepTemplates.templates(task.id).get(0);
        TaskStepTemplate second = repository.stepTemplates.templates(task.id).get(1);

        transfers.execute(new StepSwapRequest(
                TaskStepId.of(first.id), TaskStepId.of(second.id)));

        assertEquals(second.id, repository.stepTemplates.templates(task.id).get(0).id);
        assertEquals(first.id, repository.stepTemplates.templates(task.id).get(1).id);
        assertEquals(second.id, repository.steps.occurrenceSteps(occurrence(task.id).id)
                .get(0).sourceTemplateId);
    }

    @Test public void crossTaskMoveKeepsTheSnapshotPayloadAttachedToItsStableId() {
        TaskDefinition sourceDefinition = new TaskDefinition("Quelle", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit,
                de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "", java.util.Collections.singletonList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                        "stable-source", 0, "Römische Liege", 0, 0,
                        StepAmount.repetitions(20), "Eigene Notiz",
                        StepActivationKind.SCHEDULED)));
        app.catalog.definitions.create(sourceDefinition);
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Zielschritt"));
        app.today.materializeDue.execute();
        Task source = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Quelle")).findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Ziel")).findFirst().orElseThrow();
        OccurrenceStep before = repository.steps.occurrenceSteps(occurrence(source.id).id).get(0);

        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED,
                transfers.execute(new StepMoveRequest(
                        TaskStepId.of("stable-source"), target.id, java.util.Optional.empty())));

        OccurrenceStep after = repository.steps.findOccurrenceStep(before.id);
        assertEquals(before.id, after.id);
        assertEquals("stable-source", after.sourceTemplateId);
        assertEquals("Römische Liege", after.text);
        assertEquals("Eigene Notiz", after.note);
        assertEquals(before.prescription, after.prescription);
    }

    @Test public void moveWithoutMatchingTodaySlotLeavesTheSourceSnapshotUntouched() {
        assertTransferScope(false, false, false);
    }

    @Test public void swapWithoutMatchingTodaySlotLeavesBothSnapshotsUntouched() {
        assertTransferScope(true, false, false);
    }

    @Test public void moveResequencesOnlyActuallyTransferredOccurrences() {
        assertTransferScope(false, true, false);
    }

    @Test public void swapResequencesOnlyActuallyTransferredOccurrences() {
        assertTransferScope(true, true, false);
    }

    @Test public void moveWithMatchingSlotButMissingSourceSnapshotDoesNotResequence() {
        assertTransferScope(false, true, true);
    }

    @Test public void swapWithMatchingSlotButMissingTargetSnapshotDoesNotResequence() {
        assertTransferScope(true, true, true);
    }

    private void assertTransferScope(boolean swap, boolean matching, boolean missingSnapshot) {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("A", "B", "C"));
        create("Ziel", TaskSlot.EVENING, Recurrence.DAILY, Arrays.asList("D", "E", "F"));
        Task source = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Quelle")).findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream()
                .filter(value -> value.title.equals("Ziel")).findFirst().orElseThrow();
        if (matching) {
            repository.catalog.insertScheduleEntries(Arrays.asList(
                    new TaskScheduleEntry(ids.nextId(), source.id, TaskSlot.MIDDAY, 2_048),
                    new TaskScheduleEntry(ids.nextId(), target.id, TaskSlot.MIDDAY, 1_024)));
        }
        if (matching && !missingSnapshot) {
            repository.catalog.insertScheduleEntries(Arrays.asList(
                    new TaskScheduleEntry(ids.nextId(), source.id, TaskSlot.LATER, 2_048),
                    new TaskScheduleEntry(ids.nextId(), target.id, TaskSlot.LATER, 1_024)));
        }
        app.today.materializeDue.execute();
        TaskStepTemplate first = repository.stepTemplates.templates(source.id).get(0);
        TaskStepTemplate second = repository.stepTemplates.templates(target.id).get(0);
        Occurrence sourceOnly = repository.today.openOccurrence(source.id, TaskSlot.MORNING);
        Occurrence targetOnly = repository.today.openOccurrence(target.id, TaskSlot.EVENING);
        List<OccurrenceStep> sourceBefore = manuallyReordered(sourceOnly);
        List<OccurrenceStep> targetBefore = manuallyReordered(targetOnly);

        Occurrence sourcePair = null;
        Occurrence targetPair = null;
        List<OccurrenceStep> sourcePairBefore = null;
        List<OccurrenceStep> targetPairBefore = null;
        if (matching) {
            sourcePair = repository.today.openOccurrence(source.id, TaskSlot.MIDDAY);
            targetPair = repository.today.openOccurrence(target.id, TaskSlot.MIDDAY);
            // Represent a slot whose first template had no materialized snapshot.
            if (missingSnapshot) {
                removeFirstSnapshot(swap ? targetPair : sourcePair);
            }
            sourcePairBefore = manuallyReordered(sourcePair);
            targetPairBefore = manuallyReordered(targetPair);
        }

        Occurrence sourceLater = null;
        Occurrence targetLater = null;
        List<OccurrenceStep> sourceLaterBefore = null;
        List<OccurrenceStep> targetLaterBefore = null;
        if (matching && !missingSnapshot) {
            sourceLater = repository.today.openOccurrence(source.id, TaskSlot.LATER);
            targetLater = repository.today.openOccurrence(target.id, TaskSlot.LATER);
            removeFirstSnapshot(swap ? targetLater : sourceLater);
            sourceLaterBefore = manuallyReordered(sourceLater);
            targetLaterBefore = manuallyReordered(targetLater);
        }

        StepTransferResult result = swap
                ? transfers.execute(new StepSwapRequest(
                        TaskStepId.of(first.id), TaskStepId.of(second.id)))
                : transfers.execute(new StepMoveRequest(
                        TaskStepId.of(first.id), target.id, java.util.Optional.empty()));
        assertEquals(swap ? StepTransferResult.STEPS_SWAPPED
                : matching && !missingSnapshot ? StepTransferResult.DEFINITION_AND_TODAY_MOVED
                : StepTransferResult.DEFINITION_ONLY_FOR_FUTURE, result);
        assertEquals(target.id, repository.findTemplate(first.id).taskId);
        assertEquals(swap ? source.id : target.id, repository.findTemplate(second.id).taskId);
        assertSnapshotUnchanged(sourceOnly, sourceBefore);
        assertSnapshotUnchanged(targetOnly, targetBefore);

        if (matching && missingSnapshot) {
            assertSnapshotUnchanged(sourcePair, sourcePairBefore);
            assertSnapshotUnchanged(targetPair, targetPairBefore);
        } else if (matching) {
            List<OccurrenceStep> sourceAfter = repository.steps.occurrenceSteps(sourcePair.id);
            List<OccurrenceStep> targetAfter = repository.steps.occurrenceSteps(targetPair.id);
            OccurrenceStep moved = sourcePairBefore.stream()
                    .filter(step -> first.id.equals(step.sourceTemplateId)).findFirst().orElseThrow();
            OccurrenceStep other = targetPairBefore.stream()
                    .filter(step -> second.id.equals(step.sourceTemplateId)).findFirst().orElseThrow();
            assertEquals(swap ? 3 : 2, sourceAfter.size());
            assertEquals(swap ? 3 : 4, targetAfter.size());
            int movedPosition = swap ? 0 : 3;
            assertSnapshot(moved.relocate(targetPair.id, movedPosition), targetAfter.get(movedPosition));
            if (swap) assertSnapshot(other.relocate(sourcePair.id, 0), sourceAfter.get(0));
            assertSnapshotUnchanged(sourceLater, sourceLaterBefore);
            assertSnapshotUnchanged(targetLater, targetLaterBefore);
            assertMatchesTemplateOrder(source.id, sourceAfter);
            assertMatchesTemplateOrder(target.id, targetAfter);
        }

        if (!matching) {
            assertNextDayMaterialization(sourceOnly, targetOnly, sourceBefore, targetBefore);
        }
    }

    private void assertNextDayMaterialization(Occurrence source, Occurrence target,
                                              List<OccurrenceStep> sourceBefore,
                                              List<OccurrenceStep> targetBefore) {
        // Model fully worked sheets to isolate fresh template materialization from the
        // independent unfinished-step carry-forward contract. Keep their original identities.
        List<OccurrenceStep> completedSource = completeSnapshots(sourceBefore);
        List<OccurrenceStep> completedTarget = completeSnapshots(targetBefore);
        Clock tomorrow = new Clock() {
            @Override public LocalDate today() { return TODAY.plusDays(1); }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        assertTrue(new ApplicationUseCaseComposition(database, tomorrow, ids, ComboPolicySource.defaults())
                .today.materializeDue.execute());

        Occurrence nextSource = repository.today.openOccurrence(source.taskId, source.slot);
        Occurrence nextTarget = repository.today.openOccurrence(target.taskId, target.slot);
        assertFreshTemplateSnapshots(source, nextSource, completedSource);
        assertFreshTemplateSnapshots(target, nextTarget, completedTarget);
        assertSnapshotUnchanged(source, completedSource);
        assertSnapshotUnchanged(target, completedTarget);
    }

    private List<OccurrenceStep> completeSnapshots(List<OccurrenceStep> snapshots) {
        List<OccurrenceStep> completed = new java.util.ArrayList<>();
        for (OccurrenceStep snapshot : snapshots) {
            OccurrenceStep done = snapshot.complete();
            repository.steps.updateExecutionProgress(snapshot, done);
            completed.add(done);
        }
        return completed;
    }

    private void assertFreshTemplateSnapshots(Occurrence previous, Occurrence current,
                                              List<OccurrenceStep> previousSteps) {
        assertNotNull(current);
        assertEquals(TODAY.plusDays(1), current.scheduledOn);
        assertTrue(!previous.id.equals(current.id));
        List<OccurrenceStep> currentSteps = repository.steps.occurrenceSteps(current.id);
        assertMatchesTemplateOrder(current.taskId, currentSteps);
        for (OccurrenceStep step : currentSteps) {
            assertEquals(current.id, step.occurrenceId);
            assertEquals(de.thonktank.autosecretary.domain.model.CarryForwardReason.NONE,
                    step.carryForwardReason);
            assertEquals(null, step.originOccurrenceId);
            assertTrue(!step.done);
            assertTrue(previousSteps.stream().noneMatch(old -> old.id.equals(step.id)));
        }
    }

    private void removeFirstSnapshot(Occurrence occurrence) {
        assertNotNull(occurrence);
        List<OccurrenceStep> existing = repository.steps.occurrenceSteps(occurrence.id);
        repository.steps.deleteOccurrenceStep(existing.get(0).id);
        for (int index = 1; index < existing.size(); index++)
            repository.transfers.relocateOccurrenceStep(existing.get(index).id, occurrence.id, index - 1);
    }

    private List<OccurrenceStep> manuallyReordered(Occurrence occurrence) {
        assertNotNull(occurrence);
        List<OccurrenceStep> original = repository.steps.occurrenceSteps(occurrence.id);
        assertTrue(app.today.moveTodayStep
                .execute(original.get(original.size() - 1).id, original.get(0).id).moved());
        List<OccurrenceStep> reordered = repository.steps.occurrenceSteps(occurrence.id);
        assertEquals(original.get(original.size() - 1).id, reordered.get(0).id);
        return reordered;
    }

    private void assertSnapshotUnchanged(Occurrence occurrence, List<OccurrenceStep> before) {
        List<OccurrenceStep> after = repository.steps.occurrenceSteps(occurrence.id);
        assertEquals(before.size(), after.size());
        for (int index = 0; index < before.size(); index++) {
            OccurrenceStep expected = before.get(index);
            OccurrenceStep actual = after.get(index);
            assertEquals("Execution order at " + occurrence.id + "/" + index, expected.id, actual.id);
            assertSnapshot(expected, actual);
        }
    }

    private void assertSnapshot(OccurrenceStep expected, OccurrenceStep actual) {
        assertEquals(expected.id, actual.id);
        assertEquals(expected.occurrenceId, actual.occurrenceId);
        assertEquals(expected.position, actual.position);
        assertEquals(expected.text, actual.text);
        assertEquals(expected.sourceTemplateId, actual.sourceTemplateId);
        assertEquals(expected.done, actual.done);
        assertEquals(expected.note, actual.note);
        assertEquals(expected.prescription, actual.prescription);
        assertEquals(expected.comboOwnerId, actual.comboOwnerId);
        assertEquals(expected.originOccurrenceId, actual.originOccurrenceId);
        assertEquals(expected.carryForwardReason, actual.carryForwardReason);
        assertEquals(expected.flowRunStepId, actual.flowRunStepId);
        assertEquals(expected.repetitionProgress == null ? null : expected.repetitionProgress.results,
                actual.repetitionProgress == null ? null : actual.repetitionProgress.results);
    }

    private void assertMatchesTemplateOrder(TaskId taskId, List<OccurrenceStep> snapshots) {
        List<TaskStepTemplate> templates = repository.stepTemplates.templates(taskId);
        assertEquals(templates.size(), snapshots.size());
        for (int index = 0; index < snapshots.size(); index++) {
            assertEquals(index, snapshots.get(index).position);
            assertEquals(templates.get(index).id, snapshots.get(index).sourceTemplateId);
        }
    }

    @Test public void crossTaskSwapMovesOpenSnapshotsButNeverRewritesTheirRewardLedger() {
        create("Links", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("A"));
        create("Rechts", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("B"));
        app.today.materializeDue.execute();
        Task left = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Links"))
                .findFirst().orElseThrow();
        Task right = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Rechts"))
                .findFirst().orElseThrow();
        TaskStepTemplate first = repository.stepTemplates.templates(left.id).get(0);
        TaskStepTemplate second = repository.stepTemplates.templates(right.id).get(0);
        Occurrence leftOccurrence = occurrence(left.id);
        Occurrence rightOccurrence = occurrence(right.id);
        OccurrenceStep firstSnapshot = repository.steps.occurrenceSteps(leftOccurrence.id).get(0);
        String bookingId = app.today.steps.toggleStep(firstSnapshot.id)
                .bookings.get(0).id;
        var secondSnapshot = repository.steps.occurrenceSteps(rightOccurrence.id).get(0);
        var secondBookingId = app.today.steps.toggleStep(secondSnapshot.id).bookings.get(0).id;

        assertEquals(StepTransferResult.STEPS_SWAPPED,
                transfers.execute(new StepSwapRequest(
                        TaskStepId.of(first.id), TaskStepId.of(second.id))));

        assertEquals(rightOccurrence.id,
                repository.steps.findOccurrenceStep(firstSnapshot.id).occurrenceId);
        assertEquals(leftOccurrence.id,
                database.rewards().ledgerRewardBooking(bookingId).occurrenceId);
        assertTrue(repository.rewards.rewardBookings(rightOccurrence.id).stream()
                .anyMatch(value -> value.id.equals(bookingId)));
        assertEquals(right.id, repository.rewards.combo(firstSnapshot.comboOwnerId).taskId);
        assertEquals(left.id, repository.rewards.combo(secondSnapshot.comboOwnerId).taskId);
        assertEquals(leftOccurrence.id, repository.steps.findOccurrenceStep(secondSnapshot.id).occurrenceId);
        var returned = repository.rewards.findRewardBooking(secondBookingId);
        assertEquals(rightOccurrence.id, returned.originOccurrenceId);
        assertEquals(leftOccurrence.id, returned.effectiveOccurrenceId);
    }

    @Test public void archivedTargetRejectsMoveWithoutChangingDefinitionsOrHistory() {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("A"));
        create("Archiv", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("B"));
        Task source = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Quelle"))
                .findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Archiv"))
                .findFirst().orElseThrow();
        repository.catalog.updateCompletion(target.withOccurrenceState(true,
                target.lastScheduledOn, target.lastCompletedOn, target.hasCompletedOccurrence));
        TaskStepTemplate moving = repository.stepTemplates.templates(source.id).get(0);

        assertEquals(StepTransferResult.REJECTED_ARCHIVED_TASK,
                transfers.execute(new StepMoveRequest(
                        TaskStepId.of(moving.id), target.id, java.util.Optional.empty())));
        assertEquals(source.id, repository.findTemplate(moving.id).taskId);
    }

    @Test public void completedSnapshotRemainsHistoricalWhenDefinitionMoves() {
        create("Historie", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Alt"));
        create("Zukunft", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("Neu"));
        app.today.materializeDue.execute();
        Task source = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Historie"))
                .findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Zukunft"))
                .findFirst().orElseThrow();
        Occurrence historical = occurrence(source.id);
        OccurrenceStep snapshot = repository.steps.occurrenceSteps(historical.id).get(0);
        repository.today.updateOccurrenceState(historical.complete(TODAY));
        TaskStepTemplate moving = repository.stepTemplates.templates(source.id).get(0);
        Occurrence harvested = new Occurrence("harvested-history", source.id,
                TODAY.minusDays(1), TaskSlot.MORNING,
                OccurrenceState.OPEN, 1, null)
                .harvestedWithMissedSteps(TODAY.minusDays(1));
        OccurrenceStep harvestedSnapshot = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence("harvested-step", harvested.id,
                0, moving.text, false, moving.prescription, moving.note,
                java.util.Collections.emptyList(), moving.id, "step:" + moving.id);
        repository.today.insertOccurrence(harvested);
        repository.steps.insertOccurrenceSteps(java.util.Collections.singletonList(harvestedSnapshot));

        assertEquals(StepTransferResult.DEFINITION_ONLY_FOR_FUTURE,
                transfers.execute(new StepMoveRequest(
                        TaskStepId.of(moving.id), target.id, java.util.Optional.empty())));

        assertEquals(historical.id, repository.steps.findOccurrenceStep(snapshot.id).occurrenceId);
        assertEquals(OccurrenceState.COMPLETED,
                repository.today.findOccurrence(historical.id).state);
        assertEquals(harvested.id,
                repository.steps.findOccurrenceStep(harvestedSnapshot.id).occurrenceId);
        assertEquals(de.thonktank.autosecretary.domain.model.OccurrenceState
                        .HARVESTED_WITH_MISSED_STEPS,
                repository.today.findOccurrence(harvested.id).state);
    }

    @Test public void invalidTemplatePositionSequenceIsRejectedBeforeMutation() {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("A", "B"));
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList("C"));
        Task source = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Quelle"))
                .findFirst().orElseThrow();
        Task target = repository.catalog.allTasks().stream().filter(value -> value.title.equals("Ziel"))
                .findFirst().orElseThrow();
        TaskStepTemplate moving = repository.stepTemplates.templates(source.id).get(0);
        TaskStepTemplate invalid = repository.stepTemplates.templates(source.id).get(1);
        repository.stepTemplates.updateTemplates(java.util.Collections.singletonList(de.thonktank.autosecretary.testing.StepTestFixtures.template(
                invalid.id, source.id, 4, invalid.text, invalid.weekdayMask,
                invalid.prescription, invalid.note)));

        assertEquals(StepTransferResult.REJECTED_INVALID_POSITION_SEQUENCE,
                transfers.execute(new StepMoveRequest(
                        TaskStepId.of(moving.id), target.id, java.util.Optional.empty())));
        assertEquals(source.id, repository.findTemplate(moving.id).taskId);
        assertEquals(4, repository.findTemplate(invalid.id).position);
    }

    @Test public void failedRewardAssignmentRollsBackDefinitionComboAndBothOrders() {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, List.of("A", "B"));
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, List.of("C"));
        app.today.materializeDue.execute();
        var source = repository.catalog.allTasks().stream().filter(t -> t.title.equals("Quelle")).findFirst().orElseThrow();
        var target = repository.catalog.allTasks().stream().filter(t -> t.title.equals("Ziel")).findFirst().orElseThrow();
        var original = repository.steps.occurrenceSteps(occurrence(source.id).id);
        var step = original.get(0);
        String booking = app.today.steps.toggleStep(step.id).bookings.get(0).id;
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_transfer BEFORE UPDATE OF effectiveOccurrenceId ON reward_bookings "
                        + "BEGIN SELECT RAISE(ABORT,'transfer failure'); END");
        var request = new StepMoveRequest(TaskStepId.of(step.sourceTemplateId), target.id, java.util.Optional.empty());
        var failure = org.junit.Assert.assertThrows(RuntimeException.class, () -> transfers.execute(request));
        assertTrue(failure.toString(), failure.toString().contains("transfer failure"));
        assertEquals(source.id, repository.findTemplate(step.sourceTemplateId).taskId);
        assertEquals(source.id, repository.rewards.combo(step.comboOwnerId).taskId);
        assertEquals(step.occurrenceId, repository.steps.findOccurrenceStep(step.id).occurrenceId);
        assertEquals(1, repository.steps.findOccurrenceStep(original.get(1).id).position);
        assertEquals(1, repository.steps.occurrenceSteps(occurrence(target.id).id).size());
        assertEquals(step.occurrenceId, repository.rewards.findRewardBooking(booking).effectiveOccurrenceId);
    }

    @Test public void moveUsesOneReadForAllOpenPositionsAndWritesFinalPositionsOnce() {
        backlogTransfer(false);
    }

    @Test public void swapConsumesTheOldestTargetOnlyOnceAndKeepsOtherExecutionsInPlace() {
        backlogTransfer(true);
    }

    private void backlogTransfer(boolean swap) {
        create("Quelle", TaskSlot.MORNING, Recurrence.DAILY, List.of("A", "B"));
        create("Ziel", TaskSlot.MORNING, Recurrence.DAILY, List.of("C", "D"));
        var source = repository.catalog.allTasks().stream().filter(t -> t.title.equals("Quelle")).findFirst().orElseThrow();
        var target = repository.catalog.allTasks().stream().filter(t -> t.title.equals("Ziel")).findFirst().orElseThrow();
        var first = repository.stepTemplates.templates(source.id).get(0);
        var second = repository.stepTemplates.templates(target.id).get(0);
        // Insert newest first. The oldest target in the slot wins, even when it has no steps.
        for (int age = 0; age < 40; age++) open("source-" + age, first, age, true);
        open("newer", second, 0, true);
        open("oldest", second, 1, swap);
        trace.run(() -> {
            if (swap)
                assertEquals(StepTransferResult.STEPS_SWAPPED,
                        transfers.execute(new StepSwapRequest(TaskStepId.of(first.id), TaskStepId.of(second.id))));
            else
                assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED,
                        transfers.execute(new StepMoveRequest(TaskStepId.of(first.id), target.id, java.util.Optional.empty())));
        });
        var moved = repository.steps.occurrenceSteps("oldest");
        assertEquals(swap ? 1 : 40, moved.size());
        for (int i = 0; i < moved.size(); i++) {
            assertEquals(i, moved.get(i).position);
            assertEquals("step-source-" + (swap ? 39 : i), moved.get(i).id);
        }
        assertEquals("newer", repository.steps.findOccurrenceStep("step-newer").occurrenceId);
        if (swap) {
            assertEquals("source-39", repository.steps.findOccurrenceStep("step-oldest").occurrenceId);
            assertEquals("source-38", repository.steps.findOccurrenceStep("step-source-38").occurrenceId);
        }
        assertEquals(1, trace.readSql().stream().filter(sql -> sql.contains("occurrences")
                || sql.contains("occurrence_steps") || sql.contains("repetition_results")).count());
        var templateReads = trace.readSql().stream().filter(sql -> sql.contains("FROM task_steps")).toList();
        assertFalse(templateReads.isEmpty());
        assertTrue(templateReads.toString(), templateReads.stream().noneMatch(sql ->
                sql.contains("*") || sql.contains("note") || sql.contains("text") || sql.contains("amountKind")));
        assertEquals(swap ? 2 : 40, trace.writesTo("occurrence_steps").size());
        assertTrue(trace.writesTo("occurrence_steps").stream().allMatch(q -> q.sql().startsWith("UPDATE")));
    }

    private void open(String id, TaskStepTemplate step, int age, boolean includeStep) {
        repository.today.insertOccurrence(new Occurrence(id, step.taskId, TODAY.minusDays(age),
                TaskSlot.MORNING, OccurrenceState.OPEN, 0, null));
        if (includeStep)
            repository.steps.insertOccurrenceSteps(List.of(de.thonktank.autosecretary.testing.StepTestFixtures
                    .occurrence("step-" + id, id, 0, step.text, false, step.prescription, step.note,
                            List.of(), step.id, ComboProgress.stepOwner(step.id))));
    }

    private Occurrence occurrence(TaskId id) {
        return repository.today.openOccurrences().stream().filter(value -> value.taskId.equals(id))
                .findFirst().orElseThrow();
    }

    private static ScheduleMoveRequest move(String id, TaskSlot slot, String before) {
        return new ScheduleMoveRequest(ScheduleEntryId.of(id), slot,
                java.util.Optional.ofNullable(before).map(ScheduleEntryId::of));
    }

    private void create(String title, TaskSlot slot, Recurrence recurrence,
                        java.util.List<String> steps) {
        app.catalog.definitions.create(
                TaskDefinition.basic(title, slot, recurrence, 1, 0, steps));
    }

    private static final class SequenceIds implements IdGenerator {
        private int next;
        @Override public String nextId() { return "all-" + ++next; }
    }
}

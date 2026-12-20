package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.Cursor;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.data.local.TimerSessionEntity;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.RemoveTodayStep;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class AddTodayStepRobolectricTest {
    private final String databaseName = "add-today-step-" + UUID.randomUUID() + ".db";
    private final MutableClock clock = new MutableClock();
    private Context context;
    private AppDatabase db;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition cases;
    private int sequence;

    @Before public void setup() {
        context = ApplicationProvider.getApplicationContext();
        openDatabase();
    }

    @After public void close() {
        db.close();
        context.deleteDatabase(databaseName);
    }

    @Test public void fullDraftChangesOnlyItsNewTemplateAndSelectedSnapshot() {
        TaskId task = seed(Recurrence.DAILY, List.of(step("Bestehend", 0,
                StepPrescription.forAmount(StepAmount.setsReps(3, 12)), "40 kg", 0, 0)));
        Occurrence selected = occurrence(task);
        OccurrenceStep existing = repository.steps.occurrenceSteps(selected.id).get(0);
        cases.today.steps.recordSetResult(existing.id, new SetResult(10));
        db.timers().put(new TimerSessionEntity("rest", existing.id, existing.text, "REST", "PAUSED",
                60, 25000, 0, 0, 1234, false, null));
        assertFalse(rows("SELECT id FROM reward_bookings").isEmpty());
        assertFalse(rows("SELECT stepId FROM repetition_results").isEmpty());
        Occurrence other = new Occurrence("other-occurrence", task, clock.today().minusDays(1),
                OccurrenceState.OPEN, 0, null);
        repository.today.insertOccurrence(other);
        repository.steps.insertOccurrenceSteps(List.of(OccurrenceStep.rehydrate("other-step", other.id,
                0, existing.text, false, existing.prescription, "Frühere Notiz", List.of(),
                existing.sourceTemplateId, existing.comboOwnerId, null, CarryForwardReason.NONE)));
        List<String> protectedTables = snapshot("tasks", "task_schedule_entries", "occurrences",
                "repetition_results", "stats", "reward_bookings",
                "combo_progress", "combo_obligations", "timer_sessions");
        List<String> previousTemplates = rows("SELECT * FROM task_steps ORDER BY id");
        List<String> previousExecutions = rows("SELECT * FROM occurrence_steps ORDER BY id");
        StepPrescription prescription = new StepPrescription(StepAmount.setsReps(4, 9),
                RestTimerPolicy.custom(90));
        TaskStepDefinition input = step("  Neu  ", 72, prescription, "Notiz\nmit zweiter Zeile", 2, 0);

        assertTrue(cases.today.addTodayStep.executeOnce("full-input", selected.id, input));

        TaskStepTemplate template = repository.stepTemplates.templates(task).get(1);
        OccurrenceStep created = repository.steps.occurrenceSteps(selected.id).get(1);
        assertEquals("Neu", template.text);
        assertEquals(input.note, template.note);
        assertEquals(2, template.weekdayMask);
        assertEquals(0, template.intervalDays);
        assertEquals(StepActivationKind.SCHEDULED, template.activationKind);
        assertEquals(prescription, template.prescription);
        assertEquals(1, template.position);
        assertEquals(template.id, created.sourceTemplateId);
        assertNotEquals(template.id, created.id);
        assertEquals(1, created.position);
        assertEquals(template.text, created.text);
        assertEquals(template.note, created.note);
        assertEquals(prescription, created.prescription);
        assertFalse(created.done);
        assertTrue(created.repetitionProgress.results.isEmpty());
        assertEquals(protectedTables, snapshot("tasks", "task_schedule_entries", "occurrences",
                "repetition_results", "stats", "reward_bookings",
                "combo_progress", "combo_obligations", "timer_sessions"));
        assertEquals(previousTemplates, rows("SELECT * FROM task_steps WHERE id<>? ORDER BY id", template.id));
        assertEquals(previousExecutions, rows("SELECT * FROM occurrence_steps WHERE id<>? ORDER BY id", created.id));
        assertEquals(List.of("[]"), rows("SELECT createdIds FROM task_write_receipts "
                + "WHERE scope='TODAY_STEP_ADD' AND requestId='full-input'"));
    }

    @Test public void plainRepetitionAndDurationInputsKeepTheirPrescriptionAndInterval() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        List<StepAmount> amounts = List.of(StepAmount.none(), StepAmount.repetitions(15), StepAmount.duration(75));
        for (int index = 0; index < amounts.size(); index++) {
            StepPrescription prescription = StepPrescription.forAmount(amounts.get(index));
            TaskStepDefinition input = step("Variante " + index, 0, prescription, "Notiz " + index, 0, 3);
            assertTrue(cases.today.addTodayStep.executeOnce("amount-" + index, occurrenceId, input));
            TaskStepTemplate template = repository.stepTemplates.templates(task).get(index + 1);
            OccurrenceStep created = repository.steps.occurrenceSteps(occurrenceId).get(index + 1);
            assertEquals(3, template.intervalDays);
            assertEquals(0, template.weekdayMask);
            assertEquals(prescription, template.prescription);
            assertEquals(prescription, created.prescription);
            assertEquals(input.note, created.note);
        }
    }

    @Test public void explicitAddIsImmediateWhileFutureOccurrencesRespectItsCadence() {
        TaskId task = seed();
        String selected = occurrence(task).id;
        int saturday = 1 << (DayOfWeek.SATURDAY.getValue() - 1);
        assertEquals(DayOfWeek.THURSDAY, clock.today().getDayOfWeek());
        assertTrue(cases.today.addTodayStep.executeOnce("saturday", selected,
                step("Samstag", 0, StepPrescription.forAmount(StepAmount.none()), "", saturday, 0)));
        assertEquals(List.of("Bestehend", "Samstag"), titles(selected));

        clock.day = clock.day.plusDays(1);
        cases.today.materializeDue.execute();
        assertEquals(List.of("Bestehend"), titles(occurrence(task).id));
        clock.day = clock.day.plusDays(1);
        cases.today.materializeDue.execute();
        assertEquals(List.of("Bestehend", "Samstag"), titles(occurrence(task).id));
    }

    @Test public void contextLoadsWithoutWritingAndSaveUsesTheFreshOnceSetting() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        List<String> before = allWrites();
        assertFalse(cases.today.addTodayStep.loadIfAvailable(occurrenceId).once);
        assertFalse(cases.today.addTodayStep.wasApplied("once"));
        assertEquals(before, allWrites());
        Task current = repository.catalog.findTask(task);
        TaskDefinition once = TaskDefinition.basic(current.title, TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of("Bestehend"));
        repository.catalog.updateCalendar(current.calendar.edit(once, current.calendar.nextDueOn), null);
        assertTrue(cases.today.addTodayStep.loadIfAvailable(occurrenceId).once);

        assertTrue(cases.today.addTodayStep.executeOnce("once", occurrenceId,
                step("Einmal", 0, StepPrescription.forAmount(StepAmount.none()), "", 4, 0)));
        assertTrue(cases.today.addTodayStep.executeOnce("once-interval", occurrenceId,
                step("Auch einmal", 0, StepPrescription.forAmount(StepAmount.none()), "", 0, 4)));
        for (TaskStepTemplate template : repository.stepTemplates.templates(task)) {
            assertEquals(0, template.weekdayMask);
            assertEquals(0, template.intervalDays);
        }
    }

    @Test public void appendAfterReorderKeepsSeparateTemplateAndExecutionPositions() {
        TaskId task = seed(Recurrence.DAILY, List.of(plain("A", 0), plain("B", 1), plain("C", 2)));
        String occurrenceId = occurrence(task).id;
        List<OccurrenceStep> original = repository.steps.occurrenceSteps(occurrenceId);
        cases.today.moveTodayStep.execute(original.get(2).id, original.get(0).id);
        // An older execution can retain a step whose reusable source was removed elsewhere.
        repository.stepTemplates.deleteTemplates(List.of(original.get(2).sourceTemplateId));

        assertTrue(cases.today.addTodayStep.executeOnce("append", occurrenceId, plain("D", 99)));

        assertEquals(List.of("A", "B", "D"), repository.stepTemplates.templates(task).stream()
                .map(value -> value.text).collect(Collectors.toList()));
        assertEquals(List.of("C", "A", "B", "D"), titles(occurrenceId));
        assertEquals(2, repository.stepTemplates.templates(task).get(2).position);
        assertEquals(3, repository.steps.occurrenceSteps(occurrenceId).get(3).position);
        db.close(); openDatabase();
        assertEquals(List.of("C", "A", "B", "D"), titles(occurrenceId));
        assertEquals(List.of("A", "B", "D"), repository.stepTemplates.templates(task).stream()
                .map(value -> value.text).collect(Collectors.toList()));
    }

    @Test public void missingAndDeletedTargetsLeaveNoStepOrReceipt() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        assertUnavailable("missing", "missing");
        assertNotNull(cases.today.addTodayStep.loadIfAvailable(occurrenceId));
        db.occurrences().deleteOccurrence(occurrenceId);
        assertUnavailable("deleted-occurrence", occurrenceId);

        TaskId secondTask = seed();
        String secondOccurrence = occurrence(secondTask).id;
        assertNotNull(cases.today.addTodayStep.loadIfAvailable(secondOccurrence));
        repository.catalog.deleteTask(secondTask);
        assertUnavailable("deleted-task", secondOccurrence);
    }

    @Test public void freshTaskStateRejectsArchiveConditionClosureAndFlowConversion() {
        for (String change : List.of("archive", "condition", "flow")) {
            TaskId taskId = seed();
            String occurrenceId = occurrence(taskId).id;
            assertNotNull(cases.today.addTodayStep.loadIfAvailable(occurrenceId));
            Task task = repository.catalog.findTask(taskId);
            if (change.equals("archive")) {
                repository.catalog.updateCompletion(task.withOccurrenceState(true,
                        task.lastScheduledOn, task.lastCompletedOn, task.hasCompletedOccurrence));
            } else if (change.equals("condition")) {
                db.getOpenHelper().getWritableDatabase().execSQL(
                        "UPDATE tasks SET conditionDone=1 WHERE id=?", new Object[]{taskId.value});
            } else {
                db.flowDefinitions().markFlow(taskId.value);
            }
            assertUnavailable(change, occurrenceId);
        }
    }

    @Test public void closedOrFlowExecutionsCannotReceiveANormalStep() {
        TaskId task = seed();
        Occurrence selected = occurrence(task);
        assertNotNull(cases.today.addTodayStep.loadIfAvailable(selected.id));
        for (Occurrence closed : List.of(selected.complete(clock.today()), selected.endForToday(clock.today()),
                selected.missed())) {
            repository.today.updateOccurrenceState(closed);
            assertUnavailable(closed.state.name(), selected.id);
        }
        Occurrence flow = Occurrence.flowStep("flow-occurrence", task, clock.today(),
                TaskSlot.MORNING, 0, "flow-run", 1);
        repository.today.insertOccurrence(flow);
        assertUnavailable("flow-execution", flow.id);
    }

    @Test public void snapshotFailureRollsBackTemplateAndAllowsTheSameRequestToRetry() {
        verifyRollback("occurrence_steps");
    }

    @Test public void receiptFailureRollsBackBothNewRowsAndAllowsTheSameRequestToRetry() {
        verifyRollback("task_write_receipts");
    }

    @Test public void lostSuccessReplyCannotCreateAgainAfterDatabaseReopening() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Einmal hinzufügen", 0);
        cases.today.addTodayStep.executeOnce("lost-reply", occurrenceId, input);
        List<String> committed = allWrites();
        db.close(); openDatabase();

        assertTrue(cases.today.addTodayStep.wasApplied("lost-reply"));
        assertTrue(cases.today.addTodayStep.executeOnce("lost-reply", occurrenceId, input));
        assertEquals(committed, allWrites());
        assertEquals(List.of("Bestehend", "Einmal hinzufügen"), titles(occurrenceId));
    }

    @Test public void withdrawnRequestIsCheckedInsideTheTransactionAndCanBeConfirmedAgain() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Erneut bestätigt", 0);
        List<String> before = allWrites();
        boolean[] checked = {false};
        assertFalse(cases.today.addTodayStep.executeOnce("withdrawn", occurrenceId, input, () -> {
            assertTrue("Withdrawal must be checked under the receipt transaction", db.inTransaction());
            checked[0] = true;
            return false;
        }));
        assertTrue(checked[0]);
        assertFalse(cases.today.addTodayStep.wasApplied("withdrawn"));
        assertEquals(before, allWrites());

        assertTrue(cases.today.addTodayStep.executeOnce("withdrawn", occurrenceId, input, () -> {
            assertTrue(db.inTransaction());
            return true;
        }));
        List<String> committed = allWrites();
        checked[0] = false;
        assertTrue(cases.today.addTodayStep.executeOnce("withdrawn", occurrenceId, input, () -> {
            checked[0] = true;
            return false;
        }));
        assertFalse("A committed receipt takes precedence over withdrawal", checked[0]);
        assertEquals(committed, allWrites());
        assertEquals(List.of("Bestehend", "Erneut bestätigt"), titles(occurrenceId));
    }

    @Test public void retryAfterStepOrTaskDeletionNeverRecreatesTheCommittedResult() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Entfernt", 0);
        assertTrue(cases.today.addTodayStep.executeOnce("deleted-result", occurrenceId, input));
        String added = repository.steps.occurrenceSteps(occurrenceId).get(1).id;
        assertEquals(RemoveTodayStep.Result.REMOVED, cases.today.removeTodayStep.execute(added));
        List<String> deleted = allWrites();
        assertTrue(cases.today.addTodayStep.executeOnce("deleted-result", occurrenceId, input));
        assertEquals(deleted, allWrites());

        repository.catalog.deleteTask(task);
        deleted = allWrites();
        assertTrue(cases.today.addTodayStep.wasApplied("deleted-result"));
        assertTrue(cases.today.addTodayStep.executeOnce("deleted-result", occurrenceId, input));
        assertEquals(deleted, allWrites());
    }

    @Test public void aNewRequestMayAddTheSameTextAgain() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Gleich", 0);
        assertTrue(cases.today.addTodayStep.executeOnce("first", occurrenceId, input));
        assertTrue(cases.today.addTodayStep.executeOnce("second", occurrenceId, input));
        List<OccurrenceStep> executions = repository.steps.occurrenceSteps(occurrenceId);
        assertEquals(List.of("Bestehend", "Gleich", "Gleich"), titles(occurrenceId));
        assertNotEquals(executions.get(1).id, executions.get(2).id);
        assertNotEquals(executions.get(1).sourceTemplateId, executions.get(2).sourceTemplateId);
    }

    @Test public void existingIdentitiesFollowUpsAndMissingRequestsCannotCrossCreationBoundary() {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Neu", 0);
        List<String> before = allWrites();
        assertThrows(IllegalArgumentException.class, () -> cases.today.addTodayStep.executeOnce(
                "existing", occurrenceId, repository.stepTemplates.templates(task).get(0).definition()));
        TaskStepDefinition followUp = new TaskStepDefinition(null, 0, "Folge", 0, 0,
                input.prescription, "", StepActivationKind.FOLLOW_UP);
        assertThrows(IllegalArgumentException.class, () -> cases.today.addTodayStep.executeOnce(
                "follow-up", occurrenceId, followUp));
        assertThrows(IllegalArgumentException.class, () -> cases.today.addTodayStep.executeOnce(
                "missing-input", occurrenceId, null));
        assertThrows(IllegalArgumentException.class, () -> cases.today.addTodayStep.executeOnce(
                " ", occurrenceId, input));
        assertThrows(IllegalArgumentException.class, () -> cases.today.addTodayStep.wasApplied(null));
        assertEquals(before, allWrites());
    }

    private void verifyRollback(String table) {
        TaskId task = seed();
        String occurrenceId = occurrence(task).id;
        TaskStepDefinition input = plain("Wiederholung nach Fehler", 0);
        List<String> before = allWrites();
        db.getOpenHelper().getWritableDatabase().execSQL("CREATE TRIGGER reject_add BEFORE INSERT ON "
                + table + " BEGIN SELECT RAISE(ABORT,'injected addition failure'); END");
        assertThrows(RuntimeException.class, () -> cases.today.addTodayStep.executeOnce(
                "retry", occurrenceId, input));
        assertFalse(cases.today.addTodayStep.wasApplied("retry"));
        assertEquals(before, allWrites());
        db.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_add");
        assertTrue(cases.today.addTodayStep.executeOnce("retry", occurrenceId, input));
        assertTrue(cases.today.addTodayStep.wasApplied("retry"));
        assertEquals(List.of("Bestehend", "Wiederholung nach Fehler"), titles(occurrenceId));
        assertEquals(2, repository.stepTemplates.templates(task).size());
    }

    private void assertUnavailable(String requestId, String occurrenceId) {
        List<String> before = allWrites();
        assertNull(cases.today.addTodayStep.loadIfAvailable(occurrenceId));
        assertFalse(cases.today.addTodayStep.executeOnce(requestId, occurrenceId, plain("Nicht speichern", 0)));
        assertFalse(cases.today.addTodayStep.wasApplied(requestId));
        assertEquals(before, allWrites());
    }

    private TaskId seed() { return seed(Recurrence.DAILY, List.of(plain("Bestehend", 0))); }

    private TaskId seed(Recurrence recurrence, List<TaskStepDefinition> steps) {
        TaskId task = cases.catalog.definitions.create(new TaskDefinition("Routine", null, TaskSlot.MORNING,
                recurrence, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", MissedOccurrenceMode.ACCUMULATE, steps));
        cases.today.materializeDue.execute();
        assertNotNull(occurrence(task));
        return task;
    }

    private Occurrence occurrence(TaskId task) {
        return repository.findOccurrence(task, clock.today(), TaskSlot.MORNING);
    }

    private List<String> titles(String occurrenceId) {
        return repository.steps.occurrenceSteps(occurrenceId).stream()
                .map(value -> value.text).collect(Collectors.toList());
    }

    private TaskStepDefinition plain(String title, int position) {
        return step(title, position, StepPrescription.forAmount(StepAmount.none()), "", 0, 0);
    }

    private TaskStepDefinition step(String title, int position, StepPrescription prescription,
                                    String note, int weekdays, int interval) {
        return new TaskStepDefinition(null, position, title, weekdays, interval, prescription,
                note, StepActivationKind.SCHEDULED);
    }

    private void openDatabase() {
        db = Room.databaseBuilder(context, AppDatabase.class, databaseName).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(db);
        cases = new ApplicationUseCaseComposition(db, clock, () -> "add-" + (++sequence), ComboPolicySource.defaults());
    }

    private List<String> allWrites() {
        return snapshot("tasks", "task_schedule_entries", "task_steps", "occurrences", "occurrence_steps",
                "repetition_results", "stats", "reward_bookings", "combo_progress",
                "combo_obligations", "timer_sessions", "task_write_receipts");
    }

    private List<String> snapshot(String... tables) {
        List<String> result = new ArrayList<>();
        for (String table : tables) {
            result.add(table);
            result.addAll(rows("SELECT * FROM " + table + " ORDER BY rowid"));
        }
        return result;
    }

    private List<String> rows(String sql, Object... args) {
        List<String> result = new ArrayList<>();
        try (Cursor cursor = db.getOpenHelper().getReadableDatabase().query(sql, args)) {
            while (cursor.moveToNext())
                for (int column = 0; column < cursor.getColumnCount(); column++)
                    result.add(cursor.getString(column));
        }
        return result;
    }

    private static final class MutableClock implements Clock {
        private LocalDate day = LocalDate.of(2026, 10, 15);
        public LocalDate today() { return day; }
        public LocalTime time() { return LocalTime.NOON; }
    }
}

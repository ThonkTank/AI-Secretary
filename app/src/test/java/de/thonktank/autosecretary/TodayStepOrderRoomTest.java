package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.Cursor;

import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.data.local.StepDetailsUpdate;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.MoveTodayStep;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult.Status;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TodayStepOrderRoomTest {
    private final RoomTrace trace = RoomTrace.scoped();
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private int id;

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries().setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
    }

    @After public void tearDown() { database.close(); }

    @Test public void roomWritesOnlyChangedPositionsAndNeverTemplatesOrRepetitions() {
        MutableClock clock = new MutableClock();
        de.thonktank.autosecretary.domain.usecase.IdGenerator ids = () -> "id-" + ++id;
        var app = new ApplicationUseCaseComposition(database, clock, ids, ComboPolicySource.defaults());
        app.catalog.definitions.create(TaskDefinition.basic(
                "Routine", TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                Arrays.asList("A", "B", "C", "D", "E")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        java.util.List<OccurrenceStep> steps = repository.steps.occurrenceSteps(occurrence.id);
        repository.steps.updateExecutionProgress(steps.get(1), steps.get(1).complete());
        repository.steps.updateExecutionProgress(steps.get(3), steps.get(3).complete());
        OccurrenceStep first = steps.get(0);
        database.stepEdits().updateOccurrenceDetails(new StepDetailsUpdate(first.id, first.text, first.note,
                "SETS_REPS", 2, 12, null, "INHERIT", null));
        var quantitative = repository.steps.findOccurrenceStep(first.id);
        repository.steps.updateExecutionProgress(quantitative, quantitative.recordRepetitionResult(9));

        SupportSQLiteDatabase sql = database.getOpenHelper().getWritableDatabase();
        installAudit(sql);
        TodayStepMoveResult result = app.today.moveTodayStep.execute(
                steps.get(4).id, steps.get(0).id);

        assertEquals(TodayStepMoveResult.Status.MOVED, result.status);
        assertEquals(3, result.positionUpdates.size());
        assertEquals(3, auditCount(sql, "occurrence_steps"));
        assertEquals(0, auditCount(sql, "task_steps"));
        assertEquals(0, auditCount(sql, "repetition_results"));
        assertEquals(Collections.singletonList(9), repository.steps.findOccurrenceStep(steps.get(0).id)
                .repetitionProgress.repetitions());
        assertEquals(5, repository.stepTemplates.templates(occurrence.taskId).size());

        TodayStepMoveResult noChange = app.today.moveTodayStep.execute(
                steps.get(4).id, steps.get(0).id);
        assertEquals(TodayStepMoveResult.Status.NO_CHANGE, noChange.status);
        assertEquals(3, auditCount(sql, "occurrence_steps"));
    }

    @Test public void rejectedMovesAndSelfDropNeverWrite() {
        MutableClock clock = new MutableClock();
        var app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        for (String name : Arrays.asList("Routine", "Other")) {
            app.catalog.definitions.create(TaskDefinition.basic(name, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, Arrays.asList("A", "B", "C")));
        }
        app.today.materializeDue.execute();
        var occurrences = repository.today.openOccurrences();
        Occurrence occurrence = occurrences.get(0);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        String other = repository.steps.occurrenceSteps(occurrences.get(1).id).get(0).id;
        String first = steps.get(0).id;
        OccurrenceStep done = steps.get(1);
        repository.steps.updateExecutionProgress(done, done.complete());

        SupportSQLiteDatabase sql = database.getOpenHelper().getWritableDatabase();
        installAudit(sql);
        var move = app.today.moveTodayStep;
        assertNoWrites(sql, Status.STEP_ALREADY_DONE, measuredMove(move, done.id, first, done.id, occurrence.id));
        assertNoWrites(sql, Status.INVALID_TARGET, measuredMove(move, first, done.id, first, occurrence.id));
        assertNoWrites(sql, Status.TARGET_IN_OTHER_OCCURRENCE, measuredMove(move, first, other, first, occurrence.id, other));
        assertNoWrites(sql, Status.INVALID_TARGET, measuredMove(move, first, "missing", first, occurrence.id, "missing"));
        assertNoWrites(sql, Status.INVALID_TARGET, measuredMove(move, "missing", first, "missing"));
        assertNoWrites(sql, Status.NO_CHANGE, measuredMove(move, first, first, first, occurrence.id));

        repository.today.updateOccurrenceState(occurrence.complete(clock.today()));
        assertNoWrites(sql, Status.OCCURRENCE_CLOSED, measuredMove(move, steps.get(2).id, first, steps.get(2).id, occurrence.id));
    }

    @Test public void moveUsesFullOrderIncludingDeferredStepsAndAppendsWithoutTargetLookup() {
        MutableClock clock = new MutableClock();
        var app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id,
                ComboPolicySource.defaults());
        app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("A", "X", "B")));
        app.today.materializeDue.execute();
        String owner = repository.today.openOccurrences().get(0).id;
        var steps = repository.steps.occurrenceSteps(owner);
        String a = steps.get(0).id, x = steps.get(1).id, b = steps.get(2).id;
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, owner, x));
        var rows = TodayQueue.visible(app.today.loadDashboard.execute(clock.today()), clock.today());
        assertEquals(List.of(a, b), rows.get(0).task.steps.stream().map(step -> step.id).toList());

        var move = app.today.moveTodayStep;
        var moved = measuredMove(move, b, a, b, owner);
        assertEquals(Status.MOVED, moved.status);
        assertEquals(List.of(b, a, x), moved.openStepIds);
        assertEquals(moved.openStepIds, repository.steps.occurrenceSteps(owner).stream()
                .map(step -> step.id).toList());
        var appended = measuredMove(move, b, null, b, owner);
        assertEquals(Status.MOVED, appended.status);
        assertEquals(List.of(a, x, b), appended.openStepIds);
    }

    private TodayStepMoveResult measuredMove(MoveTodayStep move, String source, String before,
                                             String... readIds) {
        var result = trace.measure(() -> move.execute(source, before));
        // Source owner, full order, then (only for an absent target) target owner.
        assertEquals(Arrays.asList(readIds), trace.reads().stream()
                .filter(q -> q.sql().contains("occurrence_steps"))
                .map(q -> q.args().get(0)).toList());
        assertEquals(readIds.length == 3 ? List.of(source, before) : List.of(source),
                trace.bindings("SELECT occurrenceId FROM occurrence_steps WHERE id="));
        if (!result.moved()) assertTrue(trace.writesTo("occurrence_steps").isEmpty());
        return result;
    }

    private static void assertNoWrites(SupportSQLiteDatabase sql, Status expected,
                                       TodayStepMoveResult result) {
        assertEquals(expected, result.status);
        assertEquals(Collections.emptyList(), result.positionUpdates);
        try (Cursor cursor = sql.query("SELECT * FROM write_audit")) {
            assertEquals(0, cursor.getCount());
        }
    }

    private static void installAudit(SupportSQLiteDatabase sql) {
        sql.execSQL("CREATE TEMP TABLE write_audit(tableName TEXT NOT NULL, rowId TEXT NOT NULL)");
        sql.execSQL("CREATE TEMP TRIGGER audit_occurrence AFTER UPDATE OF position ON "
                + "occurrence_steps BEGIN INSERT INTO write_audit VALUES "
                + "('occurrence_steps', NEW.id); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_templates AFTER UPDATE ON task_steps BEGIN "
                + "INSERT INTO write_audit VALUES ('task_steps', NEW.id); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_templates_insert AFTER INSERT ON task_steps BEGIN "
                + "INSERT INTO write_audit VALUES ('task_steps', NEW.id); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_templates_delete AFTER DELETE ON task_steps BEGIN "
                + "INSERT INTO write_audit VALUES ('task_steps', OLD.id); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_repetitions_update AFTER UPDATE ON "
                + "repetition_results BEGIN INSERT INTO write_audit VALUES "
                + "('repetition_results', NEW.stepId); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_repetitions_insert AFTER INSERT ON "
                + "repetition_results BEGIN INSERT INTO write_audit VALUES "
                + "('repetition_results', NEW.stepId); END");
        sql.execSQL("CREATE TEMP TRIGGER audit_repetitions_delete AFTER DELETE ON "
                + "repetition_results BEGIN INSERT INTO write_audit VALUES "
                + "('repetition_results', OLD.stepId); END");
    }

    private static int auditCount(SupportSQLiteDatabase sql, String table) {
        try (Cursor cursor = sql.query("SELECT COUNT(*) FROM write_audit WHERE tableName = ?",
                new Object[]{table})) {
            cursor.moveToFirst();
            return cursor.getInt(0);
        }
    }

    private static final class MutableClock implements Clock {
        @Override public LocalDate today() { return LocalDate.of(2026, 8, 21); }
        @Override public LocalTime time() { return LocalTime.NOON; }
    }
}

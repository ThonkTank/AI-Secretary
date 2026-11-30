package de.thonktank.autosecretary.data.local;

import static org.junit.Assert.*;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.usecase.EditStepNote;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35}, manifest = Config.NONE)
public final class PersistedStepNotesTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final String name = "notes-upgrade-" + UUID.randomUUID();
    private AppDatabase room;
    private SupportSQLiteDatabase db;

    @After public void close() {
        if (room != null) room.close();
        context.deleteDatabase(name);
    }

    @Test public void editingChangesOnlySelectedExecutionAndTemplateAndSurvivesReopen() {
        openWithNotes();
        EditStepNote edit = editor();
        assertEquals("Heute\nGewicht: Körpergewicht + 5 lb", edit.load("step").note);
        edit.save("step", "42 kg\nLangsam absenken");
        assertEquals("42 kg\nLangsam absenken", edit.load("step").note);
        assertEquals("42 kg\nLangsam absenken", text("task_steps", "template", "note"));
        assertEquals("42 kg\nLangsam absenken", text("flow_run_steps", "runtime", "note"));
        assertEquals("Andere Ausführung", text("occurrence_steps", "other", "note"));
        assertEquals(2, count("repetition_results"));
        assertEquals(1, count("timer_sessions"));
        assertEquals("0", text("occurrence_steps", "step", "done"));
        edit.save("runtime", "45 kg");
        assertEquals("45 kg", text("task_steps", "template", "note"));
        assertEquals("45 kg", text("flow_run_steps", "runtime", "note"));
        assertEquals("90000", text("flow_run_steps", "runtime", "readyAtEpochMillis"));
        room.close(); room = openRoom(); db = room.getOpenHelper().getWritableDatabase();
        assertEquals("45 kg", editor().load("step").note);
        editor().save("step", ""); assertEquals("", editor().load("step").note);
        assertNull(editor().load("missing"));
        assertThrows(IllegalArgumentException.class, () -> editor().save("missing", "x"));
    }

    @Test public void failedTemplateWriteRollsBackTheExecutionNote() {
        openWithNotes();
        String original = editor().load("step").note;
        db.execSQL("CREATE TRIGGER reject_note BEFORE UPDATE OF note ON task_steps BEGIN SELECT RAISE(ABORT,'injected'); END");
        assertThrows(RuntimeException.class, () -> editor().save("step", "Darf nicht bleiben"));
        assertEquals(original, editor().load("step").note);
    }

    @Test public void orphanAndCompletedNotesRemainEditableWithoutRecreatingTemplates() {
        openWithNotes();
        db.execSQL("UPDATE occurrence_steps SET sourceTemplateId='missing-template',done=1 WHERE id='step'");
        editor().save("step", "Erledigt mit 40 kg");
        assertEquals("Erledigt mit 40 kg", editor().load("step").note);
        assertEquals("1", text("occurrence_steps", "step", "done"));
        assertEquals(0, scalarInt("SELECT COUNT(*) FROM task_steps WHERE id='missing-template'"));
    }

    @Test public void noteConversionHandlesEveryModeWithoutRoundingOrRepeatedLines() {
        assertEquals("Gewicht: Körpergewicht", LegacyTrainingNote.append("", "BODYWEIGHT", "NONE", null));
        assertEquals("Text", LegacyTrainingNote.append("Text", "UNSPECIFIED", "NONE", null));
        assertEquals("Text", LegacyTrainingNote.append("Text", "EXTERNAL", "KG", null));
        assertEquals("Gewicht: 0 kg", LegacyTrainingNote.append("", "EXTERNAL", "KG", 0L));
        assertEquals("Text\nGewicht: 2,5 lb", LegacyTrainingNote.append("Text\n", "EXTERNAL", "LB", 2500L));
        assertEquals("Gewicht: 40 kg", LegacyTrainingNote.append("Gewicht: 40 kg", "EXTERNAL", "KG", 40000L));
    }

    private EditStepNote editor() {
        RoomTransactionRunner transactions = new RoomTransactionRunner(room);
        return new EditStepNote(new RoomStepRepository(room, transactions), transactions);
    }
    private AppDatabase openRoom() {
        return Room.databaseBuilder(context, AppDatabase.class, name)
                .allowMainThreadQueries().build();
    }
    private void openWithNotes() {
        room = openRoom(); db = room.getOpenHelper().getWritableDatabase();
        room.runInTransaction(() -> {
            SupportSQLiteDatabase source = db;
            insert(source, "tasks", "id", "task", "title", "Training", "taskKind", "TASK");
            insert(source, "task_steps", "id", "template", "taskId", "task", "text", "Rudern", "note", "Sitz 7\nGewicht: 40,125 kg",
                    "amountKind", "SETS_REPS", "plannedSets", 3, "plannedReps", 12, "restTimerMode", "INHERIT");
            insert(source, "occurrences", "id", "occ", "taskId", "task");
            for (String id : Arrays.asList("step", "other")) insert(source, "occurrence_steps", "id", id,
                    "occurrenceId", "occ", "sourceTemplateId", "template", "flowRunStepId", id.equals("step") ? "runtime" : null, "text", "Rudern",
                    "note", id.equals("step") ? "Heute\nGewicht: Körpergewicht + 5 lb" : "Andere Ausführung", "amountKind", "SETS_REPS",
                    "plannedSets", 3, "plannedReps", 12, "restTimerMode", "INHERIT");
            insert(source, "repetition_results", "stepId", "step", "slotIndex", 0, "actualRepetitions", 10);
            insert(source, "repetition_results", "stepId", "step", "slotIndex", 1, "actualRepetitions", 11);
            insert(source, "reward_bookings", "id", "booking", "occurrenceId", "occ", "occurrenceStepId", "step", "xpDelta", 77);
            insert(source, "reward_assignments", "bookingId", "booking", "occurrenceId", "occ");
            insert(source, "timer_sessions", "id", "timer", "stepId", "step");
            insert(source, "step_transitions", "sourceStepId", "template", "targetStepId", "template");
            insert(source, "flow_step_waits", "stepId", "template");
            insert(source, "capacity_resources", "id", "resource");
            insert(source, "step_resource_leases", "id", "definition-lease", "taskId", "task", "resourceId", "resource",
                    "acquireStepId", "template", "releaseStepId", "template");
            insert(source, "step_flow_runs", "id", "run", "taskId", "task");
            insert(source, "flow_run_steps", "id", "runtime", "runId", "run", "sourceTemplateId", "template", "text", "Rudern",
                    "note", "Lauf\nGewicht: Körpergewicht mit 12,345 kg Unterstützung",
                    "state", "WAITING_TIME", "readyAtEpochMillis", 90000L);
            insert(source, "flow_run_resources", "id", "lease", "runId", "run", "acquireStepId", "runtime",
                    "releaseStepId", "runtime", "state", "ACTIVE");
            insert(source, "flow_run_edges", "runId", "run", "sourceStepId", "runtime", "targetStepId", "runtime");
        });
    }

    /** Complete schema fixture without relying on current Java entities for retired columns. */
    private static void insert(SupportSQLiteDatabase db, String table, Object... fields) {
        ContentValues values = new ContentValues();
        try (Cursor columns = db.query("PRAGMA table_info(" + table + ")")) {
            while (columns.moveToNext()) if (columns.getInt(3) != 0 && columns.isNull(4)) {
                if (columns.getString(2).equals("INTEGER")) values.put(columns.getString(1), 0);
                else values.put(columns.getString(1), "");
            }
        }
        for (int i = 0; i < fields.length; i += 2) {
            String key = (String) fields[i]; Object value = fields[i + 1];
            if (value == null) values.putNull(key);
            else if (value instanceof Number) values.put(key, ((Number) value).longValue());
            else values.put(key, value.toString());
        }
        db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values);
    }
    private int count(String table) { return scalarInt("SELECT COUNT(*) FROM " + table); }
    private int scalarInt(String sql) { try (Cursor c = db.query(sql)) { c.moveToFirst(); return c.getInt(0); } }
    private String text(String table, String id, String column) { return text(table, "id", id, column); }
    private String text(String table, String key, String id, String column) {
        try (Cursor c = db.query("SELECT " + column + " FROM " + table + " WHERE " + key + "=?", new Object[]{id})) {
            assertTrue(c.moveToFirst()); return c.getString(0);
        }
    }
}

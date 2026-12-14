package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import de.thonktank.autosecretary.domain.steps.StepPositionCompaction;

import java.util.ArrayList;
import java.util.List;

/** Repairs only unambiguous normal step groups left sparse by earlier removals. */
public final class StepPositionMigration {
    private StepPositionMigration() { }

    public static final Migration FROM_37_TO_38 = new Migration(37, 38) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            compact(db, "task_steps",
                    "SELECT s.taskId,s.id,s.position FROM task_steps s "
                    + "JOIN tasks t ON t.id=s.taskId WHERE t.taskKind='TASK' "
                    + "ORDER BY s.taskId,s.position");
            compact(db, "occurrence_steps",
                    "SELECT s.occurrenceId,s.id,s.position FROM occurrence_steps s "
                    + "JOIN occurrences o ON o.id=s.occurrenceId JOIN tasks t ON t.id=o.taskId "
                    + "WHERE t.taskKind='TASK' AND o.state='OPEN' "
                    + "AND o.kind IN ('SCHEDULED','CONDITION') AND o.flowRunId IS NULL "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrence_steps f "
                    + "WHERE f.occurrenceId=o.id AND f.flowRunStepId IS NOT NULL) "
                    + "ORDER BY s.occurrenceId,s.position");
        }
    };

    private static void compact(SupportSQLiteDatabase db, String table, String query) {
        List<Row> group = new ArrayList<>();
        List<Row> changes = new ArrayList<>();
        String owner = null;
        // Capture the original positions before any UPDATE; no rank calculation over changed rows.
        try (android.database.Cursor rows = db.query(query)) {
            while (rows.moveToNext()) {
                String nextOwner = rows.getString(0);
                if (!nextOwner.equals(owner)) {
                    collectChanges(group, changes);
                    group.clear();
                    owner = nextOwner;
                }
                group.add(new Row(rows.getString(1), rows.getLong(2)));
            }
        }
        collectChanges(group, changes);
        for (Row change : changes)
            db.execSQL("UPDATE " + table + " SET position=? WHERE id=?",
                    new Object[]{change.position, change.id});
    }

    private static void collectChanges(List<Row> group, List<Row> changes) {
        for (int index : StepPositionCompaction.changedIndices(group, row -> row.position))
            changes.add(new Row(group.get(index).id, index));
    }

    private static final class Row {
        final String id;
        final long position;

        Row(String id, long position) {
            this.id = id;
            this.position = position;
        }
    }
}

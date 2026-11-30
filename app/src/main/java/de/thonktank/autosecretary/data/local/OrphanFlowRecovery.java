package de.thonktank.autosecretary.data.local;

import android.database.Cursor;
import android.util.Log;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Reports the recovery archive already present on supported installations. */
final class OrphanFlowRecovery {
    private OrphanFlowRecovery() { }

    static void report(SupportSQLiteDatabase db) {
        try (Cursor rows = db.query("SELECT sourceSchema,sourceTable,COUNT(*) FROM migration_recovery "
                + "GROUP BY sourceSchema,sourceTable ORDER BY sourceSchema,sourceTable")) {
            while (rows.moveToNext()) Log.i("MigrationRecovery", "Committed recovery: schema="
                    + rows.getInt(0) + " table=" + rows.getString(1) + " archivedRows=" + rows.getLong(2));
        }
    }
}

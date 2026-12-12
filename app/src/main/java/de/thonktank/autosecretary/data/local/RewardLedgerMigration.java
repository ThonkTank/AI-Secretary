package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Rebinds ledger lifetime without changing historical evidence or materialized totals. */
public final class RewardLedgerMigration {
    private RewardLedgerMigration() { }

    public static final Migration FROM_36_TO_37 = new Migration(36, 37) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            // The old optional assignment is the authoritative effective location.
            // A mismatch with an extant step or an extant original must not be silently repaired.
            requireEmpty(db, "SELECT b.id FROM reward_bookings b LEFT JOIN reward_assignments a "
                    + "ON a.bookingId=b.id JOIN occurrence_steps s ON s.id=b.occurrenceStepId "
                    + "WHERE COALESCE(a.occurrenceId,b.occurrenceId)<>s.occurrenceId",
                    "Reward owner differs from step owner");
            requireEmpty(db, "SELECT r.id FROM reward_bookings r JOIN reward_bookings o "
                    + "ON o.id=r.reversesBookingId LEFT JOIN reward_assignments ra ON ra.bookingId=r.id "
                    + "LEFT JOIN reward_assignments oa ON oa.bookingId=o.id "
                    + "WHERE COALESCE(ra.occurrenceId,r.occurrenceId)<>COALESCE(oa.occurrenceId,o.occurrenceId) "
                    + "OR r.occurrenceStepId IS NOT o.occurrenceStepId",
                    "Reward reversal differs from original owner");
            db.execSQL("CREATE TABLE reward_bookings_new (id TEXT NOT NULL PRIMARY KEY, "
                    + "transactionId TEXT NOT NULL, occurrenceId TEXT NOT NULL, effectiveOccurrenceId TEXT NOT NULL, "
                    + "occurrenceStepId TEXT, ownerId TEXT NOT NULL, kind TEXT NOT NULL, target TEXT NOT NULL, "
                    + "xpDelta INTEGER NOT NULL, comboPointDelta INTEGER NOT NULL, bookedOn TEXT NOT NULL, "
                    + "reversesBookingId TEXT, plannedXp INTEGER, "
                    + "FOREIGN KEY(effectiveOccurrenceId) REFERENCES occurrences(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(occurrenceStepId) REFERENCES occurrence_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            String columns = "id,transactionId,occurrenceId,effectiveOccurrenceId,occurrenceStepId,ownerId,"
                    + "kind,target,xpDelta,comboPointDelta,bookedOn,reversesBookingId,plannedXp";
            String source = "SELECT b.id,b.transactionId,b.occurrenceId,COALESCE(a.occurrenceId,b.occurrenceId),"
                    + "b.occurrenceStepId,b.ownerId,b.kind,b.target,b.xpDelta,b.comboPointDelta,b.bookedOn,"
                    + "b.reversesBookingId,b.plannedXp FROM reward_bookings b LEFT JOIN reward_assignments a ON a.bookingId=b.id";
            db.execSQL("INSERT INTO reward_bookings_new(" + columns + ") " + source);
            requireEmpty(db, source + " EXCEPT SELECT " + columns + " FROM reward_bookings_new",
                    "Reward ledger copy lost evidence");
            requireEmpty(db, "SELECT " + columns + " FROM reward_bookings_new EXCEPT " + source,
                    "Reward ledger copy introduced evidence");
            requireEmpty(db, "PRAGMA foreign_key_check(reward_bookings_new)", "Reward ledger foreign key violation");
            // Drop the dependent table first; the new table has no references to either retired table.
            db.execSQL("DROP TABLE reward_assignments");
            db.execSQL("DROP TABLE reward_bookings");
            db.execSQL("ALTER TABLE reward_bookings_new RENAME TO reward_bookings");
            for (String column : new String[]{"transactionId", "effectiveOccurrenceId", "occurrenceStepId", "ownerId"})
                db.execSQL("CREATE INDEX index_reward_bookings_" + column + " ON reward_bookings(" + column + ")");
            db.execSQL("CREATE UNIQUE INDEX index_reward_bookings_reversesBookingId ON reward_bookings(reversesBookingId)");
            // Missing originals in already damaged history are not fabricated or removed.
        }
    };

    private static void requireEmpty(SupportSQLiteDatabase db, String query, String message) {
        try (android.database.Cursor rows = db.query(query)) {
            if (rows.moveToFirst()) throw new IllegalStateException(message);
        }
    }
}

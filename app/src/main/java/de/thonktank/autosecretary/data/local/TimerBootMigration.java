package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

/** Existing elapsed deadlines have no provable boot until first recovery. */
public final class TimerBootMigration {
    private TimerBootMigration() { }

    public static final Migration FROM_38_TO_39 = new Migration(38, 39) {
        @Override public void migrate(@NonNull SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE timer_sessions ADD COLUMN bootCount INTEGER");
        }
    };
}

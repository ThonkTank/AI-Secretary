package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.DiagnosticBootstrap;

import android.content.Context;

import androidx.room.Room;
import androidx.room.RoomDatabase;


public final class DatabaseFactory {
    public AppDatabase create(Context context) {
        return builder(context, "auto_secretary.db").build();
    }

    /** Migration tests open isolated files through the same chain and recovery callback. */
    @androidx.annotation.VisibleForTesting
    public static RoomDatabase.Builder<AppDatabase> builder(Context context, String name) {
        DiagnosticBootstrap.requireNormalDatabaseAccess();
        return Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class, name)
                .addMigrations(RewardLedgerMigration.FROM_36_TO_37, StepPositionMigration.FROM_37_TO_38,
                        TimerBootMigration.FROM_38_TO_39)
                .addCallback(new androidx.room.RoomDatabase.Callback() {
                    @Override public void onOpen(androidx.sqlite.db.SupportSQLiteDatabase db) {
                        OrphanFlowRecovery.report(db);
                    }
                });
    }
}

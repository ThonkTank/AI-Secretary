package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.DiagnosticBootstrap;

import android.content.Context;

import androidx.room.Room;


public final class DatabaseFactory {
    public AppDatabase create(Context context) {
        DiagnosticBootstrap.requireNormalDatabaseAccess();
        return Room.databaseBuilder(context.getApplicationContext(), AppDatabase.class,
                        "auto_secretary.db")
                .addMigrations(RewardLedgerMigration.FROM_36_TO_37, StepPositionMigration.FROM_37_TO_38,
                        TimerBootMigration.FROM_38_TO_39)
                .addCallback(new androidx.room.RoomDatabase.Callback() {
                    @Override public void onOpen(androidx.sqlite.db.SupportSQLiteDatabase db) {
                        OrphanFlowRecovery.report(db);
                    }
                })
                .build();
    }
}

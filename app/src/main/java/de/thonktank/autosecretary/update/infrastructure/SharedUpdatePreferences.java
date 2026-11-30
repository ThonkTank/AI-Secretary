package de.thonktank.autosecretary.update.infrastructure;

import android.content.Context;
import android.content.SharedPreferences;

import de.thonktank.autosecretary.update.application.UpdatePreferences;

/** Dedicated update persistence. */
public final class SharedUpdatePreferences implements UpdatePreferences {
    static final String FILE = "forest_updates";
    static final String LAST_UPDATE_CHECK = "last_update_check";
    static final String POSTPONED_UPDATE_CODE = "postponed_update_code";
    static final String POSTPONED_UPDATE_AT = "postponed_update_at";
    private static final long UPDATE_INTERVAL_MS = 24L * 60L * 60L * 1000L;

    private final SharedPreferences preferences;

    public SharedUpdatePreferences(Context context) {
        Context app = context.getApplicationContext();
        preferences = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    @Override public boolean shouldCheckUpdates(long nowMillis) {
        long previous = preferences.getLong(LAST_UPDATE_CHECK, 0L);
        return previous <= 0L || nowMillis < previous || nowMillis - previous >= UPDATE_INTERVAL_MS;
    }

    @Override public void markUpdateCheck(long nowMillis) {
        preferences.edit().putLong(LAST_UPDATE_CHECK, nowMillis).apply();
    }

    @Override public boolean shouldPromptForUpdate(long versionCode, long nowMillis) {
        long postponedCode = preferences.getLong(POSTPONED_UPDATE_CODE, -1L);
        long postponedAt = preferences.getLong(POSTPONED_UPDATE_AT, 0L);
        return postponedCode != versionCode || nowMillis < postponedAt
                || nowMillis - postponedAt >= UPDATE_INTERVAL_MS;
    }

    @Override public void postponeUpdate(long versionCode, long nowMillis) {
        preferences.edit().putLong(POSTPONED_UPDATE_CODE, versionCode)
                .putLong(POSTPONED_UPDATE_AT, nowMillis).apply();
    }

}

package de.thonktank.autosecretary.timer;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

public final class AndroidTimerClock implements TimerClock {
    private final ContentResolver resolver;
    private volatile Integer knownBoot;

    public AndroidTimerClock(Context context) {
        resolver = context.getApplicationContext().getContentResolver();
    }

    @Override public Integer bootCount() {
        // This process cannot survive a reboot. Only cache a successful read.
        if (knownBoot == null) {
            try {
                int count = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1);
                if (count >= 0) knownBoot = count;
            } catch (SecurityException unavailable) {
                return null;
            }
        }
        return knownBoot;
    }

    @Override public long elapsedRealtime() {
        return android.os.SystemClock.elapsedRealtime();
    }

    @Override public long epochMillis() {
        return System.currentTimeMillis();
    }
}

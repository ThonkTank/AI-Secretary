package de.thonktank.autosecretary.timer;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import de.thonktank.autosecretary.AutoSecretaryApplication;
import de.thonktank.autosecretary.DiagnosticBootstrap;

public final class TimerAlarmReceiver extends BroadcastReceiver {
    public static final String ACTION_FINISH = "de.thonktank.autosecretary.TIMER_FINISH";
    public static final String EXTRA_TIMER_ID = "timer_id";

    static final String EXTRA_TARGET_EPOCH = "target_epoch";

    @Override public void onReceive(Context context, Intent intent) {
        if (DiagnosticBootstrap.isDiagnosing()) return;
        String id = intent == null ? null : intent.getStringExtra(EXTRA_TIMER_ID);
        if (id == null || id.isEmpty()) return;
        PendingResult pending = goAsync();
        Long expectedTarget = intent.hasExtra(EXTRA_TARGET_EPOCH)
                ? intent.getLongExtra(EXTRA_TARGET_EPOCH, 0) : null;
        AutoSecretaryApplication.from(context).container().timers.finishIfDue(id, expectedTarget, pending::finish);
    }
}

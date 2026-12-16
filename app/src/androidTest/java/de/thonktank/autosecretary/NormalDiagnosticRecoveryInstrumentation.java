package de.thonktank.autosecretary;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.util.Log;

import de.thonktank.autosecretary.ui.today.ProductActivitySession;

/** A fresh ordinary Application, used only to accept recovery of isolated native fixtures. */
public final class NormalDiagnosticRecoveryInstrumentation extends Instrumentation {
    private boolean bootProbe;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        bootProbe = arguments != null && "523".equals(arguments.getString("bootProbe"));
        start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            DiagnosticFixtures.requireIsolated(getTargetContext());
            DiagnosticFixtures.check(!DiagnosticBootstrap.isDiagnosing(), "Diagnostic mode survived process restart");
            if (bootProbe) {
                if (android.os.Build.VERSION.SDK_INT != 37) throw new AssertionError("Expected API 37");
                android.content.Context app = getTargetContext().getApplicationContext();
                int uid = android.os.Process.myUid();
                if (!(app instanceof AutoSecretaryApplication) || uid != app.getApplicationInfo().uid
                        || uid < 10000) throw new AssertionError("Wrong app context");
                int cold = readBoot(app);
                int recreated;
                try (ProductActivitySession screen = new ProductActivitySession(this)) {
                    screen.launch();
                    recreated = readBoot(screen.recreate().getApplicationContext());
                }
                android.content.SharedPreferences prefs = app.getSharedPreferences("probe523", 0);
                String token = prefs.getString("token", null);
                if (token == null) {
                    token = java.util.UUID.randomUUID().toString();
                    if (!prefs.edit().putString("token", token).commit()) throw new AssertionError();
                }
                result.putString("stream", "\nBOOT523 " + uid + " " + android.os.Process.myPid()
                        + " " + app.getPackageManager().getPackageInfo(app.getPackageName(), 0).getLongVersionCode()
                        + " " + cold + " " + recreated + " " + System.currentTimeMillis() + " " + token + "\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            try (ProductActivitySession activity = new ProductActivitySession(this)) {
                activity.launch();
                DiagnosticFixtures.awaitNormalRecovery(getTargetContext());
            }
            result.putString("stream", "\nOK (1 normal diagnostic recovery)\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Log.e("DiagnosticNormal", "Normal lifecycle recovery failed", failure);
            result.putString("stream", "\nFAIL: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }
    private static int readBoot(android.content.Context app) throws Exception {
        return android.provider.Settings.Global.getInt(app.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT);
    }
}

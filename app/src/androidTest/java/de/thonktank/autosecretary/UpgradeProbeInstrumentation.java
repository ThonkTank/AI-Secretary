package de.thonktank.autosecretary;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.util.Log;

/**
 * Minimal cross-installation runner. It deliberately avoids AndroidX/JUnit because an
 * instrumentation APK shares the target application's class loader after adb install -r; test
 * framework dependencies must therefore not become a hidden release-APK ABI requirement.
 */
public final class UpgradeProbeInstrumentation extends Instrumentation {
    private static final String TAG = "UpgradeProbe";

    private Bundle arguments;

    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        this.arguments = arguments == null ? Bundle.EMPTY : new Bundle(arguments);
        start();
    }

    @Override public void callApplicationOnCreate(android.app.Application application) {
        // Only the dedicated runner has a pre-provider diagnostic contract. Invalid legacy
        // requests do not start business initialization here, but are not a supported diagnosis.
        String phase = arguments == null ? "" : arguments.getString("upgradePhase", "");
        if ("assistant".equals(phase) || "seed".equals(phase) || "verify".equals(phase) || "resume".equals(phase) || "retry".equals(phase)) {
            super.callApplicationOnCreate(application);
        }
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        String phase = arguments.getString("upgradePhase", "");
        String fixtureId = arguments.getString("upgradeFixture", "");
        try {
            String measurement = "";
            if ("assistant".equals(phase)) {
                long elapsed = SignedAssistantProbe.verify(this);
                measurement = "\nFirst visible local proposal after " + elapsed + " ms";
            } else if ("seed".equals(phase)) {
                UpgradePersistenceProbe.seed(getTargetContext(), getContext(), this, fixtureId);
            } else if ("verify".equals(phase)) {
                UpgradePersistenceProbe.verify(getTargetContext(), getContext(), this, fixtureId);
            } else if ("resume".equals(phase) || "retry".equals(phase)) {
                UpgradePersistenceProbe.resume(getTargetContext(), getContext(), this, fixtureId,
                        "retry".equals(phase));
            } else {
                throw new AssertionError("Unsupported upgrade phase: " + phase
                        + "; diagnosis requires DiagnosticProbeInstrumentation");
            }
            result.putString("stream", measurement + "\nOK (1 probe)\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Log.e(TAG, "Upgrade probe failed in phase " + phase, failure);
            result.putString("shortMsg", failure.toString());
            result.putString("stream", "\nFAIL: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        }
    }

}

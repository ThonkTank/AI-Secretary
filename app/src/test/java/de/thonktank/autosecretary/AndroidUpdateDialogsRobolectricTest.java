package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;

import androidx.activity.result.ActivityResultRegistry;
import androidx.activity.result.contract.ActivityResultContract;
import androidx.core.app.ActivityOptionsCompat;

import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.update.infrastructure.UpdateInstaller;

import de.thonktank.autosecretary.update.domain.ReleaseMetadata;
import de.thonktank.autosecretary.update.domain.UpdateInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class AndroidUpdateDialogsRobolectricTest {
    @Test public void availableDialogFormatsSizeAndDelegatesChoice() throws Exception {
        try (ActivityController<TestActivity> activity =
                     Robolectric.buildActivity(TestActivity.class).setup()) {
            AtomicInteger accepted = new AtomicInteger();
            new AndroidUpdateDialogs(activity.get()).showAvailable(updateInfo(),
                    () -> { }, accepted::incrementAndGet, () -> { });

            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            ShadowAlertDialog shadowDialog = Shadow.extract(dialog);
            assertTrue(shadowDialog.getMessage().toString().contains("1,0 MB"));
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertEquals(1, accepted.get());
        }
    }

    @Test public void errorDialogDelegatesReleaseNavigation() {
        try (ActivityController<TestActivity> activity =
                     Robolectric.buildActivity(TestActivity.class).setup()) {
            AtomicInteger releases = new AtomicInteger();
            new AndroidUpdateDialogs(activity.get()).showError("Fehler",
                    releases::incrementAndGet, () -> { });

            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            ShadowAlertDialog shadowDialog = Shadow.extract(dialog);
            assertEquals("Fehler", shadowDialog.getMessage());
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            ShadowLooper.shadowMainLooper().idle();
            assertEquals(1, releases.get());
        }
    }

    @Test public void installSettingsDialogReportsSynchronousLauncherFailure() {
        try (ActivityController<TestActivity> activity =
                     Robolectric.buildActivity(TestActivity.class).setup()) {
            ActivityNotFoundException failure = new ActivityNotFoundException("No settings handler");
            AtomicReference<Throwable> logged = new AtomicReference<>();
            AtomicInteger launches = new AtomicInteger();
            AtomicReference<Intent> requested = new AtomicReference<>();
            AtomicInteger code = new AtomicInteger();
            AtomicReference<String> returned = new AtomicReference<>();
            class SettingsRegistry extends ActivityResultRegistry {
                @Override public <I, O> void onLaunch(int requestCode,
                        ActivityResultContract<I, O> contract, I input, ActivityOptionsCompat options) {
                    requested.set((Intent) input);
                    code.set(requestCode);
                    if (launches.incrementAndGet() == 1) throw failure;
                }
            }
            SettingsRegistry registry = new SettingsRegistry();
            AppLogger logger = new AppLogger() {
                @Override public void info(String tag, String message) { }
                @Override public void error(String tag, String message, Throwable error) {
                    logged.set(error);
                }
            };
            AndroidUpdatePlatform platform = new AndroidUpdatePlatform(activity.get(), registry,
                    returned::set, new UpdateInstaller(), logger, "owner", "repo");
            AtomicReference<Boolean> result = new AtomicReference<>();
            new AndroidUpdateDialogs(activity.get()).showInstallPermission(
                    () -> result.set(platform.openInstallSettings("options:1")), () -> { });
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
            ShadowLooper.shadowMainLooper().idle();

            assertEquals(Boolean.FALSE, result.get());
            assertFalse(dialog.isShowing());
            assertSame(failure, logged.get());
            assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, requested.get().getAction());
            assertEquals("package:" + activity.get().getPackageName(),
                    requested.get().getDataString());
            assertTrue(platform.openInstallSettings("options:2"));
            assertEquals(2, launches.get());
            int previous = code.get();
            assertTrue(registry.dispatchResult(previous, Activity.RESULT_CANCELED, null));
            assertEquals("options:2", returned.get());
            assertTrue(platform.openInstallSettings("options:3"));
            assertFalse(registry.dispatchResult(previous, Activity.RESULT_OK, null));
            assertEquals("options:2", returned.get());
            Bundle saved = new Bundle();
            registry.onSaveInstanceState(saved);
            SettingsRegistry restored = new SettingsRegistry();
            restored.onRestoreInstanceState(saved);
            assertTrue(restored.dispatchResult(code.get(), Activity.RESULT_OK, null));
            assertEquals("options:2", returned.get());
            new AndroidUpdatePlatform(activity.get(), restored, returned::set,
                    new UpdateInstaller(), logger, "owner", "repo").bindInstallSettings("options:3");
            assertEquals(3, launches.get());
            assertEquals("options:3", returned.get());
        }
    }

    private static UpdateInfo updateInfo() throws Exception {
        ReleaseMetadata metadata = ReleaseMetadata.create(3, "0.2.3",
                "de.thonktank.autosecretary", "AutoSecretary.apk", 1024 * 1024,
                String.join("", Collections.nCopies(64, "a")),
                String.join("", Collections.nCopies(64, "b")),
                String.join("", Collections.nCopies(40, "c")));
        return UpdateInfo.from(metadata, "https://github.com/AutoSecretary.apk");
    }

    public static final class TestActivity extends Activity { }
}

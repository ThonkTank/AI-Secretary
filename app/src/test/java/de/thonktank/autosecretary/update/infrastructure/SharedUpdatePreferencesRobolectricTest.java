package de.thonktank.autosecretary.update.infrastructure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.infrastructure.AppLogger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class SharedUpdatePreferencesRobolectricTest {
    private Context context;

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteSharedPreferences(SharedUpdatePreferences.FILE);
    }

    @After public void tearDown() {
        context.deleteSharedPreferences(SharedUpdatePreferences.FILE);
    }

    @Test public void dedicatedPreferencesSurviveReopening() {
        SharedUpdatePreferences installed = new SharedUpdatePreferences(context);
        installed.markUpdateCheck(1000);
        installed.postponeUpdate(42, 1000);
        SharedUpdatePreferences reopened = new SharedUpdatePreferences(context);
        assertFalse(reopened.shouldCheckUpdates(1100));
        assertFalse(reopened.shouldPromptForUpdate(42, 1100));
        assertTrue(reopened.shouldPromptForUpdate(43, 1100));
    }
}

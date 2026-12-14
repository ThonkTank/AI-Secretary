package de.thonktank.autosecretary;

import de.thonktank.autosecretary.ui.today.SetBarsView;
import de.thonktank.autosecretary.ui.today.FocusStepRowView;
import de.thonktank.autosecretary.presentation.today.FocusStepRowUiModel;
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel;
import de.thonktank.autosecretary.timer.TimerManager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Configuration;
import android.widget.HorizontalScrollView;
import android.app.Activity;
import android.view.View;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeProvider;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.annotation.Config;

import java.time.LocalTime;
import java.util.Collections;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class SetBarsViewTest {
    @Test public void savedAndOpenSetsStayOnOneScrollableLine() {
        Context context = ApplicationProvider.getApplicationContext();
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT);
        SetBarsView bars = new SetBarsView(context);
        bars.bind("sets", 20, Collections.emptyList(), -1, palette, ignored -> { });
        bars.bind("sets", 20, Collections.singletonList(12), 0, palette, ignored -> { });
        bars.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));

        assertEquals(dp(context, 20 * 30 - 8), bars.getMeasuredWidth());
        assertEquals(dp(context, 44), bars.getMeasuredHeight());
        assertTrue(bars.getContentDescription().toString().contains("Satz 1: 12"));
        assertTrue(bars.getContentDescription().toString().contains("Satz 20 offen"));
    }

    @Test public void representativeSetCountsKeepEverySlotAndTheRealHorizontalScrollBoundary() {
        int[] counts = {3, 8, 20, 21, 40};
        int[] widths = {412, 320, 412, 320, 412};
        float[] scales = {1f, 1f, 2f, 2f, 1.3f};
        DayPalette.Mode[] modes = {DayPalette.Mode.LIGHT, DayPalette.Mode.DARK,
                DayPalette.Mode.DARK, DayPalette.Mode.LIGHT, DayPalette.Mode.LIGHT};
        Context base = ApplicationProvider.getApplicationContext();
        for (int i = 0; i < counts.length; i++) {
            int count = counts[i];
            Configuration config = new Configuration(base.getResources().getConfiguration());
            config.screenWidthDp = widths[i];
            config.fontScale = scales[i];
            Context context = base.createConfigurationContext(config);
            DayPalette palette = DayPalette.at(LocalTime.NOON, modes[i]);
            int completed = Math.min(13, count - 1);
            FocusStepUiModel step = FocusTaskFixtures.step("sets-" + count, "Beinpresse")
                    .amount(count + " × 12").repetition(RepetitionProgressUiModel.sets(
                            count, 12, Collections.nCopies(completed, 12))).build();
            FocusStepRowView row = new FocusStepRowView(context);
            row.bind(FocusStepRowUiModel.expanded(step), palette, RepetitionInputState.idle(),
                    TimerManager.Snapshot.empty(), event -> { });
            int width = dp(context, widths[i] - 24);
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            row.layout(0, 0, width, row.getMeasuredHeight());

            SetBarsView bars = row.findViewById(R.id.set_bars);
            assertNotNull(bars);
            assertTrue(bars.getParent() instanceof HorizontalScrollView);
            HorizontalScrollView scroll = (HorizontalScrollView) bars.getParent();
            assertTrue("slot count " + count + " must keep a usable viewport", scroll.getWidth() > 0);
            assertEquals(dp(context, count * 30 - 8), bars.getMeasuredWidth());
            assertEquals(dp(context, 44), bars.getMeasuredHeight());
            String description = bars.getContentDescription().toString();
            assertTrue(description.contains("Satz " + completed + ": 12"));
            assertTrue(description.contains("Satz " + count + " offen"));
            int maxScroll = Math.max(0, bars.getWidth() - scroll.getWidth());
            scroll.scrollTo(Integer.MAX_VALUE / 2, 0);
            assertEquals("slot count " + count, maxScroll, scroll.getScrollX());
        }
    }

    @Test public void everySavedSetIsAnIndependentAccessibilityAndKeyboardAction() {
        Activity context = Robolectric.buildActivity(Activity.class).setup().get();
        SetBarsView bars = new SetBarsView(context);
        AtomicInteger edited = new AtomicInteger(-1);
        bars.bind("sets", 3, Arrays.asList(12, 11), 1,
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT), edited::set);
        bars.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        bars.layout(0, 0, bars.getMeasuredWidth(), bars.getMeasuredHeight());
        context.setContentView(bars);

        AccessibilityNodeProvider provider = bars.getAccessibilityNodeProvider();
        assertNotNull(provider);
        AccessibilityNodeInfo first = provider.createAccessibilityNodeInfo(0);
        AccessibilityNodeInfo second = provider.createAccessibilityNodeInfo(1);
        assertNotNull(first);
        assertNotNull(second);
        assertTrue(first.getContentDescription().toString().contains("Satz 1: 12"));
        assertTrue(second.getContentDescription().toString().contains("Satz 2: 11"));
        assertTrue(second.isSelected());
        assertTrue(provider.performAction(1, AccessibilityNodeInfo.ACTION_CLICK, null));
        assertEquals(1, edited.get());

        edited.set(-1);
        bars.requestFocus();
        assertTrue(provider.performAction(0, AccessibilityNodeInfo.ACTION_FOCUS, null));
        bars.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        assertEquals("Enter must activate the keyboard-focused set", 0, edited.get());
        first.recycle();
        second.recycle();
    }

    @Test public void legacyValueAboveTheCurrentInputLimitRemainsReadable() {
        Context context = ApplicationProvider.getApplicationContext();
        SetBarsView bars = new SetBarsView(context);

        bars.bind("legacy", 2, Collections.singletonList(1_200), -1,
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT), ignored -> { });

        assertTrue(bars.getContentDescription().toString().contains("Satz 1: 1200"));
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

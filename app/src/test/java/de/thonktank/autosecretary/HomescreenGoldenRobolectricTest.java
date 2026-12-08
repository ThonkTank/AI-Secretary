package de.thonktank.autosecretary;

import de.thonktank.autosecretary.ui.leaf.WoodGrainRenderPipeline;
import de.thonktank.autosecretary.ui.today.XpVesselView;
import de.thonktank.autosecretary.presentation.today.XpVesselUiModel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.LinearLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class HomescreenGoldenRobolectricTest {
    @Test
    @Config(sdk = 35, qualifiers = "w412dp-h892dp-xhdpi")
    public void renderPhoneReferenceStates() throws Exception {
        AssertionError mismatch = null;
        for (String state : new String[]{"full", "step", "later", "complete", "empty",
                "harvest-ready", "three-digit", "night", "overview"}) {
            try {
                render(state, 824, 1784, true);
            } catch (AssertionError error) {
                if (mismatch == null) mismatch = error;
                else mismatch.addSuppressed(error);
            }
        }
        if (mismatch != null) throw mismatch;
    }

    @Test
    @Config(sdk = 35, qualifiers = "w392dp-h848dp-xhdpi")
    public void renderJournalOverview() throws Exception {
        render("journal-overview", 784, 1696, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "w392dp-h752dp-xhdpi")
    public void renderJournalOpen() throws Exception {
        render("journal-open", 784, 1504, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "w320dp-h700dp-xhdpi")
    public void renderNarrowOverview() throws Exception {
        render("overview", "overview-320", 640, 1400, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "w320dp-h700dp-xhdpi")
    public void renderNarrowExpandedLeaf() throws Exception {
        render("grown-leaf", "expanded-320", 640, 1400, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "w320dp-h700dp-xhdpi")
    public void renderNarrowAssistantEmpty() throws Exception {
        render("assistant-empty", 640, 1400, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "w412dp-h892dp-xhdpi")
    public void renderAssistantConversation() throws Exception {
        render("assistant-conversation", 824, 1784, true);
    }

    @Test
    @Config(sdk = 35, qualifiers = "xxhdpi")
    public void renderWidgetReferenceStates() throws Exception {
        AssertionError mismatch = null;
        for (WidgetGolden golden : new WidgetGolden[]{
                new WidgetGolden("widget-small", 480, 480),
                new WidgetGolden("widget-wide", 1032, 480),
                new WidgetGolden("widget-large", 1032, 1032),
                new WidgetGolden("widget-tall", 840, 1032)}) {
            try {
                render(golden.name, golden.width, golden.height, false);
            } catch (AssertionError error) {
                if (mismatch == null) mismatch = error;
                else mismatch.addSuppressed(error);
            }
        }
        if (mismatch != null) throw mismatch;
    }

    @Test
    @Config(sdk = 35, qualifiers = "w412dp-h892dp-xhdpi")
    public void actualTodayHostBindsExactVesselProgressAndReadableEveningContent() throws Exception {
        for (String preview : new String[]{"empty-vessel", "partial-vessel"}) {
            withPreview(preview, 824, 1784, true, (activity, content) -> {
                var focus = DebugPreviewFixtures.reference(preview).focus;
                XpVesselUiModel expected = focus.vessel;
                assertEquals(3, expected.total);
                assertEquals(preview.equals("empty-vessel") ? 0 : 1, expected.done);
                List<XpVesselView> visible = new ArrayList<>();
                collectVisible(content, XpVesselView.class, visible);
                assertEquals("One real vessel on the single expanded task", 1, visible.size());
                XpVesselView vessel = visible.get(0);
                assertEquals(expected.done / 3f, vessel.fillFraction(), .0001f);
                assertEquals(expected.reward.resultXp, vessel.renderedResult());
                assertEquals(expected.breakdownLabel, vessel.renderedBreakdown());
                assertFalse(vessel.isActivated());
                // The actual timeline header prefixes the vessel's progress with
                // the task title so TalkBack can identify its owning execution.
                assertEquals(focus.title() + ", " + activity.getString(
                        R.string.vessel_progress_breakdown, expected.done, expected.total,
                        expected.reward.resultXp, expected.reward.baseXp, expected.multiplierLabel),
                        vessel.getContentDescription().toString());
            });
        }
        withPreview("evening", 824, 1784, true, (activity, content) -> {
            List<TextView> visible = new ArrayList<>();
            collectVisible(content, TextView.class, visible);
            for (String title : new String[]{"Praktikum", "Wäsche aufhängen"}) {
                TextView text = visible.stream().filter(view -> title.contentEquals(view.getText()))
                        .findFirst().orElseThrow(() -> new AssertionError("Missing evening task " + title));
                assertTrue("Readable text layout: " + title, text.getLayout() != null
                        && text.getLayout().getHeight() <= text.getHeight()
                        - text.getCompoundPaddingTop() - text.getCompoundPaddingBottom());
                for (int line = 0; line < text.getLayout().getLineCount(); line++)
                    assertEquals("Unclipped title: " + title, 0, text.getLayout().getEllipsisCount(line));
            }
            TextView focus = visible.stream().filter(view -> "Praktikum".contentEquals(view.getText()))
                    .findFirst().orElseThrow();
            assertEquals(DayPalette.at(LocalTime.of(19, 35), DayPalette.Mode.AUTO).ink,
                    focus.getCurrentTextColor());
        });
    }

    private static <T extends View> void collectVisible(View view, Class<T> type, List<T> result) {
        if (view.getVisibility() != View.VISIBLE || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        if (type.isInstance(view)) result.add(type.cast(view));
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                collectVisible(group.getChildAt(i), type, result);
    }

    private static final class WidgetGolden {
        final String name;
        final int width;
        final int height;

        WidgetGolden(String name, int width, int height) {
            this.name = name;
            this.width = width;
            this.height = height;
        }
    }

    private static void render(String preview, int width, int height,
                               boolean emulateSystemInsets) throws Exception {
        render(preview, preview, width, height, emulateSystemInsets);
    }

    private static void render(String preview, String golden, int width, int height,
                               boolean emulateSystemInsets) throws Exception {
        withPreview(preview, width, height, emulateSystemInsets, (activity, content) -> {
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            try {
                content.draw(new Canvas(bitmap));
                assertGolden(golden, bitmap);
            } finally { bitmap.recycle(); }
        });
    }

    @FunctionalInterface
    private interface PreviewCheck {
        void verify(HomescreenPreviewActivity activity, View content) throws Exception;
    }

    private static void withPreview(String preview, int width, int height,
                                    boolean emulateSystemInsets, PreviewCheck check) throws Exception {
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .setClassName("de.thonktank.autosecretary",
                        HomescreenPreviewActivity.class.getName())
                .putExtra("preview", preview);
        try (ActivityController<HomescreenPreviewActivity> controller =
                     Robolectric.buildActivity(HomescreenPreviewActivity.class, intent)) {
            HomescreenPreviewActivity activity = controller.setup().get();
            View content = activity.findViewById(android.R.id.content);
            if (emulateSystemInsets) {
                LinearLayout screen = activity.findViewById(R.id.dashboard_screen);
                float density = activity.getResources().getDisplayMetrics().density;
                var insets = new androidx.core.view.WindowInsetsCompat.Builder()
                        .setInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars(),
                                androidx.core.graphics.Insets.of(0, Math.round(28 * density),
                                        0, Math.round(24 * density)))
                        .build();
                androidx.core.view.ViewCompat.dispatchApplyWindowInsets((View) screen.getParent(), insets);
            }
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            content.layout(0, 0, width, height);
            ShadowLooper.shadowMainLooper().idle();
            WoodGrainRenderPipeline.awaitIdleForTest();
            ShadowLooper.shadowMainLooper().idle();
            check.verify(activity, content);
        }
    }

    private static void assertGolden(String name, Bitmap actual) throws Exception {
        GoldenAssertions.compare(HomescreenGoldenRobolectricTest.class,
                "/golden/homescreen/" + name + ".png",
                new File("src/test/resources/golden/homescreen", name + ".png"),
                new File("build/reports/goldens/homescreen", name), actual, 0, 0d);
    }

}

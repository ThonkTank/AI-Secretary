package de.thonktank.autosecretary;

import de.thonktank.autosecretary.ui.today.HeaderView;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.provider.Settings;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;
import androidx.activity.ComponentActivity;

import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.presentation.editor.TaskEditorComposeHostView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowValueAnimator;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class PresentationContractsRobolectricTest {
    @Test public void anchorRegistryUsesTypedKeysAndIgnoresHiddenAnchors() {
        RewardAnchorRegistry registry = new RewardAnchorRegistry();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        var root = new android.widget.FrameLayout(activity);
        View first = new View(activity);
        View second = new View(activity);
        activity.setContentView(root);
        root.addView(first, 50, 50);
        root.addView(second, 50, 50);
        root.layout(0, 0, 100, 100);
        first.layout(0, 0, 50, 50);
        second.layout(50, 0, 100, 50);
        RewardAnchorKey key = new RewardAnchorKey(RewardAnchorKey.Kind.STEP, "step-1");

        registry.register(key, first);
        registry.register(new RewardAnchorKey(RewardAnchorKey.Kind.VESSEL, "task-1"), second);

        assertSame(first, registry.find(key));
        assertSame(second, registry.firstVisible(RewardAnchorKey.Kind.VESSEL));
        first.setVisibility(View.GONE);
        assertNull(registry.find(key));
        root.removeView(second);
        assertNull(registry.firstVisible(RewardAnchorKey.Kind.VESSEL));
    }

    @Test public void onlyTheCurrentVisibleLevelReceivesTheGlint() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View number = new View(activity);
        root.addView(number, new FrameLayout.LayoutParams(40, 40));
        activity.setContentView(root);
        root.layout(0, 0, 100, 100);
        number.layout(0, 0, 40, 40);
        var registry = new RewardAnchorRegistry();
        var key = RewardAnchorKey.head();
        AtomicBoolean glint = new AtomicBoolean();
        registry.registerHead(number, (view, colors) -> glint.set(true));
        registry.unregister(key, root);
        assertSame(number, registry.find(key));
        number.layout(0, -25, 40, 15);
        assertNull(registry.find(key));
        registry.glint(number, null);
        assertFalse(glint.get());
        number.layout(0, -5, 40, 35);
        registry.glint(number, null);
        assertTrue(glint.get());
        registry.unregister(key, number);
        assertNull(registry.find(key));
    }

    @Test public void rewardAnimatorAcknowledgesImmediatelyWhenMotionIsDisabled() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        HeaderView header = new HeaderView(activity, () -> { });
        root.addView(header);
        activity.setContentView(root);
        RewardAnchorRegistry anchors = new RewardAnchorRegistry();
        anchors.register(RewardAnchorKey.head(), header.rewardAnchor());
        AtomicBoolean acknowledged = new AtomicBoolean();
        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        new RewardAnimator(root, anchors).play(effect(),
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO), 0,
                () -> acknowledged.set(true));

        assertTrue(acknowledged.get());
        assertEquals(1, root.getChildCount());
        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        ShadowValueAnimator.reset();
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void rewardAnimatorAcknowledgesExactlyOnceAfterFlight() {
        assertEquals(1, acknowledgementsAfterFlight(false));
    }

    @Test @LooperMode(LooperMode.Mode.PAUSED)
    public void disposedRewardAnimatorCannotAcknowledgeFromDestroyedHost() {
        assertEquals(0, acknowledgementsAfterFlight(true));
    }

    private static int acknowledgementsAfterFlight(boolean dispose) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        HeaderView header = new HeaderView(activity, () -> { });
        root.addView(header);
        activity.setContentView(root);
        RewardAnchorRegistry anchors = new RewardAnchorRegistry();
        anchors.register(RewardAnchorKey.head(), header.rewardAnchor());
        AtomicInteger acknowledgements = new AtomicInteger();
        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        RewardAnimator animator = new RewardAnimator(root, anchors);
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        try {
            animator.play(effect(), palette, 0, () -> {
                assertEquals(1, root.getChildCount());
                assertSame(header, root.getChildAt(0));
                acknowledgements.incrementAndGet();
            });
            assertEquals(0, acknowledgements.get());
            assertEquals(2, root.getChildCount());
            View xp = root.getChildAt(1);
            assertSame(root, xp.getParent());
            if (dispose) animator.dispose();

            long duration = palette.motion.rewardFlightDurationMs;
            ShadowLooper.idleMainLooper(2 * duration, TimeUnit.MILLISECONDS);
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            assertNull(xp.getParent());
            assertEquals(1, root.getChildCount());
            assertSame(header, root.getChildAt(0));
            return acknowledgements.get();
        } finally {
            ShadowValueAnimator.reset();
        }
    }

    @Test public void taskEditorCoordinatorOwnsMountingAndDashboardVisibility() {
        Activity activity = Robolectric.buildActivity(ComponentActivity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View dashboard = new View(activity);
        root.addView(dashboard);
        activity.setContentView(root);
        TaskEditorCoordinator coordinator = new TaskEditorCoordinator(activity, root, dashboard,
                new TaskEditorComposeHostView.Listener() {
                    @Override public void onAction(TaskEditorAction action) { }
                });
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);

        coordinator.render(screen(EditorUiState.create()), palette, LocalDate.of(2026, 8, 19));
        assertEquals(View.INVISIBLE, dashboard.getVisibility());
        assertEquals(2, root.getChildCount());
        assertTrue(root.getChildAt(1) instanceof TaskEditorComposeHostView);
        assertEquals(R.id.task_editor_compose_host, root.getChildAt(1).getId());

        coordinator.render(screen(EditorUiState.closed()), palette, LocalDate.of(2026, 8, 19));
        assertEquals(View.VISIBLE, dashboard.getVisibility());
        assertEquals(1, root.getChildCount());
        assertFalse(coordinator.handleBack());

        coordinator.render(screen(EditorUiState.create()), palette, LocalDate.of(2026, 8, 19));
        assertEquals(View.INVISIBLE, dashboard.getVisibility());
        assertEquals(2, root.getChildCount());

        coordinator.dispose();
        assertEquals(View.VISIBLE, dashboard.getVisibility());
        assertEquals(1, root.getChildCount());
        assertFalse(coordinator.handleBack());
    }

    @Test public void editorStateCanOpenBeforeItsPresentationTransitionCompletes() {
        Activity activity = Robolectric.buildActivity(ComponentActivity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View dashboard = new View(activity);
        root.addView(dashboard);
        activity.setContentView(root);
        TaskEditorCoordinator coordinator = new TaskEditorCoordinator(activity, root, dashboard,
                new TaskEditorComposeHostView.Listener() {
                    @Override public void onAction(TaskEditorAction action) { }
                });
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);

        coordinator.deferNextOpen();
        coordinator.render(screen(EditorUiState.create()), palette, LocalDate.of(2026, 8, 24));

        assertEquals(View.VISIBLE, dashboard.getVisibility());
        assertEquals(1, root.getChildCount());

        coordinator.completeDeferredOpen();

        assertEquals(View.INVISIBLE, dashboard.getVisibility());
        assertEquals(2, root.getChildCount());
    }

    private static RewardEffect effect() {
        RewardBooking booking = new RewardBooking("booking", "transaction", "occurrence",
                null, "task:test", RewardBooking.Kind.SINGLE_COMPLETION,
                RewardBooking.Target.HEAD, 10, 0, LocalDate.of(2026, 8, 19), null);
        return RewardEffect.from(RewardReceipt.of("transaction",
                        Collections.singletonList(booking), RewardReceipt.Target.HEAD),
                new UiCommand(UiCommand.Kind.COMPLETE, "occurrence"));
    }

    private static TaskEditorScreenState screen(EditorUiState state) {
        return new TaskEditorScreenState(state, Collections.emptyList());
    }
}

package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import de.thonktank.autosecretary.ui.today.*;
import de.thonktank.autosecretary.ui.leaf.WoodGrainView;

import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
import de.thonktank.autosecretary.presentation.editor.TaskEditorComposeHostView;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import de.thonktank.autosecretary.presentation.today.TodayAction;

import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.animation.Animator;
import android.animation.ValueAnimator;
import de.thonktank.autosecretary.ui.today.TaskListControls;
import android.app.AlertDialog;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.EditText;

import androidx.test.core.app.ApplicationProvider;
import androidx.lifecycle.ViewModelProvider;

import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.ui.leaf.LeafShape;
import de.thonktank.autosecretary.ui.leaf.LeafSurface;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowPopupMenu;
import org.robolectric.shadows.ShadowValueAnimator;
import org.robolectric.util.ReflectionHelpers;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class UiComponentRobolectricTest {
    @Test public void activityCreatesTheComponentShell() {
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class)) {
            MainActivity activity = controller.setup().get();
            assertEquals(false, activity.isFinishing());
        }
    }

    @Test public void newScopeSurvivesLegacyShellReplay() {
        var checkpoint = new android.os.Bundle();
        try (var old = Robolectric.buildActivity(androidx.activity.ComponentActivity.class).setup()) {
            var shell = new ViewModelProvider(old.get()).get("androidx.lifecycle.ViewModelProvider.DefaultKey:"
                    + "de.thonktank.autosecretary.presentation.shell.AppShellViewModel", LegacyModel.class);
            shell.saved.set("shell_navigation", "ALL_TASKS");
            old.pause().saveInstanceState(checkpoint).stop();
        }
        var updated = new android.os.Bundle();
        try (var restored = Robolectric.buildActivity(MainActivity.class)) {
            var activity = restored.create(checkpoint).start().restoreInstanceState(checkpoint).resume().get();
            var provider = new ViewModelProvider(activity);
            var shell = provider.get(de.thonktank.autosecretary.presentation.shell.AppShellViewModel.class);
            var today = provider.get(de.thonktank.autosecretary.presentation.today.TodayViewModel.class);
            assertEquals(NavigationDestination.TASK_LIST, shell.state().getValue().navigation);
            assertEquals(TaskListScope.ALL, today.state().getValue().today().scope);
            today.dispatch(new TodayAction.ChooseScope(TaskListScope.TODAY));
            restored.pause().saveInstanceState(updated).stop();
        }
        try (var reopened = Robolectric.buildActivity(MainActivity.class)) {
            var activity = reopened.create(updated).start().restoreInstanceState(updated).resume().get();
            var today = new ViewModelProvider(activity).get(de.thonktank.autosecretary.presentation.today.TodayViewModel.class);
            assertEquals(TaskListScope.TODAY, today.state().getValue().today().scope);
        }
    }

    /** A pre-rename activity checkpoint uses AndroidX's original default ViewModel keys. */
    @Test public void processRestoreImportsLegacyListScopeFiltersAndPendingManagementConfirmation() {
        var checkpoint = new android.os.Bundle();
        try (var old = Robolectric.buildActivity(androidx.activity.ComponentActivity.class).setup()) {
            var provider = new ViewModelProvider(old.get());
            var historical = provider.get("androidx.lifecycle.ViewModelProvider.DefaultKey:"
                    + "de.thonktank.autosecretary.presentation.alltasks.AllTasksViewModel", LegacyModel.class);
            var filter = new android.os.Bundle();
            filter.putString("query", "Gym");
            filter.putString("status", "ALL");
            filter.putBoolean("priorityOrder", false);
            filter.putStringArrayList("expanded_cards", new ArrayList<>(List.of("gym|MORNING")));
            historical.saved.set("all_tasks_filter", filter);
            var request = new android.os.Bundle();
            request.putString("id", "all-tasks:42");
            request.putString("kind", "CONFIRM_DELETE");
            request.putString("task_id", "gym");
            request.putString("title", "Gym");
            var requests = new android.os.Bundle();
            requests.putParcelableArrayList("items", new ArrayList<>(List.of(request)));
            historical.saved.set("all_tasks_requests", requests);
            historical.saved.set("all_tasks_request_sequence", 42L);
            var shell = provider.get("androidx.lifecycle.ViewModelProvider.DefaultKey:"
                    + "de.thonktank.autosecretary.presentation.shell.AppShellViewModel", LegacyModel.class);
            shell.saved.set("shell_navigation", "MANAGEMENT");
            shell.saved.set("shell_task_list", "ALL_TASKS");
            old.pause().saveInstanceState(checkpoint).stop();
        }
        var currentCheckpoint = new android.os.Bundle();
        try (var restored = Robolectric.buildActivity(MainActivity.class)) {
            var activity = restored.create(checkpoint).start().restoreInstanceState(checkpoint).resume().get();
            var provider = new ViewModelProvider(activity);
            var today = provider.get(de.thonktank.autosecretary.presentation.today.TodayViewModel.class);
            var management = provider.get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class);
            var state = management.state().getValue();
            assertEquals(TaskListScope.ALL, today.state().getValue().today().scope);
            assertEquals("Gym", state.content.query);
            assertEquals(TaskListFilter.Status.ALL, state.content.status);
            assertEquals(Boolean.FALSE, state.content.presentation.priorityOrder);
            assertTrue(state.content.expandedCardKeys.contains("gym|MORNING"));
            assertEquals("all-tasks:42", state.requests.get(0).id);
            management.dispatch(TaskManagementAction.acknowledgeRequest("all-tasks:42"));
            management.dispatch(TaskManagementAction.deleteRequested(TaskId.of("next"), "Nächste"));
            assertEquals("all-tasks:43", management.state().getValue().requests.get(0).id);
            today.taskList.setControls(state.content.filter.withQuery("Routine"), true);
            restored.pause().saveInstanceState(currentCheckpoint).stop();
        }
        try (var reopened = Robolectric.buildActivity(MainActivity.class)) {
            var activity = reopened.create(currentCheckpoint).start().restoreInstanceState(currentCheckpoint)
                    .resume().get();
            var provider = new ViewModelProvider(activity);
            var today = provider.get(de.thonktank.autosecretary.presentation.today.TodayViewModel.class);
            var state = provider.get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class)
                    .state().getValue();
            assertEquals(TaskListScope.ALL, today.state().getValue().today().scope);
            assertEquals("Routine", state.content.query);
            assertEquals(TaskListFilter.Status.ALL, state.content.status);
            assertEquals(Boolean.TRUE, state.content.presentation.priorityOrder);
            assertTrue(state.content.expandedCardKeys.contains("gym|MORNING"));
            assertEquals("all-tasks:43", state.requests.get(0).id);
        }
    }

    public static final class LegacyModel extends androidx.lifecycle.ViewModel {
        final androidx.lifecycle.SavedStateHandle saved;
        public LegacyModel(androidx.lifecycle.SavedStateHandle saved) { this.saved = saved; }
    }

    @Test public void editorLaunchIntentTargetsTheDedicatedStateOwner() {
        Context context = ApplicationProvider.getApplicationContext();
        Intent launch = new Intent(context, MainActivity.class)
                .putExtra(MainActivity.OPEN_EDITOR, true);

        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class, launch)) {
            MainActivity activity = controller.setup().get();
            AppContainer container = AutoSecretaryApplication.from(activity).container();
            TaskEditorViewModel editor = new ViewModelProvider(activity,
                    new TaskEditorViewModel.Factory(container)).get(TaskEditorViewModel.class);

            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView()
                    .performItemClick(null, 0, 0);
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
            assertTrue(editor.state().getValue().content.open);
            assertTrue(activity.findViewById(R.id.task_editor_compose_host)
                    instanceof TaskEditorComposeHostView);
            assertFalse(activity.getIntent().hasExtra(MainActivity.OPEN_EDITOR));
        }
    }

    @Test public void cancellingTheHeaderFlightOpensTheOriginalDraftOnlyOnce() {
        ShadowValueAnimator.reset();
        try (ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class)) {
            MainActivity activity = controller.setup().visible().get();
            ShadowLooper.idleMainLooper();
            AppContainer container = AutoSecretaryApplication.from(activity).container();
            TaskEditorViewModel editor = new ViewModelProvider(activity,
                    new TaskEditorViewModel.Factory(container)).get(TaskEditorViewModel.class);

            View overview = (View) activity.findViewById(R.id.dashboard_timeline).getParent();
            assertTrue(activity.findViewById(R.id.header_add_task).performClick());
            AlertDialog chooser = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(chooser);
            chooser.getListView().performItemClick(null, 0, 0);

            // Deliver both platform callbacks from the actual listener without advancing frame time.
            Animator.AnimatorListener flight = ReflectionHelpers.callInstanceMethod(
                    overview.animate(), "getListener");
            assertNotNull("The dashboard did not schedule the header flight.\n"
                    + PresentationTrace.describe(), flight);
            EditorUiState opened = editor.state().getValue().content;
            assertTrue("The header owns opening the draft", opened.open);

            Animator animation = ValueAnimator.ofFloat(0f, 1f);
            flight.onAnimationCancel(animation);
            ShadowLooper.idleMainLooper();
            TaskEditorComposeHostView host = activity.findViewById(R.id.task_editor_compose_host);
            assertNotNull("Cancelling the flight reveals the editor", host);
            assertSame("Cancelling must not start another draft", opened.draft,
                    editor.state().getValue().content.draft);

            flight.onAnimationEnd(animation);
            ShadowLooper.idleMainLooper();
            assertSame("A trailing completion must not remount the editor", host,
                    activity.findViewById(R.id.task_editor_compose_host));
            assertSame("A trailing completion must not replace the draft", opened.draft,
                    editor.state().getValue().content.draft);
        }
    }

    @Test public void laterLaunchIntentCannotReplaceAnAlreadyOpenEditorDraft() {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class)) {
            MainActivity activity = controller.setup().get();
            AppContainer container = AutoSecretaryApplication.from(activity).container();
            TaskEditorViewModel editor = new ViewModelProvider(activity,
                    new TaskEditorViewModel.Factory(container)).get(TaskEditorViewModel.class);
            editor.dispatch(TaskEditorAction.openNew());
            editor.dispatch(TaskEditorAction.input(editor.state().getValue().inputGeneration,
                    TaskEditorAction.title("Erhaltener Entwurf")));
            activity.getIntent().putExtra(MainActivity.OPEN_EDITOR, true);

            activity = controller.recreate().get();
            editor = new ViewModelProvider(activity, new TaskEditorViewModel.Factory(container))
                    .get(TaskEditorViewModel.class);

            assertEquals("Erhaltener Entwurf", editor.state().getValue().content.draft.title);
            assertFalse(activity.getIntent().hasExtra(MainActivity.OPEN_EDITOR));
        }
    }

    @Test public void confirmationIntentBecomesAStableRequestUntilAcknowledged() {
        Context context = ApplicationProvider.getApplicationContext();
        Intent launch = new Intent(context, MainActivity.class)
                .putExtra(MainActivity.CONFIRM_TASK, "ongoing")
                .putExtra(MainActivity.CONFIRM_TASK_TITLE, "Praktikum");

        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class, launch)) {
            MainActivity activity = controller.setup().get();
            AlertDialog confirmation = ShadowAlertDialog.getLatestAlertDialog();

            assertNotNull(confirmation);
            ShadowAlertDialog shadowConfirmation = Shadow.extract(confirmation);
            assertEquals(activity.getString(R.string.close_task_title),
                    shadowConfirmation.getTitle());
            assertFalse(activity.getIntent().hasExtra(MainActivity.CONFIRM_TASK));
            assertFalse(activity.getIntent().hasExtra(MainActivity.CONFIRM_TASK_TITLE));

            ShadowAlertDialog.reset();
            activity = controller.recreate().get();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            AlertDialog recreated = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(recreated);
            assertFalse(confirmation == recreated);
            recreated.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            ShadowAlertDialog.reset();
            controller.recreate();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
            assertNull(ShadowAlertDialog.getLatestAlertDialog());
        }
    }

    @Test public void managementConfirmationRemainsVisibleAcrossRecreationUntilAcknowledged() {
        try (ActivityController<MainActivity> controller =
                     Robolectric.buildActivity(MainActivity.class)) {
            MainActivity activity = controller.setup().get();
            TaskManagementViewModel management = new ViewModelProvider(activity)
                    .get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class);

            management.dispatch(TaskManagementAction.deleteRequested(
                    TaskId.of("pending-delete"), "Offene Aufgabe"));
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            AlertDialog first = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(first);
            assertNotNull(management.state().getValue().firstRequest());

            ShadowAlertDialog.reset();
            activity = controller.recreate().get();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();

            AlertDialog recreated = ShadowAlertDialog.getLatestAlertDialog();
            assertNotNull(recreated);
            assertFalse(first == recreated);
            recreated.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
            assertNull(management.state().getValue().firstRequest());
        }
    }

    @Test public void validatorCoversEveryEditorConstraint() {
        TaskEditorValidator validator = new TaskEditorValidator();
        EditorUiState base = EditorUiState.create();
        assertTrue(validator.issues(base, LocalDate.of(2026, 8, 21))
                .contains(ValidationIssue.task(ValidationIssue.Field.TITLE)));
        EditorUiState weekdays = TaskEditorTestFixtures.withLabels(base, "Routine", TaskSlot.MORNING,
                Recurrence.WEEKDAYS, 1, 0, Collections.emptyList());
        assertTrue(validator.issues(weekdays, LocalDate.of(2026, 8, 21))
                .contains(ValidationIssue.task(ValidationIssue.Field.WEEKDAYS)));
        EditorUiState valid = TaskEditorTestFixtures.withLabels(base, "Vorhaben", TaskSlot.LATER,
                Recurrence.ONCE, 1, 0, Collections.emptyList());
        assertTrue(validator.issues(valid, LocalDate.of(2026, 8, 21)).isEmpty());

    }

    @Test public void rendererReusesTheMountedViewTreeForNormalUpdates() {
        Context context = ApplicationProvider.getApplicationContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        DashboardRenderer renderer = new DashboardRenderer(context, scroll, content,
                action -> { }, action -> { }, "1.0", new RewardAnchorRegistry(),
                action -> { }, (filter, order) -> { });
        DayPalette morning = DayPalette.at(LocalTime.of(8, 0), DayPalette.Mode.AUTO);
        de.thonktank.autosecretary.presentation.today.TodayScreenState first = state();

        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST, morning),
                first, TaskManagementUiState.empty(), options(morning));
        View focus = content.findViewById(R.id.dashboard_focus);
        focus.setFocusableInTouchMode(true);
        focus.requestFocus();

        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST,
                        DayPalette.at(LocalTime.of(8, 1), DayPalette.Mode.AUTO)),
                state(), TaskManagementUiState.empty(), options(morning));

        assertSame(focus, content.findViewById(R.id.dashboard_focus));
        assertSame(focus, content.findFocus());
    }

    @Test public void primaryNavigationControlsMeetAccessibilityContracts() {
        Context context = ApplicationProvider.getApplicationContext();
        int target = context.getResources().getDimensionPixelSize(R.dimen.touch_target);
        UiStyle style = new UiStyle(context);
        assertEquals(style.dp(96), context.getResources().getDimensionPixelSize(R.dimen.header_height));
        int footerHeight = context.getResources().getDimensionPixelSize(R.dimen.footer_height);
        assertEquals(style.dp(54), footerHeight);
        HeaderView header = new HeaderView(context, () -> { });
        View add = header.findViewById(R.id.header_add_task);
        assertTrue(add.getLayoutParams().width >= target);
        assertTrue(add.getLayoutParams().height >= target);
        assertEquals(context.getString(R.string.content_add_task), add.getContentDescription());
        View addVisual = header.findViewById(R.id.header_add_task_visual);
        assertEquals(style.dp(40), addVisual.getLayoutParams().width);
        assertEquals(style.dp(40), addVisual.getLayoutParams().height);

        FooterNavigationView footer = new FooterNavigationView(context, destination -> { });
        footer.measure(View.MeasureSpec.makeMeasureSpec(style.dp(412), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(context.getResources().getDimensionPixelSize(R.dimen.footer_height), View.MeasureSpec.EXACTLY));
        footer.layout(0, 0, footer.getMeasuredWidth(), footer.getMeasuredHeight());
        for (int index = 0; index < footer.getChildCount(); index++) {
            View item = footer.getChildAt(index);
            android.widget.TextView text = (android.widget.TextView) item;
            assertTrue(text.getMinHeight() >= target);
            android.graphics.Rect touchBounds = new android.graphics.Rect();
            item.getHitRect(touchBounds);
            assertTrue(touchBounds.width() >= target);
            assertTrue(touchBounds.height() >= target);
            assertTrue(text.getText().length() > 0);
        }
    }

    @Test public void systemNavigationInsetExtendsPaperBelowAllThreeTargets() {
        Context context = ApplicationProvider.getApplicationContext();
        UiStyle style = new UiStyle(context);
        FooterNavigationView footer = new FooterNavigationView(context, ignored -> {});
        int baseHeight = 0;
        for (int dp : new int[]{0, 24, 48, 0}) {
            int inset = style.dp(dp);
            footer.setBottomInset(inset);
            footer.measure(View.MeasureSpec.makeMeasureSpec(style.dp(320), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.UNSPECIFIED);
            footer.layout(0, 0, footer.getMeasuredWidth(), footer.getMeasuredHeight());
            if (baseHeight == 0) baseHeight = footer.getHeight();
            assertTrue(baseHeight >= style.dp(54));
            assertEquals(baseHeight + inset, footer.getHeight());
            for (int i = 0; i < footer.getChildCount(); i++) {
                View tab = footer.getChildAt(i);
                assertTrue(tab.getHeight() >= style.dp(48));
                assertTrue(tab.getBottom() <= footer.getHeight() - inset);
            }
        }
    }

    @Test public void highLevelAndXpFitTheOverviewBadgeAtNarrowWidth() {
        Context context = ApplicationProvider.getApplicationContext();
        android.content.res.Configuration config =
                new android.content.res.Configuration(context.getResources().getConfiguration());
        config.screenWidthDp = 320;
        config.fontScale = 1.3f;
        context = context.createConfigurationContext(config);
        UiStyle style = new UiStyle(context);
        HeaderView header = new HeaderView(context, () -> {});
        header.bindOverview(LocalDate.of(2026, 11, 30), DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO),
                new de.thonktank.autosecretary.domain.model.XpProgress(242948));
        header.measure(View.MeasureSpec.makeMeasureSpec(style.dp(320), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(96), View.MeasureSpec.EXACTLY));
        header.layout(0, 0, header.getMeasuredWidth(), header.getMeasuredHeight());
        ViewGroup badge = (ViewGroup) header.rewardAnchor();
        TextView date = descendants(header).stream()
                .filter(v -> v instanceof TextView t && t.getText().toString().contains("Nov"))
                .map(v -> (TextView) v).findFirst().orElseThrow();
        assertTrue(date.getWidth() >= style.dp(48));
        assertTrue(badge.getRight() <= ((View) badge.getParent()).getWidth());
        int labels = 0;
        for (View view : descendants(badge)) {
            if (!(view instanceof TextView text) || text.getText().length() == 0) continue;
            assertEquals(1, text.getLineCount());
            assertTrue(text.getLayout().getLineWidth(0) <= text.getWidth() + 1);
            android.graphics.Rect bounds = new android.graphics.Rect();
            text.getDrawingRect(bounds);
            badge.offsetDescendantRectToMyCoords(text, bounds);
            assertTrue(bounds.left >= 0 && bounds.right <= badge.getWidth());
            assertTrue(bounds.top >= 0 && bounds.bottom <= badge.getHeight());
            labels++;
        }
        assertEquals(2, labels);
    }

    @Test public void journalFiltersOnlyApplyWhenConfirmedAndArchiveOpensAllExecutions() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            var activity = controller.get();
            var events = new java.util.ArrayList<TaskListFilter>();
            var order = new AtomicReference<Boolean>();
            var all = new java.util.concurrent.atomic.AtomicBoolean();
            var controls = new TaskListControls(activity, (filters, priority) -> {
                events.add(filters);
                order.set(priority);
            });
            activity.setContentView(controls);
            controls.bind(TaskListScope.TODAY, null, TaskListFilter.defaults(),
                    DayPalette.at(java.time.LocalTime.NOON, DayPalette.Mode.AUTO), scope -> all.set(scope == TaskListScope.ALL), () -> {});
            controls.findViewById(R.id.task_list_filter).performClick();
            AlertDialog draft = ShadowAlertDialog.getLatestAlertDialog();
            draft.<android.widget.EditText>findViewById(R.id.task_filter_query).setText("Gym");
            draft.cancel();
            assertTrue(events.isEmpty());
            controls.findViewById(R.id.task_list_filter).performClick();
            AlertDialog sheet = ShadowAlertDialog.getLatestAlertDialog();
            assertEquals("", sheet.<android.widget.EditText>findViewById(R.id.task_filter_query).getText().toString());
            sheet.<android.widget.Spinner>findViewById(R.id.task_filter_status).setSelection(1);
            sheet.<android.widget.Spinner>findViewById(R.id.task_filter_order).setSelection(1);
            sheet.<android.widget.EditText>findViewById(R.id.task_filter_query).setText("Gym");
            sheet.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(all.get());
            assertEquals(1, events.size());
            assertEquals(TaskListFilter.Status.ARCHIVED, events.get(0).status);
            assertEquals("Gym", events.get(0).query);
            assertEquals(Boolean.TRUE, order.get());
        }
    }

    @Test public void footerTabReceivesClicksAcrossItsRealBounds() {
        try (var controller = Robolectric.buildActivity(android.app.Activity.class).setup()) {
            android.app.Activity context = controller.get();
            UiStyle style = new UiStyle(context);
            AtomicReference<NavigationDestination> clicked = new AtomicReference<>();
            FooterNavigationView footer = new FooterNavigationView(context, clicked::set);
            context.setContentView(footer);
            footer.measure(View.MeasureSpec.makeMeasureSpec(style.dp(412), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(context.getResources().getDimensionPixelSize(R.dimen.footer_height), View.MeasureSpec.EXACTLY));
            footer.layout(0, 0, footer.getMeasuredWidth(), footer.getMeasuredHeight());
            View today = footer.findViewById(R.id.navigation_today);
            android.graphics.Rect target = new android.graphics.Rect();
            today.getHitRect(target);
            float x = target.left + 1;
            float y = target.centerY();
            long now = android.os.SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
            MotionEvent up = MotionEvent.obtain(now, now + 10, MotionEvent.ACTION_UP, x, y, 0);
            footer.dispatchTouchEvent(down);
            footer.dispatchTouchEvent(up);
            down.recycle();
            up.recycle();
            ShadowLooper.idleMainLooper();
            assertEquals(NavigationDestination.TASK_LIST, clicked.get());
        }
    }

    @Test public void valueDewAndVesselExposeLabelsAndFortyEightDpTouchTargets() {
        Context context = ApplicationProvider.getApplicationContext();
        UiStyle style = new UiStyle(context);
        FocusTaskView focus = new FocusTaskView(context);
        focus.bind(FocusCardTestModels.of(DashboardFixtures.taskWithSteps(),
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO)), true, event -> { });
        focus.measure(View.MeasureSpec.makeMeasureSpec(style.dp(330), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(500), View.MeasureSpec.AT_MOST));
        focus.layout(0, 0, focus.getMeasuredWidth(), focus.getMeasuredHeight());
        int minimum = style.dp(48);
        int dewCount = 0;
        for (View view : descendants(focus)) {
            if (!(view instanceof DewDotView) && !(view instanceof XpVesselView)) continue;
            if (view.getVisibility() != View.VISIBLE) continue;
            assertTrue(view.getWidth() >= minimum);
            assertTrue(view.getHeight() >= minimum);
            assertNotNull(view.getContentDescription());
            assertTrue(view.getContentDescription().length() > 0);
            dewCount++;
        }
        assertEquals(2, dewCount);
    }

    @Test @Config(sdk = 35)
    public void paletteRebindPreservesEndDayLongPressOnAnIncompleteTask() {
        try (ActivityController<Activity> host = Robolectric.buildActivity(Activity.class).setup()) {
            var actions = new ArrayList<TodayAction>();
            var overview = new TodayOverviewView(host.get(), actions::add, new RewardAnchorRegistry());
            host.get().setContentView(overview);
            var task = DashboardFixtures.taskWithSteps();
            var today = TodayUiModel.overview(new XpProgress(0), List.of(), List.of(),
                    List.of(FocusTaskFixtures.open(task)), List.of(), List.of());
            overview.bind(today, DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO));
            ShadowLooper.idleMainLooper();
            View vessel = descendants(overview).stream().filter(XpVesselView.class::isInstance)
                    .findFirst().orElseThrow();
            long start = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, 4, 4, 0);
            try {
                assertTrue(vessel.dispatchTouchEvent(down));
                overview.bind(today, DayPalette.at(LocalTime.NOON.plusMinutes(1), DayPalette.Mode.AUTO));
                ShadowLooper.idleMainLooper(ViewConfiguration.getLongPressTimeout() + 1L, TimeUnit.MILLISECONDS);
            } finally {
                down.recycle();
                MotionEvent up = MotionEvent.obtain(start, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, 4, 4, 0);
                vessel.dispatchTouchEvent(up);
                up.recycle();
            }
            ShadowLooper.idleMainLooper();
            assertEquals(1, actions.size());
            assertEquals(TodayAction.RequestEndDay.class, actions.get(0).getClass());
            assertEquals(task.itemId(), ((TodayAction.RequestEndDay) actions.get(0)).target.item.id);
        }
    }

    @Test public void vesselRendersMultipliedResultAndLocalizedBreakdownForAllRanges() {
        Context context = ApplicationProvider.getApplicationContext();
        XpVesselView vessel = new XpVesselView(context);
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        de.thonktank.autosecretary.presentation.today.RewardTextFormatter formatter =
                new de.thonktank.autosecretary.presentation.today.RewardTextFormatter(
                        java.util.Locale.GERMANY);
        vessel.setPalette(palette);

        vessel.bind(de.thonktank.autosecretary.presentation.today.XpVesselUiModel.of(
                de.thonktank.autosecretary.domain.model.RewardBreakdown.fromStage(15, 1),
                1, 3, false, formatter));
        assertEquals(23, vessel.renderedResult());
        assertEquals("15 × 1,5", vessel.renderedBreakdown());
        assertTrue(vessel.getContentDescription().toString().contains("23 XP erntbar"));
        assertTrue(vessel.getContentDescription().toString().contains("15 XP mal Faktor 1,5"));

        vessel.bind(de.thonktank.autosecretary.presentation.today.XpVesselUiModel.of(
                de.thonktank.autosecretary.domain.model.RewardBreakdown.fromStage(0, 5),
                0, 3, false, formatter));
        assertEquals(0, vessel.renderedResult());
        assertEquals("0 × 3,5", vessel.renderedBreakdown());

        vessel.bind(de.thonktank.autosecretary.presentation.today.XpVesselUiModel.of(
                de.thonktank.autosecretary.domain.model.RewardBreakdown.fromStage(25, 8),
                3, 3, true, formatter));
        assertEquals(125, vessel.renderedResult());
        assertEquals("25 × 5", vessel.renderedBreakdown());
        assertTrue(vessel.getContentDescription().toString().contains("125 XP erntbar"));
    }

    @Test public void headerCornerAndFocusDecorationShareTheirExactLeafGeometry() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        UiStyle style = new UiStyle(activity);
        DayPalette palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT);
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        HeaderView header = new HeaderView(activity, () -> { });
        root.addView(header, new FrameLayout.LayoutParams(style.dp(412), style.dp(82)));
        root.measure(View.MeasureSpec.makeMeasureSpec(style.dp(412), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(82), View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
        header.bind(LocalTime.of(9, 40), palette,
                new de.thonktank.autosecretary.domain.model.XpProgress(70));
        ShadowLooper.shadowMainLooper().idle();
        LeafSurface headerLeaf = first(header, LeafSurface.class);
        assertNotNull(headerLeaf);
        assertEquals(new LeafShape(16, 5, 15, 5), headerLeaf.shape());

        FocusTaskView focus = new FocusTaskView(activity);
        focus.bind(FocusCardTestModels.of(DashboardFixtures.taskWithSteps(), palette),
                false, event -> { });
        focus.measure(View.MeasureSpec.makeMeasureSpec(style.dp(330), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(800), View.MeasureSpec.EXACTLY));
        focus.layout(0, 0, focus.getMeasuredWidth(), focus.getMeasuredHeight());
        FocusCardView card = first(focus, FocusCardView.class);
        WoodGrainView focusGrain = first(focus, WoodGrainView.class);
        LeafSurface surface = first(focus, LeafSurface.class);
        assertNotNull(card);
        assertNotNull(focusGrain);
        assertNotNull(surface);
        assertEquals(new LeafShape(10, 64, 10, 64), surface.shape());
        assertSame(surface.front(), card.getParent());
        assertSame(surface, surface.front().getParent());
        assertEquals(0f, card.getRotation(), 0f);
        assertEquals(0f, focusGrain.getRotation(), 0f);
        assertEquals(-.7f, surface.getRotation(), 0f);
    }

    @Test public void reducedMotionDisablesPulseAndGlintWithoutChangingState() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 0f);
        FrameLayout root = new FrameLayout(activity);
        activity.setContentView(root);
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        XpVesselView vessel = new XpVesselView(activity);
        root.addView(vessel, new FrameLayout.LayoutParams(104, 104));
        vessel.setPalette(palette);
        vessel.bind(de.thonktank.autosecretary.presentation.today.XpVesselUiModel.of(
                de.thonktank.autosecretary.domain.model.RewardBreakdown.fromStage(30, 5),
                3, 3, true,
                new de.thonktank.autosecretary.presentation.today.RewardTextFormatter(
                        java.util.Locale.GERMANY)));
        HeaderView header = new HeaderView(activity, () -> { });
        root.addView(header, new FrameLayout.LayoutParams(600, 164));
        header.bind(LocalTime.NOON, palette,
                new de.thonktank.autosecretary.domain.model.XpProgress(70));
        header.playRewardGlint(palette);

        assertFalse(vessel.isPulsing());
        assertEquals(1f, vessel.fillFraction(), 0f);
        assertFalse(header.isGlintVisible());
        assertTrue(vessel.isEnabled());

        Settings.Global.putFloat(activity.getContentResolver(),
                Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
        ShadowValueAnimator.reset();
    }

    @Test public void repetitionStepperRoundTripsThroughReducerBeforeRendering() {
        Context context = ApplicationProvider.getApplicationContext();
        UiStyle style = new UiStyle(context);
        FocusStepUiModel set = FocusTaskFixtures.step("set-step", "Beinpresse")
                .amount("3 × 12").note("23 kg")
                .repetition(RepetitionProgressUiModel.sets(
                        3, 12, Collections.singletonList(10))).combo(1).build();
        de.thonktank.autosecretary.presentation.today.FocusTaskUiModel task =
                FocusTaskFixtures.task("training", "Training")
                        .occurrence("training-today").slot(TaskSlot.MORNING)
                        .recurrence(Recurrence.DAILY).combo(2).rewardBase(5)
                        .steps(Collections.singletonList(set)).build();
        AtomicReference<RepetitionInputState> input =
                new AtomicReference<>(RepetitionInputState.idle());
        AtomicReference<RepetitionInputReducer.Submission> submitted = new AtomicReference<>();
        TodayUiModel dashboard = FocusTaskFixtures.focused(task);
        de.thonktank.autosecretary.presentation.today.TodayFeatureState feature =
                de.thonktank.autosecretary.presentation.today.TodayFeatureState.idle(dashboard);
        RepetitionInputReducer reducer = new RepetitionInputReducer();
        FocusTaskView focus = new FocusTaskView(context);
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        TodayActionSink events = event -> {
            RepetitionInputReducer.Result result = reducer.reduce(
                    input.get(), feature.focus, (TodayAction.Repetition) event);
            input.set(result.state);
            if (result.submission != null) submitted.set(result.submission);
        };
        focus.bind(FocusCardTestModels.of(feature, palette, FocusStepLimit.AUTO,
                input.get(), de.thonktank.autosecretary.timer.TimerManager.Snapshot.empty()),
                false, events);
        focus.measure(View.MeasureSpec.makeMeasureSpec(style.dp(330), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(600), View.MeasureSpec.AT_MOST));
        focus.layout(0, 0, focus.getMeasuredWidth(), focus.getMeasuredHeight());
        View plus = focus.findViewById(R.id.rep_stepper_increment);
        assertNotNull(plus);
        plus.performClick();
        assertEquals(13, input.get().valueFor(set));
        assertEquals("12", ((TextView) focus.findViewById(R.id.rep_stepper_value))
                .getText().toString());
        focus.bind(FocusCardTestModels.of(feature, palette, FocusStepLimit.AUTO,
                input.get(), de.thonktank.autosecretary.timer.TimerManager.Snapshot.empty()),
                false, events);
        assertEquals("13", ((TextView) focus.findViewById(R.id.rep_stepper_value))
                .getText().toString());
        DewDotView dew = firstDew(focus);
        assertNotNull(dew);
        dew.performClick();
        assertEquals(13, submitted.get().value);
        assertFalse(submitted.get().correction());
        assertNull(input.get().stepId);

        focus.bind(FocusCardTestModels.of(feature, palette, FocusStepLimit.AUTO,
                RepetitionInputState.idle(),
                de.thonktank.autosecretary.timer.TimerManager.Snapshot.empty()), false, events);
        focus.measure(View.MeasureSpec.makeMeasureSpec(style.dp(330), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(style.dp(600), View.MeasureSpec.AT_MOST));
        focus.layout(0, 0, focus.getMeasuredWidth(), focus.getMeasuredHeight());
        TextView menu = descendants(focus).stream()
                .filter(view -> view instanceof TextView)
                .map(view -> (TextView) view)
                .filter(view -> context.getString(R.string.content_step_actions, set.title)
                        .equals(view.getContentDescription()))
                .findFirst().orElse(null);
        assertNotNull(menu);
        assertTrue(menu.performClick());
        android.widget.PopupMenu popup = ShadowPopupMenu.getLatestPopupMenu();
        assertNotNull(popup);
        assertEquals(context.getString(R.string.content_edit_set, 1),
                popup.getMenu().findItem(1_000).getTitle().toString());
        assertTrue(((ShadowPopupMenu) Shadow.extract(popup)).getOnMenuItemClickListener()
                .onMenuItemClick(popup.getMenu().findItem(1_000)));
        focus.bind(FocusCardTestModels.of(feature, palette, FocusStepLimit.AUTO,
                input.get(), de.thonktank.autosecretary.timer.TimerManager.Snapshot.empty()),
                false, events);
        assertEquals(View.VISIBLE,
                focus.findViewById(R.id.rep_stepper_value).getVisibility());
        focus.findViewById(R.id.rep_stepper_increment).performClick();
        firstDew(focus).performClick();
        assertEquals(0, submitted.get().editingIndex);
        assertEquals(11, submitted.get().value);
    }

    @Test public void completedStepsCollapseIntoTheDoneStatus() {
        Context context = ApplicationProvider.getApplicationContext();
        java.util.List<Integer> full = Arrays.asList(10, 11, 12);
        FocusStepUiModel set = FocusTaskFixtures.step("set-step", "Beinpresse")
                .amount("3 × 12").note("23 kg").done(true)
                .repetition(RepetitionProgressUiModel.sets(3, 12, full))
                .combo(1).earnedXp(15).build();
        FocusStepUiModel next = FocusStepUiModel.of("next", "Duschen", false);
        de.thonktank.autosecretary.presentation.today.FocusTaskUiModel task =
                FocusTaskFixtures.task("training", "Training")
                        .occurrence("training-today").slot(TaskSlot.MORNING)
                        .recurrence(Recurrence.DAILY).combo(2).rewardBase(5)
                        .harvestReady(true).steps(Arrays.asList(set, next)).build();
        FocusTaskView focus = new FocusTaskView(context);
        focus.bind(FocusCardTestModels.of(task,
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO)), false, event -> { });
        java.util.List<String> texts = new java.util.ArrayList<>();
        for (View view : descendants(focus))
            if (view.getVisibility() == View.VISIBLE && view instanceof TextView)
                texts.add(((TextView) view).getText().toString());
        assertTrue(texts.contains("1 fertig"));
        assertFalse(texts.contains("Beinpresse"));
        assertTrue(texts.contains("Duschen"));
    }



    private static DewDotView firstDew(View root) {
        for (View view : descendants(root))
            if (view instanceof DewDotView && view.getVisibility() == View.VISIBLE)
                return (DewDotView) view;
        return null;
    }

    private static <T extends View> T first(View root, Class<T> type) {
        if (type.isInstance(root)) return type.cast(root);
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int index = 0; index < group.getChildCount(); index++) {
                T match = first(group.getChildAt(index), type);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static java.util.List<View> descendants(View root) {
        java.util.List<View> result = new java.util.ArrayList<>();
        if (!(root instanceof ViewGroup)) return result;
        ViewGroup group = (ViewGroup) root;
        for (int index = 0; index < group.getChildCount(); index++) {
            View child = group.getChildAt(index);
            result.add(child);
            result.addAll(descendants(child));
        }
        return result;
    }

    private static de.thonktank.autosecretary.presentation.today.TodayScreenState state() {
        TodayUiModel dashboard = DashboardFixtures.fullDashboard().withCalendar(DashboardFixtures.calendarEvents());
        return TodayScreenStateFixtures.today(dashboard);
    }

    private static de.thonktank.autosecretary.presentation.options.OptionsScreenState options(
            DayPalette palette) {
        return new de.thonktank.autosecretary.presentation.options.OptionsScreenState(palette,
                de.thonktank.autosecretary.data.preferences.UiThemeMode.AUTO,
                de.thonktank.autosecretary.data.preferences.FocusStepLimit.AUTO,
                60, CalendarPermissionStatus.GRANTED, CalendarUiState.empty(),
                de.thonktank.autosecretary.update.presentation.UpdateUiState.idle(),
                Collections.emptyList());
    }
}

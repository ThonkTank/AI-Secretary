package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;

import de.thonktank.autosecretary.ui.today.CompletedTodayView;

import de.thonktank.autosecretary.presentation.management.TaskManagementUiState;
import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeFixture;
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeHostView;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.CompletedTaskUiModel;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel;


import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import androidx.test.core.app.ApplicationProvider;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;


import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerSession;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.domain.model.TaskSlot;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class DashboardCharacterizationTest {
    @Test public void completedTaskIsPartitionedAwayFromFocusAndTimeline() {
        CompletedTaskUiModel done = DashboardFixtures.completedTodayTask();
        FocusTaskUiModel open = DashboardFixtures.overdueTask();
        TodayUiModel state = TodayUiModel.overview(new XpProgress(10), List.of(done), List.of(),
                List.of(FocusTaskFixtures.open(open)), List.of(), List.of()).select(open.actionTarget.item.key());

        assertSame(open, state.focus);
        assertSame(done, state.completedToday.get(0));
        assertEquals(1, state.openTasks.size());
        assertSame(open, state.openTasks.get(0).detail);
    }

    @Test public void taskActionsUseExplicitTargetMetadata() {
        assertFalse(DashboardFixtures.simpleTask().terminalCondition());
        assertFalse(DashboardFixtures.taskWithSteps().steps.isEmpty());
        assertTrue(DashboardFixtures.ongoingTask().terminalCondition());
    }

    @Test public void headerKeepsStepFreeCompletionSeparateFromAFullVesselAndConditions() {
        var simple = FocusTaskFixtures.open(DashboardFixtures.simpleTask()).row;
        assertEquals(0, simple.total);
        assertFalse(simple.vessel.ready);
        assertTrue(simple.canEndDay());
        assertEquals("occurrence-simple", ((TodayAction.CollectReady) simple.swipeRight(false)).occurrenceId);
        assertEquals("occurrence-simple", ((TodayAction.CollectReady) simple.vesselTap()).occurrenceId);

        var finished = FocusTaskFixtures.open(FocusTaskFixtures.task("done", "Erledigt")
                .steps(List.of(FocusTaskFixtures.simpleStep("one", "Schritt", true))).build()).row;
        assertTrue(finished.vessel.ready);
        assertFalse(finished.canEndDay());
        assertTrue(finished.swipeRight(true) instanceof TodayAction.CollectReady);

        var condition = FocusTaskFixtures.open(DashboardFixtures.ongoingTask()).row;
        assertFalse(condition.canEndDay());
        assertEquals("ongoing", ((TodayAction.RequestClose) condition.swipeRight(false)).taskId);
        assertEquals("ongoing", ((TodayAction.RequestClose) condition.vesselTap()).taskId);
    }

    @Test public void taskManagementDestinationMountsComposeAndPublishesTypedActions() {
        Context context = ApplicationProvider.getApplicationContext();
        LinearLayout shell = new LinearLayout(context);
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        List<TaskManagementAction> actions = new ArrayList<>();
        DashboardRenderer renderer = new DashboardRenderer(context, scroll, content,
                action -> { }, action -> { }, "test", new RewardAnchorRegistry(), actions::add, (filter, order) -> { });
        TaskManagementUiState state = TaskManagementComposeFixture.state(true).toggleExpanded(
                TaskListCatalog.cardKey("morning", TaskSlot.MORNING)).toggleExpanded(
                TaskListCatalog.cardKey("bed", TaskSlot.MORNING));
        DayPalette palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT);

        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.MANAGEMENT, palette),
                TodayScreenStateFixtures.today(DashboardFixtures.fullDashboard()), state,
                options(palette));

        assertEquals(View.GONE, scroll.getVisibility());
        assertTrue(shell.getChildAt(1) instanceof TaskManagementComposeHostView);
        TaskManagementComposeHostView host = (TaskManagementComposeHostView) shell.getChildAt(1);
        assertEquals(R.id.all_tasks_compose_host, host.getId());
        assertTrue(host.dispatchDropForTest(
                "step:morning|MORNING:morning-step-0", "task:bed|MORNING"));
        assertTrue(actions.get(0) instanceof TaskManagementAction.StepMoved);
    }

    @Test public void runningFlowsLiveInTaskManagementAndOpenTheirDetailScreen() {
        Context context = ApplicationProvider.getApplicationContext();
        LinearLayout shell = new LinearLayout(context);
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        List<de.thonktank.autosecretary.presentation.options.OptionsAction> optionActions =
                new ArrayList<>();
        DashboardRenderer renderer = new DashboardRenderer(context, scroll, content,
                action -> { }, optionActions::add, "test", new RewardAnchorRegistry(),
                action -> { }, (filter, order) -> { });
        FlowRunSummary flow = FlowChainFixtures.run("run", "Buntwäsche", FlowChainUiModel.Mode.COUNTDOWN,
                System.currentTimeMillis() + 60_000L);
        TodayUiModel base = DashboardFixtures.fullDashboard();
        TodayUiModel withFlow = TodayUiModel.overview(base.xpProgress, base.completedToday,
                List.of(flow), base.openTasks, base.hiddenTasks, base.otherTasks);
        DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT);

        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.MANAGEMENT, palette),
                TodayScreenStateFixtures.today(withFlow), TaskManagementUiState.empty(),
                options(palette));

        TaskManagementComposeHostView host = (TaskManagementComposeHostView) shell.getChildAt(1);
        assertEquals(1, host.runningFlowCountForTest());
        host.openFlowRunsForTest();
        assertEquals(1, optionActions.size());
    }

    @Test public void overviewShowsCalendarAndOpenTasksWithCollapsedCompletionHistory() {
        Context context = ApplicationProvider.getApplicationContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        TodayActionRecorder recorded = new TodayActionRecorder();
        DashboardRenderer renderer = new DashboardRenderer(context, scroll, content,
                recorded, action -> { }, "test", new RewardAnchorRegistry(),
                action -> { }, (filter, order) -> { });
        List<CalendarEventSnapshot> events = Collections.singletonList(
                new CalendarEventSnapshot("12:00", "Termin", java.time.ZonedDateTime.parse("2026-08-17T12:00Z")));
        TodayUiModel dashboardState = TodayUiModel.overview(new XpProgress(10),
                List.of(DashboardFixtures.completedTodayTask()), List.of(),
                List.of(FocusTaskFixtures.open(DashboardFixtures.recurringTask()),
                        FocusTaskFixtures.open(DashboardFixtures.ongoingTask())), List.of(), List.of());
        DayPalette palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.AUTO);
        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST, palette),
                TodayScreenStateFixtures.today(dashboardState.withCalendar(events)),
                TaskManagementUiState.empty(), options(palette));

        LinearLayout timeline = content.findViewById(R.id.dashboard_timeline);
        List<String> text = new ArrayList<>();
        collectText(timeline, text);
        assertEquals(3, timeline.getChildCount());
        assertFalse(text.contains(context.getString(R.string.marker_done)));
        assertTrue(text.contains("Termin"));
        assertEquals(2, timelineChildrenOfType(timeline,
                de.thonktank.autosecretary.ui.today.XpVesselView.class));
        CompletedTodayView completed = content.findViewById(R.id.dashboard_completed_today);
        assertEquals(View.VISIBLE, completed.getVisibility());
        assertEquals(View.GONE, completed.getChildAt(1).getVisibility());
        assertEquals("Heute erledigt (1)",
                ((TextView) completed.getChildAt(0)).getText().toString());
        assertTrue(completed.getChildAt(0).performClick());
        LinearLayout completedRows = (LinearLayout) completed.getChildAt(1);
        assertEquals(View.VISIBLE, completedRows.getVisibility());
        LinearLayout completedRow = (LinearLayout) completedRows.getChildAt(0);
        View undo = completedRow.getChildAt(2);
        assertEquals("Rückgängig", ((TextView) undo).getText().toString());
        AccessibilityNodeInfo undoInfo = undo.createAccessibilityNodeInfo();
        assertEquals(android.widget.Button.class.getName(), undoInfo.getClassName());
        assertTrue(undo.getContentDescription().toString()
                .contains(DashboardFixtures.completedTodayTask().title));
        assertTrue(undo.getContentDescription().toString().contains("10 XP"));
        undoInfo.recycle();
        assertTrue(undo.performClick());
        assertEquals(DashboardFixtures.completedTodayTask().occurrenceId,
                recorded.lastToday(
                        de.thonktank.autosecretary.presentation.today.TodayAction.UndoOccurrence.class).occurrenceId);
    }

    @Test public void changingScopeRetainsTimelineAndUpdatesSelectionMenuAndHistoryTogether() {
        Context context = ApplicationProvider.getApplicationContext();
        var scroll = new ScrollView(context);
        var content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        var recorded = new TodayActionRecorder();
        var renderer = new DashboardRenderer(context, scroll, content, recorded, action -> {},
                "test", new RewardAnchorRegistry(), action -> {}, (filter, order) -> {});
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT);
        var shell = TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST, palette);
        var open = new TodayUiModel.OpenTask(FocusTaskFixtures.task("task", "Routine").occurrence("id").build());
        var full = new TodayUiModel.OpenTask(FocusTaskFixtures.task("task", "Routine").occurrence("id")
                .steps(List.of(FocusTaskFixtures.simpleStep("held", "Morgen", false))).build());
        var day = TodayUiModel.overview(new XpProgress(0), List.of(DashboardFixtures.completedTodayTask()),
                List.of(), List.of(open), List.of(), List.of(full)).select(open.key());
        var catalog = TaskManagementUiState.empty();
        renderer.render(shell, TodayScreenStateFixtures.today(day), catalog, options(palette));
        View timeline = content.findViewById(R.id.dashboard_timeline);
        View all = content.findViewById(R.id.navigation_all_tasks);
        View history = content.findViewById(R.id.dashboard_completed_today_toggle);
        assertTrue(history.performClick());
        assertTrue(history.isSelected());
        assertEquals(R.string.action_complete, renderer.taskHeader(open.key()).right.label());
        assertTrue(all.performClick());
        var scope = recorded.lastToday(TodayAction.ChooseScope.class).scope;
        assertEquals(TaskListScope.ALL, scope);
        var selected = day.select(open.key(), scope);
        renderer.render(shell, TodayScreenStateFixtures.today(selected), catalog, options(palette));
        assertSame(timeline, content.findViewById(R.id.dashboard_timeline));
        assertTrue(all.isSelected());
        assertFalse(history.isSelected());
        assertSame(full.detail, selected.focus);
        assertEquals(R.string.today_end_day, renderer.taskHeader(open.key()).right.label());
        renderer.render(shell, TodayScreenStateFixtures.today(day), catalog, options(palette));
        assertSame(timeline, content.findViewById(R.id.dashboard_timeline));
        assertFalse(all.isSelected());
        assertEquals(R.string.action_complete, renderer.taskHeader(open.key()).right.label());
    }

    @Test public void tenTimerTicksUpdateTheOpenStepWithoutRebuildingTheLargeList() {
        var context = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup().get();
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        context.setContentView(scroll);
        var recorded = new TodayActionRecorder();
        var renderer = new DashboardRenderer(context, scroll, content, recorded, action -> {},
                "test", new RewardAnchorRegistry(), action -> {}, (filter, order) -> { });
        var focus = DashboardFixtures.taskWithSteps();
        var entries = new ArrayList<TodayUiModel.OpenTask>();
        for (int i = 0; i < 1200; i++) {
            var task = i == 0 ? focus : FocusTaskFixtures.task("task-" + i, "Aufgabe " + i).build();
            entries.add(FocusTaskFixtures.open(task));
        }
        var day = TodayScreenStateFixtures.today(TodayUiModel.overview(new XpProgress(0),
                List.of(), List.of(), entries, List.of(), List.of()).select(focus.actionTarget.item.key()));
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT);
        var shell = TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST, palette);
        var catalog = TaskManagementUiState.empty();
        var timer = new TimerSession("timer", "step-2", "Anziehen", TimerSession.Kind.DURATION,
                TimerSession.State.RUNNING, 60, 60000, 60000, 60000, 1, false, 7);
        var projections = new ArrayList<String>();
        try (var subscription = PresentationTrace.subscribe(event -> {
            if (event.owner.equals("task-list") && event.kind.equals("projected")) projections.add(event.detail);
        })) {
            renderer.render(shell, day, catalog, options(palette));
            View card = content.findViewById(R.id.dashboard_focus);
            org.junit.Assert.assertNotNull(card);
            scroll.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY));
            scroll.layout(0, 0, 360, 640);
            card.setFocusableInTouchMode(true);
            assertTrue(card.requestFocus());
            scroll.scrollTo(0, 35);
            assertEquals(35, scroll.getScrollY());
            for (int tick = 1; tick <= 10; tick++) {
                var snapshot = TimerManager.Snapshot.of(List.of(timer), tick * 1000L, true, true);
                renderer.render(shell, day.withTimers(snapshot), catalog, options(palette));
                var labels = new ArrayList<String>();
                collectText(card, labels);
                assertTrue("Timer tick " + tick + ": " + labels, labels.contains("0:" + (60 - tick)));
                assertSame(card, content.findViewById(R.id.dashboard_focus));
                assertTrue(card.hasFocus());
                assertEquals(35, scroll.getScrollY());
            }
            assertEquals(List.of("rows=1200"), projections);
            var menus = new ArrayList<View>();
            content.findViewsWithText(menus, context.getString(R.string.content_task_menu),
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            // The final row is outside the viewport. Menu actions still use its execution identity.
            var last = entries.get(entries.size() - 1);
            var gestures = renderer.taskHeader(last.key());
            assertEquals(R.string.action_complete, gestures.right.label());
            assertEquals(R.string.swipe_tomorrow, gestures.left.label());
            gestures.right.perform().run();
            assertEquals(last.detail.itemId(), recorded.lastToday(TodayAction.CollectReady.class).occurrenceId);
            gestures.left.perform().run();
            assertEquals(last.key(), recorded.lastToday(TodayAction.Tomorrow.class).item.key());
            assertEquals(R.string.today_end_day, renderer.taskHeader(focus.actionTarget.item.key()).right.label());
            assertEquals(1, menus.size());
            assertTrue(menus.get(0).performClick());
            var menuAction = recorded.lastToday(TodayAction.OpenTaskMenu.class);
            org.junit.Assert.assertNotNull(menuAction);
            assertEquals(focus.actionTarget.item.key(), menuAction.target.item.key());
            var closed = day.today().select(null);
            renderer.render(shell, TodayScreenStateFixtures.today(closed), catalog, options(palette));
            var reopened = closed.select(focus.actionTarget.item.key());
            renderer.render(shell, TodayScreenStateFixtures.today(reopened), catalog, options(palette));
            assertSame(day.today().openTasks, reopened.openTasks);
            assertSame(card, content.findViewById(R.id.dashboard_focus));
            assertEquals(List.of("rows=1200"), projections);
            renderer.render(shell, day, catalog.withQuery("kein Treffer"), options(palette));
            assertEquals(List.of("rows=1200", "rows=0"), projections);
            assertNull(renderer.taskHeader(focus.actionTarget.item.key()));
        }
    }

    @Test public void completedHistoryFollowsTheEmptyStateWhenNothingIsOpen() {
        Context context = ApplicationProvider.getApplicationContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        DashboardRenderer renderer = new DashboardRenderer(context, scroll, content,
                action -> { }, action -> { }, "test", new RewardAnchorRegistry(),
                action -> { }, (filter, order) -> { });
        TodayUiModel today = TodayUiModel.overview(new XpProgress(10), List.of(DashboardFixtures.completedTodayTask()),
                List.of(), List.of(), List.of(), List.of());
        DayPalette palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.AUTO);

        renderer.render(TodayScreenStateFixtures.shell(NavigationDestination.TASK_LIST, palette),
                TodayScreenStateFixtures.today(today.withCalendar(Collections.emptyList())),
                TaskManagementUiState.empty(), options(palette));

        View empty = findDirectChild(content, de.thonktank.autosecretary.ui.today.TodayOverviewView.class);
        CompletedTodayView completed = content.findViewById(R.id.dashboard_completed_today);
        assertEquals(View.VISIBLE, empty.getVisibility());
        assertEquals(View.VISIBLE, completed.getVisibility());
        assertTrue(content.indexOfChild(completed) > content.indexOfChild(empty));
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

    private static View findDirectChild(ViewGroup parent, Class<? extends View> type) {
        for (int index = 0; index < parent.getChildCount(); index++)
            if (type.isInstance(parent.getChildAt(index))) return parent.getChildAt(index);
        return null;
    }

    private static int timelineChildrenOfType(View view, Class<? extends View> type) {
        int count = type.isInstance(view) && view.getVisibility() == View.VISIBLE ? 1 : 0;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                count += timelineChildrenOfType(group.getChildAt(i), type);
        return count;
    }

    private static void collectText(View view, List<String> result) {
        if (view instanceof TextView) result.add(((TextView) view).getText().toString());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) collectText(group.getChildAt(i), result);
        }
    }

}

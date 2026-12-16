package de.thonktank.autosecretary;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;

import androidx.lifecycle.ViewModelProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import de.thonktank.autosecretary.data.local.TaskEntity;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.data.local.TaskScheduleEntity;
import de.thonktank.autosecretary.data.local.TaskStepEntity;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;
import de.thonktank.autosecretary.presentation.legacy.LegacyStateFlowBinder;
import de.thonktank.autosecretary.ui.today.ProductActivitySession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TaskListViewportTest {
    private static final int SIZE = 1200;
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();
    private final Context context = instrumentation.getTargetContext();
    private final UiDevice device = UiDevice.getInstance(instrumentation);
    private final String prefix = "Messliste-" + UUID.randomUUID().toString().substring(0, 8) + "-";
    private final String target = prefix + "Ziel";

    @Test public void isolatedComposePreviewUsesProductSelectionAndRestoresWithoutChangingDefault() {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String title = prefix + "Vorschau";
        String stepTitle = prefix + "Schritt";
        var id = app.catalog.create.execute(TaskDefinition.basic(title, TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.singletonList(stepTitle)));
        String open = context.getString(R.string.today_open_task, title);
        String collapse = context.getString(R.string.today_collapse_task, title);
        String step = context.getString(R.string.a11y_today_step_row, stepTitle);
        try {
            app.today.materializeDue.execute();
            var execution = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                    .stream().filter(e -> e.task != null && e.task.task.id.equals(id))
                    .findFirst().orElseThrow(AssertionError::new);
            try (var session = new ProductActivitySession(instrumentation)) {
                MainActivity activity = session.launchComposeTodayPreview();
                selectComposeScope(false);
                awaitRenderer(activity, true);
                node(By.res(context.getPackageName(), "task_list_filter")).click();
                node(By.res(context.getPackageName(), "task_filter_query")).setText(title);
                node(By.res("android", "button1")).click();

                node(By.descStartsWith(open)).click();
                node(By.descStartsWith(collapse));
                node(By.descContains(step));

                activity = session.recreate();
                node(By.descStartsWith(collapse));
                node(By.descContains(step));
                awaitRenderer(activity, true);
                assertTrue(device.pressBack());
                node(By.descStartsWith(open));
                assertTrue(device.wait(Until.gone(By.descContains(step)), 12_000));

                selectComposeScope(true);
                node(By.descStartsWith(open)).click();
                node(By.descStartsWith(collapse));
                node(By.descContains(step));
                awaitRenderer(activity, true);
                assertTrue(device.pressBack());
                node(By.descStartsWith(open));
                selectComposeScope(false);
                node(By.descStartsWith(open));
                awaitRenderer(activity, true);
            }
            try (var session = new ProductActivitySession(instrumentation)) {
                // A fresh start without the extra must still use the native product list.
                awaitRenderer(session.launch(), false);
            }
            assertTrue(TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                    .stream().anyMatch(e -> e.key().equals(execution.key())));
        } finally {
            app.catalog.delete.execute(id);
        }
    }

    @Test public void isolatedComposePreviewRestoresHiddenExecutionWithoutSwitchingRenderer() {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String title = prefix + "Verbergen";
        String anchorTitle = prefix + "Anker";
        var created = new ArrayList<de.thonktank.autosecretary.domain.model.TaskId>();
        try {
            var id = app.catalog.create.execute(TaskDefinition.basic(title, TaskSlot.MORNING,
                    Recurrence.ONCE, 1, 0, Collections.singletonList("Verborgener Schritt")));
            created.add(id);
            created.add(app.catalog.create.execute(TaskDefinition.basic(anchorTitle, TaskSlot.MORNING,
                    Recurrence.ONCE, 1, 0, Collections.singletonList("Ankerschritt"))));
            app.today.materializeDue.execute();
            var execution = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                    .stream().filter(e -> e.task != null && e.task.task.id.equals(id))
                    .findFirst().orElseThrow(AssertionError::new);
            var open = By.descStartsWith(context.getString(R.string.today_open_task, title));
            var anchor = By.descStartsWith(context.getString(R.string.today_open_task, anchorTitle));
            var group = By.res("today:hidden");
            var restore = By.desc(context.getString(R.string.today_restore_task, title));
            try (var session = new ProductActivitySession(instrumentation)) {
                MainActivity activity = session.launchComposeTodayPreview();
                selectComposeScope(false);
                awaitRenderer(activity, true);
                node(By.res(context.getPackageName(), "task_list_filter")).click();
                node(By.res(context.getPackageName(), "task_filter_query")).setText(prefix);
                node(By.res("android", "button1")).click();
                node(open);
                node(anchor);

                // Use the real action input for setup, not a second fake UI model.
                // This probe covers the hidden group/restore, not the hide gesture.
                instrumentation.runOnMainSync(() -> {
                    var model = new ViewModelProvider(activity).get(TodayViewModel.class);
                    var target = model.state().getValue().today().openTasks.stream()
                            .filter(item -> item.row.actionTarget.item.key().equals(execution.key()))
                            .findFirst().orElseThrow(AssertionError::new).row.actionTarget;
                    model.dispatch(TodayAction.hideTask(target));
                });
                node(group);
                awaitRenderer(activity, true);
                assertTrue(device.wait(Until.gone(open), 12_000));
                node(anchor);
                assertTrue(new TodayQueue(app.today.loadDashboard.execute(app.clock.today()), app.clock.today()).hidden()
                        .stream().anyMatch(e -> e.key().equals(execution.key())));
                node(group).click();
                node(restore);

                selectComposeScope(true);
                node(open);
                awaitRenderer(activity, true);
                assertTrue(device.wait(Until.gone(group), 12_000));
                selectComposeScope(false);
                node(restore);
                awaitRenderer(activity, true);
                node(restore).click();
                node(open);
                node(anchor);
                awaitRenderer(activity, true);
                assertTrue(device.wait(Until.gone(restore), 12_000));
                var dashboard = app.today.loadDashboard.execute(app.clock.today());
                assertTrue(TodayQueue.visible(dashboard, app.clock.today()).stream()
                        .anyMatch(e -> e.key().equals(execution.key())));
                assertFalse(new TodayQueue(dashboard, app.clock.today()).hidden().stream()
                        .anyMatch(e -> e.key().equals(execution.key())));
            }
        } finally {
            for (var id : created) app.catalog.delete.execute(id);
        }
    }

    @Test public void isolatedComposeTaskMenuExposesTheSameSwipeActionsAsNative() {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String title = prefix + "Menü";
        var id = app.catalog.create.execute(TaskDefinition.basic(title, TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.singletonList("Offener Schritt")));
        try {
            app.today.materializeDue.execute();
            var execution = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                    .stream().filter(e -> e.task != null && e.task.task.id.equals(id))
                    .findFirst().orElseThrow(AssertionError::new);
            var open = By.descStartsWith(context.getString(R.string.today_open_task, title));
            var collapse = By.descStartsWith(context.getString(R.string.today_collapse_task, title));
            String endDay = context.getString(R.string.today_end_day);
            String tomorrow = context.getString(R.string.swipe_tomorrow);
            for (boolean preview : new boolean[]{false, true}) {
                try (var session = new ProductActivitySession(instrumentation)) {
                    MainActivity activity = preview ? session.launchComposeTodayPreview() : session.launch();
                    if (preview) selectComposeScope(false);
                    else node(By.text(context.getString(R.string.task_list_today)).clickable(true)).click();
                    awaitRenderer(activity, preview);
                    node(By.res(context.getPackageName(), "task_list_filter")).click();
                    node(By.res(context.getPackageName(), "task_filter_query")).setText(title);
                    node(By.res("android", "button1")).click();
                    node(open).click();
                    node(collapse);
                    node(By.desc(context.getString(R.string.content_task_menu))).click();

                    // The menu must offer both of the same actions as the normal card's swipes.
                    node(By.text(tomorrow));
                    node(By.text(endDay)).click();
                    node(By.text(context.getString(R.string.today_end_day_question)));
                    node(By.text(context.getString(R.string.cancel))).click();
                    node(collapse);
                    awaitRenderer(activity, preview);
                    // Opening and cancelling the confirmation must not move this execution.
                    assertTrue(TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                            .stream().anyMatch(e -> e.key().equals(execution.key())));
                }
            }
        } finally {
            app.catalog.delete.execute(id);
        }
    }

    /** Assert real Android node identity, label, action and authoritative selection for both scopes. */
    private void selectComposeScope(boolean all) {
        String todayId = "today:scope:today";
        String allId = context.getPackageName() + ":id/navigation_all_tasks";
        String targetId = all ? allId : todayId;
        String otherId = all ? todayId : allId;
        String targetLabel = context.getString(all ? R.string.task_list_all : R.string.task_list_today);
        String otherLabel = context.getString(all ? R.string.task_list_today : R.string.task_list_all);
        node(By.res(targetId).text(targetLabel).clickable(true)).click();
        node(By.res(targetId).text(targetLabel).clickable(true).selected(true));
        node(By.res(otherId).text(otherLabel).clickable(true).selected(false));
    }

    private void awaitRenderer(MainActivity activity, boolean preview) {
        View root = activity.getWindow().getDecorView();
        PresentationAwaiter.await(instrumentation, "Expected isolated renderer: " + preview, () -> {
            View host = root.findViewById(R.id.today_compose_host);
            View scroll = root.findViewById(R.id.dashboard_scroll);
            return scroll != null && (preview
                    ? host != null && host.isShown() && !scroll.isShown()
                    : (host == null || !host.isShown()) && scroll.isShown()
                    && root.findViewById(R.id.dashboard_timeline) != null);
        }, root);
    }

    @Test public void openAllFilterAndExpandInLargeCatalog() throws Exception {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        try {
            seed(app);
            try (var session = new ProductActivitySession(instrumentation)) {
                MainActivity activity = session.launch();
                openAllExecutions(activity);
                checkScrollAndReturn(activity);
                node(By.res(context.getPackageName(), "task_list_filter")).click();
                node(By.res(context.getPackageName(), "task_filter_query")).setText(target);
                node(By.res("android", "button1")).click();
                node(By.descContains(target)).click();
                node(By.text("Messschritt"));
                String selected = context.getString(R.string.today_collapse_task, target);
                Rect header = node(By.descStartsWith(selected)).getVisibleBounds();
                device.swipe(header.right - header.width() / 5, header.centerY(),
                        header.left + header.width() / 10, header.centerY(), 14);
                UiObject2 tomorrow = node(By.desc(Pattern.compile(".*" + Pattern.quote(target) + ".*"
                        + Pattern.quote(context.getString(R.string.task_tomorrow)) + ".*")));
                if (!tomorrow.getContentDescription().startsWith(selected)) tomorrow.click();
                node(By.text("Messschritt"));

                node(By.res(context.getPackageName(), "navigation_assistant")).click();
                node(By.text("Aufgabe öffnen · " + target)).click();
                node(By.descStartsWith(selected));
                node(By.text("Messschritt"));
                assertTrue(node(By.res(context.getPackageName(), "navigation_all_tasks")).isSelected());
            }
        } finally {
            app.database.runInTransaction(() -> {
                for (int i = 0; i < SIZE; i++) app.database.catalog().deleteTask(prefix + i);
            });
        }
    }

    private void seed(AppContainer app) {
        String due = app.clock.today().toString();
        String future = app.clock.today().plusYears(1).toString();
        app.database.runInTransaction(() -> {
            for (int i = 0; i < SIZE; i++) {
                String id = prefix + i;
                boolean activeToday = i == SIZE - 1;
                String title = i % 3 == 0 ? id + " – Aufgabenblatt mit einem längeren mehrzeiligen Titel" : id;
                app.database.catalog().insertTask(new TaskEntity(id, activeToday ? target : title,
                        "DAILY", 1, 0, false, "", false, false, activeToday ? due : future,
                        null, null, null, i, false, null, "FOREVER", null, null, null, null, ""));
                app.database.catalog().putScheduleEntries(Collections.singletonList(
                        new TaskScheduleEntity("am-" + id, id, "MORNING", i)));
                app.database.steps().insertTemplates(Collections.singletonList(
                        new TaskStepEntity("step-" + id, id, 0, "Messschritt")));
            }
        });
        app.today.materializeDue.execute();
    }

    private void openAllExecutions(MainActivity activity) throws Exception {
        var ready = new CountDownLatch(1);
        instrumentation.runOnMainSync(() -> {
            var model = new ViewModelProvider(activity).get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class);
            LegacyStateFlowBinder.observe(activity, model.state(), state -> {
                if (state.content.tasks.size() >= SIZE) ready.countDown();
            });
        });
        assertTrue("Katalog geladen", ready.await(45, TimeUnit.SECONDS));
        var drawn = new CountDownLatch(1);
        var mounted = new AtomicInteger();
        var viewportDp = new AtomicInteger();
        var elapsed = new AtomicLong();
        Rect tab = node(By.res(context.getPackageName(), "navigation_all_tasks")).getVisibleBounds();
        var start = new AtomicLong();
        instrumentation.runOnMainSync(() -> {
            var root = activity.getWindow().getDecorView();
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    ViewGroup timeline = root.findViewById(R.id.dashboard_timeline);
                    ScrollView scroll = root.findViewById(R.id.dashboard_scroll);
                    if (timeline != null && timeline.getChildCount() > 2
                            && timeline.getChildAt(0).getHeight() > 0
                            && scroll.getChildAt(0).getHeight() > 5 * scroll.getHeight()
                            && activity.findViewById(R.id.navigation_all_tasks).isSelected()) {
                        elapsed.set(SystemClock.elapsedRealtime() - start.get());
                        mounted.set(timeline.getChildCount());
                        viewportDp.set(Math.round(scroll.getHeight() / context.getResources().getDisplayMetrics().density));
                        root.getViewTreeObserver().removeOnPreDrawListener(this);
                        drawn.countDown();
                    }
                    return true;
                }
            });
        });
        start.set(SystemClock.elapsedRealtime());
        device.click(tab.centerX(), tab.centerY());
        assertTrue("Erster bedienbarer Listenframe", drawn.await(90, TimeUnit.SECONDS));
        android.util.Log.i("TaskListViewport", "rows=" + SIZE + " mounted=" + mounted.get()
                + " firstFrameMs=" + elapsed.get());
        assertTrue("mounted rows: " + mounted, mounted.get() <= 4 * (viewportDp.get() / 48 + 1));
    }

    private void checkScrollAndReturn(MainActivity activity) {
        ScrollView scroll = activity.findViewById(R.id.dashboard_scroll);
        instrumentation.runOnMainSync(() -> scroll.scrollTo(0, scroll.getChildAt(0).getHeight()));
        node(By.descContains(prefix + (SIZE - 2)));
        // Use a partial scroll position among rows of different heights.
        instrumentation.runOnMainSync(() -> scroll.scrollBy(0, -scroll.getHeight() / 2));
        device.waitForIdle();
        String[] label = {null};
        int[] before = {0};
        instrumentation.runOnMainSync(() -> {
            var rows = new ArrayList<View>();
            activity.findViewById(R.id.dashboard_timeline).findViewsWithText(rows, prefix,
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            for (View row : rows) {
                Rect visible = new Rect();
                if (row.getGlobalVisibleRect(visible) && visible.height() == row.getHeight()) {
                    label[0] = row.getContentDescription().toString();
                    before[0] = visible.top;
                    break;
                }
            }
        });
        assertNotNull("Sichtbare Katalogzeile", label[0]);
        node(By.res(context.getPackageName(), "navigation_assistant")).click();
        node(By.res(context.getPackageName(), "navigation_today")).click();
        node(By.desc(label[0]));
        device.waitForIdle();
        assertEquals("Zeilenposition nach Tabwechsel", before[0],
                node(By.desc(label[0])).getVisibleBounds().top, 3);
        instrumentation.runOnMainSync(() -> scroll.scrollTo(0, 0));
    }

    private UiObject2 node(BySelector selector) {
        UiObject2 result = device.wait(Until.findObject(selector), 12_000);
        if (result == null) {
            fail("Missing " + selector + "\nScope accessibility nodes: " + scopeAccessibilityNodes());
        }
        return result;
    }

    /** Diagnose the real Android accessibility bridge, not just Compose's semantics tree. */
    private String scopeAccessibilityNodes() {
        try {
            var bytes = new java.io.ByteArrayOutputStream();
            device.dumpWindowHierarchy(bytes);
            var parser = android.util.Xml.newPullParser();
            parser.setInput(new java.io.ByteArrayInputStream(bytes.toByteArray()), "UTF-8");
            String today = context.getString(R.string.task_list_today);
            String all = context.getString(R.string.task_list_all);
            var found = new StringBuilder("window=" + device.getCurrentPackageName());
            int count = 0;
            for (int event = parser.getEventType();
                 event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event != org.xmlpull.v1.XmlPullParser.START_TAG || !"node".equals(parser.getName())) continue;
                String id = parser.getAttributeValue(null, "resource-id");
                String text = parser.getAttributeValue(null, "text");
                String desc = parser.getAttributeValue(null, "content-desc");
                boolean control = id != null && (id.contains("navigation_") || id.contains("task_list_filter")
                        || id.contains("today:scope:") || id.equals("today:list")
                        || id.contains("today_compose_host") || id.contains("dashboard_scroll"));
                if (!control && !today.equals(text) && !all.equals(text)
                        && !today.equals(desc) && !all.equals(desc)) continue;
                if (++count > 24) break;
                found.append("\n id=").append(id)
                        .append(" text=").append(text).append(" desc=").append(desc)
                        .append(" class=").append(parser.getAttributeValue(null, "class"))
                        .append(" clickable=").append(parser.getAttributeValue(null, "clickable"))
                        .append(" selected=").append(parser.getAttributeValue(null, "selected"))
                        .append(" bounds=").append(parser.getAttributeValue(null, "bounds"));
            }
            return found.toString();
        } catch (Exception diagnosticFailure) {
            return "hierarchy unavailable: " + diagnosticFailure;
        }
    }
}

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
import de.thonktank.autosecretary.data.local.TaskScheduleEntity;
import de.thonktank.autosecretary.data.local.TaskStepEntity;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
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

    @Test public void openAllFilterAndExpandInLargeCatalog() throws Exception {
        checkCatalog(false);
    }

    @Test public void composeCalendarScrollsAndReturnsToTheSameLargeCatalogEntry() throws Exception {
        checkCatalog(true);
    }

    private void checkCatalog(boolean compose) throws Exception {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        try {
            seed(app);
            try (var session = new ProductActivitySession(instrumentation)) {
                MainActivity activity = session.launch(compose);
                awaitCatalog(activity);
                if (compose) {
                    checkComposeScrollAndReturn(activity);
                    node(By.res("today:filter")).click();
                } else {
                    openAllExecutions(activity);
                    checkScrollAndReturn(activity);
                    node(By.res(context.getPackageName(), "task_list_filter")).click();
                }
                node(By.res(context.getPackageName(), "task_filter_query")).setText(target);
                node(By.res("android", "button1")).click();
                node(compose ? By.descStartsWith(context.getString(R.string.today_open_task, target))
                        : By.descContains(target)).click();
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
                if (compose) {
                    assertTrue(node(By.res("today:tab:ALL").selected(true)).isSelected());
                    session.recreate();
                    node(By.descStartsWith(selected));
                    node(By.text("Messschritt"));
                    node(By.descStartsWith(context.getString(R.string.a11y_task_menu, target))).click();
                    BySelector priority = By.text(context.getString(R.string.task_priority));
                    node(priority);
                    device.pressBack();
                    assertTrue(device.wait(Until.gone(priority), 5_000));
                    node(By.descStartsWith(selected));
                } else assertTrue(node(By.res(context.getPackageName(), "navigation_all_tasks")).isSelected());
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
                app.database.catalog().insertScheduleEntries(Collections.singletonList(
                        new TaskScheduleEntity("am-" + id, id, "MORNING", i)));
                app.database.stepTemplates().insertTemplates(Collections.singletonList(
                        new TaskStepEntity("step-" + id, id, 0, "Messschritt")));
            }
        });
        app.today.materializeDue.execute();
    }

    private void awaitCatalog(MainActivity activity) throws Exception {
        var ready = new CountDownLatch(1);
        instrumentation.runOnMainSync(() -> {
            var model = new ViewModelProvider(activity).get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class);
            LegacyStateFlowBinder.observe(activity, model.state(), state -> {
                if (state.content.tasks.size() >= SIZE) ready.countDown();
            });
        });
        assertTrue("Katalog geladen", ready.await(45, TimeUnit.SECONDS));
    }

    private void checkComposeScrollAndReturn(MainActivity activity) {
        var viewport = new ComposeCatalogViewport();
        node(By.res("today:tab:ALL")).click();
        node(By.res("today:tab:ALL").selected(true));
        viewport.scrollToKey(activity, "template:" + prefix + (SIZE - 16) + "|MORNING");
        node(By.textContains(prefix + (SIZE - 16)));
        device.waitForIdle();
        assertFalse("The calendar must leave the viewport", device.hasObject(By.res("today:calendar")));
        var before = viewport.firstFullyVisibleRow(activity, "template:" + prefix);
        node(By.res(context.getPackageName(), "navigation_assistant")).click();
        node(By.res(context.getPackageName(), "navigation_today")).click();
        node(By.textContains(prefix));
        device.waitForIdle();
        var after = viewport.firstFullyVisibleRow(activity, "template:" + prefix);
        assertEquals(before.getFirst(), after.getFirst());
        assertEquals(before.getSecond(), after.getSecond(), 3);
        viewport.scrollToKey(activity, "list:calendar-sheet");
        node(By.res("today:tab:ALL").selected(true));
    }

    private void openAllExecutions(MainActivity activity) throws Exception {
        View originalTimeline = activity.findViewById(R.id.dashboard_timeline);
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
        assertNotNull(originalTimeline);
        assertSame(originalTimeline, activity.findViewById(R.id.dashboard_timeline));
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
        assertNotNull("Missing " + selector, result);
        return result;
    }
}

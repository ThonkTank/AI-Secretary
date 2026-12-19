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
import de.thonktank.autosecretary.ui.today.ScopeAccessibility;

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
    private final ComposeCatalogViewport composeViewport = new ComposeCatalogViewport();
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
        var id = app.catalog.definitions.create(TaskDefinition.basic(title, TaskSlot.MORNING,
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
            app.catalog.definitions.delete(id);
        }
    }

    @Test public void isolatedComposePreviewRestoresHiddenExecutionWithoutSwitchingRenderer() {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String title = prefix + "Verbergen";
        String anchorTitle = prefix + "Anker";
        var created = new ArrayList<de.thonktank.autosecretary.domain.model.TaskId>();
        try {
            var id = app.catalog.definitions.create(TaskDefinition.basic(title, TaskSlot.MORNING,
                    Recurrence.ONCE, 1, 0, Collections.singletonList("Verborgener Schritt")));
            created.add(id);
            created.add(app.catalog.definitions.create(TaskDefinition.basic(anchorTitle, TaskSlot.MORNING,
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
            for (var id : created) app.catalog.definitions.delete(id);
        }
    }

    @Test public void isolatedComposeTaskMenuExposesTheSameSwipeActionsAsNative() {
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String endDay = context.getString(R.string.today_end_day);
        String tomorrow = context.getString(R.string.swipe_tomorrow);
        for (boolean preview : new boolean[]{false, true}) {
            String title = prefix + "Menü";
            String readyTitle = prefix + "Ernten";
            String anchorTitle = prefix + "Nachbar";
            var created = new ArrayList<de.thonktank.autosecretary.domain.model.TaskId>();
            try {
                var id = app.catalog.definitions.create(TaskDefinition.basic(title, TaskSlot.MORNING,
                        Recurrence.ONCE, 1, 0, Collections.singletonList("Offener Schritt")));
                created.add(id);
                var readyId = app.catalog.definitions.create(TaskDefinition.basic(readyTitle, TaskSlot.MORNING,
                        Recurrence.ONCE, 1, 0, Collections.emptyList()));
                created.add(readyId);
                var anchorId = app.catalog.definitions.create(TaskDefinition.basic(anchorTitle, TaskSlot.MORNING,
                        Recurrence.ONCE, 1, 0, Collections.singletonList("Ankerschritt")));
                created.add(anchorId);
                app.today.materializeDue.execute();
                var visible = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today());
                var execution = visible.stream().filter(e -> e.task != null && e.task.task.id.equals(id))
                        .findFirst().orElseThrow(AssertionError::new);
                var ready = visible.stream().filter(e -> e.task != null && e.task.task.id.equals(readyId))
                        .findFirst().orElseThrow(AssertionError::new);
                var anchor = visible.stream().filter(e -> e.task != null && e.task.task.id.equals(anchorId))
                        .findFirst().orElseThrow(AssertionError::new);
                var open = By.descStartsWith(context.getString(R.string.today_open_task, title));
                var collapse = By.descStartsWith(context.getString(R.string.today_collapse_task, title));
                var readyHeader = By.descStartsWith(context.getString(R.string.today_open_task, readyTitle));
                var anchorHeader = By.descStartsWith(context.getString(R.string.today_open_task, anchorTitle));
                try (var session = new ProductActivitySession(instrumentation)) {
                    MainActivity activity = preview ? session.launchComposeTodayPreview() : session.launch();
                    if (preview) selectComposeScope(false);
                    else node(By.text(context.getString(R.string.task_list_today)).clickable(true)).click();
                    awaitRenderer(activity, preview);
                    node(By.res(context.getPackageName(), "task_list_filter")).click();
                    node(By.res(context.getPackageName(), "task_filter_query")).setText(prefix);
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
                    assertEquals("OPEN", app.database.today().occurrence(execution.id).state);
                    assertTrue(app.database.todayPlacements().resumptions().stream()
                            .noneMatch(value -> value.ownerId.equals(execution.id)));
                    assertTrue(app.database.today().rewardBookings(execution.id).isEmpty());

                    node(collapse).click();
                    node(open);
                    node(readyHeader);
                    node(anchorHeader);

                    // Reject the actual Room write before testing the successful swipe.
                    assertRejectedSwipe(app, open, execution, anchorHeader, anchor, false);
                    // A real left swipe must remove only the deferred execution from Today.
                    swipeTaskHeader(open, false);
                    assertTrue(device.wait(Until.gone(open), 12_000));
                    node(readyHeader);
                    node(anchorHeader);
                    var held = app.database.todayPlacements().resumptions().stream()
                            .filter(value -> value.ownerId.equals(execution.id)).toList();
                    assertEquals(1, held.size());
                    assertEquals("OCCURRENCE", held.get(0).kind);
                    assertEquals("", held.get(0).stepId);
                    assertEquals(app.clock.today().plusDays(1).toString(), held.get(0).resumeOn);
                    assertEquals("OPEN", app.database.today().occurrence(execution.id).state);
                    assertTrue(app.database.today().rewardBookings(execution.id).isEmpty());
                    assertFalse(TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                            .stream().anyMatch(e -> e.key().equals(execution.key())));

                    assertRejectedSwipe(app, readyHeader, ready, anchorHeader, anchor, true);
                    // A real right swipe on the ready execution must collect that identity,
                    // not the remaining neighbour or the previously removed execution.
                    swipeTaskHeader(readyHeader, true);
                    assertTrue(device.wait(Until.gone(readyHeader), 12_000));
                    node(anchorHeader);
                    awaitRenderer(activity, preview);
                    assertEquals("COMPLETED", app.database.today().occurrence(ready.id).state);
                    var bookings = app.database.today().rewardBookings(ready.id);
                    assertEquals(1, bookings.size());
                    assertEquals("SINGLE_COMPLETION", bookings.get(0).kind);
                    assertEquals(ready.id, bookings.get(0).occurrenceId);
                    assertEquals(ready.id, bookings.get(0).effectiveOccurrenceId);
                    assertEquals("OPEN", app.database.today().occurrence(anchor.id).state);
                    assertTrue(app.database.today().rewardBookings(anchor.id).isEmpty());
                    assertTrue(app.database.todayPlacements().resumptions().stream()
                            .noneMatch(value -> value.ownerId.equals(anchor.id)));
                    var after = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today());
                    assertFalse(after.stream().anyMatch(e -> e.key().equals(ready.key())));
                    assertTrue(after.stream().anyMatch(e -> e.key().equals(anchor.key())));
                }
            } finally {
                for (var id : created) app.catalog.definitions.delete(id);
            }
        }
    }

    /** Fail only the seeded execution's real Room insert; the regular request/error path stays intact. */
    private void assertRejectedSwipe(AppContainer app, BySelector sourceHeader, TodayQueue.Entry source,
                                     BySelector anchorHeader, TodayQueue.Entry anchor, boolean right) {
        node(sourceHeader);
        node(anchorHeader);
        var before = swipePlacements(app, source.id, anchor.id);
        var trace = new java.util.concurrent.CopyOnWriteArrayList<PresentationTrace.Event>();
        var sql = app.database.getOpenHelper().getWritableDatabase();
        String table = right ? "reward_bookings" : "task_resumptions";
        String column = right ? "effectiveOccurrenceId" : "ownerId";
        String id = android.database.DatabaseUtils.sqlEscapeString(source.id);
        // Same scoped trigger approach as the existing Room transaction rollback tests.
        sql.execSQL("CREATE TRIGGER reject_viewport_swipe BEFORE INSERT ON " + table
                + " WHEN NEW." + column + "=" + id
                + " BEGIN SELECT RAISE(ABORT,'test swipe write rejected'); END");
        try (var subscription = PresentationTrace.subscribe(trace::add)) {
            swipeTaskHeader(sourceHeader, right);
            node(By.text(context.getString(R.string.error_change_save)));
            node(By.res("android", "button1")).click();
            node(sourceHeader);
            node(anchorHeader);
            device.waitForIdle();
            assertEquals("OPEN", app.database.today().occurrence(source.id).state);
            assertEquals("OPEN", app.database.today().occurrence(anchor.id).state);
            for (String occurrence : new String[]{source.id, anchor.id}) {
                assertTrue(app.database.today().rewardBookings(occurrence).isEmpty());
                assertTrue(app.database.todayPlacements().resumptions().stream()
                        .noneMatch(value -> value.ownerId.equals(occurrence)));
            }
            assertEquals("Rejected swipe must not change saved placement", before,
                    swipePlacements(app, source.id, anchor.id));
            var visible = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today());
            assertTrue(visible.stream().anyMatch(e -> e.key().equals(source.key())));
            assertTrue(visible.stream().anyMatch(e -> e.key().equals(anchor.key())));
            assertTrue("Rejected swipe must not launch an exit or neighbour shift: " + trace,
                    trace.stream().noneMatch(event -> event.owner.equals("prototype-removal")
                            && (event.kind.equals("exit-start") || event.kind.equals("shift"))
                            && (event.detail.equals(source.key()) || event.detail.equals(anchor.key()))));
        } finally {
            sql.execSQL("DROP TRIGGER reject_viewport_swipe");
        }
    }

    private static java.util.List<String> swipePlacements(AppContainer app, String source, String anchor) {
        return app.database.todayPlacements().todayPlacements().stream()
                .filter(p -> p.id.equals(source) || p.id.equals(anchor))
                .map(p -> p.kind + ":" + p.id + ":" + p.displayOn + ":" + p.slot + ":" + p.position)
                .sorted().toList();
    }

    private void swipeTaskHeader(BySelector selector, boolean right) {
        Rect bounds = node(selector).getVisibleBounds();
        int left = bounds.left + bounds.width() / 10;
        int rightEdge = bounds.right - bounds.width() / 10;
        assertTrue(device.swipe(right ? left : rightEdge, bounds.centerY(),
                right ? rightEdge : left, bounds.centerY(), 14));
    }

    private void selectComposeScope(boolean all) {
        ScopeAccessibility.select(instrumentation, all);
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
        for (boolean preview : new boolean[]{false, true}) {
            try {
                seed(app);
                var execution = TodayQueue.visible(app.today.loadDashboard.execute(app.clock.today()), app.clock.today())
                        .stream().filter(e -> e.task != null && e.task.task.id.value.equals(prefix + (SIZE - 1)))
                        .findFirst().orElseThrow(AssertionError::new);
                var mounted = java.util.concurrent.ConcurrentHashMap.<String>newKeySet();
                var drawn = new CountDownLatch(1);
                var start = new AtomicLong();
                var firstFrame = new AtomicLong();
                var peakMounted = new AtomicInteger();
                try (var trace = preview ? PresentationTrace.subscribe(event -> {
                    if (!event.owner.equals("compose-list-viewport")) return;
                    if (event.kind.equals("mount")) {
                        mounted.add(event.detail);
                        peakMounted.accumulateAndGet(mounted.size(), Math::max);
                    }
                    if (event.kind.equals("unmount")) mounted.remove(event.detail);
                    if (event.kind.equals("draw") && event.detail.startsWith("template:" + prefix)
                            && start.get() != 0 && firstFrame.compareAndSet(0,
                            Math.max(1, SystemClock.elapsedRealtime() - start.get()))) drawn.countDown();
                }) : null; var session = new ProductActivitySession(instrumentation)) {
                    MainActivity activity = preview ? session.launchComposeTodayPreview() : session.launch();
                    if (preview) {
                        selectComposeScope(false);
                        awaitRenderer(activity, true);
                        openAllComposeExecutions(activity, mounted, peakMounted, drawn, start, firstFrame);
                        checkComposeScrollAndReturn(activity);
                    } else {
                        openAllExecutions(activity);
                        checkScrollAndReturn(activity);
                    }
                    node(By.res(context.getPackageName(), "task_list_filter")).click();
                    node(By.res(context.getPackageName(), "task_filter_query")).setText(target);
                    node(By.res("android", "button1")).click();
                    node(By.descContains(target)).click();
                    BySelector step = preview
                            ? By.descContains(context.getString(R.string.a11y_today_step_row, "Messschritt"))
                            : By.text("Messschritt");
                    node(step);
                    String selected = context.getString(R.string.today_collapse_task, target);
                    Rect header = node(By.descStartsWith(selected)).getVisibleBounds();
                    device.swipe(header.right - header.width() / 5, header.centerY(),
                            header.left + header.width() / 10, header.centerY(), 14);
                    UiObject2 tomorrow = node(By.desc(Pattern.compile(".*" + Pattern.quote(target) + ".*"
                            + Pattern.quote(context.getString(R.string.task_tomorrow)) + ".*")));
                    if (!tomorrow.getContentDescription().startsWith(selected)) tomorrow.click();
                    node(step);

                    node(By.res(context.getPackageName(), "navigation_assistant")).click();
                    node(By.text("Aufgabe öffnen · " + target)).click();
                    node(By.descStartsWith(selected));
                    node(step);
                    if (preview) {
                        composeViewport.scrollToKey(activity, "today:controls");
                        ScopeAccessibility.assertScope(instrumentation, true);
                    } else assertTrue(node(By.res(context.getPackageName(), "navigation_all_tasks")).isSelected());
                    activity = session.recreate();
                    awaitRenderer(activity, preview);
                    node(By.descStartsWith(selected));
                    node(step);
                    if (preview) node(By.res("today:row:" + execution.key()));
                    assertEquals("OPEN", app.database.today().occurrence(execution.id).state);
                    assertTrue(app.database.todayPlacements().resumptions().stream()
                            .anyMatch(value -> value.ownerId.equals(execution.id)
                                    && value.resumeOn.equals(app.clock.today().plusDays(1).toString())));
                }
            } catch (AssertionError failure) {
                throw new AssertionError("Large catalog renderer=" + (preview ? "compose" : "native"), failure);
            } finally {
                app.database.runInTransaction(() -> {
                    for (int i = 0; i < SIZE; i++) app.database.catalog().deleteTask(prefix + i);
                });
            }
        }
    }

    private void openAllComposeExecutions(MainActivity activity, java.util.Set<String> mounted,
                                          AtomicInteger peakMounted, CountDownLatch drawn,
                                          AtomicLong start, AtomicLong firstFrame) throws Exception {
        awaitCatalog(activity);
        Rect tab = node(By.res(context.getPackageName(), "navigation_all_tasks").checkable(true)).getVisibleBounds();
        start.set(SystemClock.elapsedRealtime());
        device.click(tab.centerX(), tab.centerY());
        assertTrue("Erster gezeichneter Compose-Katalogframe", drawn.await(90, TimeUnit.SECONDS));
        ScopeAccessibility.assertScope(instrumentation, true);
        UiObject2 first;
        try {
            first = node(By.descStartsWith(prefix).clickable(true));
        } catch (AssertionError failure) {
            var diagnostic = new StringBuilder("First catalog row absent; drawnMs=")
                    .append(firstFrame.get()).append(", mounted=").append(mounted.size())
                    .append(", keys=").append(mounted.stream().sorted().limit(24).toList());
            try {
                diagnostic.append("\nCompose list semantics: ").append(composeViewport.describe(activity));
                diagnostic.append("\nAndroid clickable nodes: ");
                for (UiObject2 item : device.findObjects(By.clickable(true)).stream().limit(24).toList()) {
                    diagnostic.append("\n").append(item.getResourceName()).append(" desc=")
                            .append(item.getContentDescription()).append(" text=").append(item.getText())
                            .append(" bounds=").append(item.getVisibleBounds());
                }
            } catch (RuntimeException | AssertionError diagnosticFailure) {
                failure.addSuppressed(diagnosticFailure);
            }
            throw new AssertionError(diagnostic.toString(), failure);
        }
        assertTrue("Bedienbare Compose-Zeile", first.getVisibleBounds().height() > 0);
        int viewportDp = Math.round(node(By.res("today:list")).getVisibleBounds().height()
                / context.getResources().getDisplayMetrics().density);
        int active = mounted.size();
        android.util.Log.i("TaskListViewport", "renderer=compose rows=" + SIZE + " mounted=" + active
                + " peakMounted=" + peakMounted.get() + " firstFrameMs=" + firstFrame.get()
                + " firstAccessibleMs=" + (SystemClock.elapsedRealtime() - start.get()));
        assertTrue("mounted rows: " + active, active > 0);
        assertTrue("peak mounted rows: " + peakMounted.get(), peakMounted.get() <= 4 * (viewportDp / 48 + 1));
    }

    private void checkComposeScrollAndReturn(MainActivity activity) {
        String key = "template:" + prefix + (SIZE - 2) + "|MORNING";
        composeViewport.scrollToKey(activity, key);
        node(By.descContains(prefix + (SIZE - 2)));
        Rect viewport = node(By.res("today:list")).getVisibleBounds();
        assertTrue(device.swipe(viewport.centerX(), viewport.centerY() - viewport.height() / 4,
                viewport.centerX(), viewport.centerY() + viewport.height() / 4, 25));
        device.waitForIdle();
        var row = device.findObjects(By.descStartsWith(prefix).clickable(true)).stream()
                .filter(item -> item.getVisibleBounds().top > viewport.top
                        && item.getVisibleBounds().bottom < viewport.bottom)
                .findFirst().orElseThrow(() -> new AssertionError("Sichtbare Compose-Katalogzeile"));
        String label = row.getContentDescription();
        int before = row.getVisibleBounds().top;
        node(By.res(context.getPackageName(), "navigation_assistant")).click();
        node(By.res(context.getPackageName(), "navigation_today")).click();
        node(By.desc(label));
        device.waitForIdle();
        assertEquals("Compose-Zeilenposition nach Tabwechsel", before,
                node(By.desc(label)).getVisibleBounds().top, 3);
        awaitRenderer(activity, true);
        composeViewport.scrollToKey(activity, "today:controls");
        ScopeAccessibility.assertScope(instrumentation, true);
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

    private void awaitCatalog(MainActivity activity) throws Exception {
        var ready = new CountDownLatch(1);
        var expected = new java.util.HashSet<String>();
        for (int i = 0; i < SIZE; i++) expected.add(prefix + i);
        instrumentation.runOnMainSync(() -> {
            var model = new ViewModelProvider(activity).get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class);
            LegacyStateFlowBinder.observe(activity, model.state(), state -> {
                if (!state.catalogLoading && state.content.tasks.stream()
                        .filter(item -> item.slot == TaskSlot.MORNING)
                        .map(item -> item.task.id.value)
                        .collect(java.util.stream.Collectors.toSet()).containsAll(expected)) {
                    ready.countDown();
                }
            });
        });
        assertTrue("Katalog geladen", ready.await(45, TimeUnit.SECONDS));
    }

    private void openAllExecutions(MainActivity activity) throws Exception {
        awaitCatalog(activity);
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
        android.util.Log.i("TaskListViewport", "renderer=native rows=" + SIZE + " mounted=" + mounted.get()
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
            fail("Missing " + selector + "\nScope accessibility nodes: " + ScopeAccessibility.diagnose(instrumentation));
        }
        return result;
    }
}

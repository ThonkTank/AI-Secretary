package de.thonktank.autosecretary.ui.today;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.lifecycle.ViewModelProvider;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import de.thonktank.autosecretary.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner;
import de.thonktank.autosecretary.presentation.today.TodayFeatureState;
import de.thonktank.autosecretary.presentation.today.TodayViewModel;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Production MainActivity, renderer, ViewModel, worker and Room; only setup/cleanup bypass the UI. */
final class TodayProductInteractionScenario {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    void execute() {
        Context context = instrumentation.getTargetContext();
        // This fixture must never seed or delete tasks in a production installation.
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        AppContainer container = AutoSecretaryApplication.from(context).container();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String firstTitle = "Heute A " + suffix;
        String secondTitle = "Heute B " + suffix;
        List<TaskId> created = new ArrayList<>();
        try {
            TaskId first = container.catalog.create.execute(definition(firstTitle));
            created.add(first);
            TaskId second = container.catalog.create.execute(definition(secondTitle));
            created.add(second);
            container.today.materializeDue.execute();
            List<TodayQueue.Entry> initial = queue(container);
            TodayQueue.Entry a = initial.stream().filter(e -> e.task != null && e.task.task.id.equals(first))
                    .findFirst().orElseThrow(AssertionError::new);
            TodayQueue.Entry b = initial.stream().filter(e -> e.task != null && e.task.task.id.equals(second))
                    .findFirst().orElseThrow(AssertionError::new);
            assertTrue(container.today.moveItem.execute(b.kind, b.id, MoveTodayItem.Action.FIRST));
            assertTrue(container.today.moveItem.execute(a.kind, a.id, MoveTodayItem.Action.FIRST));
            List<String> expected = keys(queue(container));
            UiDevice device = UiDevice.getInstance(instrumentation);

            try (ProductActivitySession scenario = new ProductActivitySession(instrumentation)) {
                MainActivity activity = scenario.launch();
                View root = activity.getWindow().getDecorView();
                View title = awaitView(root, view -> context.getString(R.string.today_open_task, firstTitle)
                        .contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()));
                Rect bounds = reveal(activity, title);
                TouchGestureDriver touch = new TouchGestureDriver(instrumentation, title);
                try {
                    touch.down(new int[] {bounds.centerX(), bounds.centerY()});
                    touch.up();
                } finally { touch.up(); }
                awaitFocus(root, firstTitle);

                object(device, By.descStartsWith(context.getString(R.string.today_open_task, secondTitle))).click();
                awaitFocus(root, secondTitle);
                assertEquals(expected, keys(queue(container)));
                object(device, By.res(context.getPackageName(), "navigation_assistant")).click();
                object(device, By.desc("Senden"));
                activity = scenario.recreate();
                root = activity.getWindow().getDecorView();
                object(device, By.text("Aufgabe öffnen · " + secondTitle)).click();
                awaitFocus(root, secondTitle);

                activity = scenario.recreate();
                root = activity.getWindow().getDecorView();
                awaitFocus(root, secondTitle);
                for (String step : List.of("Messer holen", "Gemüse schneiden", "Reis aufsetzen")) {
                    View add = awaitView(root, view -> view.getId() == R.id.today_add_step);
                    reveal(activity, add);
                    instrumentation.runOnMainSync(add::performClick);
                    object(device, By.res("step-editor:dialog"));
                    object(device, By.res(Pattern.compile("^step:.*:title$"))).setText(step);
                    device.waitForIdle();
                    object(device, By.res("step-editor:save")).click();
                    assertTrue("Adding a step must finish before the next request", device.wait(
                            Until.gone(By.res("step-editor:dialog")), 10_000));
                    awaitView(root, view -> view instanceof TextView
                            && step.contentEquals(((TextView) view).getText()));
                }
                // The in-card accessibility reorder shares the same commit path as long-press drag.
                View riceRow = awaitView(root, view -> context.getString(R.string.a11y_today_step_row,
                        "Reis aufsetzen").contentEquals(view.getContentDescription() == null ? "" : view.getContentDescription()));
                reveal(activity, riceRow);
                instrumentation.runOnMainSync(() -> assertTrue(riceRow.performAccessibilityAction(
                        R.id.action_today_step_front, null)));
                View sortedRoot = root;
                MainActivity sortedActivity = activity;
                AtomicReference<TodayViewModel> today = new AtomicReference<>();
                instrumentation.runOnMainSync(() -> today.set(
                        new ViewModelProvider(sortedActivity).get(TodayViewModel.class)));
                List<String> expectedStepOrder = List.of("Reis aufsetzen", "Messer holen", "Gemüse schneiden");
                PresentationAwaiter.await(instrumentation, "Committed step order not displayed", () -> {
                    // The drag preview is visible before the Room worker commits.
                    // Await its acknowledged canonical state before checking storage.
                    var state = today.get().state().getValue();
                    if (state.feature.reorder.phase != TodayFeatureState.Reorder.Phase.IDLE
                            || state.today().focus == null
                            || !expectedStepOrder.equals(state.today().focus.steps.stream()
                            .map(step -> step.title).collect(java.util.stream.Collectors.toList()))) return false;
                    View rice = find(sortedRoot, view -> view instanceof TextView
                            && "Reis aufsetzen".contentEquals(((TextView) view).getText()));
                    View knife = find(sortedRoot, view -> view instanceof TextView
                            && "Messer holen".contentEquals(((TextView) view).getText()));
                    if (rice == null || knife == null) return false;
                    int[] ricePosition = new int[2];
                    int[] knifePosition = new int[2];
                    rice.getLocationOnScreen(ricePosition);
                    knife.getLocationOnScreen(knifePosition);
                    return ricePosition[1] < knifePosition[1];
                }, sortedRoot);
                List<de.thonktank.autosecretary.data.local.OccurrenceStepEntity> sorted =
                        container.database.steps().occurrenceSteps(b.id);
                assertEquals(expectedStepOrder,
                        sorted.stream().map(step -> step.text).collect(java.util.stream.Collectors.toList()));

                assertTrue(device.pressBack());
                object(device, By.descStartsWith(context.getString(R.string.today_open_task, secondTitle)));
                holdVesselUntilConfirmation(activity, device, secondTitle);
                object(device, By.text(context.getString(R.string.cancel))).click();
                assertTrue("End-day dialog did not close", device.wait(Until.gone(
                        By.text(context.getString(R.string.today_end_day_question))), 12_000));
                assertTrue(keys(queue(container)).contains(b.key()));

                holdVesselUntilConfirmation(activity, device, secondTitle);
                object(device, By.text(context.getString(R.string.today_end_day))).click();
                object(device, By.text("Heute erledigt (1)"));
                assertFalse(keys(queue(container)).contains(b.key()));

                scenario.recreate();
                object(device, By.text("Heute erledigt (1)")).click();
                object(device, By.text(context.getString(R.string.today_ended_row, secondTitle)));
                object(device, By.text(context.getString(R.string.action_undo))).click();
                object(device, By.descStartsWith(context.getString(R.string.today_open_task, secondTitle)));
                assertEquals(expected, keys(queue(container)));

                object(device, By.descStartsWith(firstTitle + " erledigen,")).click();
                object(device, By.text("Heute erledigt (1)"));
                assertFalse(keys(queue(container)).contains(a.key()));
                assertTrue(keys(queue(container)).contains(b.key()));
            }

        } finally {
            for (TaskId id : created) container.catalog.delete.execute(id);
        }
    }

    void dragTasks() {
        dragTasks(false);
    }

    void dragTasks(boolean preview) {
        Context context = instrumentation.getTargetContext();
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String first = "Ziehen A " + suffix, second = "Ziehen B " + suffix;
        var a = app.catalog.create.execute(definition(first));
        var b = app.catalog.create.execute(definition(second));
        try (ProductActivitySession session = new ProductActivitySession(instrumentation)) {
            app.catalog.update.setPriority(a, TaskPriority.HIGH);
            app.catalog.update.setPriority(b, TaskPriority.HIGH);
            app.today.materializeDue.execute();
            var aEntry = queue(app).stream().filter(e -> e.task != null && e.task.task.id.equals(a)).findFirst().get();
            var bEntry = queue(app).stream().filter(e -> e.task != null && e.task.task.id.equals(b)).findFirst().get();
            app.today.moveItem.execute(bEntry.kind, bEntry.id, MoveTodayItem.Action.FIRST);
            app.today.moveItem.execute(aEntry.kind, aEntry.id, MoveTodayItem.Action.FIRST);
            var device = UiDevice.getInstance(instrumentation);
            var activity = preview ? session.launchComposeTodayPreview() : session.launch();
            for (boolean all : new boolean[]{false, true}) {
                View root = activity.getWindow().getDecorView();
                if (preview) {
                    if (all) ScopeAccessibility.select(instrumentation, true);
                    else ScopeAccessibility.assertScope(instrumentation, false);
                } else if (all) {
                    object(device, By.res(context.getPackageName(), "navigation_all_tasks")).click();
                    object(device, By.res(context.getPackageName(), "navigation_all_tasks")
                            .selected(true).checkable(true).checked(true));
                    object(device, By.text(context.getString(R.string.task_list_today))
                            .clickable(true).checkable(true).checked(false));
                }
                device.waitForIdle();
                Rect aBounds = object(device, By.descStartsWith(context.getString(R.string.today_open_task, first))).getVisibleBounds();
                Rect bBounds = object(device, By.descStartsWith(context.getString(R.string.today_open_task, second))).getVisibleBounds();
                if (preview) {
                    assertTrue("Unexpected initial task order", aBounds.centerY() < bBounds.centerY());
                    View host = root.findViewById(R.id.today_compose_host);
                    assertNotNull("Compose preview host", host);
                    assertTrue("Compose preview must stay mounted", host.isShown());
                    var finger = new TouchGestureDriver(instrumentation, host);
                    try {
                        finger.down(new int[]{aBounds.centerX(), aBounds.centerY()});
                        finger.holdForLongPress();
                        finger.moveTo(new int[]{bBounds.centerX(), bBounds.bottom - 3});
                        if (!all) {
                            assertEquals(aEntry.key(), keys(queue(app)).get(0));
                            withDatabaseBusy(app, () -> {
                                finger.up();
                                assertComposeTaskOrder(device, context, first, second);
                            });
                        }
                    } finally { finger.up(); }
                    awaitAuthoritativeTaskOrder(activity, all, aEntry.key(), bEntry.key());
                    assertComposeTaskOrder(device, context, first, second);
                    activity = session.recreate();
                    awaitAuthoritativeTaskOrder(activity, all, aEntry.key(), bEntry.key());
                    assertComposeTaskOrder(device, context, first, second);
                    continue;
                }
                var aTitle = titleView(root, first);
                var bTitle = titleView(root, second);
                View aSheet = ancestorSheet(aTitle), bSheet = ancestorSheet(bTitle);
                assertTrue(aBounds.centerY() < bBounds.centerY());
                var finger = new TouchGestureDriver(instrumentation, aTitle);
                var overview = (TodayOverviewView) aSheet.getParent().getParent();
                try {
                    finger.down(new int[]{aBounds.centerX(), aBounds.centerY()});
                    finger.holdForLongPress();
                    PresentationAwaiter.await(instrumentation, "Aufgabenblatt wurde nicht angehoben",
                            () -> aSheet.getAlpha() == 0f, root);
                    finger.moveTo(new int[]{bBounds.centerX(), bBounds.bottom - 3});
                    PresentationAwaiter.await(instrumentation, "Einfügelücke fehlt",
                            () -> bSheet.getTranslationY() < -aSheet.getHeight() / 2f, root);
                    if (!all) {
                        assertEquals(aEntry.key(), keys(queue(app)).get(0));
                        verifyDropWhileDatabaseIsBusy(app, finger, aSheet, bSheet);
                    }
                } finally { finger.up(); }
                PresentationAwaiter.await(instrumentation, "Drop-Reihenfolge fehlt", () ->
                        !overview.hasPendingDrop() && aSheet.getTop() > bSheet.getTop() && aSheet.getAlpha() == 1f,
                        root, aSheet, bSheet);
                activity = session.recreate();
                var reopenedA = ancestorSheet(titleView(activity.getWindow().getDecorView(), first));
                var reopenedB = ancestorSheet(titleView(activity.getWindow().getDecorView(), second));
                PresentationAwaiter.await(instrumentation, "Reihenfolge nach Neustart fehlt", () ->
                        reopenedA.getTop() > reopenedB.getTop(), reopenedA, reopenedB);
            }
            assertEquals(bEntry.key(), keys(queue(app)).get(0));
        } finally {
            app.catalog.delete.execute(a);
            app.catalog.delete.execute(b);
        }
    }

    private void assertComposeTaskOrder(UiDevice device, Context context, String moved, String anchor) {
        device.waitForIdle(2_000);
        var source = device.findObject(By.descStartsWith(context.getString(R.string.today_open_task, moved)));
        var destination = device.findObject(By.descStartsWith(context.getString(R.string.today_open_task, anchor)));
        assertNotNull("Moved task remains visible", source);
        assertNotNull("Drop anchor remains visible", destination);
        assertTrue("Dropped task must be shown below its anchor",
                source.getVisibleBounds().centerY() > destination.getVisibleBounds().centerY());
    }

    private void awaitAuthoritativeTaskOrder(MainActivity activity, boolean all, String moved, String anchor) {
        PresentationAwaiter.await(instrumentation, "Authoritative task order was not published", () -> {
            var provider = new ViewModelProvider(activity);
            var today = provider.get(TodayViewModel.class).state().getValue().today();
            var catalog = provider.get(TaskManagementViewModel.REGISTRY_KEY, TaskManagementViewModel.class)
                    .state().getValue().content.listCatalog;
            var rows = TaskListProjection.rows(today, catalog, all,
                    TaskListStateOwner.priorityFor(all, catalog.priorityOrder));
            var order = new ArrayList<String>();
            for (var row : rows) order.add(TaskListDrop.rowKey(row));
            return order.indexOf(anchor) >= 0 && order.indexOf(moved) > order.indexOf(anchor);
        }, activity.getWindow().getDecorView());
    }

    private void verifyDropWhileDatabaseIsBusy(AppContainer app, TouchGestureDriver finger, View source, View target) {
        withDatabaseBusy(app, () -> {
            finger.up();
            PresentationAwaiter.await(instrumentation, "Abgelegte Aufgabe muss schon vor dem Speichern am Ziel stehen",
                    () -> source.getTop() > target.getTop() && source.getAlpha() == 1f, source, target);
        });
    }

    private void withDatabaseBusy(AppContainer app, Runnable drop) {
        var locked = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var transaction = new Thread(() -> app.database.runInTransaction(() -> {
            locked.countDown();
            awaitLatch(release);
        }), "hold-task-order-write");
        transaction.start();
        try {
            awaitLatch(locked);
            drop.run();
        } finally { release.countDown(); }
    }

    private static void awaitLatch(java.util.concurrent.CountDownLatch signal) {
        try {
            assertTrue(signal.await(12, java.util.concurrent.TimeUnit.SECONDS));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }

    void edgeDrag() {
        edgeDrag(false);
        edgeDrag(true);
    }

    private void edgeDrag(boolean preview) {
        Context context = instrumentation.getTargetContext();
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        var app = AutoSecretaryApplication.from(context).container();
        String prefix = "Rand " + UUID.randomUUID().toString().substring(0, 8);
        var created = new ArrayList<TaskId>();
        try (var session = new ProductActivitySession(instrumentation)) {
            app.database.runInTransaction(() -> {
                for (int i = 0; i < 48; i++) created.add(app.catalog.create.execute(definition(prefix + " · " + i)));
            });
            app.today.materializeDue.execute();
            var initial = queue(app);
            var first = initial.stream().filter(e -> e.task != null && e.task.task.id.equals(created.get(0))).findFirst().get();
            var activity = preview ? session.launchComposeTodayPreview() : session.launch();
            var device = UiDevice.getInstance(instrumentation);
            object(device, By.res(context.getPackageName(), "task_list_filter")).click();
            object(device, By.res(context.getPackageName(), "task_filter_query")).setText(prefix);
            object(device, By.res("android", "button1")).click();
            View root = activity.getWindow().getDecorView();
            if (preview) {
                var filtered = initial.stream()
                        .filter(e -> e.task != null && created.contains(e.task.task.id))
                        .collect(java.util.stream.Collectors.toList());
                int firstIndex = filtered.indexOf(first);
                assertTrue("Fixture must have enough tasks below the source",
                        firstIndex >= 0 && firstIndex + 16 < filtered.size());
                var far = filtered.get(firstIndex + 16);
                var crossed = filtered.get(firstIndex + 2);
                var source = By.descStartsWith(context.getString(R.string.today_open_task,
                        first.task.task.title));
                var distant = By.descStartsWith(context.getString(R.string.today_open_task,
                        far.task.task.title));
                var bounds = object(device, source).getVisibleBounds();
                assertFalse("Far anchor must start outside the viewport", device.hasObject(distant));
                View host = root.findViewById(R.id.today_compose_host);
                assertNotNull("Compose preview host", host);
                Rect viewport = new Rect();
                instrumentation.runOnMainSync(() -> assertTrue(host.getGlobalVisibleRect(viewport)));
                var finger = new TouchGestureDriver(instrumentation, host);
                var farVisible = new java.util.concurrent.atomic.AtomicBoolean();
                var liftOutsideSource = new java.util.concurrent.atomic.AtomicBoolean();
                // Do not wait for global accessibility idleness during a frame-driven scroll.
                // Observe actual placed LazyList keys and the separately drawn held card.
                try (var trace = PresentationTrace.subscribe(event -> {
                    if (!"compose-task-drag".equals(event.owner)) return;
                    if ("edge-visible".equals(event.kind) && far.key().equals(event.detail))
                        farVisible.set(true);
                    if ("lift-outside-source-window".equals(event.kind) && first.key().equals(event.detail))
                        liftOutsideSource.set(true);
                })) {
                    try {
                        finger.down(new int[]{bounds.centerX(), bounds.centerY()});
                        finger.holdForLongPress();
                        app.clockInvalidations.materializeForeground();
                        finger.moveTo(new int[]{bounds.centerX(), viewport.bottom - 5});
                        PresentationAwaiter.await(instrumentation, "Held Compose task must scroll beyond the original viewport",
                                farVisible::get, host);
                        PresentationAwaiter.await(instrumentation, "Held card must remain drawn outside its source window",
                                liftOutsideSource::get, host);
                        finger.moveTo(new int[]{bounds.centerX(), viewport.centerY()});
                        assertEquals(keys(initial), keys(queue(app)));
                    } finally { finger.up(); }
                }
                awaitAuthoritativeTaskOrder(activity, false, first.key(), crossed.key());
                object(device, source);
                activity = session.recreate();
                awaitAuthoritativeTaskOrder(activity, false, first.key(), crossed.key());
            } else {
                View title = titleView(root, first.task.task.title);
                View sheet = ancestorSheet(title);
                android.widget.ScrollView scroll = activity.findViewById(R.id.dashboard_scroll);
                ViewportColumn column = activity.findViewById(R.id.dashboard_timeline);
                Rect viewport = new Rect();
                instrumentation.runOnMainSync(() -> scroll.getGlobalVisibleRect(viewport));
                var bounds = object(device, By.descStartsWith(context.getString(R.string.today_open_task,
                        first.task.task.title))).getVisibleBounds();
                TouchGestureDriver finger = new TouchGestureDriver(instrumentation, title);
                try {
                    finger.down(new int[]{bounds.centerX(), bounds.centerY()});
                    finger.holdForLongPress();
                    PresentationAwaiter.await(instrumentation, "Vor Randscrollen muss die Zeile angehoben sein",
                            () -> sheet.getAlpha() == 0f, sheet);
                    app.clockInvalidations.materializeForeground();
                    finger.moveTo(new int[]{bounds.centerX(), viewport.bottom - 5});
                    PresentationAwaiter.await(instrumentation, "Randscrollen hat das Startfenster nicht verlassen",
                            () -> !sheet.isAttachedToWindow(), column, scroll);
                    finger.moveTo(new int[]{bounds.centerX(), viewport.centerY()});
                    assertEquals(keys(initial), keys(queue(app)));
                } finally { finger.up(); }
                PresentationAwaiter.await(instrumentation, "Beim Drop muss die Aufgabe im neuen Fenster erscheinen",
                        () -> !((TodayOverviewView) column.getParent()).hasPendingDrop()
                                && column.row(first.key()) != null && column.index(first.key()) > 1, column);
            }
            var persisted = keys(queue(app));
            assertTrue(persisted.indexOf(first.key()) > keys(initial).indexOf(first.key()) + 1);
            persisted.remove(first.key());
            var others = keys(initial);
            others.remove(first.key());
            assertEquals(others, persisted);
        } finally {
            app.database.runInTransaction(() -> { for (var id : created) app.catalog.delete.execute(id); });
        }
    }

    private View titleView(View root, String title) {
        String description = root.getContext().getString(R.string.today_open_task, title);
        return awaitView(root, v -> v.getContentDescription() != null
                && v.getContentDescription().toString().startsWith(description));
    }

    private static View ancestorSheet(View view) {
        while (!(view.getParent() instanceof ViewportColumn)) view = (View) view.getParent();
        return view;
    }

    void swipes() {
        Context context = instrumentation.getTargetContext();
        assertEquals("de.thonktank.autosecretary.test", context.getPackageName());
        AppContainer app = AutoSecretaryApplication.from(context).container();
        UiDevice device = UiDevice.getInstance(instrumentation);
        List<TaskId> created = new ArrayList<>();
        try (ProductActivitySession session = new ProductActivitySession(instrumentation)) {
            MainActivity activity = session.launch();
            View root = activity.getWindow().getDecorView();
            for (boolean all : new boolean[]{false, true}) {
                String title = "Wischen " + UUID.randomUUID().toString().substring(0, 8);
                var id = app.catalog.create.execute(definition(title));
                created.add(id);
                app.today.materializeDue.execute();
                var owner = queue(app).stream().filter(e -> e.task != null && e.task.task.id.equals(id)).findFirst().get();
                for (String step : List.of("Erster", "Zweiter")) {
                    assertTrue(app.today.addTodayStep.executeOnce("swipe:" + owner.id + ":" + step,
                            owner.id, new TaskStepDefinition(null, 0, step, 0, 0,
                                    StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED)));
                }
                if (all) object(device, By.res(context.getPackageName(), "navigation_all_tasks")).click();
                var titleNode = awaitView(root, v -> v.getContentDescription() != null
                        && v.getContentDescription().toString().startsWith(context.getString(R.string.today_open_task, title)));
                reveal(activity, titleNode);
                swipeTaskAndCancelDialog(activity, device, titleNode, title);
                object(device, By.descStartsWith(context.getString(R.string.today_open_task, title))).click();
                awaitFocus(root, title);
                var second = awaitView(root, v -> v instanceof TextView label && "Zweiter".contentEquals(label.getText()));
                SwipeHeader header = ancestorHeader(second);
                swipe(activity, header, true, true);
                assertFalse(app.database.steps().occurrenceSteps(owner.id).get(1).done);
                swipe(activity, header, true, false);
                awaitView(root, v -> v instanceof TextView label && context.getResources().getQuantityString(
                        R.plurals.focus_steps_done, 1, 1).contentEquals(label.getText())
                        || v instanceof TextView group && context.getString(R.string.today_step_done_group, 1).contentEquals(group.getText()));
                var results = app.database.steps().occurrenceSteps(owner.id);
                assertFalse(results.get(0).done);
                assertTrue(results.get(1).done);
                var first = awaitView(root, v -> v instanceof TextView label && "Erster".contentEquals(label.getText()));
                swipe(activity, ancestorHeader(first), false, false);
                PresentationAwaiter.await(instrumentation, "Wiedervorlage wurde nicht angezeigt", () -> {
                    var label = find(root, v -> v.getContentDescription() != null
                            && v.getContentDescription().toString().startsWith(context.getString(R.string.today_collapse_task, title)));
                    return all ? label != null && label.getContentDescription().toString().contains(context.getString(R.string.task_tomorrow))
                            : !header.isAttachedToWindow() && find(root, v -> v instanceof TextView text
                            && title.contentEquals(text.getText())) == null;
                }, root);
                assertTrue(app.database.todayPlacements().resumptions().stream().anyMatch(value -> value.ownerId.equals(owner.id)
                        && value.stepId.equals(results.get(0).id)));
                assertFalse(keys(queue(app)).contains(owner.key()));
            }
        } finally {
            for (var task : created) app.catalog.delete.execute(task);
        }
    }

    private void swipeTaskAndCancelDialog(MainActivity activity, UiDevice device, View titleView, String title) {
        String description = activity.getString(R.string.today_open_task, title);
        var bounds = object(device, By.descStartsWith(description)).getVisibleBounds();
        View sheet = ancestorSheet(titleView);
        int start = bounds.left + bounds.width() / 6;
        int end = bounds.right - bounds.width() / 10;
        int y = bounds.centerY();
        var finger = new TouchGestureDriver(instrumentation, sheet);
        try {
            finger.down(new int[]{end, y});
            finger.moveTo(new int[]{start, y});
            instrumentation.runOnMainSync(() -> assertEquals("Aufgabenblatt folgt auch über die Textbreite hinaus",
                    (float) (start-end), sheet.getTranslationX(), bounds.width() * .06f));
            finger.moveTo(new int[]{end - bounds.width() / 12, y});
            finger.up();
            object(device, By.descStartsWith(description));
            device.waitForIdle();
            finger.down(new int[]{start, y});
            finger.moveTo(new int[]{end, y});
            finger.up();
            object(device, By.text(activity.getString(R.string.today_end_day_question)));
            object(device, By.res("android", "button2")).click();
            object(device, By.descStartsWith(description));
        } finally { finger.up(); }
    }

    private static SwipeHeader ancestorHeader(View label) {
        View current = label;
        while (!(current instanceof SwipeHeader)) current = (View) current.getParent();
        return (SwipeHeader) current;
    }

    private void swipe(MainActivity activity, SwipeHeader view, boolean right, boolean cancel) {
        Rect bounds = reveal(activity, view);
        int y = bounds.centerY();
        int a = bounds.left + bounds.width() / 4, b = bounds.right - bounds.width() / 4;
        TouchGestureDriver finger = new TouchGestureDriver(instrumentation, view);
        try {
            finger.down(new int[]{right ? a : b, y});
            finger.moveTo(new int[]{right ? b : a, y});
            View sheet = view;
            while (!(sheet instanceof FocusStepRowView)) sheet = (View) sheet.getParent();
            View step = sheet;
            instrumentation.runOnMainSync(() -> assertEquals("Schritt folgt dem Finger",
                    (float) (right ? b-a : a-b), step.getTranslationX(), bounds.width() * .06f));
            if (cancel) finger.moveTo(new int[]{right ? a : b, y});
        } finally { finger.up(); }
    }

    private void holdVesselUntilConfirmation(MainActivity activity, UiDevice device, String title) {
        String prefix = title + ", ";
        View vessel = awaitView(activity.getWindow().getDecorView(), view ->
                view instanceof XpVesselView && view.isLongClickable() && view.getContentDescription() != null
                        && view.getContentDescription().toString().startsWith(prefix));
        reveal(activity, vessel);
        // The dialog can still own the input window after its cancel button was tapped.
        // Wait for the vessel in the active accessibility window before sending another real press.
        UiObject2 target = object(device, By.descStartsWith(prefix).longClickable(true));
        device.waitForIdle();
        Rect bounds = target.getVisibleBounds();
        TouchGestureDriver finger = new TouchGestureDriver(instrumentation, vessel);
        try {
            finger.down(new int[]{bounds.centerX(), bounds.centerY()});
            object(device, By.text(activity.getString(R.string.today_end_day_question)));
        } finally {
            finger.up();
        }
    }

    private static UiObject2 object(UiDevice device, BySelector selector) {
        UiObject2 found = device.wait(Until.findObject(selector), 12_000);
        assertNotNull("Missing " + selector, found);
        return found;
    }

    private static TaskDefinition definition(String title) {
        return new TaskDefinition(title, null, TaskSlot.MORNING, Recurrence.ONCE, 1, 0, 0,
                TaskBoundKind.FOREVER, null, null, null, null, "", Collections.emptyList());
    }
    private static List<TodayQueue.Entry> queue(AppContainer container) {
        return TodayQueue.visible(container.today.loadDashboard.execute(container.clock.today()), container.clock.today());
    }
    private static List<String> keys(List<TodayQueue.Entry> entries) {
        List<String> result = new ArrayList<>();
        for (TodayQueue.Entry entry : entries) result.add(entry.key());
        return result;
    }
    private void awaitFocus(View root, String title) {
        PresentationAwaiter.await(instrumentation, "Expected product focus: " + title, () -> {
            View panel = root.findViewById(R.id.dashboard_focus);
            String expanded = instrumentation.getTargetContext().getString(R.string.today_collapse_task, title);
            return panel != null && panel.isShown() && panel.getParent() instanceof View row
                    && find(row, view -> view.getContentDescription() != null
                    && view.getContentDescription().toString().startsWith(expanded)) != null;
        }, root);
    }
    private View awaitView(View root, Predicate<View> match) {
        AtomicReference<View> result = new AtomicReference<>();
        PresentationAwaiter.await(instrumentation, "Expected product action", () -> {
            result.set(find(root, match));
            return result.get() != null;
        }, root);
        return result.get();
    }
    private Rect reveal(MainActivity activity, View view) {
        PresentationAwaiter.await(instrumentation, "Action was not laid out",
                () -> view.getWidth() > 0 && view.getHeight() > 0,
                activity.getWindow().getDecorView(), view);
        instrumentation.runOnMainSync(() -> view.requestRectangleOnScreen(
                new Rect(0, 0, view.getWidth(), view.getHeight()), true));
        Rect bounds = new Rect();
        PresentationAwaiter.await(instrumentation, "Action did not become touch reachable", () -> {
            Rect window = new Rect();
            activity.getWindow().getDecorView().getWindowVisibleDisplayFrame(window);
            return activity.hasWindowFocus() && view.isAttachedToWindow() && view.isShown()
                    && view.getGlobalVisibleRect(bounds) && bounds.intersect(window)
                    && bounds.width() >= 3 && bounds.height() >= 3;
        }, activity.getWindow().getDecorView(), view);
        return bounds;
    }
    private static View find(View view, Predicate<View> match) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (match.test(view)) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View result = find(((ViewGroup) view).getChildAt(i), match);
            if (result != null) return result;
        }
        return null;
    }
}

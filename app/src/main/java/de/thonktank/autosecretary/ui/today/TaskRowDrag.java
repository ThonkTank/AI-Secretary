package de.thonktank.autosecretary.ui.today;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.ScrollView;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksAction;
import de.thonktank.autosecretary.presentation.alltasks.AllTasksActionSink;
import de.thonktank.autosecretary.presentation.alltasks.TaskListProjection;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Keeps the lifted sheet in viewport coordinates as the virtualized rows underneath scroll. */
final class TaskRowDrag {
    private static final class Group {
        int first, last;
        Group(int index) { first = last = index; }
    }

    private final ViewportColumn column;
    private final int[] point = new int[2];
    private final Map<String, TaskListProjection.Row> eligible = new HashMap<>();
    private final Map<String, Group> groups = new HashMap<>();
    private final Map<View, Integer> shifts = new java.util.IdentityHashMap<>();
    private boolean priority, all, moved, after, consuming, pointerDown;
    private final android.view.ViewTreeObserver.OnScrollChangedListener scrolled = this::refreshLift;
    private final android.view.ViewTreeObserver.OnGlobalLayoutListener laidOut = this::refreshLift;

    private float downY, fingerY;
    private String source, target;
    private ScrollView scroll;
    private EdgeAutoScroller edge;
    private ImageView lift;
    private int liftTop, cropTop;
    private Runnable stationary;
    private TodayActionSink todayActions;
    private AllTasksActionSink catalogActions;
    private List<TaskListProjection.Row> items;
    private Consumer<List<TaskListProjection.Row>> submit;
    private String pendingSource, pendingTarget;
    private boolean pendingAfter;
    private int originalIndex;
    private android.view.ViewGroup overlayHost;

    TaskRowDrag(ViewportColumn column) { this.column = column; }

    void bind(List<TaskListProjection.Row> items, Set<String> today, boolean priority, boolean all,
              TodayActionSink todayActions, AllTasksActionSink catalogActions, Consumer<List<TaskListProjection.Row>> submit) {
        if (this.priority != priority || this.all != all) {
            cancel();
            pendingSource = null;
        }
        this.items = items;
        this.submit = submit;
        this.priority = priority;
        this.all = all;
        this.todayActions = todayActions;
        this.catalogActions = catalogActions;
        eligible.clear();
        groups.clear();
        for (int i = 0; i < items.size(); i++) {
            var row = items.get(i);
            if (row.entry() != null && row.entry().task == null) continue;
            String key = row.entry() == null ? "template:" + row.definition().cardKey
                    : row.entry().task.actionTarget.item.key();
            boolean movable = priority ? row.orderingTask() != null : today.contains(key);
            if (!movable) {
                continue;
            }
            eligible.put(key, row);
            String owner = owner(key);
            Group group = groups.get(owner);
            if (group == null) groups.put(owner, new Group(i));
            else group.last = i;
        }
        if (source != null && (!eligible.containsKey(source) || target != null && !allowed(target))) cancel();
        submitOrder();
    }

    /** Reconcile stable keys with each fresh model, including intermediate reads during the write. */
    private void submitOrder() {
        var moving = eligible.get(pendingSource);
        var anchor = eligible.get(pendingTarget);
        if (pendingSource != null && moving != null && anchor != null
                && (!priority || moving.orderingTask().priority == anchor.orderingTask().priority)) {
            Group from = groups.get(owner(pendingSource)), to = groups.get(owner(pendingTarget));
            int insertion = pendingAfter ? to.last + 1 : to.first;
            if (from.first == originalIndex && (insertion < from.first || insertion > from.last + 1)) {
                var ordered = new ArrayList<>(items);
                var block = items.subList(from.first, from.last + 1);
                ordered.subList(from.first, from.last + 1).clear();
                ordered.addAll(insertion < from.first ? insertion : insertion - block.size(), block);
                submit.accept(ordered);
                return;
            }
        }
        if (pendingSource != null) trace("settled", pendingSource);
        pendingSource = pendingTarget = null;
        submit.accept(items);
    }

    void rejectPendingDrop() {
        if (pendingSource == null) return;
        pendingSource = pendingTarget = null;
        column.animateNextPlacement();
        submit.accept(items);
    }

    private void refreshLift() { if (source != null) update(); }

    boolean hasLift() { return source != null; }
    boolean hasPendingDrop() { return pendingSource != null; }

    private static void trace(String event, String key) {
        if (de.thonktank.autosecretary.PresentationTrace.enabled())
            de.thonktank.autosecretary.PresentationTrace.emit("task-drag", event, key);
    }

    private String owner(String key) {
        return priority ? eligible.get(key).orderingTask().id.value : key;
    }

    private boolean allowed(String key) {
        var row = eligible.get(key);
        return row != null && (!priority || row.orderingTask().priority == eligible.get(source).orderingTask().priority);
    }

    boolean begin(View row, String key, Runnable stationary) {
        if (pendingSource != null) return true;
        if (!pointerDown || !eligible.containsKey(key) || column.scrollHost() == null || !row.isShown()) {
            trace("unavailable", key);
            return false;
        }
        Rect visible = new Rect();
        if (!row.getLocalVisibleRect(visible) || visible.isEmpty()) return false;
        restoreRows();
        trace("lift", key);
        source = key;
        this.stationary = stationary;
        moved = false;
        consuming = true;
        scroll = column.scrollHost();
        column.requestDisallowInterceptTouchEvent(true);
        Bitmap bitmap = Bitmap.createBitmap(visible.width(), visible.height(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.translate(-visible.left, -visible.top);
        row.draw(canvas);
        lift = new ImageView(row.getContext());
        lift.setImageBitmap(bitmap);
        lift.setScaleType(ImageView.ScaleType.FIT_XY);
        lift.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        lift.setElevation(dp(8));
        overlayHost = (android.view.ViewGroup) scroll.getRootView();
        row.getLocationOnScreen(point);
        int x = point[0] + visible.left;
        int y = point[1] + visible.top;
        overlayHost.getLocationOnScreen(point);
        x -= point[0];
        liftTop = y - point[1];
        cropTop = visible.top;
        lift.layout(x, liftTop, x + bitmap.getWidth(), liftTop + bitmap.getHeight());
        overlayHost.getOverlay().add(lift);
        edge = new EdgeAutoScroller(new EdgeAutoScroller.AndroidScrollHost(scroll),
                SystemClock::uptimeMillis, dp(48), dp(520));
        fingerY = downY;
        update();
        column.getViewTreeObserver().addOnScrollChangedListener(scrolled);
        column.getViewTreeObserver().addOnGlobalLayoutListener(laidOut);
        return true;
    }

    private int dp(int value) {
        return Math.round(value * column.getResources().getDisplayMetrics().density);
    }

    boolean touch(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                cancel();
                pointerDown = true;
                consuming = false;
                downY = event.getRawY();
                return false;
            case MotionEvent.ACTION_MOVE:
                if (source != null) {
                    fingerY = event.getRawY();
                    moved |= Math.abs(fingerY - downY) > ViewConfiguration.get(column.getContext()).getScaledTouchSlop();
                    update();
                }
                break;
            case MotionEvent.ACTION_UP:
                pointerDown = false;
                if (source != null) {
                    fingerY = event.getRawY();
                    update();
                    release();
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                pointerDown = false;
                cancel();
                break;
            default:
                break;
        }
        return consuming;
    }

    private void update() {
        scroll.getLocationOnScreen(point);
        float viewportY = fingerY - point[1];
        lift.setTranslationY(fingerY - downY);
        if (moved) edge.update(viewportY, scroll.getHeight());
        column.getLocationOnScreen(point);
        int local = Math.round(fingerY - point[1]);
        int index = column.hit(local);
        target = null;
        Group from = groups.get(owner(source));
        Group to = from;
        if (moved && index >= 0 && viewportY >= 0 && viewportY < scroll.getHeight()) {
            String key = column.key(index);
            if (allowed(key) && !owner(key).equals(owner(source))) {
                to = groups.get(owner(key));
                target = key;
                after = local >= (column.boundary(to.first) + column.boundary(to.last + 1)) / 2;
            }
        }
        int insertion = target == null ? from.first : after ? to.last + 1 : to.first;
        int height = column.boundary(from.last + 1) - column.boundary(from.first);
        for (var entry : column.mountedRows().entrySet()) {
            View view = entry.getValue();
            int idx = column.index(entry.getKey());
            boolean lifting = idx >= from.first && idx <= from.last;
            view.setAlpha(lifting ? 0f : 1f);
            int shift = idx >= insertion && idx < from.first ? height
                    : idx > from.last && idx < insertion ? -height : 0;
            Integer previous = shifts.get(view);
            if (previous == null || previous != shift) {
                shifts.put(view, shift);
                if (view.getTranslationY() != shift || previous != null)
                    view.animate().translationY(shift).setDuration(125).start();
            }
        }
        shifts.keySet().removeIf(view -> view.getParent() != column);
    }

    private void release() {
        Runnable hold = moved ? null : stationary;
        String anchor = target, key = source;
        boolean insertAfter = after;
        var moving = eligible.get(key);
        var destination = eligible.get(anchor);
        Group from = groups.get(owner(key));
        boolean drop = destination != null;
        if (drop) {
            Group to = groups.get(owner(anchor));
            int insertion = insertAfter ? to.last + 1 : to.first;
            drop = insertion != from.first && insertion != from.last + 1
                    || !priority && moving.entry().task.slot != destination.entry().task.slot;
        }
        trace(drop ? "drop" : "return", key);
        stopTracking();
        if (drop) {
            column.animateDroppedRow(key, liftYInColumn());
            removeLift();
            shifts.clear();
            pendingSource = key;
            pendingTarget = anchor;
            pendingAfter = insertAfter;
            originalIndex = from.first;
            source = target = null;
            submitOrder();
            if (priority) catalogActions.emit(new AllTasksAction.ReorderPriority(
                    moving.orderingTask().id, destination.orderingTask().id, insertAfter));
            else todayActions.emit(TodayAction.reorderTask(moving.entry().task.actionTarget,
                    destination.entry().task.actionTarget.item, insertAfter));
        } else restoreRows();
        source = target = null;
        if (hold != null) hold.run();
    }

    private float liftYInColumn() {
        overlayHost.getLocationOnScreen(point);
        float y = liftTop + point[1] + fingerY - downY - cropTop;
        column.getLocationOnScreen(point);
        return y - point[1];
    }

    private void removeLift() {
        if (lift == null) return;
        View row = column.row(source);
        if (row != null) {
            row.setTranslationY(liftYInColumn() - row.getTop());
        }
        for (View view : column.mountedRows().values()) view.setAlpha(1f);
        overlayHost.getOverlay().remove(lift);
        overlayHost = null;
        lift = null;
    }

    private void stopTracking() {
        if (source == null) return;
        edge.stop();
        column.getViewTreeObserver().removeOnScrollChangedListener(scrolled);
        column.getViewTreeObserver().removeOnGlobalLayoutListener(laidOut);
        column.requestDisallowInterceptTouchEvent(false);
        stationary = null;
    }

    void cancel() {
        if (source != null) trace("cancel", source);
        stopTracking();
        restoreRows();
        source = target = null;
    }

    private void restoreRows() {
        removeLift();
        if (shifts.isEmpty()) return;
        for (View row : column.mountedRows().values()) {
            row.setAlpha(1f);
            row.animate().translationY(0).setDuration(150).start();
        }
        shifts.clear();
    }
}

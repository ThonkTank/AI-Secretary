package de.thonktank.autosecretary.ui.today;

import android.content.Context;
import android.view.View;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Window of variable-height rows inside the dashboard's shared scroll surface. A selected
 * detail stays mounted while offscreen so editing, swipe confirmation and drag keep identity. */
final class ViewportColumn extends LinearLayout {
    interface Rows {
        /** Same immutable list means the keys and their order are unchanged, even with a new binder. */
        List<?> order();
        default int size() { return order().size(); }
        String key(int index);
        View bind(int index, View previous);
    }

    private final int estimatedHeight;
    private final Map<String, Integer> heights = new HashMap<>();
    private final Map<String, View> mounted = new LinkedHashMap<>();
    private final ViewTreeObserver.OnScrollChangedListener scrolled = this::schedule;
    private final Runnable update = () -> refresh(false);
    private final Space gap;
    private int[] offsets = {0};
    private String[] keys = {};
    private Rows rows;
    private Map<String, Float> previousPositions;
    private final Map<String, Integer> indices = new HashMap<>();

    int index(String key) { return indices.getOrDefault(key, -1); }
    int boundary(int index) { return offsets[index]; }
    int hit(int y) { return y < 0 || y >= offsets[keys.length] ? -1 : indexAt(y); }
    String key(int index) { return keys[index]; }
    Map<String, View> mountedRows() { return java.util.Collections.unmodifiableMap(mounted); }
    ScrollView scrollHost() { return scroll; }

    void animateNextPlacement() {
        previousPositions = new HashMap<>();
        mounted.forEach((key, view) -> previousPositions.put(key, view.getY()));
    }

    void animateDroppedRow(String key, float oldY) {
        animateNextPlacement();
        previousPositions.put(key, oldY);
    }

    private ScrollView scroll;
    static final class Anchor {
        final String key;
        final int offset;
        Anchor(String key, int offset) { this.key = key; this.offset = offset; }
    }

    private Anchor layoutAnchor;
    private int anchorScroll;
    private int pinned = -1;
    private int first = -1, end = -1;

    ViewportColumn(Context context) {
        super(context);
        setOrientation(VERTICAL);
        estimatedHeight = Math.round(80 * getResources().getDisplayMetrics().density);
        gap = new Space(context);
    }

    void submit(Rows rows, String selectedKey) {
        rememberAnchor();
        if (this.rows == null || this.rows.order() != rows.order()) indexRows(rows);
        this.rows = rows;
        pinned = index(selectedKey);
        refresh(true);
    }

    private void indexRows(Rows rows) {
        keys = new String[rows.size()];
        offsets = new int[keys.length + 1];
        indices.clear();
        for (int i = 0; i < keys.length; i++) {
            keys[i] = rows.key(i);
            indices.put(keys[i], i);
        }
        for (var entry : mounted.entrySet()) {
            if (!indices.containsKey(entry.getKey()) && SwipeHeader.animateRemoval(entry.getValue())
                    && previousPositions == null) animateNextPlacement();
        }
        heights.keySet().retainAll(indices.keySet());
        measureOffsets();
    }

    View row(String key) { return mounted.get(key); }

    private int windowTop(View view) {
        int[] location = new int[2];
        view.getLocationInWindow(location);
        return location[1] - Math.round(view.getTranslationY());
    }

    Anchor anchor() {
        if (scroll == null || scroll.getScrollY() == 0 || !isShown()) return null;
        int viewportTop = windowTop(scroll);
        for (var entry : mounted.entrySet()) {
            View view = entry.getValue();
            int offset = windowTop(view) - viewportTop;
            if (view.isLaidOut() && offset < scroll.getHeight() && offset + view.getHeight() > 0)
                return new Anchor(entry.getKey(), offset);
        }
        return null;
    }

    private void rememberAnchor() {
        if (layoutAnchor != null) return;
        layoutAnchor = anchor();
        if (layoutAnchor != null) anchorScroll = scroll.getScrollY();
    }

    boolean restore(Anchor anchor) {
        if (anchor == null || scroll == null) return false;
        int index = index(anchor.key);
        if (index < 0) return false;
        int offset = windowTop(this) - windowTop(scroll) + offsets[index] - anchor.offset;
        scroll.scrollBy(0, offset);
        layoutAnchor = anchor;
        anchorScroll = scroll.getScrollY();
        refresh(false);
        requestLayout();
        return true;
    }

    private void measureOffsets() {
        for (int i = 0; i < keys.length; i++)
            offsets[i + 1] = offsets[i] + heights.getOrDefault(keys[i], estimatedHeight);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        for (ViewParent p = getParent(); p != null; p = p.getParent()) {
            if (p instanceof ScrollView parent) { scroll = parent; break; }
        }
        getViewTreeObserver().addOnScrollChangedListener(scrolled);
        schedule();
    }

    @Override protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnScrollChangedListener(scrolled);
        removeCallbacks(update);
        scroll = null;
        super.onDetachedFromWindow();
    }

    private void schedule() {
        removeCallbacks(update);
        postOnAnimation(update);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        rememberAnchor();
        super.onLayout(changed, l, t, r, b);
        if (layoutAnchor != null && scroll != null) {
            View anchorView = mounted.get(layoutAnchor.key);
            if (anchorView != null) {
                int correction = windowTop(anchorView) - windowTop(scroll) - layoutAnchor.offset
                        + scroll.getScrollY() - anchorScroll;
                if (correction != 0) scroll.scrollBy(0, correction);
            }
        }
        layoutAnchor = null;
        if (previousPositions != null) {
            previousPositions.forEach((key, y) -> {
                View row = mounted.get(key);
                if (row != null) {
                    row.animate().cancel();
                    row.setTranslationY(y - row.getTop());
                    row.animate().translationY(0).setDuration(160).start();
                }
            });
            previousPositions = null;
        }
        boolean resized = false;
        for (var entry : mounted.entrySet()) {
            View child = entry.getValue();
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int height = child.getHeight() + lp.topMargin + lp.bottomMargin;
            if (height > 0 && heights.getOrDefault(entry.getKey(), estimatedHeight) != height) {
                heights.put(entry.getKey(), height);
                resized = true;
            }
        }
        if (resized) measureOffsets();
        if (resized || changed) schedule();
    }

    private int indexAt(int y) {
        int i = Arrays.binarySearch(offsets, Math.max(0, y));
        return i < 0 ? -i - 2 : i;
    }

    private void refresh(boolean rebind) {
        if (rows == null) return;
        int viewport = scroll == null || scroll.getHeight() == 0
                ? getResources().getDisplayMetrics().heightPixels : scroll.getHeight();
        int top = 0;
        if (scroll != null && isLaidOut()) {
            int[] point = new int[2];
            scroll.getLocationInWindow(point);
            top = point[1];
            getLocationInWindow(point);
            top -= point[1];
        }
        int start = Math.min(keys.length, indexAt(top - viewport));
        int stop = Math.min(keys.length, indexAt(top + viewport * 2) + 1);
        boolean outsideBefore = pinned >= 0 && pinned < start;
        boolean outsideAfter = pinned >= stop && pinned >= 0;
        int topPad = offsets[outsideBefore ? pinned : start];
        int bottomPad = offsets[keys.length] - offsets[outsideAfter ? pinned + 1 : stop];
        if (first != start || end != stop || getPaddingTop() != topPad || getPaddingBottom() != bottomPad)
            rememberAnchor();
        if (getPaddingTop() != topPad || getPaddingBottom() != bottomPad)
            setPadding(0, topPad, 0, bottomPad);
        int gapHeight = outsideBefore ? offsets[start] - offsets[pinned + 1]
                : outsideAfter ? offsets[pinned] - offsets[stop] : 0;
        if (gap.getLayoutParams() == null || gap.getLayoutParams().height != gapHeight)
            gap.setLayoutParams(new LayoutParams(1, gapHeight));
        if (!rebind && first == start && end == stop) return;
        first = start;
        end = stop;
        List<View> desired = new ArrayList<>();
        Map<String, View> visible = new LinkedHashMap<>();
        if (outsideBefore) {
            addRow(pinned, rebind, visible, desired);
            desired.add(gap);
        }
        for (int i = start; i < stop; i++) addRow(i, rebind, visible, desired);
        if (outsideAfter) {
            desired.add(gap);
            addRow(pinned, rebind, visible, desired);
        }
        for (int i = getChildCount() - 1; i >= 0; i--)
            if (!desired.contains(getChildAt(i))) removeViewAt(i);
        for (int i = 0; i < desired.size(); i++) {
            View child = desired.get(i);
            if (getChildAt(i) == child) continue;
            if (pinned >= 0 && child == visible.get(keys[pinned]) && child.getParent() == this) {
                // Move siblings around the open editor without detaching its focus or gesture.
                while (getChildAt(i) != child) removeViewAt(i);
                continue;
            }
            if (child.getParent() == this) removeView(child);
            addView(child, i);
        }
        mounted.clear();
        mounted.putAll(visible);
    }

    private void addRow(int i, boolean rebind, Map<String, View> visible, List<View> desired) {
        View view = mounted.get(keys[i]);
        if (view == null || rebind) view = rows.bind(i, view);
        visible.put(keys[i], view);
        desired.add(view);
    }
}

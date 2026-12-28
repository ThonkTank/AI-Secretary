package de.thonktank.autosecretary;

import android.view.View;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Explicit registry replacing string View tags and hierarchy searches. */
public final class RewardAnchorRegistry {
    private final Map<RewardAnchorKey, WeakReference<View>> anchors = new LinkedHashMap<>();

    private BiConsumer<View, DayPalette> glint;

    public synchronized void registerHead(View view, BiConsumer<View, DayPalette> feedback) {
        register(RewardAnchorKey.head(), view);
        glint = feedback;
    }

    public synchronized void glint(View destination, DayPalette palette) {
        if (destination != null && glint != null && find(RewardAnchorKey.head()) == destination)
            glint.accept(destination, palette);
    }

    public synchronized void unregister(RewardAnchorKey key, View view) {
        var current = anchors.get(key);
        if (current == null || current.get() != view) return;
        anchors.remove(key);
        if (key.kind == RewardAnchorKey.Kind.HEAD) glint = null;
    }

    public synchronized void register(RewardAnchorKey key, View view) {
        if (key == null || view == null) return;
        if (key.kind == RewardAnchorKey.Kind.HEAD) glint = null;
        anchors.put(key, new WeakReference<>(view));
        prune();
    }

    public synchronized View find(RewardAnchorKey key) {
        WeakReference<View> reference = anchors.get(key);
        View view = reference == null ? null : reference.get();
        if (!visible(view)) return null;
        if (key.kind == RewardAnchorKey.Kind.HEAD) {
            var rect = new android.graphics.Rect();
            if (!view.getLocalVisibleRect(rect) || !rect.contains(view.getWidth() / 2, view.getHeight() / 2))
                return null;
        }
        return view;
    }

    public synchronized View firstVisible(RewardAnchorKey.Kind kind) {
        prune();
        for (Map.Entry<RewardAnchorKey, WeakReference<View>> entry : anchors.entrySet()) {
            View view = entry.getValue().get();
            if (entry.getKey().kind == kind && visible(view)) return view;
        }
        return null;
    }

    public synchronized void clearDynamic() {
        anchors.keySet().removeIf(key -> key.kind != RewardAnchorKey.Kind.HEAD);
    }

    private static boolean visible(View view) {
        return view != null && view.isShown() && view.getGlobalVisibleRect(new android.graphics.Rect());
    }

    private void prune() {
        Iterator<WeakReference<View>> values = anchors.values().iterator();
        while (values.hasNext()) if (values.next().get() == null) values.remove();
    }
}

package de.thonktank.autosecretary;

import android.view.View;

import java.lang.ref.WeakReference;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Explicit registry replacing string View tags and hierarchy searches. */
public final class RewardAnchorRegistry {
    private final Map<RewardAnchorKey, WeakReference<View>> anchors = new LinkedHashMap<>();

    public synchronized void register(RewardAnchorKey key, View view) {
        if (key != null && view != null) anchors.put(key, new WeakReference<>(view));
        prune();
    }

    public synchronized View find(RewardAnchorKey key) {
        WeakReference<View> reference = anchors.get(key);
        View view = reference == null ? null : reference.get();
        return visible(view) ? view : null;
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

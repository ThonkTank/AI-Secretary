package de.thonktank.autosecretary.presentation;

import androidx.annotation.Nullable;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;

/** Immutable ordered host work. Only a queue change creates a new snapshot. */
public final class PendingRequests<R extends HostRequest<R>> extends AbstractList<R> implements RandomAccess {
    private final ArrayList<R> items;

    private PendingRequests(ArrayList<R> owned) { items = owned; }

    public static <R extends HostRequest<R>> PendingRequests<R> copyOf(List<R> values) {
        return values instanceof PendingRequests<R> queue ? queue : new PendingRequests<>(new ArrayList<>(values));
    }

    @Override public int size() { return items.size(); }
    @Override public R get(int index) { return items.get(index); }

    @Nullable public R first() { return isEmpty() ? null : get(0); }

    @Nullable public R find(String id) {
        for (R item : items) if (item.id.equals(id)) return item;
        return null;
    }

    public PendingRequests<R> enqueue(R request) {
        for (R item : items) if (item.sameWorkAs(request)) return this;
        var next = new ArrayList<>(items);
        next.add(request);
        return new PendingRequests<>(next);
    }

    public PendingRequests<R> acknowledge(String id) {
        if (find(id) == null) return this;
        var next = new ArrayList<>(items);
        next.removeIf(item -> item.id.equals(id));
        return new PendingRequests<>(next);
    }

    /** A confirmation takes its menu's place, ahead of any later requests. */
    public PendingRequests<R> replace(String id, R replacement) {
        if (find(id) == null) return this;
        var next = new ArrayList<>(items);
        next.replaceAll(item -> item.id.equals(id) ? replacement : item);
        return new PendingRequests<>(next);
    }
}

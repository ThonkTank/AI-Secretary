package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TodayQueue.Position;
import de.thonktank.autosecretary.domain.today.TodayQueue.Selection;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A move uses visible anchors but assigns ranks in the full queue, including hidden and held rows. */
public final class TodayMove {
    private static final TodayMove REJECTED = new TodayMove(false, List.of(), null);
    private static final TodayMove ALREADY_FIRST = new TodayMove(true, List.of(), null);

    public final boolean accepted;
    public final List<TodayPlacement> writes;
    public final TaskResumption resumption;

    private TodayMove(boolean accepted, List<TodayPlacement> writes, TaskResumption resumption) {
        this.accepted = accepted;
        this.writes = Collections.unmodifiableList(writes);
        this.resumption = resumption;
    }

    public static TodayMove drop(Selection queue, String sourceKey, String targetKey, boolean after) {
        var visible = queue.visible();
        int from = indexOf(visible, sourceKey);
        int target = indexOf(visible, targetKey);
        if (from < 0 || target < 0 || from == target) return REJECTED;
        Position moving = visible.get(from);
        Position anchor = visible.get(target);
        int to = target + (after ? 1 : 0) - (from < target ? 1 : 0);
        if (from == to && moving.slot == anchor.slot) return REJECTED;
        return relative(queue, moving, anchor, after, anchor.slot);
    }

    public static TodayMove first(Selection queue, String key) {
        int from = indexOf(queue.visible(), key);
        if (from < 0) return REJECTED;
        if (from == 0) return ALREADY_FIRST;
        Position first = queue.visible().get(0);
        return relative(queue, queue.visible().get(from), first, false, first.slot);
    }

    public static TodayMove later(Selection queue, String key) {
        int from = indexOf(queue.visible(), key);
        if (from < 0) return REJECTED;
        Position moving = queue.visible().get(from);
        TaskSlot slot = moving.slot;
        if (TodayQueue.sectionEnd(queue.visible(), slot) == from + 1) {
            if (slot == TaskSlot.LATER) return tomorrow(queue, moving);
            slot = TaskSlot.values()[slot.ordinal() + 1];
        }
        var remaining = new ArrayList<>(queue.visible());
        remaining.remove(from);
        int end = TodayQueue.sectionEnd(remaining, slot);
        if (end < remaining.size()) return relative(queue, moving, remaining.get(end), false, slot);
        if (end > 0) return relative(queue, moving, remaining.get(end - 1), true, slot);
        // No visible neighbour. Keep hidden rows in their own sections.
        var rows = new ArrayList<>(queue.canonical());
        rows.remove(moving);
        rows.add(TodayQueue.sectionEnd(rows, slot), new Position(moving, slot));
        return new TodayMove(true, changes(queue, rows), null);
    }

    private static int indexOf(List<Position> rows, String key) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).key().equals(key)) return i;
        return -1;
    }

    private static TodayMove relative(Selection queue, Position moving, Position anchor, boolean after, TaskSlot slot) {
        var rows = new ArrayList<>(queue.canonical());
        rows.remove(moving);
        rows.add(rows.indexOf(anchor) + (after ? 1 : 0), new Position(moving, slot));
        return new TodayMove(true, changes(queue, rows), null);
    }

    private static TodayMove tomorrow(Selection queue, Position moving) {
        var rows = new ArrayList<>(queue.canonical());
        rows.remove(moving);
        var tomorrow = queue.day.plusDays(1);
        var resume = moving.kind == TodayPlacement.Kind.OCCURRENCE
                ? TaskResumption.deferUntil(moving.kind, moving.id, null, tomorrow) : null;
        var writes = changes(queue, rows);
        writes.add(0, new TodayPlacement(moving.kind, moving.id, tomorrow, moving.originalSlot, Integer.MAX_VALUE));
        return new TodayMove(true, writes, resume);
    }

    private static List<TodayPlacement> changes(Selection queue, List<Position> rows) {
        List<TodayPlacement> writes = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Position row = rows.get(i);
            TodayPlacement previous = queue.saved.get(row.key());
            if (previous != null && previous.slot == row.slot && previous.position == i
                    && previous.displayOn.equals(queue.day)) continue;
            writes.add(new TodayPlacement(row.kind, row.id, queue.day, row.slot, i));
        }
        return writes;
    }
}

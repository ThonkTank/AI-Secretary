package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult.Status;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Only the execution's positions and canonical completion flags participate in a move. */
public final class TodayStepOrder {
    public static final class Entry {
        public final String id;
        public final int position;
        public final boolean done;

        public Entry(String id, int position, boolean done) {
            this.id = id;
            this.position = position;
            this.done = done;
        }
    }

    private final String occurrenceId;
    private final List<Entry> slots;
    private final List<Entry> open;

    public TodayStepOrder(String occurrenceId, List<Entry> slots) {
        this.occurrenceId = occurrenceId;
        this.slots = new ArrayList<>(slots);
        open = new ArrayList<>();
        for (Entry entry : slots) if (!entry.done) open.add(entry);
    }

    /** Includes completed slots, even though they cannot be move targets. */
    public boolean containsStep(String id) { return indexOf(slots, id) >= 0; }

    public List<String> openStepIds() { return ids(open); }

    public TodayStepMoveResult moveToFront(Occurrence occurrence, String movingId) {
        return move(occurrence, movingId, open.isEmpty() ? null : open.get(0).id, occurrenceId);
    }

    /** A null target means append. A missing target must not become an append. */
    public TodayStepMoveResult move(Occurrence occurrence, String movingId, String beforeId,
                                    String targetOccurrenceId) {
        int source = indexOf(open, movingId);
        if (source < 0)
            return unchanged(indexOf(slots, movingId) < 0 ? Status.INVALID_TARGET : Status.STEP_ALREADY_DONE);
        if (occurrence == null || occurrence.state != OccurrenceState.OPEN || !occurrence.id.equals(occurrenceId))
            return unchanged(Status.OCCURRENCE_CLOSED);
        if (beforeId != null && targetOccurrenceId == null) return unchanged(Status.INVALID_TARGET);
        if (beforeId != null && !occurrenceId.equals(targetOccurrenceId))
            return unchanged(Status.TARGET_IN_OTHER_OCCURRENCE);
        int target = beforeId == null ? open.size() : indexOf(open, beforeId);
        if (target < 0) return unchanged(Status.INVALID_TARGET);
        if (target > source) target--;
        if (target == source) return unchanged(Status.NO_CHANGE);

        List<Entry> reordered = new ArrayList<>(open);
        Entry moving = reordered.remove(source);
        reordered.add(target, moving);
        List<String> ordered = new ArrayList<>();
        List<TodayStepPositionUpdate> updates = new ArrayList<>();
        int next = 0;
        for (Entry slot : slots) {
            Entry value = slot.done ? slot : reordered.get(next++);
            int position = ordered.size();
            if (value.position != position) updates.add(new TodayStepPositionUpdate(value.id, position));
            ordered.add(value.id);
        }
        return new TodayStepMoveResult(Status.MOVED, ordered, ids(reordered), updates);
    }

    private TodayStepMoveResult unchanged(Status status) {
        return new TodayStepMoveResult(status, ids(slots), openStepIds(), Collections.emptyList());
    }

    private static int indexOf(List<Entry> values, String id) {
        for (int i = 0; i < values.size(); i++) if (values.get(i).id.equals(id)) return i;
        return -1;
    }

    private static List<String> ids(List<Entry> entries) {
        List<String> result = new ArrayList<>(entries.size());
        for (Entry entry : entries) result.add(entry.id);
        return result;
    }
}

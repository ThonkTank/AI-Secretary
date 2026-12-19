package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;

import java.time.LocalDate;
import java.util.*;

/** Select the owners once, before requesting step data. No step payload is needed to keep a hold. */
final class OccurrenceRollover {
    final DueDatePlanner.Plan calendar;
    final List<Occurrence> pending;
    final Map<TaskSlot, Slot> slots = new EnumMap<>(TaskSlot.class);
    boolean hasOpen;
    boolean endedToday;

    OccurrenceRollover(DueDatePlanner.Plan calendar, LocalDate day, List<Occurrence> history,
                       List<Occurrence> pending, Set<String> held) {
        this.calendar = calendar;
        this.pending = pending;
        boolean collapse = calendar.task.missedOccurrenceMode == MissedOccurrenceMode.COLLAPSE;
        for (Occurrence row : history) {
            boolean ended = row.state == OccurrenceState.ENDED_FOR_TODAY && day.equals(row.completedOn);
            endedToday |= ended;
            if (!collapse) {
                hasOpen |= row.state == OccurrenceState.OPEN;
            } else if (row.kind != OccurrenceKind.FLOW_STEP) {
                slots.computeIfAbsent(row.slot, ignored -> new Slot()).include(row, ended);
            }
        }
        for (Slot slot : slots.values()) {
            slot.resolve(day, held);
            hasOpen |= slot.retained != null;
        }
    }

    void requestSteps(List<String> carry, List<String> append) {
        for (Occurrence row : pending) carry.add(row.id);
        for (Slot slot : slots.values()) {
            if (slot.endedToday) continue;
            if (slot.expired != null) carry.add(slot.expired.id);
            if (slot.fallback != null) carry.add(slot.fallback.id);
            if (slot.appendable && calendar.hasDue(slot.retained.slot)) append.add(slot.retained.id);
        }
    }

    static final class Slot {
        Occurrence latest;
        Occurrence retained;
        Occurrence expired;
        private Occurrence fallback;
        boolean endedToday;
        boolean appendable;

        private void include(Occurrence row, boolean ended) {
            endedToday |= ended;
            boolean open = row.state == OccurrenceState.OPEN;
            if (open && (retained == null || row.scheduledOn.isAfter(retained.scheduledOn)))
                retained = row;
            // Keep storage order on ties, except that an open owner wins the day.
            if (latest == null || row.scheduledOn.isAfter(latest.scheduledOn)
                    || (open && latest.state != OccurrenceState.OPEN && row.scheduledOn.equals(latest.scheduledOn)))
                latest = row;
        }

        private void resolve(LocalDate day, Set<String> held) {
            if (retained != null) {
                if (!retained.scheduledOn.isBefore(day)) return;
                if (held.contains(retained.id)) {
                    appendable = !endedToday;
                    return;
                }
                expired = retained;
                retained = null;
            }
            if (latest != expired && latest.scheduledOn.isBefore(day)
                    && (latest.state != OccurrenceState.ENDED_FOR_TODAY || latest.completedOn.isBefore(day)))
                fallback = latest;
        }

        Occurrence source(Map<String, List<OccurrenceStep>> remaining) {
            if (expired != null && remaining.containsKey(expired.id)) return expired;
            if (fallback == null) return null;
            var steps = remaining.get(fallback.id);
            // Empty tasks carry only from an open or explicitly ended execution.
            return steps != null && (!steps.isEmpty() || fallback.state == OccurrenceState.ENDED_FOR_TODAY)
                    ? fallback : null;
        }
    }
}

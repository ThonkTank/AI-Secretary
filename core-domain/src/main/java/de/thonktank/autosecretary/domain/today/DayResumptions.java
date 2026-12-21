package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.TodayPlacement;

import java.time.LocalDate;
import java.util.*;

/** Active holds for one read or command. Returned markers still protect planning, but no longer hide work. */
public final class DayResumptions {
    public final LocalDate day;
    private final Map<String, Holds> byOwner = new HashMap<>();

    public DayResumptions(LocalDate day, List<TaskResumption> markers) {
        this.day = day;
        for (var marker : markers) {
            if (!marker.isHeldOn(day)) continue;
            byOwner.computeIfAbsent(marker.ownerKey(), key -> new Holds()).add(marker);
        }
    }

    public Holds forOwner(String key) {
        return byOwner.getOrDefault(key, Holds.NONE);
    }

    /** Only candidates whose step visibility can affect the queue need an open-step query. */
    public boolean needsOpenSteps(String occurrenceId, Set<String> hidden) {
        if (byOwner.isEmpty()) return false;
        String key = TodayPlacement.key(TodayPlacement.Kind.OCCURRENCE, occurrenceId);
        var holds = forOwner(key);
        return holds.hasHeldSteps() && !holds.wholeExecution() && !hidden.contains(key);
    }

    public static final class Holds {
        public static final Holds NONE = new Holds();
        private boolean whole;
        private final Set<String> deferred = new HashSet<>();
        private final Set<String> skipped = new HashSet<>();

        private Holds() {}

        private void add(TaskResumption marker) {
            if (marker.isWholeExecution()) whole = true;
            else if (marker.isSkippedStep()) skipped.add(marker.stepId());
            else deferred.add(marker.stepId());
        }

        public boolean hasHeldSteps() { return hasDeferredSteps() || !skipped.isEmpty(); }
        public boolean wholeExecution() { return whole; }
        public boolean hasDeferredSteps() { return !deferred.isEmpty(); }
        public boolean deferred(String id) { return deferred.contains(id); }
        public boolean skipped(String id) { return skipped.contains(id); }
        public boolean held(String id) { return deferred(id) || skipped(id); }
    }
}

package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable settlement inputs for one effective occurrence, independent of history length. */
public final class RewardLedger {
    public static final RewardLedger EMPTY = new RewardLedger(new HarvestBalance(0, 0, null),
            Collections.emptyMap(), Collections.emptyMap());
    public final HarvestBalance balance;
    private final Map<String, StepBalance> steps;
    private final Map<String, LocalDate> activeDays;

    public RewardLedger(HarvestBalance balance, Map<String, StepBalance> steps,
                        Map<String, LocalDate> activeDays) {
        this.balance = balance;
        this.steps = new HashMap<>(steps);
        this.activeDays = new HashMap<>(activeDays);
    }

    public StepBalance stepBalance(String stepId) {
        return steps.getOrDefault(stepId, StepBalance.EMPTY);
    }

    public boolean hasActiveStep(String stepId) { return activeDays.containsKey(stepId); }

    /** Latest surviving original per step, including the group of historical rows without a step. */
    public boolean hasActiveStepBookingOn(LocalDate day) { return activeDays.containsValue(day); }

    /** The signed inputs for one quantity correction, independent of any sibling's earnings. */
    public static final class StepBalance {
        public static final StepBalance EMPTY = new StepBalance(0, 0, null);
        public final int xp;
        public final int combo;
        public final Integer plannedXp;

        public StepBalance(int xp, int combo, Integer plannedXp) {
            this.xp = xp;
            this.combo = combo;
            this.plannedXp = plannedXp == null ? null : Math.max(0, plannedXp);
        }
    }

    /** Step postings change only the vessel. No ordered undo or plan index is reconstructed here. */
    public HarvestBalance afterSteps(String occurrenceId, List<RewardBooking> postings) {
        if (postings.isEmpty()) return balance;
        long vessel = balance.vessel;
        for (RewardBooking row : postings) {
            if (!occurrenceId.equals(row.effectiveOccurrenceId) || row.target != RewardBooking.Target.VESSEL
                    || (row.kind != RewardBooking.Kind.STEP_EARNED && row.kind != RewardBooking.Kind.STEP_ADJUSTMENT))
                throw new IllegalArgumentException("Expected this execution's new step postings");
            vessel += row.xpDelta;
        }
        return new HarvestBalance(vessel, balance.collected, balance.activeCompletionId);
    }

    public static final class HarvestBalance {
        private final long vessel;
        private final long collected;
        public final String activeCompletionId;

        public HarvestBalance(long vessel, long collected, String activeCompletionId) {
            this.activeCompletionId = activeCompletionId;
            this.vessel = vessel;
            this.collected = collected;
        }

        public int netVesselXp() { return bounded(vessel); }

        /** Never post a truncated award. Deduct all prior partial bases before checking the range. */
        public int harvestBasisXp() { return Math.toIntExact(remaining()); }

        public long remaining() { return Math.max(0L, vessel - collected); }
    }

    private static int bounded(long value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    /** Immutable card values. Preserve wide sums until the partial harvest has been deducted. */
    public static final class Display {
        public static final Display EMPTY = new Display(0, 0, 0, Collections.emptyMap(), Collections.emptyMap());
        final int awardedXp, collectedStepXp, remainingVesselXp;
        private final Map<String, Integer> earned;
        private final Map<String, Integer> plans;

        public Display(long vessel, long head, long collected,
                       Map<String, Integer> earned, Map<String, Integer> plans) {
            awardedXp = Math.max(0, bounded(head));
            collectedStepXp = bounded(collected);
            remainingVesselXp = bounded(new HarvestBalance(vessel, collected, null).remaining());
            this.earned = new HashMap<>(earned);
            this.plans = new HashMap<>(plans);
        }

        public int earnedXp(String stepId) { return Math.max(0, earned.getOrDefault(stepId, 0)); }
        public int plannedXp(String stepId, int fallback) {
            return Math.max(0, plans.getOrDefault(stepId, fallback));
        }
    }

    /** A zero balance does not prove that every original has been reversed. */
    public static final class StepPreview {
        public static final StepPreview EMPTY = new StepPreview(StepBalance.EMPTY, false);
        public final StepBalance balance;
        public final boolean hasActiveOriginal;

        public StepPreview(StepBalance balance, boolean hasActiveOriginal) {
            this.balance = balance;
            this.hasActiveOriginal = hasActiveOriginal;
        }
    }
}

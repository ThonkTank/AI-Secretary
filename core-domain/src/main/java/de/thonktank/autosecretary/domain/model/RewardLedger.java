package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure evaluation of the ordered ledger rows of one effective occurrence.
 * Raw balances are signed; only the remaining harvest basis is bounded at zero.
 * No reordering, reconstruction of missing originals or change to persisted evidence.
 */
public final class RewardLedger {
    private final Map<String, RewardBooking> activeSteps = new HashMap<>();
    private final RewardBooking activeCompletion;
    private final Map<String, Integer> vesselXpByStep = new HashMap<>();
    private final Map<String, Integer> vesselComboByStep = new HashMap<>();
    private final Map<String, Integer> vesselPlanByStep = new HashMap<>();
    private final Map<String, Integer> displayPlanByStep = new HashMap<>();
    private final HarvestBalance balance;
    private final long netHeadXp;

    public RewardLedger(List<RewardBooking> bookings) {
        // Rows are ordered by day and ID. A reversal may precede its original.
        Set<String> reversed = new HashSet<>();
        for (RewardBooking booking : bookings)
            if (booking.reversesBookingId != null) reversed.add(booking.reversesBookingId);
        RewardBooking completion = null;
        long vessel = 0, head = 0, collected = 0;
        for (RewardBooking booking : bookings) {
            if (booking.reversesBookingId == null && !reversed.contains(booking.id)) {
                if (booking.target == RewardBooking.Target.VESSEL)
                    activeSteps.put(booking.occurrenceStepId, booking);
                else if (booking.occurrenceStepId == null
                        && booking.kind != RewardBooking.Kind.PARTIAL_HARVEST
                        && booking.kind != RewardBooking.Kind.COMBO_DECAY)
                    completion = booking;
            }
            if (booking.kind == RewardBooking.Kind.PARTIAL_HARVEST && booking.plannedXp != null)
                collected += booking.plannedXp;
            if (booking.target == RewardBooking.Target.VESSEL) vessel += booking.xpDelta;
            else head += booking.xpDelta;
            String step = booking.occurrenceStepId;
            if (step == null) continue;
            if (booking.plannedXp != null) displayPlanByStep.put(step, booking.plannedXp);
            if (booking.target != RewardBooking.Target.VESSEL) continue;
            vesselXpByStep.merge(step, booking.xpDelta, Integer::sum);
            vesselComboByStep.merge(step, booking.comboPointDelta, Integer::sum);
            if (booking.plannedXp != null) vesselPlanByStep.put(step, booking.plannedXp);
        }
        activeCompletion = completion;
        balance = new HarvestBalance(vessel, collected);
        netHeadXp = head;
    }

    /** The signed inputs for one quantity correction, independent of any sibling's earnings. */
    public static final class StepBalance {
        public final int xp;
        public final int combo;
        public final Integer plannedXp;

        public StepBalance(int xp, int combo, Integer plannedXp) {
            this.xp = xp;
            this.combo = combo;
            this.plannedXp = plannedXp == null ? null : Math.max(0, plannedXp);
        }
    }

    public StepBalance stepBalance(String stepId) {
        return new StepBalance(stepVesselXp(stepId), stepVesselCombo(stepId), stepVesselPlan(stepId));
    }

    public int netVesselXp() { return balance.netVesselXp(); }
    public int netHeadXp() { return bounded(netHeadXp); }
    public int collectedStepXp() { return bounded(balance.collected); }
    public int remainingVesselXp() { return bounded(balance.remaining()); }
    public int harvestBasisXp() { return balance.harvestBasisXp(); }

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
        return new HarvestBalance(vessel, balance.collected);
    }

    public static final class HarvestBalance {
        private final long vessel;
        private final long collected;

        private HarvestBalance(long vessel, long collected) {
            this.vessel = vessel;
            this.collected = collected;
        }

        public int netVesselXp() { return bounded(vessel); }

        /** Never post a truncated award. Deduct all prior partial bases before checking the range. */
        public int harvestBasisXp() { return Math.toIntExact(remaining()); }

        private long remaining() { return Math.max(0L, vessel - collected); }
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
            remainingVesselXp = bounded(new HarvestBalance(vessel, collected).remaining());
            this.earned = new HashMap<>(earned);
            this.plans = new HashMap<>(plans);
        }

        public int earnedXp(String stepId) { return Math.max(0, earned.getOrDefault(stepId, 0)); }
        public int plannedXp(String stepId, int fallback) {
            return Math.max(0, plans.getOrDefault(stepId, fallback));
        }
    }

    public Display display() {
        return new Display(balance.vessel, netHeadXp, balance.collected, vesselXpByStep, displayPlanByStep);
    }

    /** A zero balance does not prove that every original has been reversed. */
    public static final class StepPreview {
        public static final StepPreview EMPTY = new StepPreview(new StepBalance(0, 0, null), false);
        public final StepBalance balance;
        public final boolean hasActiveOriginal;

        public StepPreview(StepBalance balance, boolean hasActiveOriginal) {
            this.balance = balance;
            this.hasActiveOriginal = hasActiveOriginal;
        }
    }

    public int stepVesselXp(String stepId) { return vesselXpByStep.getOrDefault(stepId, 0); }
    public int stepVesselCombo(String stepId) { return vesselComboByStep.getOrDefault(stepId, 0); }
    public Integer stepVesselPlan(String stepId) { return vesselPlanByStep.get(stepId); }

    /** Completion undo deliberately excludes partial harvest and combo decay. */
    public RewardBooking activeCompletionOriginal() {
        return activeCompletion;
    }

    public boolean hasActiveStepBookingOn(LocalDate day) {
        for (RewardBooking booking : activeSteps.values())
            if (booking.bookedOn.equals(day)) return true;
        return false;
    }

    public RewardBooking activeStepOriginal(String stepId) {
        return activeSteps.get(stepId);
    }
}

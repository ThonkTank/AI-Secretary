package de.thonktank.autosecretary.testing;

import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardLedger.Display;
import de.thonktank.autosecretary.domain.model.RewardLedger.HarvestBalance;
import de.thonktank.autosecretary.domain.model.RewardLedger.StepBalance;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Pure evaluation of the ordered ledger rows of one effective occurrence.
 * Raw balances are signed; only the remaining harvest basis is bounded at zero.
 * No reordering, reconstruction of missing originals or change to persisted evidence.
 */
public final class ReferenceLedger {
    private final Map<String, RewardBooking> activeSteps = new HashMap<>();
    private final RewardBooking activeCompletion;
    private final Map<String, Integer> vesselXpByStep = new HashMap<>();
    private final Map<String, Integer> vesselComboByStep = new HashMap<>();
    private final Map<String, Integer> vesselPlanByStep = new HashMap<>();
    private final Map<String, Integer> displayPlanByStep = new HashMap<>();
    private final long vessel, collected;
    private final long netHeadXp;

    public ReferenceLedger(List<RewardBooking> bookings) {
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
        this.vessel = vessel;
        this.collected = collected;
        netHeadXp = head;
    }

    public RewardLedger completion() {
        Map<String, StepBalance> steps = new HashMap<>();
        for (String id : vesselXpByStep.keySet()) steps.put(id, stepBalance(id));
        Map<String, LocalDate> days = new HashMap<>();
        activeSteps.forEach((id, row) -> days.put(id, row.bookedOn));
        return new RewardLedger(new HarvestBalance(vessel, collected,
                activeCompletion == null ? null : activeCompletion.id), steps, days);
    }

    public StepBalance stepBalance(String stepId) {
        return new StepBalance(stepVesselXp(stepId), stepVesselCombo(stepId), stepVesselPlan(stepId));
    }

    public int netVesselXp() { return bounded(vessel); }
    public int netHeadXp() { return bounded(netHeadXp); }
    public int collectedStepXp() { return bounded(collected); }
    public int remainingVesselXp() { return bounded(Math.max(0L, vessel - collected)); }

    private static int bounded(long value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    public Display display() {
        return new Display(vessel, netHeadXp, collected, vesselXpByStep, displayPlanByStep);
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

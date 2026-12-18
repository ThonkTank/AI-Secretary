package de.thonktank.autosecretary;

import static org.junit.Assert.*;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import org.junit.Test;
import java.time.LocalDate;
import java.util.List;

public final class RewardLedgerTest {
    private static final LocalDate DAY = LocalDate.of(2026, 8, 21);

    @Test public void wideVesselIsReducedByPartialHarvestBeforeNarrowing() {
        var large = row("step", "a", RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL,
                Integer.MAX_VALUE, 2, null, null);
        var extra = row("extra", "b", RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL,
                10, 2, null, null);
        var partial = row("partial", null, RewardBooking.Kind.PARTIAL_HARVEST,
                RewardBooking.Target.HEAD, 20, 2, null, 20);
        var uncollected = new RewardLedger(List.of(large, extra));
        assertEquals(Integer.MAX_VALUE, uncollected.remainingVesselXp());
        assertThrows(ArithmeticException.class, uncollected::harvestBasisXp);
        assertEquals(Integer.MAX_VALUE - 10,
                new RewardLedger(List.of(large, extra, partial)).harvestBasisXp());
    }

    @Test public void signedBalancesAndPartialBasisRemainDistinct() {
        var ledger = new RewardLedger(List.of(
                row("old", "a", RewardBooking.Kind.REVERSAL, RewardBooking.Target.VESSEL, -2, 0, "missing", null),
                row("earned", "b", RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, 10, 2, null, 10),
                row("partial", null, RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 9, 1, null, 6)));
        assertEquals(8, ledger.netVesselXp());
        assertEquals(9, ledger.netHeadXp());
        assertEquals(6, ledger.collectedStepXp());
        assertEquals(2, ledger.remainingVesselXp());
        assertEquals(-2, ledger.stepVesselXp("a"));
        assertEquals(2, ledger.stepVesselCombo("b"));
        assertNull(ledger.activeCompletionOriginal());
        // Synthetic historical counterbooking without its original; retain its frozen plan.
        var orphan = new RewardLedger(List.of(
                row("old", "a", RewardBooking.Kind.REVERSAL, RewardBooking.Target.VESSEL, -2, 0, "missing", 10)));
        assertEquals(0, orphan.remainingVesselXp());
        assertEquals(Integer.valueOf(10), orphan.stepVesselPlan("a"));
        assertNull(orphan.activeStepOriginal("a"));
    }

    @Test public void frozenPlanSurvivesReversalAndOriginalSelectionKeepsOrder() {
        var original = row("step", "a", RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, 10, 2, null, 10);
        var completion = row("head", null, RewardBooking.Kind.ROUTINE_HARVEST, RewardBooking.Target.HEAD, 20, 2, null, null);
        var reversed = new RewardLedger(List.of(original, original.reverse("undo", "tx-undo", DAY),
                completion, completion.reverse("head-undo", "tx-head-undo", DAY),
                row("decay", null, RewardBooking.Kind.COMBO_DECAY, RewardBooking.Target.HEAD, 0, -1, null, null)));
        assertEquals(0, reversed.stepVesselXp("a"));
        assertEquals(0, reversed.stepVesselCombo("a"));
        assertEquals(Integer.valueOf(10), reversed.stepVesselPlan("a"));
        assertNull(reversed.activeStepOriginal("a"));
        assertFalse(reversed.hasActiveStepBookingOn(DAY));
        assertNull(reversed.activeCompletionOriginal());

        var again = row("again", "a", RewardBooking.Kind.STEP_ADJUSTMENT, RewardBooking.Target.VESSEL, 5, 1, null, 10);
        var current = new RewardLedger(List.of(original, original.reverse("undo", "tx-undo", DAY),
                again, completion,
                row("partial", null, RewardBooking.Kind.PARTIAL_HARVEST, RewardBooking.Target.HEAD, 3, 0, null, 2)));
        assertSame(again, current.activeStepOriginal("a"));
        assertTrue(current.hasActiveStepBookingOn(DAY));
        assertFalse(current.hasActiveStepBookingOn(DAY.plusDays(1)));
        assertSame(completion, current.activeCompletionOriginal());
    }

    @Test public void reversalBeforeOriginalDoesNotHideAnotherActiveBooking() {
        var retained = row("retained", "a", RewardBooking.Kind.STEP_ADJUSTMENT,
                RewardBooking.Target.VESSEL, 3, 0, null, 10);
        var cancelled = row("later", "a", RewardBooking.Kind.STEP_EARNED,
                RewardBooking.Target.VESSEL, 10, 2, null, 10);
        var ledger = new RewardLedger(List.of(cancelled.reverse("early", "undo", DAY), retained, cancelled));

        assertSame(retained, ledger.activeStepOriginal("a"));
        assertEquals(3, ledger.stepVesselXp("a"));
    }

    private static RewardBooking row(String id, String step, RewardBooking.Kind kind,
                                     RewardBooking.Target target, int xp, int combo,
                                     String reverses, Integer plan) {
        return new RewardBooking(id, "tx-" + id, "occurrence", step, "owner",
                kind, target, xp, combo, DAY, reverses, plan);
    }
}

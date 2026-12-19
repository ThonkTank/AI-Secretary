package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Immutable ledger entry for one signed XP/combo change. */
public final class RewardBooking {
    public enum Kind { STEP_EARNED, STEP_ADJUSTMENT, PARTIAL_HARVEST, ROUTINE_HARVEST, SINGLE_COMPLETION, CONDITION_COMPLETION,
        COMBO_DECAY, LEGACY_STEP, LEGACY_COMPLETION, REVERSAL }
    public enum Target { VESSEL, HEAD }

    public final String id;
    public final String transactionId;
    /** Historical location of the booking; not a lifetime owner. */
    public final String originOccurrenceId;
    /** Current owner of the ledger row. */
    public final String effectiveOccurrenceId;
    public final String occurrenceStepId;
    public final String ownerId;
    public final Kind kind;
    public final Target target;
    public final int xpDelta;
    public final int comboPointDelta;
    public final LocalDate bookedOn;
    public final String reversesBookingId;
    public final Integer plannedXp;

    public RewardBooking(String id, String transactionId, String occurrenceId,
                         String occurrenceStepId, String ownerId, Kind kind, Target target,
                         int xpDelta, int comboPointDelta, LocalDate bookedOn,
                         String reversesBookingId) {
        this(id, transactionId, occurrenceId, occurrenceStepId, ownerId, kind, target,
                xpDelta, comboPointDelta, bookedOn, reversesBookingId, null);
    }

    public RewardBooking(String id, String transactionId, String occurrenceId,
                         String occurrenceStepId, String ownerId, Kind kind, Target target,
                         int xpDelta, int comboPointDelta, LocalDate bookedOn,
                         String reversesBookingId, Integer plannedXp) {
        this(id, transactionId, occurrenceId, occurrenceId, occurrenceStepId, ownerId, kind, target,
                xpDelta, comboPointDelta, bookedOn, reversesBookingId, plannedXp);
    }

    public RewardBooking(String id, String transactionId, String originOccurrenceId,
                         String effectiveOccurrenceId, String occurrenceStepId, String ownerId,
                         Kind kind, Target target, int xpDelta, int comboPointDelta, LocalDate bookedOn,
                         String reversesBookingId, Integer plannedXp) {
        if (blank(id) || blank(transactionId) || blank(originOccurrenceId)
                || blank(effectiveOccurrenceId) || blank(ownerId)
                || kind == null || target == null || bookedOn == null)
            throw new IllegalArgumentException("Reward booking identity and classification are required");
        if (xpDelta == 0 && comboPointDelta == 0)
            throw new IllegalArgumentException("Reward booking needs a non-zero delta");
        if (kind == Kind.REVERSAL && blank(reversesBookingId))
            throw new IllegalArgumentException("Reversal needs its original booking");
        if (kind != Kind.REVERSAL && reversesBookingId != null)
            throw new IllegalArgumentException("Only reversals may reference an original booking");
        this.id = id;
        this.transactionId = transactionId;
        this.originOccurrenceId = originOccurrenceId;
        this.effectiveOccurrenceId = effectiveOccurrenceId;
        this.occurrenceStepId = blank(occurrenceStepId) ? null : occurrenceStepId;
        this.ownerId = ownerId;
        this.kind = kind;
        this.target = target;
        this.xpDelta = xpDelta;
        this.comboPointDelta = comboPointDelta;
        this.bookedOn = bookedOn;
        this.reversesBookingId = blank(reversesBookingId) ? null : reversesBookingId;
        this.plannedXp = plannedXp == null ? null : Math.max(0, plannedXp);
    }

    public RewardBooking reverse(String reversalId, String reversalTransactionId, LocalDate date) {
        if (kind == Kind.REVERSAL) throw new IllegalStateException("A reversal cannot be reversed");
        return new RewardBooking(reversalId, reversalTransactionId, effectiveOccurrenceId,
                occurrenceStepId, ownerId, Kind.REVERSAL, target, -xpDelta,
                -comboPointDelta, date, id, plannedXp);
    }

    private static boolean blank(String value) { return value == null || value.trim().isEmpty(); }

    /** Preserve repository order within each execution. */
    public static Map<String, List<RewardBooking>> byEffectiveOccurrence(List<RewardBooking> rows) {
        Map<String, List<RewardBooking>> result = new HashMap<>();
        for (RewardBooking row : rows)
            result.computeIfAbsent(row.effectiveOccurrenceId, ignored -> new ArrayList<>()).add(row);
        return result;
    }
}

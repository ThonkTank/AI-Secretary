package de.thonktank.autosecretary.domain.model;

import java.util.function.IntSupplier;

/** One completion or reversal and its projections, to be persisted in the execution transaction. */
public final class RewardPosting {
    public final RewardBooking booking;
    public final ComboProgress combo;
    /** Vessel bookings leave global XP untouched, including on undo. */
    public final Integer totalXp;

    public RewardPosting(RewardBooking booking, ComboProgress combo, IntSupplier currentXp) {
        if (!booking.ownerId.equals(combo.ownerId) || booking.kind == RewardBooking.Kind.COMBO_DECAY)
            throw new IllegalArgumentException("Expected a completion or reversal for this combo account");
        this.booking = booking;
        this.combo = combo;
        totalXp = booking.target == RewardBooking.Target.HEAD
                ? Math.max(0, Math.addExact(currentXp.getAsInt(), booking.xpDelta)) : null;
    }
}

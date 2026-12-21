package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

/** One command's ordered ledger entries and final account projections, including new zero accounts. */
public final class RewardSettlement {
    public final List<RewardBooking> bookings;
    public final List<ComboProgress> opened;
    public final List<ComboProgress> updated;
    /** Vessel bookings leave global XP untouched, including on undo. */
    public final Integer totalXp;

    public RewardSettlement(List<RewardBooking> entries, Map<String, ComboProgress> before,
                            Map<String, ComboProgress> after, IntSupplier currentXp) {
        List<ComboProgress> created = new ArrayList<>(), changed = new ArrayList<>();
        after.forEach((owner, account) -> {
            if (!owner.equals(account.ownerId))
                throw new IllegalArgumentException("Account owner mismatch");
            var previous = before.get(owner);
            if (previous == null) created.add(account);
            else {
                if (!previous.taskId.equals(account.taskId) || previous.kind != account.kind)
                    throw new IllegalArgumentException("Rewards cannot transfer accounts");
                changed.add(account);
            }
        });
        Integer xp = null;
        for (var entry : entries) {
            if (!after.containsKey(entry.ownerId) || entry.kind == RewardBooking.Kind.COMBO_DECAY)
                throw new IllegalArgumentException("Expected a completion or reversal for this combo account");
            // Clamp and check each posting in order. Summing deltas first would hide intermediate overflow.
            if (entry.target == RewardBooking.Target.HEAD)
                xp = Math.max(0, Math.addExact(xp == null ? currentXp.getAsInt() : xp, entry.xpDelta));
        }
        totalXp = xp;
        bookings = Collections.unmodifiableList(new ArrayList<>(entries));
        opened = Collections.unmodifiableList(created);
        updated = Collections.unmodifiableList(changed);
    }
}

package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.RewardBooking;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Only open obligations, affected accounts and dated decay receipts take part in decay. */
public interface ComboDecayRepository {
    List<ComboProgress> combosFor(List<String> owners);
    /** Decay only advances an existing account. */
    void updateCombo(ComboProgress combo);

    /** All open slots on each owner's first open day, only if that day precedes the cutoff. */
    List<ComboObligation> firstOpenObligations(LocalDate before);
    /** Distinct open dates in ascending order per account, through the inclusive cutoff. */
    Map<String, List<LocalDate>> openObligationDates(LocalDate through);
    /** Subtract receipts (also zero-point ones) from disjoint periods, preserving input and day order. */
    List<ComboDecayPeriod> pendingDecayPeriods(List<ComboDecayPeriod> candidates);
    /** Decay settles the account once per batch. A day without a deduction still gets a receipt. */
    void recordDecay(String ownerId, LocalDate eventOn, RewardBooking deduction);
}

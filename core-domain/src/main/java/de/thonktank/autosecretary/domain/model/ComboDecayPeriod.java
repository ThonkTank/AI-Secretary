package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.Objects;

/** Inclusive run of consecutive decay opportunities for one account. */
public final class ComboDecayPeriod {
    public final String ownerId;
    public final LocalDate first;
    public final LocalDate last;

    public ComboDecayPeriod(String ownerId, LocalDate first, LocalDate last) {
        this.ownerId = Objects.requireNonNull(ownerId);
        if (first.isAfter(last)) throw new IllegalArgumentException("Empty decay period");
        this.first = first;
        this.last = last;
    }
}

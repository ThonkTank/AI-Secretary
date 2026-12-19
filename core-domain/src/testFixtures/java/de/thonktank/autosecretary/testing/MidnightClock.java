package de.thonktank.autosecretary.testing;

import de.thonktank.autosecretary.Clock;
import java.time.LocalDate;
import java.time.LocalTime;

/** Midnight falls immediately after the first calendar read. */
public final class MidnightClock implements Clock {
    private final LocalDate firstDay;
    private int reads;

    public MidnightClock(LocalDate firstDay) { this.firstDay = firstDay; }

    @Override public LocalDate today() { return reads++ == 0 ? firstDay : firstDay.plusDays(1); }
    @Override public LocalTime time() { return LocalTime.MIDNIGHT; }
}

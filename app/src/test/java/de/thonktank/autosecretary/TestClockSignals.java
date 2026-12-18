package de.thonktank.autosecretary;

import java.time.ZoneOffset;

import de.thonktank.autosecretary.data.observable.ClockInvalidationSource;
import de.thonktank.autosecretary.data.observable.MinuteTicker;

/** Local calendar fixtures use UTC so that each test time has exactly one offset. */
public final class TestClockSignals {
    private TestClockSignals() { }

    public static ClockInvalidationSource utc(Clock clock, MinuteTicker ticker) {
        return new ClockInvalidationSource(() -> clock.now().toInstant(ZoneOffset.UTC).toEpochMilli(),
                () -> ZoneOffset.UTC, ticker);
    }
}

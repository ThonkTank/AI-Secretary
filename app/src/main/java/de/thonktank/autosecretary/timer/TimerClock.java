package de.thonktank.autosecretary.timer;

public interface TimerClock {
    /** Null when the platform cannot identify this boot. Never infer it from wall time. */
    Integer bootCount();

    default int requireBootCount() {
        Integer count = bootCount();
        if (count == null) throw new BootUnavailable();
        return count;
    }

    final class BootUnavailable extends IllegalStateException {
        BootUnavailable() { super("Timer boot identity unavailable"); }
    }

    long elapsedRealtime();
    long epochMillis();
}

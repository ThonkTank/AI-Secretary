package de.thonktank.autosecretary.timer;

import java.util.List;
import java.util.function.Supplier;

public interface TimerSessionStore {
    <T> T inTransaction(Supplier<T> action);
    boolean canStartForStep(String stepId);
    List<TimerSession> forStep(String stepId);
    void put(TimerSession session);

    /** Session and execution eligibility read from the same database snapshot. */
    final class Checked {
        final TimerSession session;
        final boolean live;

        public Checked(TimerSession session, boolean live) {
            this.session = session;
            this.live = live;
        }
    }

    List<Checked> checkedSessions();
    Checked checkedSession(String id);
    TimerSession find(String id);
    void delete(String id);
}

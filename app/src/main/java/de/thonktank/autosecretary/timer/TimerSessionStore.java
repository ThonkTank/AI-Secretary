package de.thonktank.autosecretary.timer;

import java.util.List;
import java.util.function.Supplier;

public interface TimerSessionStore {
    <T> T inTransaction(Supplier<T> action);
    boolean canStartForStep(String stepId);
    List<TimerSession> forStep(String stepId);
    void put(TimerSession session);
    List<TimerSession> all();
    TimerSession find(String id);
    void delete(String id);
}

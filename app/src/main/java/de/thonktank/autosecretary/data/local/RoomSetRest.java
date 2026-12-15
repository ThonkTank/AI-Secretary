package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.timer.RoomTimerSessionStore;
import de.thonktank.autosecretary.timer.TimerSession;
import de.thonktank.autosecretary.timer.TimerSessionStarter;

import java.util.Objects;
import java.util.function.IntSupplier;

/** Persists required rests within the caller's Room execution commit. */
public final class RoomSetRest implements StepExecutionService.RestPause {
    private final RoomTimerSessionStore store;
    private final RoomTransactionRunner transactions;
    private final TimerSessionStarter starter;
    private final IntSupplier defaultSeconds;

    public RoomSetRest(AppDatabase database, RoomTransactionRunner transactions,
                       TimerSessionStarter starter, IntSupplier defaultSeconds) {
        this.store = new RoomTimerSessionStore(database);
        this.transactions = transactions;
        this.starter = Objects.requireNonNull(starter);
        this.defaultSeconds = Objects.requireNonNull(defaultSeconds);
    }

    @Override public boolean blocks(String stepId) {
        for (TimerSession session : store.forStep(stepId))
            if (session.activeRest()) return true;
        return false;
    }

    @Override public boolean startAfterRecordedSet(OccurrenceStep step) {
        int seconds = step.prescription.rest.effectiveSeconds(defaultSeconds.getAsInt());
        if (seconds == 0) return false;
        TimerSessionStarter.Start start = starter.start(store, step.id, step.text,
                TimerSession.Kind.REST, seconds);
        if (start == null) throw new IllegalStateException("Required rest could not be persisted");
        transactions.trackCreatedTimer(start);
        return true;
    }
}

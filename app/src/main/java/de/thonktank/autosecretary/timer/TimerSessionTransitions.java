package de.thonktank.autosecretary.timer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import de.thonktank.autosecretary.infrastructure.AppLogger;

/** Resolves persisted countdowns. Only committed changes reach the cache and Android services. */
final class TimerSessionTransitions {
    static final class Change {
        final TimerSession before;
        final TimerSession after;
        final boolean pending;

        Change(TimerSession before, TimerSession after, boolean pending) {
            this.before = before;
            this.after = after;
            this.pending = pending;
        }
    }

    final TimerSessionStarter starter;
    private final TimerSessionStore store;
    private final TimerClock clock;
    private final AppLogger logger;

    TimerSessionTransitions(TimerSessionStore store, TimerClock clock, AppLogger logger) {
        this.starter = new TimerSessionStarter(clock);
        this.store = store;
        this.clock = clock;
        this.logger = logger;
    }

    TimerSessionStarter.Start start(String stepId, String title, TimerSession.Kind kind, int seconds) {
        return store.inTransaction(() -> starter.start(store, stepId, title, kind, seconds));
    }

    List<Change> recoverAll() {
        return store.inTransaction(() -> {
            List<Change> changes = new ArrayList<>();
            for (var row : store.checkedSessions())
                changes.add(resolve(row, current -> recover(current, false)));
            return changes;
        });
    }

    Change finishIfDue(String id, Long expectedTargetEpochMillis) {
        return update(id, current -> expectedTargetEpochMillis != null
                && current.targetEpochMillis != expectedTargetEpochMillis ? null : recover(current, false));
    }

    Change pause(String id) {
        return update(id, current -> recover(current, true));
    }

    Change resume(String id) {
        return update(id, current -> current.state == TimerSession.State.PAUSED
                ? current.resumed(clock.elapsedRealtime(), clock.epochMillis(), clock.requireBootCount())
                : null);
    }

    Change observeCompletion(String id) {
        return update(id, current -> current.state == TimerSession.State.FINISHED ? current.observed() : null);
    }

    Change reset(String id) {
        return store.inTransaction(() -> {
            TimerSession current = store.find(id);
            if (current == null) return null;
            store.delete(id);
            return new Change(current, null, false);
        });
    }

    private TimerSession recover(TimerSession current, boolean pause) {
        if (current.state != TimerSession.State.RUNNING) return current;
        int boot = clock.requireBootCount();
        long elapsed = clock.elapsedRealtime();
        TimerSession resolved = current.recover(boot, elapsed, clock.epochMillis());
        return pause ? resolved.paused(elapsed) : resolved;
    }

    private Change update(String id, UnaryOperator<TimerSession> mutation) {
        return store.inTransaction(() -> resolve(store.checkedSession(id), mutation));
    }

    /** A null change ignores a stale command. A null after-state retires the cached timer. */
    private Change resolve(TimerSessionStore.Checked row, UnaryOperator<TimerSession> mutation) {
        if (row == null) return new Change(null, null, false);
        TimerSession current = row.session;
        if (!row.live) {
            store.delete(current.id);
            return new Change(current, null, false);
        }
        TimerSession changed;
        try {
            changed = mutation.apply(current);
        } catch (TimerClock.BootUnavailable unavailable) {
            logger.error("TaskTimers", "Postponing timer recovery", unavailable);
            return new Change(current, current, current.state == TimerSession.State.RUNNING);
        }
        if (changed == null) return null;
        if (changed != current) store.put(changed);
        return new Change(current, changed, false);
    }
}

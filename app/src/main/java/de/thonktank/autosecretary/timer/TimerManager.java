package de.thonktank.autosecretary.timer;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Supplier;

import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.timer.TimerSessionTransitions.Change;

/** Owns independent, durable countdowns and their Android wake-up alarms. */
public final class TimerManager {
    public interface Listener { void onTimersChanged(Snapshot snapshot); }

    public static final class Snapshot {
        public final List<TimerSession> sessions;
        private final Set<String> pending;
        public final long elapsedRealtime;
        public final boolean exactAlarmsAvailable;
        public final boolean notificationsAvailable;
        private final boolean permissionsKnown;

        private Snapshot(List<TimerSession> sessions, Set<String> pending, long elapsedRealtime,
                 Boolean exactAlarmsAvailable, Boolean notificationsAvailable) {
            this.sessions = Collections.unmodifiableList(new ArrayList<>(sessions));
            this.pending = pending;
            this.elapsedRealtime = elapsedRealtime;
            permissionsKnown = exactAlarmsAvailable != null && notificationsAvailable != null;
            this.exactAlarmsAvailable = Boolean.TRUE.equals(exactAlarmsAvailable);
            this.notificationsAvailable = Boolean.TRUE.equals(notificationsAvailable);
        }

        public static Snapshot empty() {
            return new Snapshot(Collections.emptyList(), Collections.emptySet(), 0, true, true);
        }

        public static Snapshot of(List<TimerSession> sessions, long elapsedRealtime,
                                  boolean exactAlarmsAvailable,
                                  boolean notificationsAvailable) {
            return new Snapshot(sessions, Collections.emptySet(), elapsedRealtime, exactAlarmsAvailable,
                    notificationsAvailable);
        }

        public TimerSession forStep(String stepId) {
            TimerSession first = null;
            for (TimerSession session : sessions) {
                if (!session.stepId.equals(stepId)) continue;
                if (session.activeRest() && recoveryPending(session)) return session;
                if (first == null) first = session;
            }
            return first;
        }

        public boolean recoveryPending(TimerSession session) {
            return session != null && pending.contains(session.id);
        }

        private boolean ticking(TimerSession session) {
            return session.state == TimerSession.State.RUNNING && !recoveryPending(session);
        }

        public boolean restBlocks(String stepId) {
            for (TimerSession session : sessions)
                if (session.stepId.equals(stepId) && session.activeRest()) return true;
            return false;
        }

        public boolean degraded() {
            return permissionsKnown && (!exactAlarmsAvailable || !notificationsAvailable);
        }
    }

    private static final String TAG = "TaskTimers";
    private final TimerSessionTransitions transitions;
    private final TimerPlatform platform;
    private final TimerClock clock;
    private final Executor serial;
    private final AppLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, TimerSession> sessions = new LinkedHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    // Guarded by sessions. A live row can block input before its deadline is usable.
    private final Set<String> pending = new HashSet<>();
    // Unlike unresolved boot recovery, a failed alarm still has a usable foreground deadline.
    private final Set<String> unscheduled = new HashSet<>();
    private boolean ticking;

    public TimerManager(TimerSessionStore store, TimerScheduler scheduler,
                        TimerNotificationPublisher notifications, TimerClock clock,
                        Executor serial, AppLogger logger) {
        this.transitions = new TimerSessionTransitions(store, clock, logger);
        this.platform = new TimerPlatform(scheduler, notifications, logger);
        this.clock = clock;
        this.serial = serial;
        this.logger = logger;
    }

    /** Shares the countdown creation policy and clock, not the manager's monitor or executor. */
    public TimerSessionStarter sessionStarter() { return transitions.starter; }

    public void reconcile() {
        reconcile(null);
    }

    public void reconcile(Runnable completion) {
        serial.execute(() -> {
            try {
                synchronized (sessions) {
                    List<Change> changes = transitions.recoverAll();
                    sessions.clear();
                    pending.clear();
                    unscheduled.clear();
                    for (Change change : changes) {
                        if (change.after == null) clearPlatformState(change.before);
                        else apply(change);
                    }
                }
                publish();
            } catch (RuntimeException error) {
                logger.error(TAG, "Timer reconstruction failed", error);
            } finally {
                if (completion != null) completion.run();
            }
        });
    }

    public void start(String stepId, String title, TimerSession.Kind kind, int seconds) {
        if (seconds < 1) throw new IllegalArgumentException("Timer must be positive");
        serial.execute(() -> {
            synchronized (sessions) {
                TimerSessionStarter.Start start;
                try {
                    start = transitions.start(stepId, title, kind, seconds);
                } catch (TimerClock.BootUnavailable unavailable) {
                    logger.error(TAG, "Cannot start timer", unavailable);
                    return;
                }
                if (start == null) return;
                for (TimerSession old : start.replaced()) clearPlatformState(old);
                TimerSession created = start.created();
                sessions.put(created.id, created);
                schedule(created);
            }
            publish();
        });
    }

    public void pause(String id) {
        serial.execute(() -> mutate(id, () -> transitions.pause(id)));
    }

    public void resume(String id) {
        serial.execute(() -> mutate(id, () -> transitions.resume(id)));
    }

    public void reset(String id) {
        serial.execute(() -> mutate(id, () -> transitions.reset(id)));
    }

    private void clearPlatformState(TimerSession session) {
        sessions.remove(session.id);
        pending.remove(session.id);
        unscheduled.remove(session.id);
        platform.cancelAlarm(session);
        platform.dismiss(session);
    }

    private void schedule(TimerSession session) {
        if (platform.schedule(session)) unscheduled.remove(session.id);
        else unscheduled.add(session.id);
    }

    public void executionCommitted(Collection<TimerSession> removed) {
        executionCommitted(removed, Collections.emptyList());
    }

    /** Called only after Room commits; the queued adoption rechecks the persisted ID. */
    public void executionCommitted(Collection<TimerSession> removed,
                                   Collection<TimerSession> created) {
        if (!removed.isEmpty()) {
            synchronized (sessions) {
                for (TimerSession session : removed) clearPlatformState(session);
            }
            publishCommittedState();
        }
        if (!created.isEmpty()) {
            try {
                serial.execute(() -> {
                    for (TimerSession session : created) recoverLive(session.id);
                    publishCommittedState();
                });
            } catch (RuntimeException error) {
                logger.error(TAG, "Could not queue the committed timer", error);
            }
        }
    }

    private void publishCommittedState() {
        try {
            publish();
        } catch (RuntimeException error) {
            logger.error(TAG, "Could not publish the committed timer state", error);
        }
    }

    private void recoverLive(String id) {
        try {
            synchronized (sessions) {
                Change change = transitions.finishIfDue(id, null);
                if (change.after == null) clearMissing(id, change.before);
                else apply(change);
            }
        } catch (RuntimeException error) {
            logger.error(TAG, "Could not adopt the committed timer", error);
        }
    }

    /** Called under the session monitor only after the store transaction commits. */
    private void apply(Change change) {
        TimerSession after = change.after;
        TimerSession cached = sessions.put(after.id, after);
        if (change.pending) {
            pending.add(after.id);
            return;
        }
        boolean recovered = pending.remove(after.id);
        if (after.state == TimerSession.State.RUNNING) {
            if (recovered || !after.equals(cached) || unscheduled.contains(after.id)) schedule(after);
            return;
        }
        unscheduled.remove(after.id);
        if (change.before.state == TimerSession.State.RUNNING) {
            platform.cancelAlarm(change.before);
            if (after.state == TimerSession.State.FINISHED) platform.notifyFinished(after);
        }
    }

    public void finishIfDue(String id, Long expectedTargetEpochMillis, Runnable completion) {
        serial.execute(() -> {
            try {
                mutate(id, () -> transitions.finishIfDue(id, expectedTargetEpochMillis));
            } finally {
                if (completion != null) completion.run();
            }
        });
    }

    public void observeCompletion(String id) {
        serial.execute(() -> mutate(id, () -> transitions.observeCompletion(id)));
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
        main.post(() -> listener.onTimersChanged(snapshot()));
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void refreshCapabilities() {
        boolean retry;
        synchronized (sessions) {
            retry = !pending.isEmpty() || !unscheduled.isEmpty();
        }
        if (!retry) {
            publish();
            return;
        }
        serial.execute(() -> {
            Set<String> retryIds;
            synchronized (sessions) {
                retryIds = new HashSet<>(pending);
                retryIds.addAll(unscheduled);
            }
            for (String id : retryIds) recoverLive(id);
            publish();
        });
    }

    public Snapshot snapshot() {
        List<TimerSession> copy;
        Set<String> waiting;
        synchronized (sessions) {
            copy = new ArrayList<>(sessions.values());
            waiting = Set.copyOf(pending);
        }
        copy.sort(Comparator.comparingInt(value -> value.notificationId));
        return new Snapshot(copy, waiting, clock.elapsedRealtime(), platform.exactAlarmsAvailable(),
                platform.notificationsAvailable());
    }

    private void mutate(String id, Supplier<Change> operation) {
        synchronized (sessions) {
            Change change = operation.get();
            if (change == null) return;
            if (change.after == null) {
                clearMissing(id, change.before);
            } else if (change.after != change.before || change.pending != pending.contains(id)) {
                apply(change);
            } else return;
        }
        publish();
    }

    private void clearMissing(String id, TimerSession persisted) {
        TimerSession obsolete = persisted == null ? sessions.get(id) : persisted;
        if (obsolete != null) clearPlatformState(obsolete);
    }

    private void publish() {
        Snapshot snapshot = snapshot();
        main.post(() -> {
            for (Listener listener : listeners) listener.onTimersChanged(snapshot);
            ensureTicking(snapshot);
        });
    }

    private void ensureTicking(Snapshot snapshot) {
        boolean hasRunning = false;
        for (TimerSession session : snapshot.sessions)
            if (snapshot.ticking(session)) hasRunning = true;
        if (!hasRunning) {
            ticking = false;
            main.removeCallbacks(tick);
        } else if (!ticking) {
            ticking = true;
            main.post(tick);
        }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Snapshot snapshot = snapshot();
            boolean running = false;
            for (TimerSession session : snapshot.sessions) {
                if (!snapshot.ticking(session)) continue;
                running = true;
                if (session.remainingAt(snapshot.elapsedRealtime) == 0)
                    finishIfDue(session.id, session.targetEpochMillis, null);
            }
            for (Listener listener : listeners) listener.onTimersChanged(snapshot);
            if (running) main.postDelayed(this, 1_000L);
            else ticking = false;
        }
    };
}

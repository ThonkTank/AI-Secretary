package de.thonktank.autosecretary.timer;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.CopyOnWriteArrayList;

import de.thonktank.autosecretary.infrastructure.AppLogger;

/** Owns independent, durable countdowns and their Android wake-up alarms. */
public final class TimerManager {
    public interface Listener { void onTimersChanged(Snapshot snapshot); }

    public static final class Snapshot {
        public final List<TimerSession> sessions;
        public final long elapsedRealtime;
        public final boolean exactAlarmsAvailable;
        public final boolean notificationsAvailable;

        Snapshot(List<TimerSession> sessions, long elapsedRealtime,
                 boolean exactAlarmsAvailable, boolean notificationsAvailable) {
            this.sessions = Collections.unmodifiableList(new ArrayList<>(sessions));
            this.elapsedRealtime = elapsedRealtime;
            this.exactAlarmsAvailable = exactAlarmsAvailable;
            this.notificationsAvailable = notificationsAvailable;
        }

        public static Snapshot empty() {
            return new Snapshot(Collections.emptyList(), 0, true, true);
        }

        public static Snapshot of(List<TimerSession> sessions, long elapsedRealtime,
                                  boolean exactAlarmsAvailable,
                                  boolean notificationsAvailable) {
            return new Snapshot(sessions, elapsedRealtime, exactAlarmsAvailable,
                    notificationsAvailable);
        }

        public TimerSession forStep(String stepId) {
            for (TimerSession session : sessions)
                if (session.stepId.equals(stepId)) return session;
            return null;
        }

        public boolean restBlocks(String stepId) {
            for (TimerSession session : sessions)
                if (session.stepId.equals(stepId) && session.activeRest()) return true;
            return false;
        }

        public boolean degraded() {
            return !exactAlarmsAvailable || !notificationsAvailable;
        }
    }

    private static final String TAG = "TaskTimers";
    private final TimerSessionStore store;
    private final TimerScheduler scheduler;
    private final TimerNotificationPublisher notifications;
    private final TimerClock clock;
    private final TimerSessionStarter starter;
    private final Executor serial;
    private final AppLogger logger;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, TimerSession> sessions = new LinkedHashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private boolean ticking;

    public TimerManager(TimerSessionStore store, TimerScheduler scheduler,
                        TimerNotificationPublisher notifications, TimerClock clock,
                        Executor serial, AppLogger logger) {
        this.store = store;
        this.scheduler = scheduler;
        this.notifications = notifications;
        this.clock = clock;
        this.starter = new TimerSessionStarter(clock);
        this.serial = serial;
        this.logger = logger;
    }

    /** Shares the countdown creation policy and clock, not the manager's monitor or executor. */
    public TimerSessionStarter sessionStarter() { return starter; }

    public void reconcile() {
        reconcile(null);
    }

    public void reconcile(Runnable completion) {
        serial.execute(() -> {
            try {
                long elapsed = clock.elapsedRealtime();
                long epoch = clock.epochMillis();
                synchronized (sessions) {
                    sessions.clear();
                    for (TimerSession stored : store.all()) {
                        Change change = updateLive(stored.id, current -> {
                            if (current.state != TimerSession.State.RUNNING) return current;
                            long remaining = Math.max(0, current.targetEpochMillis - epoch);
                            return remaining == 0 ? current.finished()
                                    : new TimerSession(current.id, current.stepId, current.title,
                                    current.kind, current.state, current.totalSeconds, remaining,
                                    elapsed + remaining, epoch + remaining, current.notificationId,
                                    current.completionObserved);
                        });
                        if (change.after == null) {
                            clearPlatformState(stored);
                            continue;
                        }
                        sessions.put(stored.id, change.after);
                        if (change.before.state == TimerSession.State.RUNNING) {
                            if (change.after.state == TimerSession.State.RUNNING) scheduler.schedule(change.after);
                            else notifications.publish(change.after);
                        }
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
                TimerSessionStarter.Start start = store.inTransaction(
                        () -> starter.start(store, stepId, title, kind, seconds));
                if (start == null) return;
                for (TimerSession old : start.replaced()) clearPlatformState(old);
                TimerSession created = start.created();
                sessions.put(created.id, created);
                scheduler.schedule(created);
            }
            publish();
        });
    }

    public void pause(String id) {
        serial.execute(() -> mutate(id, session -> session.paused(clock.elapsedRealtime()), true));
    }

    public void resume(String id) {
        serial.execute(() -> mutate(id,
                session -> session.resumed(clock.elapsedRealtime(), clock.epochMillis()), false));
    }

    public void reset(String id) {
        serial.execute(() -> {
            synchronized (sessions) {
                TimerSession existing = store.find(id);
                if (existing == null) return;
                remove(existing);
            }
            publish();
        });
    }

    private void remove(TimerSession session) {
        store.delete(session.id);
        clearPlatformState(session);
    }

    private void clearPlatformState(TimerSession session) {
        sessions.remove(session.id);
        // Deletion has committed. A late alarm will see a missing session.
        try {
            scheduler.cancel(session);
        } catch (RuntimeException error) {
            logger.error(TAG, "Could not cancel the removed timer alarm", error);
        }
        try {
            notifications.cancel(session);
        } catch (RuntimeException error) {
            logger.error(TAG, "Could not dismiss the removed timer notification", error);
        }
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
                    for (TimerSession session : created) {
                        try {
                            adoptCreated(session.id);
                        } catch (RuntimeException error) {
                            logger.error(TAG, "Could not adopt the committed timer", error);
                        }
                    }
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

    private void adoptCreated(String id) {
        synchronized (sessions) {
            Change change = updateLive(id, current -> finishDue(current, null));
            if (change.after == null) {
                clearMissing(id, change.before);
                return;
            }
            TimerSession cached = sessions.put(id, change.after);
            if (change.after.state == TimerSession.State.RUNNING) {
                if (!change.after.equals(cached)) scheduler.schedule(change.after);
            } else if (change.before.state == TimerSession.State.RUNNING) {
                scheduler.cancel(change.after);
                notifications.publish(change.after);
            }
        }
    }

    private TimerSession finishDue(TimerSession current, Long expectedTargetEpochMillis) {
        if (current.state != TimerSession.State.RUNNING
                || (expectedTargetEpochMillis != null && current.targetEpochMillis != expectedTargetEpochMillis)
                || current.remainingAt(clock.elapsedRealtime()) > 0) return current;
        return current.finished();
    }

    public void finishIfDue(String id, Long expectedTargetEpochMillis, Runnable completion) {
        serial.execute(() -> {
            try {
                synchronized (sessions) {
                    Change change = updateLive(id, current -> finishDue(current, expectedTargetEpochMillis));
                    if (change.after == null) {
                        clearMissing(id, change.before);
                    } else if (change.after != change.before) {
                        sessions.put(id, change.after);
                        scheduler.cancel(change.after);
                        notifications.publish(change.after);
                    } else return;
                }
                publish();
            } finally {
                if (completion != null) completion.run();
            }
        });
    }

    public void observeCompletion(String id) {
        serial.execute(() -> mutate(id, TimerSession::observed, false));
    }

    public void addListener(Listener listener) {
        listeners.add(listener);
        main.post(() -> listener.onTimersChanged(snapshot()));
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public void refreshCapabilities() {
        publish();
    }

    public Snapshot snapshot() {
        List<TimerSession> copy;
        synchronized (sessions) {
            copy = new ArrayList<>(sessions.values());
        }
        copy.sort(Comparator.comparingInt(value -> value.notificationId));
        return new Snapshot(copy, clock.elapsedRealtime(), scheduler.exactAlarmsAvailable(),
                notifications.notificationsAvailable());
    }

    private void mutate(String id, Mutation mutation, boolean cancelAlarm) {
        synchronized (sessions) {
            Change change = updateLive(id, mutation);
            if (change.after == null) {
                clearMissing(id, change.before);
            } else if (change.after != change.before) {
                sessions.put(id, change.after);
                if (cancelAlarm) scheduler.cancel(change.before);
                if (change.after.state == TimerSession.State.RUNNING) scheduler.schedule(change.after);
            } else return;
        }
        publish();
    }

    private void clearMissing(String id, TimerSession persisted) {
        TimerSession obsolete = persisted == null ? sessions.get(id) : persisted;
        if (obsolete != null) clearPlatformState(obsolete);
    }

    private static final class Change {
        final TimerSession before;
        final TimerSession after;

        Change(TimerSession before, TimerSession after) {
            this.before = before;
            this.after = after;
        }
    }

    /** Eligibility and the session write share a SQLite snapshot with concurrent task completion. */
    private Change updateLive(String id, Mutation mutation) {
        return store.inTransaction(() -> {
            TimerSession current = store.find(id);
            if (current == null) return new Change(null, null);
            if (!store.canStartForStep(current.stepId)) {
                store.delete(id);
                return new Change(current, null);
            }
            TimerSession changed = mutation.apply(current);
            if (changed != current) store.put(changed);
            return new Change(current, changed);
        });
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
            if (session.state == TimerSession.State.RUNNING) hasRunning = true;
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
                if (session.state != TimerSession.State.RUNNING) continue;
                running = true;
                if (session.remainingAt(snapshot.elapsedRealtime) == 0)
                    finishIfDue(session.id, session.targetEpochMillis, null);
            }
            for (Listener listener : listeners) listener.onTimersChanged(snapshot);
            if (running) main.postDelayed(this, 1_000L);
            else ticking = false;
        }
    };

    private interface Mutation { TimerSession apply(TimerSession session); }
}

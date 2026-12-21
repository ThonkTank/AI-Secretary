package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.timer.RoomTimerSessionStore;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerSession;
import de.thonktank.autosecretary.timer.TimerSessionStarter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/** Resolves timers against the final execution state in the outermost Room commit. */
public final class RoomTransactionRunner implements TransactionRunner {
    private final AppDatabase database;
    private final TimerManager timers;
    private final RoomTimerSessionStore store;
    private final RoomIdQueries ownerQueries;
    private final RoomIdQueries liveQueries;
    private static final class Commit {
        final Map<String, TimerSession> candidates = new LinkedHashMap<>();
        final Map<String, TimerSession> created = new LinkedHashMap<>();
        Throwable failure;

        void track(List<TimerSession> sessions) {
            for (TimerSession session : sessions) candidates.putIfAbsent(session.id, session);
        }
    }

    private final ThreadLocal<Commit> active = new ThreadLocal<>();

    public RoomTransactionRunner(AppDatabase database) {
        this(database, null);
    }

    public RoomTransactionRunner(AppDatabase database, TimerManager timers) {
        this.database = database;
        this.timers = timers;
        this.store = new RoomTimerSessionStore(database);
        this.ownerQueries = new RoomIdQueries(database);
        // The resumption marker consumes one additional SQLite bind parameter.
        this.liveQueries = new RoomIdQueries(database, RoomIdQueries.LIMIT - 1);
    }

    @Override public void trackExecution(Owner owner, String id) {
        currentCommit().track(store.forOwner(owner, id));
    }

    @Override public void trackOccurrences(List<String> ids) {
        currentCommit().track(ownerQueries.byId(ids, store::forOccurrences));
    }

    @Override public void trackTasks(List<String> ids) {
        currentCommit().track(ownerQueries.byId(ids, store::forTasks));
    }

    private Commit currentCommit() {
        Commit commit = active.get();
        if (commit == null) throw new IllegalStateException("Execution changes require a transaction");
        return commit;
    }

    public void trackCreatedTimer(TimerSessionStarter.Start start) {
        Commit commit = currentCommit();
        commit.track(start.replaced());
        TimerSession created = start.created();
        commit.candidates.put(created.id, created);
        commit.created.put(created.id, created);
    }

    @Override public <T> T inTransaction(Transaction<T> operation) {
        Commit nested = active.get();
        if (nested != null) {
            try {
                return operation.execute();
            } catch (RuntimeException | Error failure) {
                nested.failure = failure;
                throw failure;
            }
        }
        Commit commit = new Commit();
        Map<String, TimerSession> removed = commit.candidates;
        T result = database.runInTransaction((Callable<T>) () -> {
            active.set(commit);
            try {
                T value = operation.execute();
                if (commit.failure != null)
                    throw new IllegalStateException("A nested database operation failed", commit.failure);
                if (!removed.isEmpty()) {
                    for (String id : liveQueries.byId(new ArrayList<>(removed.keySet()),
                            ids -> database.timers().liveSessionIds(ids, TaskResumption.SKIPPED_STEP.toString())))
                        removed.remove(id);
                    for (String id : new ArrayList<>(removed.keySet())) {
                        store.delete(id);
                        if (commit.created.remove(id) != null) removed.remove(id);
                    }
                }
                return value;
            } finally {
                // Invalidation callbacks may synchronously start another write after this callback returns.
                active.remove();
            }
        });
        // Never acquire the timer manager's monitor while holding the SQLite writer.
        if (timers != null && (!removed.isEmpty() || !commit.created.isEmpty()))
            timers.executionCommitted(removed.values(), commit.created.values());
        return result;
    }
}

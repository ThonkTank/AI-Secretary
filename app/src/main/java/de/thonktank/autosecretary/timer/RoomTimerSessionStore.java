package de.thonktank.autosecretary.timer;

import de.thonktank.autosecretary.domain.transaction.TransactionRunner.Owner;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.data.local.TimerSessionDao;
import de.thonktank.autosecretary.data.local.TimerSessionEntity;

public final class RoomTimerSessionStore implements TimerSessionStore {
    private final TimerSessionDao dao;
    private final AppDatabase database;

    public RoomTimerSessionStore(AppDatabase database) {
        this.database = database;
        this.dao = database.timers();
    }

    @Override public <T> T inTransaction(Supplier<T> action) {
        return database.runInTransaction((Callable<T>) action::get);
    }

    @Override public boolean canStartForStep(String stepId) {
        return dao.canStartForStep(stepId, TaskResumption.SKIPPED_STEP.toString());
    }

    public List<TimerSession> forOwner(Owner owner, String id) {
        return map(switch (owner) {
            case STEP -> dao.forStep(id);
            case OCCURRENCE -> dao.forOccurrences(java.util.Collections.singletonList(id));
            case TASK -> dao.forTasks(java.util.Collections.singletonList(id));
            case FLOW_STEP -> dao.forFlowStep(id);
            case FLOW_RUN -> dao.forFlowRun(id);
            case ROLLOVER -> dao.forRollover(id);
        });
    }

    public List<TimerSession> forTasks(List<String> ids) {
        return map(dao.forTasks(ids));
    }

    public List<TimerSession> forOccurrences(List<String> ids) {
        return map(dao.forOccurrences(ids));
    }

    @Override public List<TimerSession> forStep(String stepId) {
        return map(dao.forStep(stepId));
    }

    @Override public void put(TimerSession session) {
        dao.put(new TimerSessionEntity(session.id, session.stepId, session.title,
                session.kind.name(), session.state.name(), session.totalSeconds,
                session.remainingMillis, session.targetElapsedRealtime,
                session.targetEpochMillis, session.notificationId,
                session.completionObserved, session.bootCount));
    }

    @Override public List<Checked> checkedSessions() {
        List<Checked> result = new ArrayList<>();
        for (var row : dao.checkedSessions(TaskResumption.SKIPPED_STEP.toString()))
            result.add(new Checked(map(row.session), row.live));
        return result;
    }

    @Override public Checked checkedSession(String id) {
        var row = dao.checkedSession(id, TaskResumption.SKIPPED_STEP.toString());
        return row == null ? null : new Checked(map(row.session), row.live);
    }

    public List<TimerSession> all() {
        return map(dao.all());
    }

    private static List<TimerSession> map(List<TimerSessionEntity> rows) {
        List<TimerSession> result = new ArrayList<>();
        for (TimerSessionEntity entity : rows) result.add(map(entity));
        return result;
    }

    @Override public TimerSession find(String id) {
        TimerSessionEntity entity = dao.find(id);
        return entity == null ? null : map(entity);
    }

    @Override public void delete(String id) {
        dao.delete(id);
    }

    private static TimerSession map(TimerSessionEntity entity) {
        return new TimerSession(entity.id, entity.stepId, entity.title,
                TimerSession.Kind.valueOf(entity.kind), TimerSession.State.valueOf(entity.state),
                entity.totalSeconds, entity.remainingMillis, entity.targetElapsedRealtime,
                entity.targetEpochMillis, entity.notificationId, entity.completionObserved, entity.bootCount);
    }
}

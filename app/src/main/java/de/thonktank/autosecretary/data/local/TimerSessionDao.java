package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TimerSessionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) void put(TimerSessionEntity session);
    @Query("SELECT * FROM timer_sessions ORDER BY notificationId")
    List<TimerSessionEntity> all();
    @Query("SELECT * FROM timer_sessions WHERE id = :id LIMIT 1")
    TimerSessionEntity find(String id);
    String LIVE_OWNER = "SELECT 1 FROM occurrence_steps s JOIN occurrences o ON s.occurrenceId=o.id "
            + "JOIN tasks t ON t.id=o.taskId WHERE s.done=0 AND o.state='OPEN' AND t.archived=0 "
            + "AND t.conditionDone=0 AND NOT EXISTS (SELECT 1 FROM task_resumptions d "
            + "WHERE d.kind='OCCURRENCE' AND d.ownerId=o.id AND d.stepId=s.id AND d.resumeOn=:skippedOn) "
            + "AND (o.kind!='FLOW_STEP' OR EXISTS (SELECT 1 FROM flow_run_steps fs "
            + "JOIN step_flow_runs r ON r.id=fs.runId WHERE r.id=o.flowRunId AND r.taskId=t.id "
            + "AND fs.id=s.flowRunStepId AND fs.state='AVAILABLE' AND r.cancelled=0 AND r.collected=0)) ";

    class CheckedSession {
        @Embedded public TimerSessionEntity session;
        public boolean live;
    }

    // Include obsolete rows so their alarms can be cancelled after the deletion commits.
    String CHECKED_SESSIONS = "SELECT ts.*, EXISTS(" + LIVE_OWNER
            + "AND s.id=ts.stepId) AS live FROM timer_sessions ts ";

    @Query(CHECKED_SESSIONS + "ORDER BY ts.notificationId")
    List<CheckedSession> checkedSessions(String skippedOn);

    @Query(CHECKED_SESSIONS + "WHERE ts.id=:id")
    CheckedSession checkedSession(String id, String skippedOn);

    @Query("SELECT EXISTS(" + LIVE_OWNER + "AND s.id=:stepId)")
    boolean canStartForStep(String stepId, String skippedOn);

    @Query("SELECT ts.id FROM timer_sessions ts WHERE ts.id IN (:ids) AND EXISTS("
            + LIVE_OWNER + "AND s.id=ts.stepId) ORDER BY ts.id")
    List<String> liveSessionIds(List<String> ids, String skippedOn);

    String FOR_OCCURRENCES = "SELECT ts.* FROM timer_sessions ts "
            + "JOIN occurrence_steps s ON s.id=ts.stepId JOIN occurrences o ON s.occurrenceId=o.id WHERE ";

    @Query(FOR_OCCURRENCES + "o.id IN (:ids) ORDER BY o.id, ts.id")
    List<TimerSessionEntity> forOccurrences(List<String> ids);

    @Query(FOR_OCCURRENCES + "o.kind='SCHEDULED' AND o.state='OPEN' AND o.scheduledOn<:day")
    List<TimerSessionEntity> forRollover(String day);

    @Query(FOR_OCCURRENCES + "o.taskId IN (:ids) ORDER BY o.taskId, ts.id")
    List<TimerSessionEntity> forTasks(List<String> ids);

    @Query(FOR_OCCURRENCES + "o.flowRunId=:runId")
    List<TimerSessionEntity> forFlowRun(String runId);

    @Query(FOR_OCCURRENCES + "s.flowRunStepId=:runtimeStepId")
    List<TimerSessionEntity> forFlowStep(String runtimeStepId);

    @Query("SELECT * FROM timer_sessions WHERE stepId = :stepId ORDER BY notificationId")
    List<TimerSessionEntity> forStep(String stepId);
    @Query("DELETE FROM timer_sessions WHERE id = :id") void delete(String id);
}

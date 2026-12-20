package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TodayPlacementDao {
    class OpenRow {
        public String id, taskId, slot, scheduledOn, missedOccurrenceMode;
        public int sortOrder;
    }

    class TaskSlotRow {
        public String taskId, slot;
    }

    class OpenStep {
        public String occurrenceId, id;
    }

    @Query("WITH oldest AS (SELECT o.taskId, o.slot, MIN(o.scheduledOn) AS day" + OccurrenceDao.OPEN_TASKS
            + "AND t.missedOccurrenceMode='ACCUMULATE' GROUP BY o.taskId, o.slot) "
            + "SELECT o.id, o.taskId, o.slot, o.scheduledOn, o.sortOrder, t.missedOccurrenceMode" + OccurrenceDao.OPEN_TASKS
            + "AND t.missedOccurrenceMode!='ACCUMULATE' "
            + "UNION ALL SELECT o.id, o.taskId, o.slot, o.scheduledOn, o.sortOrder, 'ACCUMULATE' "
            + "FROM oldest" + OccurrenceDao.OPEN_ON_DAY)
    List<OpenRow> openQueueRows();

    @Query("SELECT DISTINCT taskId, slot FROM occurrences WHERE state='ENDED_FOR_TODAY' AND completedOn=:day")
    List<TaskSlotRow> endedSlots(String day);

    @Query("SELECT t.id AS taskId, (SELECT s.slot FROM task_schedule_entries s WHERE s.taskId=t.id "
            + "ORDER BY CASE s.slot WHEN 'MORNING' THEN 0 WHEN 'MIDDAY' THEN 1 WHEN 'EVENING' THEN 2 ELSE 3 END, "
            + "s.displayOrder, s.id LIMIT 1) AS slot FROM tasks t WHERE t.ongoing=1 AND t.conditionText!='' "
            + "AND t.archived=0 AND t.conditionDone=0")
    List<TaskSlotRow> ongoingQueueTasks();

    @Query("SELECT s.occurrenceId, s.id FROM occurrence_steps s WHERE s.occurrenceId IN (:owners) AND "
            + ExecutionStepDao.IS_OPEN + " ORDER BY s.occurrenceId, s.id")
    List<OpenStep> openStepsOfHeldOccurrences(List<String> owners);

    @Query("SELECT EXISTS(SELECT 1" + OccurrenceDao.OPEN_TASKS + "AND o.id=:id AND (:stepId='' OR EXISTS "
            + "(SELECT 1 FROM occurrence_steps s WHERE s.id=:stepId AND s.occurrenceId=o.id AND " + ExecutionStepDao.IS_OPEN + ")))")
    boolean canDeferOccurrence(String id, String stepId);

    @Query("SELECT * FROM tasks WHERE id IN (SELECT taskId FROM flow_candidates WHERE scheduledOn<=:day "
            + "UNION SELECT taskId FROM step_flow_runs WHERE collected=0 AND cancelled=0) "
            + "AND taskKind='FLOW' AND archived=0 AND conditionDone=0")
    List<TaskEntity> actionableFlowTasks(String day);

    class FlowRow {
        public String taskId, slot, runId, seedTitle, stepId, stepTitle;
        public Long readyAt;
    }

    // The chosen root is the only way into a run. A missing available step alone does
    // not imply collection: a run can also be waiting exclusively for capacity.
    @Query("SELECT r.taskId,r.slot,r.id AS runId,seed.text AS seedTitle,"
            + "s.id AS stepId,s.text AS stepTitle,s.readyAtEpochMillis AS readyAt "
            + "FROM step_flow_runs r JOIN flow_run_steps seed ON seed.id=r.startStepId "
            + "LEFT JOIN flow_run_steps s ON s.runId=r.id AND s.state IN ('AVAILABLE','WAITING_TIME') "
            + "WHERE r.collected=0 AND r.cancelled=0 AND seed.actionAtEpochMillis IS NOT NULL "
            + "AND (s.id IS NOT NULL OR NOT EXISTS "
            + "(SELECT 1 FROM flow_run_steps u WHERE u.runId=r.id AND u.state!='DONE')) "
            + "ORDER BY r.queueOrder,r.createdAtEpochMillis,r.id,s.position")
    List<FlowRow> flowRows();

    String OPEN_OCCURRENCE_MARKER = "r.kind='OCCURRENCE' AND EXISTS "
            + "(SELECT 1 FROM occurrences o WHERE o.id=r.ownerId AND o.state='OPEN')";

    @Query("SELECT r.* FROM task_resumptions r WHERE (" + OPEN_OCCURRENCE_MARKER + ") OR r.kind='FLOW_TASK_SHEET'")
    List<TaskResumptionEntity> resumptions();

    @Query("SELECT * FROM task_resumptions WHERE kind='OCCURRENCE' AND ownerId=:occurrenceId AND stepId!=''")
    List<TaskResumptionEntity> stepResumptions(String occurrenceId);

    @Query("SELECT DISTINCT r.ownerId FROM task_resumptions r WHERE " + OPEN_OCCURRENCE_MARKER)
    List<String> preservedOccurrenceIds();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putResumptions(List<TaskResumptionEntity> values);

    @Query("DELETE FROM task_resumptions WHERE "
            + "(kind='OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o WHERE o.id=ownerId "
            + "AND (o.state='OPEN' OR o.completedOn>=:day))) OR (kind='FLOW_TASK_SHEET' AND "
            + "(resumeOn<=:day OR NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p WHERE p.id=ownerId)))")
    void pruneResumptions(String day);
    String STALE_PLACEMENT = "(kind = 'OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o JOIN tasks t "
            + "ON t.id=o.taskId WHERE o.id=today_placements.id AND o.state='OPEN' "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'TASK' AND NOT EXISTS (SELECT 1 FROM tasks t WHERE t.id=today_placements.id "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'FLOW_TASK_SHEET' AND NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p "
            + "JOIN tasks t ON t.id=p.taskId WHERE p.id=today_placements.id AND t.archived=0 "
            + "AND t.conditionDone=0 AND (EXISTS (SELECT 1 FROM flow_candidates c "
            + "WHERE c.taskId=p.taskId AND c.slot=p.slot) OR EXISTS (SELECT 1 FROM step_flow_runs r "
            + "WHERE r.taskId=p.taskId AND r.slot=p.slot AND r.collected=0 AND r.cancelled=0))))";
    @Query("DELETE FROM today_placements WHERE " + STALE_PLACEMENT)
    void pruneTodayPlacements();
    @Query("SELECT * FROM today_placements WHERE NOT (" + STALE_PLACEMENT + ")")
    List<TodayPlacementEntity> matchingTodayPlacements();
    @Query("SELECT EXISTS(SELECT 1 FROM today_placements)")
    boolean hasTodayPlacements();
    @androidx.room.Transaction
    default List<TodayPlacementEntity> activeTodayPlacements() {
        return hasTodayPlacements() ? matchingTodayPlacements() : java.util.Collections.emptyList();
    }
    @Query("SELECT kind || ':' || id FROM today_hidden_items WHERE hiddenOn = :date")
    List<String> hiddenToday(String date);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putHiddenItem(TodayHiddenItemEntity item);

    @Query("DELETE FROM today_hidden_items WHERE hiddenOn < :date")
    void deleteExpiredHiddenItems(String date);

    @Query("DELETE FROM today_hidden_items WHERE kind = :kind AND id = :id AND hiddenOn = :date")
    void restoreHiddenItem(String kind, String id, String date);

    @Query("SELECT * FROM today_placements") List<TodayPlacementEntity> todayPlacements();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putTodayPlacements(List<TodayPlacementEntity> values);
}

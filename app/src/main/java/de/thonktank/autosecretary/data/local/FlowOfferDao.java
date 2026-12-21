package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface FlowOfferDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertFlowCandidate(FlowCandidateEntity candidate);
    @Query("SELECT * FROM flow_candidates WHERE id = :id LIMIT 1")
    FlowCandidateEntity flowCandidate(String id);
    @Query("SELECT sourceKey FROM flow_candidates WHERE sourceKey IN (:keys) ORDER BY sourceKey")
    List<String> pendingSources(List<String> keys);
    @Query("SELECT sourceKey FROM step_flow_runs WHERE sourceKey IN (:keys) ORDER BY sourceKey")
    List<String> startedSources(List<String> keys);

    // Only starts have a due date. A running sheet, including a wait without an action,
    // remains relevant independently of the day requested by the caller.
    String ACTIVE_FLOW = "t.taskKind='FLOW' AND t.archived=0 AND t.conditionDone=0";
    String DUE = "c.scheduledOn<=:day";
    String SHEET_TASK = ACTIVE_FLOW + " AND t.id IN (SELECT c.taskId FROM flow_candidates c WHERE " + DUE
            + " UNION ALL SELECT taskId FROM step_flow_runs WHERE " + FlowRunDao.ACTIVE + ")";

    @Query("SELECT c.* FROM flow_candidates c JOIN tasks t ON t.id=c.taskId WHERE " + DUE
            + " AND " + ACTIVE_FLOW + " ORDER BY c.queueOrder, c.createdAtEpochMillis, c.id")
    List<FlowCandidateEntity> dueCandidates(String day);

    String SHEET_TASKS = "SELECT t.* FROM tasks t WHERE " + SHEET_TASK;
    @Query(SHEET_TASKS)
    List<TaskEntity> actionableFlowTasks(String day);

    class FlowRow {
        public String taskId, slot, runId, seedTitle, stepId, stepTitle;
        public Long readyAt;
    }

    // The chosen root is the only way into a run. A missing available step alone does
    // not imply collection: a run can also be waiting exclusively for capacity.
    @Query("SELECT r.taskId,r.slot,r.id AS runId,seed.text AS seedTitle,"
            + "s.id AS stepId,s.text AS stepTitle,s.readyAtEpochMillis AS readyAt "
            + FlowRunDao.STARTED
            + "LEFT JOIN flow_run_steps s ON s.runId=r.id AND s.state IN ('AVAILABLE','WAITING_TIME') "
            + "WHERE " + FlowRunDao.VISIBLE
            + "AND (s.id IS NOT NULL OR NOT EXISTS "
            + "(SELECT 1 FROM flow_run_steps u WHERE u.runId=r.id AND u.state!='DONE')) "
            + "ORDER BY r.queueOrder,r.createdAtEpochMillis,r.id,s.position")
    List<FlowRow> flowRows();

    String ROOT = "NOT EXISTS (SELECT 1 FROM step_transitions e WHERE e.targetStepId=s.id)";

    final class StartRow {
        @Embedded public TaskStepEntity template;
        @Embedded public FlowStepWaitEntity delay;
        public boolean terminal;
    }

    @Query("SELECT s.*, w.*, NOT EXISTS (SELECT 1 FROM step_transitions e WHERE e.sourceStepId=s.id) AS terminal "
            + "FROM task_steps s JOIN flow_step_waits w ON w.stepId=s.id WHERE s.id IN (:ids) AND " + ROOT
            + " ORDER BY s.id")
    List<StartRow> startsFor(List<String> ids);

    final class Acquisition {
        public String acquireStepId, resourceId;
        public int units;
    }

    @Query("SELECT acquireStepId,resourceId,units FROM step_resource_leases "
            + "WHERE acquireStepId IN (:ids) ORDER BY acquireStepId")
    List<Acquisition> acquisitionsFor(List<String> ids);

    @Query("SELECT * FROM flow_candidates WHERE taskId = :taskId "
            + "ORDER BY queueOrder, createdAtEpochMillis, id")
    List<FlowCandidateEntity> flowCandidates(String taskId);
    @Query("DELETE FROM flow_candidates WHERE id = :id") void deleteFlowCandidate(String id);
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertPlacementIfAbsent(FlowTaskSheetPlacementEntity placement);
    @Query("SELECT * FROM flow_task_sheet_placements WHERE taskId IN (:ids) ORDER BY taskId, slot")
    List<FlowTaskSheetPlacementEntity> flowTaskSheetPlacementsFor(List<String> ids);
}

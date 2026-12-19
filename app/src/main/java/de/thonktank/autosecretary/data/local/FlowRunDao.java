package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

/** Frozen executions. All queries belong to the enclosing command or snapshot transaction. */
@Dao
public interface FlowRunDao {
    String SELECT_RUN = "SELECT * FROM step_flow_runs WHERE ";
    String ACTIVE = "collected=0 AND cancelled=0";
    String QUEUE = " ORDER BY queueOrder,createdAtEpochMillis,id";

    @Query(SELECT_RUN + "id=:id") GraphRunEntity run(String id);
    @Query(SELECT_RUN + "sourceKey=:key") GraphRunEntity bySource(String key);
    @Query(SELECT_RUN + "id=(SELECT runId FROM flow_run_steps WHERE id=:stepId)")
    GraphRunEntity byStep(String stepId);

    @Query(SELECT_RUN + ACTIVE + QUEUE) List<GraphRunEntity> active();
    @Query(SELECT_RUN + ACTIVE + " AND taskId=:taskId" + QUEUE)
    List<GraphRunEntity> active(String taskId);

    // Include restored BLOCKED steps and missing or ambiguous offers. The domain
    // decides which transitions are possible, including any successors due now.
    @Query(SELECT_RUN + ACTIVE + " AND EXISTS ("
            + "SELECT 1 FROM flow_run_steps r WHERE r.runId=step_flow_runs.id AND ("
            + "(r.state='WAITING_TIME' AND r.readyAtEpochMillis<=:now) "
            + "OR r.state='WAITING_RESOURCE' "
            + "OR (r.state='BLOCKED' AND NOT EXISTS (SELECT 1 FROM flow_run_edges e "
            + "JOIN flow_run_steps p ON p.id=e.sourceStepId WHERE e.targetStepId=r.id AND p.state!='DONE')) "
            + "OR (r.state='AVAILABLE' AND 1!=(SELECT COUNT(*)" + ExecutionStepDao.OFFER_SOURCE
            + "WHERE " + ExecutionStepDao.OPEN_OFFER + "))))" + QUEUE)
    List<GraphRunEntity> activationCandidates(long now);

    @Query("SELECT MIN(s.readyAtEpochMillis) FROM flow_run_steps s "
            + "JOIN step_flow_runs r ON r.id=s.runId WHERE s.state='WAITING_TIME' "
            + "AND r.collected=0 AND r.cancelled=0")
    Long nextReadyAtEpochMillis();

    @Query("SELECT * FROM flow_run_steps WHERE runId IN (:ids) ORDER BY runId,position")
    List<GraphRunStepEntity> steps(List<String> ids);
    @Query("SELECT * FROM flow_run_edges WHERE runId IN (:ids) ORDER BY runId,sourceStepId,targetStepId")
    List<GraphRunEdgeEntity> edges(List<String> ids);

    final class Claim {
        public String runId, id, sourceLeaseId, resourceId, acquireStepId, releaseStepId, state;
        public int units;
        public boolean releaseAfterWait;
    }

    @Query("SELECT runId,id,sourceLeaseId,resourceId,acquireStepId,releaseStepId,units,releaseAfterWait,state "
            + "FROM flow_run_resources WHERE runId IN (:ids) ORDER BY runId,id")
    List<Claim> claims(List<String> ids);

    final class Usage {
        public String resourceId;
        public long units;
    }

    // Frozen claims survive removal of their definition. Never join to current resources.
    String USAGE = "SELECT resourceId,SUM(units) AS units FROM flow_run_resources "
            + "WHERE resourceId IN (:ids) AND state IN ('RESERVED','ACTIVE')";
    @Query(USAGE + " GROUP BY resourceId") List<Usage> consumingUnits(List<String> ids);
    @Query(USAGE + " AND EXISTS (SELECT 1 FROM step_flow_runs WHERE id=flow_run_resources.runId AND "
            + ACTIVE + ") GROUP BY resourceId")
    List<Usage> activeUnits(List<String> ids);

    @Insert void insertRun(GraphRunEntity header);
    @Insert void insertSteps(List<GraphRunStepEntity> steps);
    @Insert void insertEdges(List<GraphRunEdgeEntity> edges);

    // Freeze name and limit in the claim statement. No row means the resource disappeared.
    @Query("INSERT INTO flow_run_resources(id,runId,sourceLeaseId,resourceId,resourceName,capacityAtCreation,"
            + "units,acquireStepId,releaseStepId,releaseAfterWait,state,reservedAtEpochMillis,"
            + "activatedAtEpochMillis,releasedAtEpochMillis) "
            + "SELECT :id,:run,:source,id,name,capacity,:units,:acquire,:release,:afterWait,:state,"
            + ":reserved,:activated,:released FROM capacity_resources WHERE id=:resource")
    long insertClaim(String id, String run, String source, String resource, int units,
                     String acquire, String release, boolean afterWait, String state,
                     Long reserved, Long activated, Long released);

    @Query("UPDATE flow_run_steps SET state=:state,chosenDelayMillis=:delay,readyAtEpochMillis=:ready,"
            + "actionAtEpochMillis=:action,earnedTau=:earned WHERE id=:id AND runId=:run AND state=:oldState "
            + "AND chosenDelayMillis IS :oldDelay AND readyAtEpochMillis IS :oldReady "
            + "AND actionAtEpochMillis IS :oldAction AND earnedTau=:oldEarned")
    int transitionStep(String run, String id, String oldState, Long oldDelay, Long oldReady, Long oldAction,
                       long oldEarned, String state, Long delay, Long ready, Long action, long earned);

    @Query("UPDATE flow_run_resources SET state=:next,"
            + "reservedAtEpochMillis=CASE WHEN :next='PLANNED' THEN NULL WHEN state='PLANNED' THEN :now "
            + "ELSE reservedAtEpochMillis END,"
            + "activatedAtEpochMillis=CASE WHEN :next='PLANNED' THEN NULL "
            + "WHEN state IN ('PLANNED','RESERVED') AND :next IN ('ACTIVE','RELEASED') THEN :now "
            + "ELSE activatedAtEpochMillis END,"
            + "releasedAtEpochMillis=CASE WHEN :next='RELEASED' THEN :now END "
            + "WHERE id=:id AND runId=:run AND state=:previous")
    int transitionClaim(String run, String id, String previous, String next, long now);

    @Query("UPDATE step_flow_runs SET alreadyPaidTau=:paid,collected=:collected,updatedAtEpochMillis=:now "
            + "WHERE id=:id AND taskId=:task AND startStepId=:start AND alreadyPaidTau=:oldPaid "
            + "AND collected=:oldCollected AND cancelled=:cancelled")
    int transitionRun(String id, String task, String start, boolean cancelled, long oldPaid,
                      boolean oldCollected, long paid, boolean collected, long now);

    @Query("UPDATE step_flow_runs SET queueOrder=:position,updatedAtEpochMillis=:now "
            + "WHERE id=:id AND " + ACTIVE + " AND queueOrder!=:position")
    int reorder(String id, long position, long now);

    final class Counter {
        public String id;
        public long nextExecutionSequence, highestUsed;
        public Integer sortOrder;
    }

    @Query("SELECT r.id,r.nextExecutionSequence,p.sortOrder,"
            + "(SELECT COALESCE(MAX(flowExecutionSequence),0) FROM occurrences WHERE flowRunId=r.id) AS highestUsed "
            + "FROM step_flow_runs r LEFT JOIN flow_task_sheet_placements p ON p.taskId=r.taskId AND p.slot=r.slot "
            + "WHERE r.collected=0 AND r.cancelled=0 AND r.id IN (:ids)")
    List<Counter> counters(List<String> ids);

    @Query("SELECT sourceKey FROM occurrences WHERE sourceKey IN (:keys)")
    List<String> occupiedKeys(List<String> keys);

    @Query("UPDATE step_flow_runs SET nextExecutionSequence=:next,updatedAtEpochMillis=:now WHERE id=:id")
    int advanceCounter(String id, int next, long now);
}

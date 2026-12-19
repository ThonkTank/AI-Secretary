package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface FlowDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertCapacityResource(CapacityResourceEntity resource);
    @Update void updateCapacityResource(CapacityResourceEntity resource);
    @Query("SELECT * FROM capacity_resources ORDER BY normalizedName, id")
    List<CapacityResourceEntity> capacityResources();
    @Query("SELECT * FROM capacity_resources WHERE id IN (:ids) ORDER BY id")
    List<CapacityResourceEntity> capacityResourcesFor(List<String> ids);
    @Query("DELETE FROM capacity_resources WHERE id = :id") void deleteCapacityResource(String id);
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertFlowCandidate(FlowCandidateEntity candidate);
    @Query("SELECT * FROM flow_candidates WHERE id = :id LIMIT 1")
    FlowCandidateEntity flowCandidate(String id);
    @Query("SELECT sourceKey FROM flow_candidates WHERE sourceKey IN (:keys) ORDER BY sourceKey")
    List<String> pendingSources(List<String> keys);
    @Query("SELECT sourceKey FROM step_flow_runs WHERE sourceKey IN (:keys) ORDER BY sourceKey")
    List<String> startedSources(List<String> keys);
    @Query("SELECT * FROM flow_candidates ORDER BY queueOrder, createdAtEpochMillis, id")
    List<FlowCandidateEntity> flowCandidates();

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

package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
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
    @Query("SELECT * FROM capacity_resources WHERE id = :id LIMIT 1")
    CapacityResourceEntity capacityResource(String id);
    @Query("DELETE FROM capacity_resources WHERE id = :id") void deleteCapacityResource(String id);
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    long insertFlowCandidate(FlowCandidateEntity candidate);
    @Query("SELECT * FROM flow_candidates WHERE id = :id LIMIT 1")
    FlowCandidateEntity flowCandidate(String id);
    @Query("SELECT * FROM flow_candidates WHERE sourceKey = :sourceKey LIMIT 1")
    FlowCandidateEntity flowCandidateBySourceKey(String sourceKey);
    @Query("SELECT * FROM flow_candidates ORDER BY queueOrder, createdAtEpochMillis, id")
    List<FlowCandidateEntity> flowCandidates();
    @Query("SELECT * FROM flow_candidates WHERE taskId = :taskId "
            + "ORDER BY queueOrder, createdAtEpochMillis, id")
    List<FlowCandidateEntity> flowCandidates(String taskId);
    @Query("DELETE FROM flow_candidates WHERE id = :id") void deleteFlowCandidate(String id);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putFlowTaskSheetPlacement(FlowTaskSheetPlacementEntity placement);
    @Query("SELECT * FROM flow_task_sheet_placements WHERE taskId = :taskId AND slot = :slot "
            + "LIMIT 1")
    FlowTaskSheetPlacementEntity flowTaskSheetPlacement(String taskId, String slot);
    @Query("SELECT * FROM flow_task_sheet_placements ORDER BY slot, displayOn, sortOrder, id")
    List<FlowTaskSheetPlacementEntity> flowTaskSheetPlacements();
}

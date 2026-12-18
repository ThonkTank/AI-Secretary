package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;

import java.util.List;
import java.util.Set;

/** Flow definitions, runs, transitions and capacity resources. */
public interface FlowRepository {
    List<CapacityResource> capacityResources();
    List<CapacityResource> capacityResourcesFor(List<String> ids);
    CapacityResource findCapacityResource(String id);
    void putCapacityResource(CapacityResource resource);
    void deleteCapacityResource(String id);
    boolean insertFlowCandidate(FlowCandidate candidate);
    FlowCandidate findFlowCandidate(String id);
    /** Pending candidates and all previously started runs, including completed and cancelled ones. */
    Set<String> existingFlowSources(List<String> sourceKeys);
    List<FlowCandidate> flowCandidates();
    List<FlowCandidate> flowCandidates(TaskId taskId);
    void deleteFlowCandidate(String id);
    void insertPlacementIfAbsent(FlowTaskSheetPlacement placement);
    FlowTaskSheetPlacement findFlowTaskSheetPlacement(TaskId taskId,
                                                      de.thonktank.autosecretary.domain.model.TaskSlot slot);
    List<FlowTaskSheetPlacement> flowTaskSheetPlacementsFor(Set<TaskId> taskIds);
}

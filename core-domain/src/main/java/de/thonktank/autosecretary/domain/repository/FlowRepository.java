package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;

import java.util.List;

/** Flow definitions, runs, transitions and capacity resources. */
public interface FlowRepository {
    List<CapacityResource> capacityResources();
    List<CapacityResource> capacityResourcesFor(List<String> ids);
    CapacityResource findCapacityResource(String id);
    void putCapacityResource(CapacityResource resource);
    void deleteCapacityResource(String id);
    boolean insertFlowCandidate(FlowCandidate candidate);
    FlowCandidate findFlowCandidate(String id);
    FlowCandidate findFlowCandidateBySourceKey(String sourceKey);
    List<FlowCandidate> flowCandidates();
    List<FlowCandidate> flowCandidates(TaskId taskId);
    void deleteFlowCandidate(String id);
    void putFlowTaskSheetPlacement(FlowTaskSheetPlacement placement);
    FlowTaskSheetPlacement findFlowTaskSheetPlacement(TaskId taskId,
                                                      de.thonktank.autosecretary.domain.model.TaskSlot slot);
    List<FlowTaskSheetPlacement> flowTaskSheetPlacements();
}

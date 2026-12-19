package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowStart;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Flow definitions, runs, transitions and capacity resources. */
public interface FlowRepository {
    List<CapacityResource> capacityResources();
    List<CapacityResource> capacityResourcesFor(List<String> ids);
    void putCapacityResource(CapacityResource resource);
    void deleteCapacityResource(String id);
    /** At most one pending candidate per task, seed step and slot. An existing offer wins. */
    boolean insertFlowCandidate(FlowCandidate candidate);
    FlowCandidate findFlowCandidate(String id);
    /** Pending candidates and all previously started runs, including completed and cancelled ones. */
    Set<String> existingFlowSources(List<String> sourceKeys);
    /** Pending starts in queue order, then creation time and ID. */
    List<FlowCandidate> flowCandidates();
    /** Only current roots, indexed by globally unique template ID in the caller's transaction. */
    Map<String, FlowStart> startsFor(Set<String> seeds);
    List<FlowCandidate> flowCandidates(TaskId taskId);
    void deleteFlowCandidate(String id);
    void insertPlacementIfAbsent(FlowTaskSheetPlacement placement);
    List<FlowTaskSheetPlacement> flowTaskSheetPlacementsFor(Set<TaskId> taskIds);
}

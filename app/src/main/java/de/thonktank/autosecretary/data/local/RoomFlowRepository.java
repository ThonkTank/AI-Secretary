package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.FlowRepository;

import java.util.ArrayList;
import java.util.List;

/** Room adapter for flow definitions, runs, transitions and resources. */
public final class RoomFlowRepository implements FlowRepository {
    private final FlowDao dao;
    private final RoomIdQueries idQueries;
    private final FlowEntityMapper mapper = new FlowEntityMapper();

    public RoomFlowRepository(AppDatabase database) {
        this.dao = database.flows();
        this.idQueries = new RoomIdQueries(database);
    }
    @Override public List<CapacityResource> capacityResources() {
        return mapResources(dao.capacityResources());
    }
    @Override public List<CapacityResource> capacityResourcesFor(List<String> ids) {
        return mapResources(idQueries.byId(ids, dao::capacityResourcesFor));
    }
    private List<CapacityResource> mapResources(List<CapacityResourceEntity> resources) {
        List<CapacityResource> result = new ArrayList<>();
        for (CapacityResourceEntity value : resources) result.add(mapper.toDomain(value));
        return result;
    }
    @Override public CapacityResource findCapacityResource(String id) {
        CapacityResourceEntity value = dao.capacityResource(id);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public void putCapacityResource(CapacityResource value) {
        CapacityResourceEntity entity = mapper.toEntity(value);
        if (dao.insertCapacityResource(entity) == -1L) dao.updateCapacityResource(entity);
    }
    @Override public void deleteCapacityResource(String id) { dao.deleteCapacityResource(id); }
    @Override public boolean insertFlowCandidate(FlowCandidate value) {
        return dao.insertFlowCandidate(mapper.toEntity(value)) != -1L;
    }
    @Override public FlowCandidate findFlowCandidate(String id) {
        FlowCandidateEntity value = dao.flowCandidate(id);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public FlowCandidate findFlowCandidateBySourceKey(String sourceKey) {
        FlowCandidateEntity value = dao.flowCandidateBySourceKey(sourceKey);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public List<FlowCandidate> flowCandidates() {
        return mapCandidates(dao.flowCandidates());
    }
    @Override public List<FlowCandidate> flowCandidates(TaskId taskId) {
        return mapCandidates(dao.flowCandidates(taskId.value));
    }
    @Override public void deleteFlowCandidate(String id) { dao.deleteFlowCandidate(id); }
    @Override public void putFlowTaskSheetPlacement(FlowTaskSheetPlacement value) {
        dao.putFlowTaskSheetPlacement(mapper.toEntity(value));
    }
    @Override public FlowTaskSheetPlacement findFlowTaskSheetPlacement(TaskId taskId,
                                                                       TaskSlot slot) {
        FlowTaskSheetPlacementEntity value = dao.flowTaskSheetPlacement(
                taskId.value, slot.storageCode);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public List<FlowTaskSheetPlacement> flowTaskSheetPlacements() {
        List<FlowTaskSheetPlacement> result = new ArrayList<>();
        for (FlowTaskSheetPlacementEntity value : dao.flowTaskSheetPlacements())
            result.add(mapper.toDomain(value));
        return result;
    }
    private List<FlowCandidate> mapCandidates(List<FlowCandidateEntity> values) {
        List<FlowCandidate> result = new ArrayList<>();
        for (FlowCandidateEntity value : values) result.add(mapper.toDomain(value));
        return result;
    }
}

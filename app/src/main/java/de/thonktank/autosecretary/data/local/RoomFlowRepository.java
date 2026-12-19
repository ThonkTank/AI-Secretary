package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowStart;
import de.thonktank.autosecretary.domain.model.FlowStepDemand;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.FlowRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    @Override public Set<String> existingFlowSources(List<String> sourceKeys) {
        Set<String> existing = new HashSet<>(idQueries.byId(sourceKeys, dao::pendingSources));
        existing.addAll(idQueries.byId(sourceKeys, dao::startedSources));
        return existing;
    }
    @Override public List<FlowCandidate> flowCandidates() {
        return mapCandidates(dao.flowCandidates());
    }
    @Override public Map<String, FlowStart> startsFor(Set<String> seeds) {
        Map<String, FlowStart> starts = new HashMap<>();
        TaskEntityMapper templates = new TaskEntityMapper();
        for (var row : idQueries.byId(new ArrayList<>(seeds), dao::startsFor)) {
            var wait = row.delay;
            var delay = new FlowDelayPolicy(FlowDelayPolicy.Mode.valueOf(wait.mode),
                    wait.defaultDelayMillis, wait.lastUsedDelayMillis);
            starts.put(row.template.id, new FlowStart(templates.toDomain(row.template), delay,
                    row.terminal, new FlowStepDemand()));
        }
        for (var row : idQueries.byId(new ArrayList<>(starts.keySet()), dao::acquisitionsFor))
            starts.get(row.acquireStepId).demand.add(row.resourceId, row.units);
        return starts;
    }

    @Override public List<FlowCandidate> flowCandidates(TaskId taskId) {
        return mapCandidates(dao.flowCandidates(taskId.value));
    }
    @Override public void deleteFlowCandidate(String id) { dao.deleteFlowCandidate(id); }
    @Override public void insertPlacementIfAbsent(FlowTaskSheetPlacement value) {
        dao.insertPlacementIfAbsent(mapper.toEntity(value));
    }
    @Override public List<FlowTaskSheetPlacement> flowTaskSheetPlacementsFor(Set<TaskId> taskIds) {
        List<String> ids = new ArrayList<>();
        for (TaskId id : taskIds) ids.add(id.value);
        List<FlowTaskSheetPlacement> result = new ArrayList<>();
        for (var value : idQueries.byId(ids, dao::flowTaskSheetPlacementsFor))
            result.add(mapper.toDomain(value));
        return result;
    }
    private List<FlowCandidate> mapCandidates(List<FlowCandidateEntity> values) {
        List<FlowCandidate> result = new ArrayList<>();
        for (FlowCandidateEntity value : values) result.add(mapper.toDomain(value));
        return result;
    }
}

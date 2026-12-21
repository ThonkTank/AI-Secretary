package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowStart;
import de.thonktank.autosecretary.domain.model.FlowStepDemand;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.FlowOfferRepository;
import de.thonktank.autosecretary.domain.repository.FlowSheetReader;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Room adapter for pending starts and task sheet placements. */
public final class RoomFlowOfferRepository implements FlowOfferRepository, FlowSheetReader {
    private final FlowOfferDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper taskMapper = new TaskEntityMapper();
    private final FlowEntityMapper mapper = new FlowEntityMapper();

    public RoomFlowOfferRepository(AppDatabase database) {
        this.dao = database.flowOffers();
        this.idQueries = new RoomIdQueries(database);
    }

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

    @Override public void deleteFlowCandidate(String id) { dao.deleteFlowCandidate(id); }

    @Override public void insertPlacementIfAbsent(FlowTaskSheetPlacement value) {
        dao.insertPlacementIfAbsent(mapper.toEntity(value));
    }

    @Override public Map<TaskId, Task> actionableFlows(LocalDate day) {
        Map<TaskId, Task> tasks = new HashMap<>();
        for (TaskEntity entity : dao.actionableFlowTasks(day.toString())) {
            Task task = taskMapper.toDomain(entity);
            tasks.put(task.id, task);
        }
        return tasks;
    }

    @Override public List<FlowRow> flowRows() {
        List<FlowRow> result = new ArrayList<>();
        for (var row : dao.flowRows())
            result.add(new FlowRow(TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot), row.runId,
                    row.seedTitle, row.stepId, row.stepTitle, row.readyAt));
        return result;
    }

    @Override public List<FlowCandidate> dueCandidates(LocalDate day) {
        return mapCandidates(dao.dueCandidates(day.toString()));
    }

    @Override public Map<String, FlowStart> startsFor(Set<String> seeds) {
        Map<String, FlowStart> starts = new HashMap<>();
        for (var row : idQueries.byId(new ArrayList<>(seeds), dao::startsFor)) {
            starts.put(row.template.id, new FlowStart(taskMapper.toDomain(row.template), mapper.toDomain(row.delay),
                    row.terminal, new FlowStepDemand()));
        }
        for (var row : idQueries.byId(new ArrayList<>(starts.keySet()), dao::acquisitionsFor))
            starts.get(row.acquireStepId).demand.add(row.resourceId, row.units);
        return starts;
    }

    public List<FlowCandidate> flowCandidates(TaskId taskId) {
        return mapCandidates(dao.flowCandidates(taskId.value));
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

package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OpenWork;
import de.thonktank.autosecretary.domain.model.SettlementCandidate;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.ScheduleExecutions;
import de.thonktank.autosecretary.domain.repository.OccurrenceRepository;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Executions, their schedule positions and the obligations created at planning time. */
public final class RoomOccurrenceRepository implements OccurrenceRepository, ScheduleExecutions {
    private final AppDatabase database;
    private final OccurrenceDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public RoomOccurrenceRepository(AppDatabase database) {
        this.database = database;
        this.dao = database.occurrences();
        idQueries = new RoomIdQueries(database);
    }

    @Override public Map<TaskId, LocalDate> lastPlannedOn(List<TaskId> taskIds) {
        List<String> keys = new ArrayList<>();
        for (TaskId id : taskIds) keys.add(id.value);
        Map<TaskId, LocalDate> result = new HashMap<>();
        for (var row : idQueries.byId(keys, dao::lastPlannedOn))
            result.put(TaskId.of(row.taskId), LocalDate.parse(row.scheduledOn));
        return result;
    }

    @Override public void insertOccurrences(List<Occurrence> values) {
        List<OccurrenceEntity> rows = new ArrayList<>(values.size());
        for (Occurrence value : values) rows.add(mapper.toEntity(value));
        dao.insertOccurrences(rows);
    }

    @Override public void insertOccurrence(Occurrence value) {
        dao.insertOccurrence(mapper.toEntity(value));
    }
    @Override public void updateOccurrenceState(Occurrence value) {
        dao.updateOccurrenceState(value.id, value.state.storageCode(), TaskEntityMapper.nullableText(value.completedOn));
    }
    @Override public void markMissed(List<String> ids) {
        RoomIdQueries.write(ids, 0, batch -> {
            if (dao.markMissed(batch) != batch.size())
                throw new IllegalStateException("Rollover requires open executions");
        });
    }
    @Override public void harvestCondition(Occurrence value) {
        dao.harvestCondition(value.id, value.state.storageCode(), value.completedOn.toString(), value.sourceKey);
    }
    @Override public Occurrence findOccurrence(String id) {
        OccurrenceEntity value = dao.occurrence(id);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public Occurrence openOccurrence(TaskId taskId, TaskSlot slot) {
        OccurrenceEntity value = dao.openForTaskSlot(taskId.value, slot.storageCode,
                OccurrenceState.OPEN.storageCode());
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public Occurrence openOccurrence(TaskId taskId) {
        OccurrenceEntity value = dao.openForTask(taskId.value, OccurrenceState.OPEN.storageCode());
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public boolean hasOpenOccurrenceIncludingFlow(TaskId taskId, TaskSlot slot) {
        return dao.hasOpenOccurrenceIncludingFlow(taskId.value, slot.storageCode);
    }
    @Override public List<SettlementCandidate> settlementCandidates(LocalDate day) {
        List<SettlementCandidate> result = new ArrayList<>();
        for (var row : dao.settlementCandidates(day.toString()))
            result.add(new SettlementCandidate(mapper.toDomain(row.occurrence), row.preserved));
        return result;
    }
    @Override public List<Occurrence> openOccurrences() {
        return mapOccurrences(dao.occurrencesByState(OccurrenceState.OPEN.storageCode()));
    }

    @Override public MoveSource moveSource(TaskId task, TaskSlot from, TaskSlot to) {
        var row = dao.moveSource(task.value, from.storageCode, to.storageCode);
        return row == null ? null : new MoveSource(row.id, row.occupied);
    }

    @Override public List<Order> openOrders(TaskSlot slot) {
        List<Order> result = new ArrayList<>();
        for (var row : dao.openOrders(slot.storageCode))
            result.add(new Order(TaskId.of(row.taskId), row.unplacedId, row.firstRank, row.lastRank));
        return result;
    }

    @Override public void moveOpenOccurrence(String id, TaskSlot slot, int rank) {
        dao.moveOpenOccurrence(id, slot.storageCode, rank);
    }

    @Override public void rankOpenTask(TaskId task, TaskSlot slot, int rank) {
        dao.rankOpenTask(task.value, slot.storageCode, rank);
    }

    @Override public void rankOpenOccurrence(String id, int rank) {
        dao.rankOpenOccurrence(id, rank);
    }

    @Override public OpenWork openWork() {
        var open = new OpenWork();
        for (var row : dao.openWork())
            open.include(TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot),
                    LocalDate.parse(row.firstDate), row.lastOrder);
        return open;
    }
    @Override public List<Occurrence> planningOccurrences(LocalDate day) {
        return mapOccurrences(dao.planningOccurrences(day.toString()));
    }
    @Override public List<Occurrence> pendingAccumulatedCarries(LocalDate day) {
        return mapOccurrences(dao.pendingAccumulatedCarries(day.toString()));
    }
    @Override public Occurrence earliestOpenOccurrence(TaskId taskId) {
        OccurrenceEntity value = dao.earliestOccurrence(taskId.value,
                OccurrenceState.OPEN.storageCode());
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public Map<TaskId, ScheduleProjector.Input> scheduleInputs(List<TaskId> taskIds) {
        List<String> keys = new ArrayList<>();
        for (TaskId id : taskIds) keys.add(id.value);
        var states = harvestedStates();
        var batches = new RoomIdQueries(database, RoomIdQueries.LIMIT - states.size());
        Map<TaskId, ScheduleProjector.Input> result = new HashMap<>();
        for (var row : batches.byId(keys, ids -> dao.scheduleInputs(ids, states)))
            result.put(TaskId.of(row.taskId), new ScheduleProjector.Input(row.hasOpen,
                    row.scheduledOn == null ? null : LocalDate.parse(row.scheduledOn),
                    row.completedOn == null ? null : LocalDate.parse(row.completedOn)));
        return result;
    }

    @Override public List<Occurrence> completedOccurrences(LocalDate date) {
        List<String> states = harvestedStates();
        states.add(OccurrenceState.ENDED_FOR_TODAY.storageCode());
        return mapOccurrences(dao.completedOccurrences(states, date.toString()));
    }

    @Override public void insertComboObligations(List<ComboObligation> obligations) {
        List<ComboObligationEntity> values = new ArrayList<>();
        for (ComboObligation obligation : obligations) values.add(ComboObligationEntity.fromDomain(obligation));
        if (!values.isEmpty()) dao.insertComboObligations(values);
    }

    private static List<String> harvestedStates() {
        List<String> result = new ArrayList<>();
        result.add(OccurrenceState.COMPLETED.storageCode());
        result.add(OccurrenceState.HARVESTED_WITH_MISSED_STEPS.storageCode());
        return result;
    }
    private List<Occurrence> mapOccurrences(List<OccurrenceEntity> values) {
        List<Occurrence> result = new ArrayList<>();
        for (OccurrenceEntity value : values) result.add(mapper.toDomain(value));
        return result;
    }
}

package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class RoomTodayPlacementRepository implements TodayPlacementRepository {
    private final TodayPlacementDao dao;

    public RoomTodayPlacementRepository(TodayPlacementDao dao) {
        this.dao = dao;
    }

    @Override public TodayQueue.AccumulatedSlots endedSlots(LocalDate day) {
        var slots = new TodayQueue.AccumulatedSlots();
        for (var row : dao.endedSlots(day.toString()))
            slots.ended(row.taskId, TaskSlot.fromStorage(row.slot));
        return slots;
    }

    @Override public List<TaskResumption> resumptions() {
        return mapResumptions(dao.resumptions());
    }

    @Override public List<TaskResumption> stepResumptions(String occurrenceId) {
        return mapResumptions(dao.stepResumptions(occurrenceId));
    }

    private static List<TaskResumption> mapResumptions(List<TaskResumptionEntity> rows) {
        var result = new ArrayList<TaskResumption>();
        for (var row : rows) result.add(TaskResumption.fromStorage(
                TodayPlacement.Kind.valueOf(row.kind),
                row.ownerId, row.stepId, LocalDate.parse(row.resumeOn)));
        return result;
    }

    @Override public Set<String> preservedOccurrenceIds() {
        return new HashSet<>(dao.preservedOccurrenceIds());
    }

    @Override public void putResumptions(List<TaskResumption> values, LocalDate day) {
        if (values.isEmpty()) return;
        var rows = new ArrayList<TaskResumptionEntity>(values.size());
        for (var value : values)
            rows.add(new TaskResumptionEntity(value.kind().name(), value.ownerId(), value.stepId(),
                    value.resumeOn().toString()));
        dao.pruneResumptions(day.toString());
        dao.putResumptions(rows);
    }

    @Override public Set<String> hiddenToday(LocalDate day) {
        return new HashSet<>(dao.hiddenToday(day.toString()));
    }

    @Override public void setTodayHidden(
            TodayPlacement.Kind kind,
            String id, LocalDate day, boolean hidden) {
        String date = day.toString();
        if (hidden) {
            dao.deleteExpiredHiddenItems(date);
            dao.putHiddenItem(new TodayHiddenItemEntity(kind.name(), id, date));
        } else {
            dao.restoreHiddenItem(kind.name(), id, date);
        }
    }

    @Override public List<TodayPlacement> todayPlacements() {
        List<TodayPlacement> result = new ArrayList<>();
        for (TodayPlacementEntity e : dao.activeTodayPlacements())
            result.add(new TodayPlacement(
                    TodayPlacement.Kind.valueOf(e.kind),
                    e.id, LocalDate.parse(e.displayOn), TaskSlot.fromStorage(e.slot), e.position));
        return result;
    }

    @Override public void putTodayPlacements(List<TodayPlacement> placements) {
        List<TodayPlacementEntity> rows = new ArrayList<>(placements.size());
        for (TodayPlacement p : placements)
            rows.add(new TodayPlacementEntity(p.kind.name(), p.id, p.displayOn.toString(), p.slot.storageCode, p.position));
        dao.putTodayPlacements(rows);
    }

    @Override public void pruneTodayPlacements() {
        dao.pruneTodayPlacements();
    }
}

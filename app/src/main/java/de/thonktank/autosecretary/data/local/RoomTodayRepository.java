package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Room adapter for occurrences, materialization, rewards, combos and obligations. */
public final class RoomTodayRepository implements TodayRepository {
    private final TodayDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public RoomTodayRepository(AppDatabase database) {
        this.dao = database.today();
        idQueries = new RoomIdQueries(database);
    }

    @Override public List<TaskResumption> resumptions() {
        var result = new ArrayList<TaskResumption>();
        for (var row : dao.resumptions()) result.add(TaskResumption.fromStorage(
                TodayPlacement.Kind.valueOf(row.kind),
                row.ownerId, row.stepId, LocalDate.parse(row.resumeOn)));
        return result;
    }

    @Override public void putResumption(TaskResumption value, LocalDate day) {
        dao.pruneResumptions(day.toString());
        dao.putResumption(new TaskResumptionEntity(value.kind().name(), value.ownerId(), value.stepId(),
                value.resumeOn().toString()));
    }

    @Override public java.util.Set<String> hiddenToday(LocalDate day) {
        return new java.util.HashSet<>(dao.hiddenToday(day.toString()));
    }

    @Override public void setTodayHidden(
            de.thonktank.autosecretary.domain.model.TodayPlacement.Kind kind,
            String id, LocalDate day, boolean hidden) {
        String date = day.toString();
        if (hidden) {
            dao.deleteExpiredHiddenItems(date);
            dao.putHiddenItem(new TodayHiddenItemEntity(kind.name(), id, date));
        } else {
            dao.restoreHiddenItem(kind.name(), id, date);
        }
    }

    @Override public List<de.thonktank.autosecretary.domain.model.TodayPlacement> todayPlacements() {
        List<de.thonktank.autosecretary.domain.model.TodayPlacement> result = new ArrayList<>();
        for (TodayPlacementEntity e : dao.activeTodayPlacements())
            result.add(new de.thonktank.autosecretary.domain.model.TodayPlacement(
                    de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.valueOf(e.kind),
                    e.id, LocalDate.parse(e.displayOn), TaskSlot.fromStorage(e.slot), e.position));
        return result;
    }
    @Override public void putTodayPlacement(de.thonktank.autosecretary.domain.model.TodayPlacement p) {
        dao.putTodayPlacement(new TodayPlacementEntity(p.kind.name(), p.id,
                p.displayOn.toString(), p.slot.storageCode, p.position));
    }
    @Override public void deleteTodayPlacement(
            de.thonktank.autosecretary.domain.model.TodayPlacement.Kind kind, String id) {
        dao.deleteTodayPlacement(kind.name(), id);
    }
    @Override public void insertOccurrence(Occurrence value) {
        dao.insertOccurrence(mapper.toEntity(value));
    }
    @Override public void updateOccurrence(Occurrence value) {
        dao.updateOccurrence(mapper.toEntity(value));
    }
    @Override public void deleteOccurrence(String id) { dao.deleteOccurrence(id); }
    @Override public Occurrence findOccurrence(String id) {
        OccurrenceEntity value = dao.occurrence(id);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public Occurrence findOccurrence(TaskId taskId, LocalDate scheduledOn,
                                               TaskSlot slot) {
        OccurrenceEntity value = dao.occurrence(taskId.value, scheduledOn.toString(),
                slot.storageCode);
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public List<Occurrence> openOccurrences(TaskId taskId, LocalDate scheduledOn) {
        return mapOccurrences(dao.occurrences(taskId.value, scheduledOn.toString(),
                OccurrenceState.OPEN.storageCode()));
    }
    @Override public List<Occurrence> openOccurrences(TaskId taskId) {
        return mapOccurrences(dao.openOccurrencesForTask(taskId.value,
                OccurrenceState.OPEN.storageCode()));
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
    @Override public List<Occurrence> openOccurrences() {
        return mapOccurrences(dao.occurrencesByState(OccurrenceState.OPEN.storageCode()));
    }
    @Override public List<Occurrence> openOccurrences(TaskSlot slot) {
        return mapOccurrences(dao.occurrencesByStateAndSlot(OccurrenceState.OPEN.storageCode(),
                slot.storageCode));
    }
    @Override public List<Occurrence> planningOccurrences(LocalDate day) {
        return mapOccurrences(dao.planningOccurrences(day.toString()));
    }
    @Override public List<Occurrence> pendingAccumulatedCarries(LocalDate day) {
        return mapOccurrences(dao.pendingAccumulatedCarries(day.toString()));
    }
    @Override public List<Occurrence> allOccurrences() {
        return mapOccurrences(dao.allOccurrences());
    }
    @Override public List<Occurrence> occurrences(TaskId taskId) {
        return mapOccurrences(dao.occurrencesForTask(taskId.value));
    }
    @Override public Occurrence earliestOpenOccurrence(TaskId taskId) {
        OccurrenceEntity value = dao.earliestOccurrence(taskId.value,
                OccurrenceState.OPEN.storageCode());
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public Occurrence latestCompletedOccurrence(TaskId taskId) {
        OccurrenceEntity value = dao.latestCompletedOccurrence(taskId.value, harvestedStates());
        return value == null ? null : mapper.toDomain(value);
    }
    @Override public List<Occurrence> completedOccurrences(LocalDate date) {
        List<String> states = harvestedStates();
        states.add(OccurrenceState.ENDED_FOR_TODAY.storageCode());
        return mapOccurrences(dao.completedOccurrences(states, date.toString()));
    }
    @Override public void assignRewardBookings(String occurrenceStepId, String occurrenceId) {
        List<RewardAssignmentEntity> assignments = new ArrayList<>();
        for (String bookingId : dao.rewardBookingIds(occurrenceStepId))
            assignments.add(new RewardAssignmentEntity(bookingId, occurrenceId));
        if (!assignments.isEmpty()) dao.putRewardAssignments(assignments);
    }
    @Override public int xp() {
        StatsEntity value = dao.stats();
        return value == null ? 0 : value.xp;
    }
    @Override public void setXp(int xp) { dao.putStats(new StatsEntity(Math.max(0, xp))); }
    @Override public ComboProgress combo(String ownerId) {
        ComboEntity value = dao.combo(ownerId);
        return value == null ? null : combo(value);
    }
    @Override public void putCombo(ComboProgress value) {
        dao.putCombo(new ComboEntity(value.ownerId, value.taskId.value, value.kind.name(),
                value.points, value.settledThroughOn == null ? ""
                : value.settledThroughOn.toString()));
    }
    @Override public List<ComboProgress> combos() {
        List<ComboProgress> result = new ArrayList<>();
        for (ComboEntity value : dao.allCombos()) result.add(combo(value));
        return result;
    }
    @Override public void insertRewardBooking(RewardBooking value) {
        dao.insertRewardBooking(new RewardBookingEntity(value.id, value.transactionId,
                value.occurrenceId, value.occurrenceStepId, value.ownerId, value.kind.name(),
                value.target.name(), value.xpDelta, value.comboPointDelta,
                value.bookedOn.toString(), value.reversesBookingId, value.plannedXp));
    }
    @Override public long vesselXpForFlowStep(String runId, String ownerId) {
        return dao.vesselXpForFlowStep(runId, ownerId);
    }

    @Override public RewardBooking findRewardBooking(String id) {
        RewardBookingEntity value = dao.ledgerRewardBooking(id);
        return value == null ? null : booking(value);
    }

    @Override public boolean pruneTodayPlacements() {
        return dao.pruneTodayPlacements() > 0;
    }

    @Override public List<RewardBooking> rewardBookings(String occurrenceId) {
        return mapBookings(dao.rewardBookings(occurrenceId));
    }
    @Override public List<RewardBooking> rewardBookings(List<String> occurrenceIds) {
        if (occurrenceIds.isEmpty()) return new ArrayList<>();
        return mapBookings(idQueries.read(occurrenceIds, dao::rewardBookings,
                Comparator.comparing((RewardBookingEntity row) -> row.bookedOn)
                        .thenComparing(row -> row.id, RoomIdQueries::compareText)));
    }
    @Override public List<ComboObligation> openComboObligations() {
        return mapObligations(dao.openComboObligations());
    }

    @Override public List<ComboObligation> openComboObligations(String ownerId, TaskSlot slot) {
        return mapObligations(dao.openComboObligations(ownerId, slot.storageCode));
    }

    @Override public List<ComboObligation> resolvedComboObligations(String ownerId, TaskSlot slot,
                                                                   String occurrenceId, LocalDate resolvedOn) {
        return mapObligations(dao.resolvedComboObligations(ownerId, slot.storageCode,
                occurrenceId, resolvedOn.toString()));
    }

    private static List<ComboObligation> mapObligations(List<ComboObligationEntity> rows) {
        List<ComboObligation> result = new ArrayList<>(rows.size());
        for (ComboObligationEntity value : rows)
            result.add(new ComboObligation(value.id, value.ownerId, TaskId.of(value.taskId),
                    ComboProgress.Kind.valueOf(value.kind), TaskSlot.fromStorage(value.slot),
                    LocalDate.parse(value.scheduledOn), value.occurrenceId,
                    ComboObligation.State.valueOf(value.state),
                    value.resolvedOn == null ? null : LocalDate.parse(value.resolvedOn)));
        return result;
    }
    @Override public void insertComboObligations(List<ComboObligation> obligations) {
        List<ComboObligationEntity> values = new ArrayList<>();
        for (ComboObligation obligation : obligations) values.add(obligation(obligation));
        if (!values.isEmpty()) dao.insertComboObligations(values);
    }
    @Override public void updateComboObligation(ComboObligation value) {
        dao.updateComboObligation(obligation(value));
    }
    @Override public ComboDecayEvent comboDecayEvent(String ownerId, LocalDate eventOn) {
        ComboDecayEventEntity value = dao.comboDecayEvent(ownerId, eventOn.toString());
        return value == null ? null : new ComboDecayEvent(value.ownerId,
                LocalDate.parse(value.eventOn), value.bookingId);
    }
    @Override public void insertComboDecayEvent(ComboDecayEvent value) {
        dao.insertComboDecayEvent(new ComboDecayEventEntity(value.ownerId,
                value.eventOn.toString(), value.bookingId));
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
    private static ComboProgress combo(ComboEntity value) {
        return new ComboProgress(value.ownerId, TaskId.of(value.taskId),
                ComboProgress.Kind.valueOf(value.kind), Math.max(0, value.points),
                value.settledThroughOn.isEmpty() ? null : LocalDate.parse(value.settledThroughOn));
    }
    private static List<RewardBooking> mapBookings(List<RewardBookingEntity> values) {
        List<RewardBooking> result = new ArrayList<>();
        for (RewardBookingEntity value : values) result.add(booking(value));
        return result;
    }

    private static RewardBooking booking(RewardBookingEntity value) {
        return new RewardBooking(value.id, value.transactionId, value.occurrenceId,
                    value.occurrenceStepId, value.ownerId, RewardBooking.Kind.valueOf(value.kind),
                    RewardBooking.Target.valueOf(value.target), value.xpDelta,
                    value.comboPointDelta, LocalDate.parse(value.bookedOn),
                    value.reversesBookingId, value.plannedXp);
    }
    private static ComboObligationEntity obligation(ComboObligation value) {
        return new ComboObligationEntity(value.id, value.ownerId, value.taskId.value,
                value.kind.name(), value.slot.storageCode, value.scheduledOn.toString(),
                value.occurrenceId, value.state.name(),
                value.resolvedOn == null ? null : value.resolvedOn.toString());
    }
}

package de.thonktank.autosecretary.data.local;

import androidx.sqlite.db.SimpleSQLiteQuery;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.ComboDecayRepository;
import de.thonktank.autosecretary.domain.repository.RewardRepository;
import de.thonktank.autosecretary.domain.repository.StepRewardTransfer;
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Balances, bookings and resolution of attendance obligations. */
public final class RoomRewardRepository implements RewardRepository, StepRewardTransfer, ComboDecayRepository {
    private static final List<String> ALL_SLOTS = java.util.Arrays.stream(TaskSlot.values())
            .map(slot -> slot.storageCode).collect(java.util.stream.Collectors.toList());
    private final AppDatabase database;
    private final RewardDao dao;
    private final RoomIdQueries idQueries;
    private final RoomIdQueries runOwnerQueries;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public List<LoadTaskHistory.Entry> taskHistory(TaskId task, LocalDate start, LocalDate endExclusive) {
        var result = new ArrayList<LoadTaskHistory.Entry>();
        for (var row : dao.taskHistory(task.value, start.toString(), endExclusive.toString())) {
            result.add(new LoadTaskHistory.Entry(LocalDate.parse(row.scheduledOn), row.slot,
                    row.stepOwner, row.label, row.done));
        }
        return result;
    }

    public RoomRewardRepository(AppDatabase database) {
        this.database = database;
        this.dao = database.rewards();
        idQueries = new RoomIdQueries(database);
        runOwnerQueries = new RoomIdQueries(database, RoomIdQueries.LIMIT / 2);
    }

    @Override public void moveStepAccount(String templateId, TaskId target) {
        requireTransaction();
        dao.moveStepAccount(ComboProgress.stepOwner(templateId), target.value);
    }

    @Override public void assignRewardBookings(String occurrenceStepId, String occurrenceId) {
        requireTransaction();
        dao.assignRewardBookings(occurrenceStepId, occurrenceId);
    }
    @Override public int xp() {
        StatsEntity value = dao.stats();
        return value == null ? 0 : value.xp;
    }
    @Override public void settle(RewardSettlement settlement) {
        requireTransaction();
        if (!settlement.opened.isEmpty()) {
            List<ComboEntity> accounts = new ArrayList<>(settlement.opened.size());
            for (var account : settlement.opened) accounts.add(entity(account));
            dao.insertCombos(accounts);
        }
        for (var account : settlement.updated) updateCombo(account);
        if (settlement.totalXp != null) dao.putStats(new StatsEntity(settlement.totalXp));
        if (!settlement.bookings.isEmpty()) {
            List<RewardBookingEntity> entries = new ArrayList<>(settlement.bookings.size());
            for (var booking : settlement.bookings) entries.add(RewardBookingEntity.fromDomain(booking));
            dao.insertRewardBookings(entries);
        }
    }

    @Override public void updateCombo(ComboProgress value) {
        requireTransaction();
        if (dao.updateCombo(value.ownerId, value.taskId.value, value.kind.name(), value.points, settledDay(value)) != 1)
            throw new IllegalStateException("Combo account disappeared or changed");
    }

    private void requireTransaction() {
        if (!database.inTransaction()) throw new IllegalStateException("Rewards require an execution transaction");
    }
    @Override public ComboProgress combo(String ownerId) {
        ComboEntity value = dao.combo(ownerId);
        return value == null ? null : combo(value);
    }
    @androidx.annotation.VisibleForTesting
    public void putCombo(ComboProgress value) {
        dao.putCombo(entity(value));
    }

    private static ComboEntity entity(ComboProgress value) {
        return new ComboEntity(value.ownerId, value.taskId.value, value.kind.name(), value.points, settledDay(value));
    }

    private static String settledDay(ComboProgress value) {
        return value.settledThroughOn == null ? "" : value.settledThroughOn.toString();
    }

    @Override public List<ComboProgress> combosFor(List<String> owners) {
        List<ComboProgress> result = new ArrayList<>();
        for (ComboEntity value : idQueries.byId(owners, dao::combosFor)) result.add(combo(value));
        return result;
    }
    @Override public Map<String, Long> vesselXpForFlowSteps(Map<String, String> ownersByRun) {
        Map<String, Long> totals = new HashMap<>();
        for (RewardDao.FlowBalance row : runOwnerQueries.byId(new ArrayList<>(ownersByRun.keySet()),
                ids -> flowBalances(ids, ownersByRun))) totals.put(row.runId, row.xp);
        return totals;
    }

    // Bind exact pairs. Independent IN lists would match other steps of the same runs.
    private List<RewardDao.FlowBalance> flowBalances(List<String> runIds, Map<String, String> ownersByRun) {
        List<String> args = new ArrayList<>();
        for (String id : runIds) {
            args.add(id);
            args.add(ownersByRun.get(id));
        }
        String pairs = String.join(",", Collections.nCopies(runIds.size(), "(?,?)"));
        return dao.flowBalances(new SimpleSQLiteQuery(
                "WITH requested(runId, owner) AS (VALUES " + pairs + ") "
                + "SELECT runId, (SELECT COALESCE(SUM(xpDelta),0) FROM occurrences o "
                + "CROSS JOIN reward_bookings rb INDEXED BY index_reward_bookings_effectiveOccurrenceId "
                + "ON rb.effectiveOccurrenceId=o.id "
                + "WHERE o.flowRunId=requested.runId AND rb.ownerId=requested.owner AND rb.target='VESSEL') AS xp "
                + "FROM requested ORDER BY runId", args.toArray()));
    }

    @Override public RewardBooking findRewardBooking(String id) {
        RewardBookingEntity value = dao.ledgerRewardBooking(id);
        return value == null ? null : booking(value);
    }

    @Override public RewardBooking activeStepOriginal(OccurrenceStep step) {
        var row = dao.activeStepOriginal(step.occurrenceId, step.id);
        return row == null ? null : booking(row);
    }

    @Override public RewardLedger.StepBalance stepBalance(OccurrenceStep step) {
        var row = dao.stepBalance(step.occurrenceId, step.id);
        return new RewardLedger.StepBalance(row.xp, row.combo, row.plannedXp);
    }

    @Override public Map<String, Long> historyXp(List<String> ids) {
        Map<String, Long> result = new HashMap<>();
        for (var row : idQueries.byId(ids, dao::historyXp)) result.put(row.occurrenceId, row.xp);
        return result;
    }

    @Override public Map<String, RewardLedger.Display> displayRewards(List<String> occurrenceIds) {
        Map<String, CardTotals> totals = new HashMap<>();
        for (var row : idQueries.byId(occurrenceIds, dao::displayRewards))
            totals.computeIfAbsent(row.occurrenceId, ignored -> new CardTotals()).add(row);
        Map<String, RewardLedger.Display> result = new HashMap<>();
        totals.forEach((id, card) -> result.put(id, card.display()));
        return result;
    }

    private static final class CardTotals {
        long vessel, collected;
        final Map<String, Integer> earned = new HashMap<>();
        final Map<String, Integer> plans = new HashMap<>();

        void add(RewardDao.DisplayRow row) {
            vessel += row.vessel;
            collected += row.collected;
            if (row.stepId == null) return;
            // Keep the ledger's int addition for individual steps, wide sums for the whole vessel.
            earned.put(row.stepId, (int) row.vessel);
            if (row.plannedXp != null) plans.put(row.stepId, row.plannedXp);
        }

        RewardLedger.Display display() {
            return new RewardLedger.Display(vessel, collected, earned, plans);
        }
    }

    @Override public Map<String, RewardLedger.StepPreview> stepPreviews(List<String> stepIds) {
        Map<String, RewardLedger.StepPreview> previews = new HashMap<>();
        for (var row : idQueries.byId(stepIds, dao::stepPreviews))
            previews.put(row.stepId, new RewardLedger.StepPreview(
                    new RewardLedger.StepBalance(row.xp, row.combo, row.plannedXp), row.active));
        return previews;
    }

    @Override public long vesselXp(String occurrenceId) {
        return dao.vesselXp(occurrenceId);
    }

    @Override public RewardLedger.HarvestBalance harvestBalance(String occurrenceId) {
        var row = dao.harvestBalance(occurrenceId);
        return row == null ? RewardLedger.EMPTY.balance
                : new RewardLedger.HarvestBalance(row.vessel, row.collected, row.completionId);
    }

    @Override public Map<String, RewardLedger> completionLedgers(List<String> occurrenceIds) {
        Map<String, CompletionTotals> totals = new HashMap<>();
        for (var row : idQueries.byId(occurrenceIds, dao::completionLedgers))
            totals.computeIfAbsent(row.occurrenceId, ignored -> new CompletionTotals()).add(row);
        Map<String, RewardLedger> result = new HashMap<>();
        totals.forEach((id, total) -> result.put(id, total.ledger()));
        return result;
    }

    private static final class CompletionTotals {
        long vessel, collected;
        String completionId;
        final Map<String, RewardLedger.StepBalance> steps = new HashMap<>();
        final Map<String, LocalDate> activeDays = new HashMap<>();

        void add(RewardDao.CompletionRow row) {
            vessel += row.vessel;
            collected += row.collected;
            if (row.activeDay != null) activeDays.put(row.stepId, LocalDate.parse(row.activeDay));
            if (row.stepId == null) completionId = row.completionId;
            else steps.put(row.stepId, new RewardLedger.StepBalance((int) row.vessel, row.combo, row.plannedXp));
        }

        RewardLedger ledger() {
            return new RewardLedger(new RewardLedger.HarvestBalance(vessel, collected, completionId),
                    steps, activeDays);
        }
    }

    @androidx.annotation.VisibleForTesting
    public List<RewardBooking> rewardBookings(String occurrenceId) {
        return mapBookings(dao.rewardBookings(occurrenceId));
    }
    @androidx.annotation.VisibleForTesting
    public List<RewardBooking> rewardBookings(List<String> occurrenceIds) {
        if (occurrenceIds.isEmpty()) return new ArrayList<>();
        return mapBookings(idQueries.read(occurrenceIds, dao::rewardBookings,
                Comparator.comparing((RewardBookingEntity row) -> row.bookedOn)
                        .thenComparing(row -> row.id, RoomIdQueries::compareText)));
    }
    @Override public List<ComboObligation> firstOpenObligations(LocalDate before) {
        return mapObligations(dao.firstOpenObligations(before.toString()));
    }

    @Override public Map<String, List<LocalDate>> openObligationDates(LocalDate through) {
        Map<String, List<LocalDate>> dates = new HashMap<>();
        for (var row : dao.openObligationDates(through.toString()))
            dates.computeIfAbsent(row.ownerId, ignored -> new ArrayList<>()).add(LocalDate.parse(row.scheduledOn));
        return dates;
    }

    @androidx.annotation.VisibleForTesting
    public List<ComboObligation> openComboObligations() {
        return mapObligations(dao.openComboObligations());
    }

    @Override public Map<String, Occurrence> scheduledOrigins(List<String> ids) {
        Map<String, Occurrence> origins = new HashMap<>();
        for (var row : idQueries.byId(ids, dao::scheduledOrigins))
            origins.put(row.executionId, mapper.toDomain(row.origin));
        return origins;
    }

    @Override public void resolveAssignedObligations(List<String> owners, String occurrenceId,
                                                     TaskSlot collapseSlot, LocalDate resolvedOn) {
        requireTransaction();
        // Reserve the day, execution and either all slots or the original slot.
        int reserved = 2 + (collapseSlot == null ? ALL_SLOTS.size() : 1);
        RoomIdQueries.write(owners, reserved, ids -> {
            if (collapseSlot == null)
                dao.resolveDirectObligations(ids, ALL_SLOTS, occurrenceId, resolvedOn.toString());
            else
                dao.resolveCollapsedObligations(ids, occurrenceId, collapseSlot.storageCode, resolvedOn.toString());
        });
    }

    @Override public void reopenObligations(String ownerId, String occurrenceId, LocalDate resolvedOn) {
        requireTransaction();
        dao.reopenObligations(ownerId, ALL_SLOTS, occurrenceId, resolvedOn.toString());
    }

    private static List<ComboObligation> mapObligations(List<ComboObligationEntity> rows) {
        List<ComboObligation> result = new ArrayList<>(rows.size());
        for (ComboObligationEntity value : rows) result.add(value.toDomain());
        return result;
    }
    @Override public List<ComboDecayPeriod> pendingDecayPeriods(List<ComboDecayPeriod> candidates) {
        requireTransaction();
        return RoomDecayPeriods.pending(dao, candidates);
    }
    @androidx.annotation.VisibleForTesting
    public ComboDecayEvent comboDecayEvent(String ownerId, LocalDate eventOn) {
        ComboDecayEventEntity value = dao.comboDecayEvent(ownerId, eventOn.toString());
        return value == null ? null : new ComboDecayEvent(value.ownerId,
                LocalDate.parse(value.eventOn), value.bookingId);
    }
    @Override public void recordDecay(String ownerId, LocalDate eventOn, RewardBooking deduction) {
        requireTransaction();
        ComboDecayEvent value = ComboDecayEvent.evaluated(ownerId, eventOn, deduction);
        if (deduction != null) dao.insertRewardBooking(RewardBookingEntity.fromDomain(deduction));
        dao.insertComboDecayEvent(new ComboDecayEventEntity(value.ownerId,
                value.eventOn.toString(), value.bookingId));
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
                    value.effectiveOccurrenceId, value.occurrenceStepId, value.ownerId, RewardBooking.Kind.valueOf(value.kind),
                    RewardBooking.Target.valueOf(value.target), value.xpDelta,
                    value.comboPointDelta, LocalDate.parse(value.bookedOn),
                    value.reversesBookingId, value.plannedXp);
    }
}

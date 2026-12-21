package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.RawQuery;
import androidx.sqlite.db.SupportSQLiteQuery;

import java.util.List;

@Dao
public interface RewardDao {
    class PlannedEntry {
        public String scheduledOn, slot, stepOwner, label;
        public boolean done;
    }

    // Keep a single row per planned slot/owner even when carry-forward copies exist.
    // RESOLVED alone includes partial results. Only a completed step counts here.
    @Query("SELECT b.scheduledOn, b.slot, CASE WHEN b.kind='STEP' THEN b.ownerId END AS stepOwner, "
            + "(SELECT s.text FROM occurrence_steps s WHERE s.occurrenceId=b.occurrenceId "
            + "AND s.comboOwnerId=b.ownerId ORDER BY s.position LIMIT 1) AS label, "
            + "CASE WHEN b.kind='TASK' THEN o.completedOn=b.scheduledOn ELSE "
            + "b.resolvedOn=b.scheduledOn AND EXISTS (SELECT 1 FROM occurrence_steps s "
            + "WHERE s.occurrenceId=b.occurrenceId AND s.comboOwnerId=b.ownerId AND s.done=1) END AS done "
            + "FROM combo_obligations b JOIN occurrences o ON o.id=b.occurrenceId "
            + "WHERE b.taskId=:task AND b.scheduledOn>=:start AND b.scheduledOn<:endExclusive "
            + "AND b.kind IN ('TASK','STEP') ORDER BY b.scheduledOn, b.slot, b.ownerId")
    List<PlannedEntry> taskHistory(String task, String start, String endExclusive);

    @Insert(onConflict = OnConflictStrategy.REPLACE) void putStats(StatsEntity stats);
    @Query("SELECT * FROM stats WHERE id = 1") StatsEntity stats();
    @Insert void insertCombos(List<ComboEntity> accounts);
    @Query("UPDATE combo_progress SET points=:points, settledThroughOn=:day "
            + "WHERE ownerId=:owner AND taskId=:task AND kind=:kind")
    int updateCombo(String owner, String task, String kind, int points, String day);
    // Seed data for tests and the isolated card prototype.
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putCombo(ComboEntity combo);
    @Query("SELECT * FROM combo_progress WHERE ownerId = :ownerId LIMIT 1")
    ComboEntity combo(String ownerId);
    @Query("SELECT * FROM combo_progress WHERE ownerId IN (:owners) ORDER BY ownerId")
    List<ComboEntity> combosFor(List<String> owners);
    @Query("SELECT * FROM combo_progress") List<ComboEntity> allCombos();
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertRewardBooking(RewardBookingEntity booking);
    @Insert void insertRewardBookings(List<RewardBookingEntity> bookings);
    @Query("SELECT * FROM reward_bookings WHERE id = :id LIMIT 1")
    RewardBookingEntity ledgerRewardBooking(String id);
    final class FlowBalance {
        public String runId;
        public long xp;
    }

    @RawQuery List<FlowBalance> flowBalances(SupportSQLiteQuery query);
    @Query("UPDATE combo_progress SET taskId=:target WHERE ownerId=:owner AND taskId!=:target")
    void moveStepAccount(String owner, String target);
    @Query("UPDATE reward_bookings SET effectiveOccurrenceId=:occurrenceId WHERE occurrenceStepId=:occurrenceStepId")
    void assignRewardBookings(String occurrenceStepId, String occurrenceId);
    // Match RewardLedger's last unreversed original. A reversal can sort before it,
    // and only a reversal on this same effective occurrence suppresses the original.
    // Without the step index SQLite can scan every non-reversal in the database.
    String STEP_VESSEL = " FROM reward_bookings b INDEXED BY index_reward_bookings_occurrenceStepId "
            + "WHERE b.occurrenceStepId=:stepId "
            + "AND b.effectiveOccurrenceId=:occurrenceId AND b.target='VESSEL' ";

    String ACTIVE_ORIGINAL = "b.reversesBookingId IS NULL AND NOT EXISTS ("
            + "SELECT 1 FROM reward_bookings r WHERE r.reversesBookingId=b.id "
            + "AND r.effectiveOccurrenceId=b.effectiveOccurrenceId)";

    @Query("SELECT b.*" + STEP_VESSEL + "AND " + ACTIVE_ORIGINAL + " ORDER BY b.bookedOn DESC,b.id DESC LIMIT 1")
    RewardBookingEntity activeStepOriginal(String occurrenceId, String stepId);

    final class StepBalanceRow {
        public int xp;
        public int combo;
        public Integer plannedXp;
    }

    // Reversals and orphan adjustments contribute signed deltas and can retain the plan.
    @Query("SELECT COALESCE(SUM(b.xpDelta),0) AS xp, COALESCE(SUM(b.comboPointDelta),0) AS combo, "
            + "(SELECT b.plannedXp" + STEP_VESSEL + "AND b.plannedXp IS NOT NULL "
            + "ORDER BY b.bookedOn DESC,b.id DESC LIMIT 1) AS plannedXp" + STEP_VESSEL)
    StepBalanceRow stepBalance(String occurrenceId, String stepId);

    final class HistoryBalance {
        public String occurrenceId;
        public long xp;
    }

    @Query("SELECT effectiveOccurrenceId AS occurrenceId, SUM(xpDelta) AS xp FROM reward_bookings "
            + "WHERE effectiveOccurrenceId IN (:ids) AND target='HEAD' GROUP BY effectiveOccurrenceId")
    List<HistoryBalance> historyXp(List<String> ids);

    final class DisplayRow {
        public String occurrenceId;
        public String stepId;
        public long vessel;
        public long collected;
        public Integer plannedXp;
    }

    // The common single plan is already in the group. For multiple plans use an indexed scalar
    // lookup on API 26. Display includes HEAD plans, corrections do not.
    String LAST_PLAN = "SELECT p.plannedXp FROM reward_bookings p INDEXED BY index_reward_bookings_occurrenceStepId "
            + "WHERE p.occurrenceStepId=b.occurrenceStepId AND p.effectiveOccurrenceId=b.effectiveOccurrenceId "
            + "AND p.plannedXp IS NOT NULL ";
    String NEWEST = "ORDER BY p.bookedOn DESC,p.id DESC LIMIT 1";

    String HARVEST_TOTALS = "SUM(CASE WHEN b.target='VESSEL' THEN b.xpDelta ELSE 0 END) AS vessel, "
            + "SUM(CASE WHEN b.kind='PARTIAL_HARVEST' AND b.plannedXp>0 THEN b.plannedXp ELSE 0 END) AS collected, ";
    String BY_EXECUTION_STEP = "FROM reward_bookings b WHERE b.effectiveOccurrenceId IN (:occurrenceIds) "
            + "GROUP BY b.effectiveOccurrenceId,b.occurrenceStepId";

    @Query("SELECT b.effectiveOccurrenceId AS occurrenceId, b.occurrenceStepId AS stepId, "
            + HARVEST_TOTALS
            + "CASE WHEN b.occurrenceStepId IS NULL THEN NULL WHEN COUNT(b.plannedXp)<=1 THEN MAX(b.plannedXp) "
            + "ELSE ("
            + LAST_PLAN + NEWEST + ") END AS plannedXp "
            + BY_EXECUTION_STEP)
    List<DisplayRow> displayRewards(List<String> occurrenceIds);

    class HarvestRow {
        public long vessel;
        public long collected;
        public String completionId;
    }

    final class CompletionRow extends HarvestRow {
        public String occurrenceId;
        public String stepId;
        public int combo;
        public Integer plannedXp;
        public String activeDay;
    }

    // Only the step-less group can hold a completion. Resolve ties by the same BINARY
    // order as single-step undo. A reversal in another execution does not cancel it.
    String COMPLETION_ID = "(SELECT c.id FROM reward_bookings c INDEXED BY index_reward_bookings_effectiveOccurrenceId "
            + "WHERE c.effectiveOccurrenceId=b.effectiveOccurrenceId AND c.occurrenceStepId IS NULL "
            + "AND c.target='HEAD' AND c.kind NOT IN ('PARTIAL_HARVEST','COMBO_DECAY') "
            + "AND c.reversesBookingId IS NULL AND NOT EXISTS (SELECT 1 FROM reward_bookings r "
            + "WHERE r.reversesBookingId=c.id AND r.effectiveOccurrenceId=c.effectiveOccurrenceId) "
            + "ORDER BY c.bookedOn DESC,c.id DESC LIMIT 1)";

    @Query("SELECT " + HARVEST_TOTALS + COMPLETION_ID + " AS completionId "
            + "FROM reward_bookings b WHERE b.effectiveOccurrenceId=:occurrenceId GROUP BY b.effectiveOccurrenceId")
    HarvestRow harvestBalance(String occurrenceId);

    // Settlement needs the day of the last surviving vessel original per step.
    // The last non-null plan survives reversal and is independent of that day.
    @Query("SELECT b.effectiveOccurrenceId AS occurrenceId, b.occurrenceStepId AS stepId, "
            + HARVEST_TOTALS
            + "CASE WHEN b.occurrenceStepId IS NULL THEN " + COMPLETION_ID + " END AS completionId, "
            + "SUM(CASE WHEN b.target='VESSEL' THEN b.comboPointDelta ELSE 0 END) AS combo, "
            + "MAX(CASE WHEN b.target='VESSEL' AND " + ACTIVE_ORIGINAL + " THEN b.bookedOn END) AS activeDay, "
            + "CASE WHEN b.occurrenceStepId IS NULL THEN NULL "
            + "WHEN COUNT(b.plannedXp)<=1 THEN MAX(CASE WHEN b.target='VESSEL' THEN b.plannedXp END) "
            + "ELSE (" + LAST_PLAN + "AND p.target='VESSEL' " + NEWEST + ") END AS plannedXp "
            + BY_EXECUTION_STEP)
    List<CompletionRow> completionLedgers(List<String> occurrenceIds);

    final class PreviewRow {
        public String stepId;
        public int xp;
        public int combo;
        public Integer plannedXp;
        public boolean active;
    }

    @Query("SELECT b.occurrenceStepId AS stepId, SUM(b.xpDelta) AS xp, SUM(b.comboPointDelta) AS combo, "
            + "MAX(CASE WHEN " + ACTIVE_ORIGINAL + " THEN 1 ELSE 0 END) AS active, "
            + "CASE WHEN COUNT(b.plannedXp)<=1 THEN MAX(b.plannedXp) ELSE ("
            + LAST_PLAN + "AND p.target='VESSEL' " + NEWEST + ") END AS plannedXp "
            + "FROM reward_bookings b INDEXED BY index_reward_bookings_occurrenceStepId "
            + "JOIN occurrence_steps s ON s.id=b.occurrenceStepId AND s.occurrenceId=b.effectiveOccurrenceId "
            + "WHERE b.occurrenceStepId IN (:stepIds) AND b.target='VESSEL' "
            + "GROUP BY b.occurrenceStepId,b.effectiveOccurrenceId")
    List<PreviewRow> stepPreviews(List<String> stepIds);

    @Query("SELECT COALESCE(SUM(xpDelta),0) FROM reward_bookings "
            + "WHERE effectiveOccurrenceId=:occurrenceId AND target='VESSEL'")
    long vesselXp(String occurrenceId);

    @Query("SELECT * FROM reward_bookings WHERE effectiveOccurrenceId=:occurrenceId ORDER BY bookedOn,id")
    List<RewardBookingEntity> rewardBookings(String occurrenceId);
    @Query("SELECT * FROM reward_bookings WHERE effectiveOccurrenceId IN (:occurrenceIds) ORDER BY bookedOn,id")
    List<RewardBookingEntity> rewardBookings(List<String> occurrenceIds);

    @Query("SELECT * FROM combo_obligations WHERE state='OPEN'")
    List<ComboObligationEntity> openComboObligations();
    // Retain every tie on the first day. Slot priority and the final ID tie-break belong to the domain.
    @Query("WITH earliest AS (SELECT ownerId, MIN(scheduledOn) AS due FROM combo_obligations "
            + "WHERE state='OPEN' AND scheduledOn<:before GROUP BY ownerId) "
            + "SELECT o.* FROM earliest e CROSS JOIN combo_obligations o "
            + "WHERE o.state='OPEN' AND o.ownerId=e.ownerId AND o.scheduledOn=e.due")
    List<ComboObligationEntity> firstOpenObligations(String before);

    class OpenDate {
        public String ownerId, scheduledOn;
    }

    @Query("SELECT DISTINCT ownerId, scheduledOn FROM combo_obligations "
            + "WHERE state='OPEN' AND scheduledOn<=:through ORDER BY ownerId, scheduledOn")
    List<OpenDate> openObligationDates(String through);

    class OriginRow {
        public String executionId;
        @Embedded public OccurrenceEntity origin;
    }

    // UNION stops cycles independently per execution. Only a terminal row can resolve attendance.
    // Unknown legacy kinds decode as SCHEDULED, just as in OccurrenceKind.fromStorage.
    String PREDECESSOR = "CASE WHEN o.kind NOT IN ('CONDITION','FLOW_STEP') "
            + "AND substr(o.sourceKey,1,6)='carry:' THEN substr(o.sourceKey,7) END ";
    @Query("WITH RECURSIVE chain(executionId,taskId,scheduledOn,id,parentId) AS ("
            + "SELECT o.id,o.taskId,o.scheduledOn,o.id," + PREDECESSOR
            + "FROM occurrences o WHERE o.id IN (:ids) UNION "
            + "SELECT c.executionId,c.taskId,c.scheduledOn,o.id," + PREDECESSOR
            + "FROM chain c JOIN occurrences o ON o.id=c.parentId "
            + "WHERE o.taskId=c.taskId AND o.scheduledOn=c.scheduledOn) "
            + "SELECT c.executionId,o.* FROM chain c JOIN occurrences o ON o.id=c.id "
            + "WHERE c.parentId IS NULL ORDER BY c.executionId")
    List<OriginRow> scheduledOrigins(List<String> ids);

    String RESOLVE_OPEN = "UPDATE combo_obligations SET state='RESOLVED', resolvedOn=:day "
            + "WHERE state='OPEN' AND ownerId IN (:owners) ";

    // Bind the index prefix through occurrenceId even after the execution changed slots.
    String DIRECT_BINDING = "AND slot IN (:slots) AND occurrenceId=:occurrenceId";

    @Query(RESOLVE_OPEN + DIRECT_BINDING)
    void resolveDirectObligations(List<String> owners, List<String> slots, String occurrenceId, String day);

    @Query(RESOLVE_OPEN + "AND (occurrenceId=:occurrenceId OR slot=:collapseSlot)")
    void resolveCollapsedObligations(List<String> owners, String occurrenceId, String collapseSlot, String day);

    @Query("UPDATE combo_obligations SET state='OPEN', resolvedOn=NULL "
            + "WHERE state='RESOLVED' AND ownerId=:ownerId " + DIRECT_BINDING + " AND resolvedOn=:day")
    void reopenObligations(String ownerId, List<String> slots, String occurrenceId, String day);

    @Query("SELECT * FROM combo_obligations WHERE occurrenceId=:occurrenceId AND ownerId=:ownerId "
            + "AND slot IN (:slots) AND state='RESOLVED' AND resolvedOn=:resolvedOn")
    List<ComboObligationEntity> resolvedComboObligations(String ownerId, List<String> slots,
                                                        String occurrenceId, String resolvedOn);
    @RawQuery android.database.Cursor decayReceipts(SupportSQLiteQuery query);
    @Query("SELECT * FROM combo_decay_events WHERE ownerId = :ownerId "
            + "AND eventOn = :eventOn LIMIT 1")
    ComboDecayEventEntity comboDecayEvent(String ownerId, String eventOn);
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertComboDecayEvent(ComboDecayEventEntity event);
}

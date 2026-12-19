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
public interface TodayDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertOccurrences(List<OccurrenceEntity> rows);
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertOccurrence(OccurrenceEntity value);
    @Query("UPDATE occurrences SET state=:state, completedOn=:day WHERE id=:id")
    void updateOccurrenceState(String id, String state, String day);
    @Query("UPDATE occurrences SET state=:state, completedOn=:day, kind='CONDITION', sourceKey=:source "
            + "WHERE id=:id")
    void harvestCondition(String id, String state, String day, String source);
    @Query("DELETE FROM occurrences WHERE id = :id") void deleteOccurrence(String id);
    @Query("SELECT * FROM occurrences WHERE id = :id LIMIT 1") OccurrenceEntity occurrence(String id);
    class MoveSource {
        public String id;
        public boolean occupied;
    }

    @Query("SELECT o.id, EXISTS(SELECT 1 FROM occurrences target WHERE target.taskId=o.taskId "
            + "AND target.slot=:targetSlot AND target.scheduledOn=o.scheduledOn) AS occupied "
            + "FROM occurrences o WHERE o.taskId=:taskId AND o.slot=:sourceSlot AND o.state='OPEN' "
            + "AND o.kind!='FLOW_STEP' ORDER BY o.scheduledOn LIMIT 1")
    MoveSource moveSource(String taskId, String sourceSlot, String targetSlot);

    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND state = :state "
            + "AND kind != 'FLOW_STEP' LIMIT 1")
    OccurrenceEntity openForTask(String taskId, String state);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND slot = :slot "
            + "AND state = :state AND kind != 'FLOW_STEP' ORDER BY scheduledOn LIMIT 1")
    OccurrenceEntity openForTaskSlot(String taskId, String slot, String state);
    @Query("SELECT EXISTS(SELECT 1 FROM occurrences WHERE taskId=:taskId AND slot=:slot AND state='OPEN')")
    boolean hasOpenOccurrenceIncludingFlow(String taskId, String slot);

    class SettlementRow {
        @Embedded public OccurrenceEntity occurrence;
        public boolean preserved;
    }

    // Keep every possible source of work. The domain still evaluates actual progress, reversals
    // and resumptions, and the transaction runner reconciles timers even without any earnings.
    @Query("SELECT o.*, EXISTS (SELECT 1 FROM task_resumptions r "
            + "WHERE r.kind='OCCURRENCE' AND r.ownerId=o.id) AS preserved "
            + "FROM occurrences o WHERE o.state='OPEN' AND o.kind!='FLOW_STEP' "
            + "AND o.scheduledOn<:day AND ("
            + "EXISTS (SELECT 1 FROM reward_bookings b WHERE b.effectiveOccurrenceId=o.id) "
            + "OR EXISTS (SELECT 1 FROM occurrence_steps s WHERE s.occurrenceId=o.id AND ("
            + "EXISTS (SELECT 1 FROM repetition_results r WHERE r.stepId=s.id) "
            + "OR EXISTS (SELECT 1 FROM timer_sessions t WHERE t.stepId=s.id)))) "
            + "ORDER BY o.rowid")
    List<SettlementRow> settlementCandidates(String day);

    @Query("SELECT * FROM occurrences WHERE state = :state")
    List<OccurrenceEntity> occurrencesByState(String state);

    class OpenOrder {
        public String taskId, unplacedId;
        public int firstRank, lastRank;
    }

    // Read after the placement mutation. A backlog shares one rank only while its task
    // has a placement in this slot. Former placements need a stable, individual tail.
    @Query("SELECT o.taskId, CASE WHEN s.id IS NULL THEN o.id END AS unplacedId, "
            + "MIN(o.sortOrder) AS firstRank, MAX(o.sortOrder) AS lastRank "
            + "FROM occurrences o LEFT JOIN task_schedule_entries s ON s.taskId=o.taskId AND s.slot=o.slot "
            + "WHERE o.state='OPEN' AND o.slot=:slot GROUP BY o.taskId, unplacedId "
            + "ORDER BY firstRank, MIN(o.scheduledOn), unplacedId")
    List<OpenOrder> openOrders(String slot);

    @Query("UPDATE occurrences SET slot=:slot, sortOrder=:rank WHERE id=:id AND state='OPEN'")
    void moveOpenOccurrence(String id, String slot, int rank);
    @Query("UPDATE occurrences SET sortOrder=:rank WHERE taskId=:taskId AND slot=:slot "
            + "AND state='OPEN' AND sortOrder!=:rank")
    void rankOpenTask(String taskId, String slot, int rank);
    @Query("UPDATE occurrences SET sortOrder=:rank WHERE id=:id AND state='OPEN'")
    void rankOpenOccurrence(String id, int rank);

    class OpenSlot {
        public String taskId, slot, firstDate;
        public int lastOrder;
    }

    @Query("SELECT taskId, slot, MIN(scheduledOn) AS firstDate, MAX(sortOrder) AS lastOrder "
            + "FROM occurrences WHERE state='OPEN' GROUP BY taskId, slot")
    List<OpenSlot> openWork();

    String OPEN_TASKS = " FROM occurrences o JOIN tasks t ON t.id=o.taskId "
            + "WHERE o.state='OPEN' AND o.kind!='FLOW_STEP' AND t.taskKind='TASK' "
            + "AND t.archived=0 AND t.conditionDone=0 ";

    // Keep ties. Storage order decides rollover, while the queue uses sort order and Java ID order.
    String OPEN_ON_DAY = " d CROSS JOIN occurrences o WHERE o.taskId=d.taskId AND o.slot=d.slot "
            + "AND o.scheduledOn=d.day AND o.state='OPEN' AND o.kind!='FLOW_STEP' ";

    // SQLite versions on the API 26 floor support CTEs and scalar indexed lookups.
    @Query("WITH slots(slot) AS (VALUES ('MORNING'),('MIDDAY'),('EVENING'),('LATER')), "
            + "activeSlots AS (SELECT t.id AS taskId, t.nextDueOn, t.missedOccurrenceMode, slots.slot "
            + "FROM tasks t CROSS JOIN slots WHERE t.archived=0 AND t.conditionDone=0), "
            + "latest AS (SELECT o.taskId, o.slot, MAX(o.scheduledOn) AS day" + OPEN_TASKS
            + "AND t.missedOccurrenceMode='COLLAPSE' GROUP BY o.taskId, o.slot), "
            + "needed(id) AS (SELECT o.id FROM latest" + OPEN_ON_DAY
            + "UNION ALL SELECT id FROM occurrences WHERE state='ENDED_FOR_TODAY' AND completedOn=:day "
            + "UNION ALL SELECT o.id FROM activeSlots a JOIN occurrences o ON o.taskId=a.taskId "
            + "AND o.slot=a.slot AND a.nextDueOn!='' AND o.scheduledOn BETWEEN a.nextDueOn AND :day AND o.kind!='FLOW_STEP' "
            + "UNION ALL SELECT (SELECT o.id FROM occurrences o WHERE o.taskId=a.taskId AND o.slot=a.slot "
            + "AND o.kind!='FLOW_STEP' ORDER BY o.scheduledOn DESC, o.rowid ASC LIMIT 1) "
            + "FROM activeSlots a WHERE a.missedOccurrenceMode='COLLAPSE') "
            + "SELECT * FROM occurrences WHERE id IN (SELECT id FROM needed) ORDER BY rowid")
    List<OccurrenceEntity> planningOccurrences(String day);

    @Query("SELECT o.* FROM occurrences o JOIN tasks t ON t.id=o.taskId "
            + "WHERE o.state='ENDED_FOR_TODAY' AND o.completedOn<:day AND t.archived=0 "
            + "AND t.conditionDone=0 AND t.missedOccurrenceMode='ACCUMULATE' "
            + "AND NOT EXISTS (SELECT 1 FROM occurrences c WHERE c.sourceKey='carry:' || o.id) "
            + "AND (NOT EXISTS (SELECT 1 FROM occurrence_steps s WHERE s.occurrenceId=o.id) "
            + "OR EXISTS (SELECT 1 FROM occurrence_steps s WHERE s.occurrenceId=o.id AND s.done=0)) "
            + "ORDER BY o.rowid")
    List<OccurrenceEntity> pendingAccumulatedCarries(String day);

    @Query("SELECT * FROM occurrences") List<OccurrenceEntity> allOccurrences();
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId")
    List<OccurrenceEntity> occurrencesForTask(String taskId);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND state = :state "
            + "AND kind != 'FLOW_STEP' ORDER BY scheduledOn ASC LIMIT 1")
    OccurrenceEntity earliestOccurrence(String taskId, String state);

    class ScheduleRow {
        public String taskId, scheduledOn, completedOn;
        public boolean hasOpen;
    }

    // One row even after undo of the last harvest. Both dates must come from the same execution.
    @Query("SELECT t.id AS taskId, EXISTS(SELECT 1 FROM occurrences o "
            + "INDEXED BY index_occurrences_taskId WHERE o.taskId=t.id "
            + "AND o.kind!='FLOW_STEP' AND o.state='OPEN') AS hasOpen, h.scheduledOn, h.completedOn "
            + "FROM tasks t LEFT JOIN occurrences h ON h.id=(SELECT x.id FROM occurrences x "
            + "INDEXED BY index_occurrences_taskId WHERE x.taskId=t.id AND x.kind!='FLOW_STEP' "
            + "AND x.state IN (:states) ORDER BY x.completedOn DESC, x.scheduledOn DESC LIMIT 1) "
            + "WHERE t.id IN (:taskIds) ORDER BY t.id")
    List<ScheduleRow> scheduleInputs(List<String> taskIds, List<String> states);

    @Query("SELECT * FROM occurrences WHERE state IN (:states) AND completedOn = :date")
    List<OccurrenceEntity> completedOccurrences(List<String> states, String date);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putStats(StatsEntity stats);
    @Query("SELECT * FROM stats WHERE id = 1") StatsEntity stats();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putCombo(ComboEntity combo);
    @Query("SELECT * FROM combo_progress WHERE ownerId = :ownerId LIMIT 1")
    ComboEntity combo(String ownerId);
    @Query("SELECT * FROM combo_progress WHERE ownerId IN (:owners) ORDER BY ownerId")
    List<ComboEntity> combosFor(List<String> owners);
    @Query("SELECT * FROM combo_progress") List<ComboEntity> allCombos();
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertRewardBooking(RewardBookingEntity booking);
    @Query("SELECT * FROM reward_bookings WHERE id = :id LIMIT 1")
    RewardBookingEntity ledgerRewardBooking(String id);
    final class FlowBalance {
        public String runId;
        public long xp;
    }

    @RawQuery List<FlowBalance> flowBalances(SupportSQLiteQuery query);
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

    final class DisplayRow {
        public String occurrenceId;
        public String stepId;
        public long vessel;
        public long head;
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
            + "SUM(CASE WHEN b.target='HEAD' THEN b.xpDelta ELSE 0 END) AS head, "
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
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertComboObligations(List<ComboObligationEntity> obligations);
    class LastPlan {
        public String taskId, scheduledOn;
    }
    @Query("SELECT taskId, MAX(scheduledOn) AS scheduledOn FROM combo_obligations "
            + "WHERE taskId IN (:taskIds) AND kind = 'TASK' GROUP BY taskId ORDER BY taskId")
    List<LastPlan> lastPlannedOn(List<String> taskIds);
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

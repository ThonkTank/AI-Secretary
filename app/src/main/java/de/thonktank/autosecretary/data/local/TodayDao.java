package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface TodayDao {
    @Query("SELECT r.* FROM task_resumptions r WHERE "
            + "(r.kind='OCCURRENCE' AND EXISTS (SELECT 1 FROM occurrences o WHERE o.id=r.ownerId AND o.state='OPEN')) "
            + "OR r.kind='FLOW_TASK_SHEET'")
    List<TaskResumptionEntity> resumptions();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putResumption(TaskResumptionEntity value);

    @Query("DELETE FROM task_resumptions WHERE "
            + "(kind='OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o WHERE o.id=ownerId "
            + "AND (o.state='OPEN' OR o.completedOn>=:day))) OR (kind='FLOW_TASK_SHEET' AND "
            + "(resumeOn<=:day OR NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p WHERE p.id=ownerId)))")
    void pruneResumptions(String day);
    String STALE_PLACEMENT = "(kind = 'OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o JOIN tasks t "
            + "ON t.id=o.taskId WHERE o.id=today_placements.id AND o.state='OPEN' "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'TASK' AND NOT EXISTS (SELECT 1 FROM tasks t WHERE t.id=today_placements.id "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'FLOW_TASK_SHEET' AND NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p "
            + "JOIN tasks t ON t.id=p.taskId WHERE p.id=today_placements.id AND t.archived=0 "
            + "AND t.conditionDone=0 AND (EXISTS (SELECT 1 FROM flow_candidates c "
            + "WHERE c.taskId=p.taskId AND c.slot=p.slot) OR EXISTS (SELECT 1 FROM step_flow_runs r "
            + "WHERE r.taskId=p.taskId AND r.slot=p.slot AND r.collected=0 AND r.cancelled=0))))";
    @Query("DELETE FROM today_placements WHERE " + STALE_PLACEMENT)
    void pruneTodayPlacements();
    @Query("SELECT * FROM today_placements WHERE NOT (" + STALE_PLACEMENT + ")")
    List<TodayPlacementEntity> matchingTodayPlacements();
    @Query("SELECT EXISTS(SELECT 1 FROM today_placements)")
    boolean hasTodayPlacements();
    @androidx.room.Transaction
    default List<TodayPlacementEntity> activeTodayPlacements() {
        return hasTodayPlacements() ? matchingTodayPlacements() : java.util.Collections.emptyList();
    }
    @Query("SELECT kind || ':' || id FROM today_hidden_items WHERE hiddenOn = :date")
    List<String> hiddenToday(String date);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putHiddenItem(TodayHiddenItemEntity item);

    @Query("DELETE FROM today_hidden_items WHERE hiddenOn < :date")
    void deleteExpiredHiddenItems(String date);

    @Query("DELETE FROM today_hidden_items WHERE kind = :kind AND id = :id AND hiddenOn = :date")
    void restoreHiddenItem(String kind, String id, String date);

    @Query("SELECT * FROM today_placements") List<TodayPlacementEntity> todayPlacements();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putTodayPlacement(TodayPlacementEntity value);
    @Query("DELETE FROM today_placements WHERE kind = :kind AND id = :id")
    void deleteTodayPlacement(String kind, String id);
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertOccurrence(OccurrenceEntity value);
    @Update void updateOccurrence(OccurrenceEntity occurrence);
    @Query("DELETE FROM occurrences WHERE id = :id") void deleteOccurrence(String id);
    @Query("SELECT * FROM occurrences WHERE id = :id LIMIT 1") OccurrenceEntity occurrence(String id);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND scheduledOn = :scheduledOn "
            + "AND slot = :slot LIMIT 1")
    OccurrenceEntity occurrence(String taskId, String scheduledOn, String slot);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND state = :state "
            + "AND kind != 'FLOW_STEP' LIMIT 1")
    OccurrenceEntity openForTask(String taskId, String state);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND slot = :slot "
            + "AND state = :state AND kind != 'FLOW_STEP' ORDER BY scheduledOn LIMIT 1")
    OccurrenceEntity openForTaskSlot(String taskId, String slot, String state);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND state = :state "
            + "AND kind != 'FLOW_STEP' ORDER BY scheduledOn, slot")
    List<OccurrenceEntity> openOccurrencesForTask(String taskId, String state);
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND scheduledOn = :scheduledOn "
            + "AND state = :state AND kind != 'FLOW_STEP'")
    List<OccurrenceEntity> occurrences(String taskId, String scheduledOn, String state);
    @Query("SELECT * FROM occurrences WHERE state = :state")
    List<OccurrenceEntity> occurrencesByState(String state);
    @Query("SELECT * FROM occurrences WHERE state = :state AND slot = :slot "
            + "ORDER BY sortOrder, scheduledOn, id")
    List<OccurrenceEntity> occurrencesByStateAndSlot(String state, String slot);
    // SQLite versions on the API 26 floor support CTEs and scalar indexed lookups.
    @Query("WITH slots(slot) AS (VALUES ('MORNING'),('MIDDAY'),('EVENING'),('LATER')), "
            + "activeSlots AS (SELECT t.id AS taskId, t.nextDueOn, t.missedOccurrenceMode, slots.slot "
            + "FROM tasks t CROSS JOIN slots WHERE t.archived=0 AND t.conditionDone=0), "
            + "needed(id) AS (SELECT id FROM occurrences WHERE state='OPEN' "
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
    @Query("SELECT * FROM occurrences WHERE taskId = :taskId AND state IN (:states) "
            + "AND kind != 'FLOW_STEP' ORDER BY completedOn DESC, scheduledOn DESC LIMIT 1")
    OccurrenceEntity latestCompletedOccurrence(String taskId, List<String> states);
    @Query("SELECT * FROM occurrences WHERE state IN (:states) AND completedOn = :date")
    List<OccurrenceEntity> completedOccurrences(List<String> states, String date);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putStats(StatsEntity stats);
    @Query("SELECT * FROM stats WHERE id = 1") StatsEntity stats();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putCombo(ComboEntity combo);
    @Query("SELECT * FROM combo_progress WHERE ownerId = :ownerId LIMIT 1")
    ComboEntity combo(String ownerId);
    @Query("SELECT * FROM combo_progress") List<ComboEntity> allCombos();
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertRewardBooking(RewardBookingEntity booking);
    @Query("SELECT * FROM reward_bookings WHERE id = :id LIMIT 1")
    RewardBookingEntity ledgerRewardBooking(String id);
    @Query("SELECT COALESCE(SUM(xpDelta),0) FROM ("
            + "SELECT rb.xpDelta FROM occurrences o CROSS JOIN reward_bookings rb INDEXED BY index_reward_bookings_occurrenceId ON rb.occurrenceId=o.id "
            + "WHERE o.flowRunId=:runId AND rb.ownerId=:ownerId AND rb.target='VESSEL' "
            + "AND NOT EXISTS (SELECT 1 FROM reward_assignments a WHERE a.bookingId=rb.id) "
            + "UNION ALL SELECT rb.xpDelta FROM occurrences o CROSS JOIN reward_assignments a ON a.occurrenceId=o.id "
            + "CROSS JOIN reward_bookings rb ON rb.id=a.bookingId "
            + "WHERE o.flowRunId=:runId AND rb.ownerId=:ownerId AND rb.target='VESSEL')")
    long vesselXpForFlowStep(String runId, String ownerId);
    @Query("SELECT id FROM reward_bookings WHERE occurrenceStepId = :occurrenceStepId")
    List<String> rewardBookingIds(String occurrenceStepId);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putRewardAssignments(List<RewardAssignmentEntity> assignments);
    String ASSIGNED_BOOKING_COLUMNS = "SELECT rb.id,rb.transactionId,a.occurrenceId AS occurrenceId,"
            + "rb.occurrenceStepId,rb.ownerId,rb.kind,rb.target,rb.xpDelta,rb.comboPointDelta,"
            + "rb.bookedOn,rb.reversesBookingId,rb.plannedXp ";
    String UNASSIGNED_BOOKINGS = "SELECT rb.id,rb.transactionId,rb.occurrenceId,rb.occurrenceStepId,rb.ownerId,"
            + "rb.kind,rb.target,rb.xpDelta,rb.comboPointDelta,rb.bookedOn,rb.reversesBookingId,rb.plannedXp "
            + "FROM reward_bookings rb WHERE NOT EXISTS "
            + "(SELECT 1 FROM reward_assignments a WHERE a.bookingId=rb.id) AND rb.occurrenceId ";
    String ASSIGNED_BOOKINGS = " UNION ALL " + ASSIGNED_BOOKING_COLUMNS
            + "FROM reward_assignments a JOIN reward_bookings rb ON rb.id=a.bookingId WHERE a.occurrenceId ";
    @Query(UNASSIGNED_BOOKINGS + "=:occurrenceId" + ASSIGNED_BOOKINGS
            + "=:occurrenceId ORDER BY bookedOn,id")
    List<RewardBookingEntity> rewardBookings(String occurrenceId);
    @Query("WITH wanted AS (SELECT id FROM occurrences WHERE id IN (:occurrenceIds)) "
            + UNASSIGNED_BOOKINGS + "IN (SELECT id FROM wanted)" + ASSIGNED_BOOKINGS
            + "IN (SELECT id FROM wanted) ORDER BY bookedOn,id")
    List<RewardBookingEntity> rewardBookings(List<String> occurrenceIds);
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertComboObligations(List<ComboObligationEntity> obligations);
    @Update void updateComboObligation(ComboObligationEntity obligation);
    @Query("SELECT * FROM combo_obligations WHERE state='OPEN'")
    List<ComboObligationEntity> openComboObligations();
    @Query("SELECT * FROM combo_obligations WHERE state='OPEN' AND ownerId=:ownerId AND slot=:slot")
    List<ComboObligationEntity> openComboObligations(String ownerId, String slot);
    @Query("SELECT * FROM combo_obligations WHERE occurrenceId=:occurrenceId AND ownerId=:ownerId "
            + "AND slot=:slot AND state='RESOLVED' AND resolvedOn=:resolvedOn")
    List<ComboObligationEntity> resolvedComboObligations(String ownerId, String slot,
                                                        String occurrenceId, String resolvedOn);
    @Query("SELECT * FROM combo_decay_events WHERE ownerId = :ownerId "
            + "AND eventOn = :eventOn LIMIT 1")
    ComboDecayEventEntity comboDecayEvent(String ownerId, String eventOn);
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertComboDecayEvent(ComboDecayEventEntity event);
}

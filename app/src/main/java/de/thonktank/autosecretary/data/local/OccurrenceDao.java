package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface OccurrenceDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertOccurrences(List<OccurrenceEntity> rows);
    @Insert(onConflict = OnConflictStrategy.IGNORE) void insertOccurrence(OccurrenceEntity value);
    @Query("UPDATE occurrences SET state=:state, completedOn=:day WHERE id=:id")
    void updateOccurrenceState(String id, String state, String day);
    @Query("UPDATE occurrences SET state='MISSED', completedOn=NULL WHERE state='OPEN' AND id IN (:ids)")
    int markMissed(List<String> ids);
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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertComboObligations(List<ComboObligationEntity> obligations);
    class LastPlan {
        public String taskId, scheduledOn;
    }
    @Query("SELECT taskId, MAX(scheduledOn) AS scheduledOn FROM combo_obligations "
            + "WHERE taskId IN (:taskIds) AND kind = 'TASK' GROUP BY taskId ORDER BY taskId")
    List<LastPlan> lastPlannedOn(List<String> taskIds);
}

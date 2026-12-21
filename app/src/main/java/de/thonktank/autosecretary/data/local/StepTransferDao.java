package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Query;

import java.util.List;

@Dao
public interface StepTransferDao {
    final class Placement {
        public String id, taskId;
        public int position, weekdayMask, intervalDays;
    }

    String PLACEMENTS = "SELECT id, taskId, position, weekdayMask, intervalDays FROM task_steps ";
    @Query(PLACEMENTS + "WHERE id=:id")
    Placement placement(String id);

    @Query(PLACEMENTS + "WHERE taskId IN (:source, :target) ORDER BY taskId, position")
    List<Placement> placements(String source, String target);

    @Query("UPDATE task_steps SET taskId=:taskId, position=:position, weekdayMask=:mask, "
            + "intervalDays=:interval WHERE id=:id")
    int placeTemplate(String id, String taskId, int position, int mask, int interval);

    final class OrderRow {
        public String taskId;
        public String slot;
        public String occurrenceId;
        public String stepId;
        public String sourceTemplateId;
        public int position;
        public long tieOrder;
    }

    // Empty targets accept moves. Preserve the former position query's row order on ties.
    @Query("SELECT o.taskId, o.slot, o.id AS occurrenceId, s.id AS stepId, "
            + "s.sourceTemplateId, s.position, s.rowid AS tieOrder "
            + "FROM occurrences o LEFT JOIN occurrence_steps s ON s.occurrenceId=o.id "
            + "WHERE o.taskId IN (:source, :target) AND o.state='OPEN' AND o.kind!='FLOW_STEP' "
            + "ORDER BY o.scheduledOn, o.slot, o.rowid, s.position, s.rowid")
    List<OrderRow> openStepOrders(String source, String target);

    @Query("UPDATE occurrence_steps SET occurrenceId=:occurrenceId, position=:position WHERE id=:stepId")
    int relocateOccurrenceStep(String stepId, String occurrenceId, int position);
}

package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface ExecutionStepDao {
    String OFFER_SOURCE = " FROM occurrence_steps s JOIN occurrences o ON o.id=s.occurrenceId ";
    String OPEN_OFFER = "s.flowRunStepId=r.id AND o.flowRunId=r.runId "
            + "AND s.done=0 AND o.state='OPEN' AND o.kind='FLOW_STEP'";
    String OPEN_FLOW_OFFERS = OFFER_SOURCE + "JOIN flow_run_steps r ON " + OPEN_OFFER
            + " WHERE s.flowRunStepId IN (:ids)";

    @Query("SELECT s.*" + OPEN_FLOW_OFFERS)
    List<OccurrenceStepEntity> openFlowOffers(List<String> ids);

    @Query("SELECT s.flowRunStepId" + OPEN_FLOW_OFFERS)
    List<String> openFlowOfferIds(List<String> ids);

    @Insert
    void insertOccurrenceSteps(List<OccurrenceStepEntity> steps);
    // RepetitionProgress restores a stale open flag as complete only for a full prefix.
    // Unique (stepId, slotIndex) makes counting within the planned range gap-safe.
    String PLANNED_SLOTS = "CASE UPPER(TRIM(s.amountKind)) WHEN 'REPS' THEN 1 "
            + "WHEN 'SETS_REPS' THEN s.plannedSets ELSE 0 END";
    String IS_OPEN = "s.done=0 AND (" + PLANNED_SLOTS + "=0 OR ("
            + "SELECT COUNT(*) FROM repetition_results r WHERE r.stepId=s.id "
            + "AND r.slotIndex>=0 AND r.slotIndex<" + PLANNED_SLOTS + ")<" + PLANNED_SLOTS + ")";

    final class CarryRow {
        public String sourceId;
        @Embedded public OccurrenceStepEntity step;
    }

    // Filtering after the join preserves a row for a source without steps, but
    // removes every row of a source whose steps are all complete.
    @Query("SELECT o.id AS sourceId, s.* FROM occurrences o "
            + "LEFT JOIN occurrence_steps s ON s.occurrenceId=o.id "
            + "WHERE o.id IN (:ids) AND (s.id IS NULL OR (" + IS_OPEN + ")) "
            + "ORDER BY o.id, s.position, s.rowid")
    List<CarryRow> carrySources(List<String> ids);

    final class RetainedRow {
        public String occurrenceId, id, sourceTemplateId;
        public int position;
        public long tieOrder;
    }

    @Query("SELECT occurrenceId, id, sourceTemplateId, position, rowid AS tieOrder "
            + "FROM occurrence_steps WHERE occurrenceId IN (:ids) ORDER BY occurrenceId, position, rowid")
    List<RetainedRow> retainedStepOrders(List<String> ids);

    @Query("SELECT EXISTS(SELECT 1 FROM occurrence_steps s WHERE s.occurrenceId=:occurrenceId AND " + IS_OPEN + ")")
    boolean hasOpenSteps(String occurrenceId);

    @Query("SELECT occurrenceId FROM occurrence_steps WHERE id=:stepId")
    String occurrenceIdForStep(String stepId);

    final class PositionRow {
        public String id;
        public int position;
        public boolean done;
    }

    @Query("SELECT s.id, s.position, NOT (" + IS_OPEN + ") AS done FROM occurrence_steps s "
            + "WHERE s.occurrenceId=:occurrenceId ORDER BY s.position, s.rowid")
    List<PositionRow> stepOrder(String occurrenceId);

    @Query("SELECT * FROM occurrence_steps WHERE occurrenceId = :occurrenceId ORDER BY position")
    List<OccurrenceStepEntity> occurrenceSteps(String occurrenceId);
    @Query("SELECT * FROM occurrence_steps WHERE occurrenceId IN (:occurrenceIds) "
            + "ORDER BY occurrenceId, position")
    List<OccurrenceStepEntity> occurrenceStepsFor(List<String> occurrenceIds);
    @Query("SELECT * FROM occurrence_steps WHERE id = :id LIMIT 1")
    OccurrenceStepEntity occurrenceStep(String id);
    @Query("UPDATE occurrence_steps SET done=:done WHERE id IN (:stepIds) AND done!=:done")
    void setDone(List<String> stepIds, boolean done);

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM occurrence_steps WHERE occurrenceId=:occurrenceId")
    int nextExecutionPosition(String occurrenceId);

    final class StoredPosition {
        public String id, flowRunStepId;
        public int position;
    }

    @Query("SELECT id, position, flowRunStepId FROM occurrence_steps WHERE occurrenceId=:occurrenceId ORDER BY position")
    List<StoredPosition> positions(String occurrenceId);

    @Query("DELETE FROM occurrence_steps WHERE id = :id") void deleteOccurrenceStep(String id);
    @Query("UPDATE occurrence_steps SET position = :position WHERE id = :stepId")
    int updateOccurrenceStepPosition(String stepId, int position);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putRepetitionResult(RepetitionResultEntity result);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putRepetitionResults(List<RepetitionResultEntity> results);
    @Query("SELECT * FROM repetition_results WHERE stepId = :stepId ORDER BY slotIndex")
    List<RepetitionResultEntity> repetitionResults(String stepId);
    @Query("SELECT * FROM repetition_results WHERE stepId IN (:stepIds) "
            + "ORDER BY stepId, slotIndex")
    List<RepetitionResultEntity> repetitionResultsFor(List<String> stepIds);
    @Query("DELETE FROM repetition_results WHERE stepId IN (:stepIds) AND slotIndex >= :fromIndex")
    void deleteRepetitionResultsFrom(List<String> stepIds, int fromIndex);
}

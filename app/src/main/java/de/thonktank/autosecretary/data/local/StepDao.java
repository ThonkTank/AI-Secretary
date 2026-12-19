package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface StepDao {
    String OFFER_SOURCE = " FROM occurrence_steps s JOIN occurrences o ON o.id=s.occurrenceId ";
    String OPEN_OFFER = "s.flowRunStepId=r.id AND o.flowRunId=r.runId "
            + "AND s.done=0 AND o.state='OPEN' AND o.kind='FLOW_STEP'";
    String OPEN_FLOW_OFFERS = OFFER_SOURCE + "JOIN flow_run_steps r ON " + OPEN_OFFER
            + " WHERE s.flowRunStepId IN (:ids)";

    @Query("SELECT s.*" + OPEN_FLOW_OFFERS)
    List<OccurrenceStepEntity> openFlowOffers(List<String> ids);

    @Query("SELECT s.flowRunStepId" + OPEN_FLOW_OFFERS)
    List<String> openFlowOfferIds(List<String> ids);

    final class EditRow {
        @Embedded public TaskStepEntity source;
        public String occurrenceStepId, graphStepId, selectedText, selectedNote;
        public String recurrence, graphState;
        public boolean acted, started;
    }

    String STARTED = "(s.done!=0 OR EXISTS(SELECT 1 FROM repetition_results r WHERE r.stepId=s.id) "
            + "OR EXISTS(SELECT 1 FROM timer_sessions timer WHERE timer.stepId=s.id))";

    // An occurrence wins over a runtime step or template of the same ID. A missing
    // occurrence source must not fall through to a different template.
    @Query("SELECT t.*, o.id AS occurrenceStepId, g.id AS graphStepId, task.recurrence, "
            + "COALESCE(o.text,g.text,t.text) AS selectedText, COALESCE(o.note,g.note,t.note) AS selectedNote, "
            + "g.state AS graphState, g.actionAtEpochMillis IS NOT NULL AS acted, "
            + "CASE WHEN g.id IS NULL THEN EXISTS(SELECT 1 FROM occurrence_steps s WHERE s.id=o.id AND "
            + STARTED + ") ELSE EXISTS(SELECT 1 FROM occurrence_steps s WHERE s.flowRunStepId=g.id AND "
            + STARTED + ") END AS started "
            + "FROM (SELECT :id AS selected) input "
            + "LEFT JOIN occurrence_steps o ON o.id=input.selected "
            + "LEFT JOIN flow_run_steps g ON g.id=CASE WHEN o.id IS NULL THEN input.selected ELSE o.flowRunStepId END "
            + "LEFT JOIN task_steps t ON t.id=CASE WHEN o.id IS NOT NULL THEN o.sourceTemplateId "
            + "WHEN g.id IS NOT NULL THEN g.sourceTemplateId ELSE input.selected END "
            + "LEFT JOIN tasks task ON task.id=t.taskId "
            + "WHERE o.id IS NOT NULL OR g.id IS NOT NULL OR t.id IS NOT NULL")
    EditRow editTarget(String id);

    final class RemovalRow {
        @Embedded public TaskStepEntity source;
        public String occurrenceId;
        public boolean started, hasRun;
    }

    // Removal has no fallback to another identity or to a note-only target.
    @Query("SELECT t.*, s.occurrenceId, " + STARTED + " AS started, o.flowRunId IS NOT NULL AS hasRun "
            + "FROM occurrence_steps s JOIN occurrences o ON o.id=s.occurrenceId "
            + "JOIN task_steps t ON t.id=s.sourceTemplateId AND t.taskId=o.taskId "
            + "JOIN tasks task ON task.id=t.taskId "
            + "WHERE s.id=:id AND s.flowRunStepId IS NULL AND UPPER(TRIM(o.state))='OPEN' "
            + "AND o.kind!='FLOW_STEP' AND task.taskKind='TASK' AND task.archived=0 AND task.conditionDone=0")
    RemovalRow removalTarget(String id);

    String DETAILS = "SELECT id,text,note,amountKind,plannedSets,plannedReps,plannedDurationSeconds,"
            + "restTimerMode,restTimerSeconds FROM ";
    @Query(DETAILS + "occurrence_steps WHERE flowRunStepId=:id")
    List<StepDetailsUpdate> runtimeDetails(String id);
    @Query(DETAILS + "occurrence_steps WHERE id=:id")
    StepDetailsUpdate occurrenceDetails(String id);
    @Query(DETAILS + "flow_run_steps WHERE id=:id")
    StepDetailsUpdate graphDetails(String id);
    @Update(entity = OccurrenceStepEntity.class) void updateOccurrenceDetails(StepDetailsUpdate details);
    @Update(entity = GraphRunStepEntity.class) void updateGraphDetails(StepDetailsUpdate details);
    @Query("UPDATE task_steps SET note=:note WHERE id=:id")
    int updateTemplateNote(String id, String note);
    @Query("UPDATE occurrence_steps SET note=:note WHERE id=:id")
    int updateOccurrenceNote(String id, String note);
    @Query("UPDATE occurrence_steps SET note=:note WHERE flowRunStepId=:id")
    void updateRuntimeOccurrenceNote(String id, String note);
    @Query("SELECT * FROM flow_run_steps WHERE id=:id")
    GraphRunStepEntity graphStep(String id);
    @Query("UPDATE flow_run_steps SET note=:note WHERE id=:id")
    int updateGraphStepNote(String id, String note);

    @Insert void insertTemplates(List<TaskStepEntity> steps);
    @Update int updateTemplates(List<TaskStepEntity> steps);
    @Update void updateTemplate(TaskStepEntity step);
    @Query("UPDATE task_steps SET position = :position WHERE id = :stepId")
    int updateTemplatePosition(String stepId, int position);
    @Query("DELETE FROM task_steps WHERE id IN (:ids)") void deleteTemplates(List<String> ids);
    default void deleteTemplate(String id) { deleteTemplates(List.of(id)); }
    @Query("SELECT * FROM task_steps WHERE taskId = :taskId ORDER BY position")
    List<TaskStepEntity> templates(String taskId);
    @Query("SELECT * FROM task_steps WHERE id = :id LIMIT 1") TaskStepEntity template(String id);
    @Query("SELECT * FROM task_steps ORDER BY taskId, position")
    List<TaskStepEntity> allTemplates();
    // A missing anchor must still fail planning even if only a descendant has an interval.
    @Query("SELECT s.* FROM task_steps s JOIN tasks t ON t.id=s.taskId WHERE s.taskId IN (:taskIds) "
            + "AND (t.taskKind!='FLOW' OR (s.intervalDays>0 AND COALESCE(t.cadenceAnchorOn,'')='') "
            + "OR " + FlowDao.ROOT + ") ORDER BY s.taskId, s.position")
    List<TaskStepEntity> planningTemplatesFor(List<String> taskIds);

    @Query("SELECT * FROM task_steps WHERE taskId IN (:taskIds) ORDER BY taskId, position")
    List<TaskStepEntity> templatesFor(List<String> taskIds);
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
    @Query("UPDATE occurrence_steps SET done=:done WHERE id=:stepId")
    void updateExecutionProgress(String stepId, boolean done);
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
    void relocateOccurrenceStep(String stepId, String occurrenceId, int position);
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
    @Query("DELETE FROM repetition_results WHERE stepId = :stepId AND slotIndex >= :fromIndex")
    void deleteRepetitionResultsFrom(String stepId, int fromIndex);
}

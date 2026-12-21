package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Embedded;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface StepEditDao {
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

    @Update void updateTemplate(TaskStepEntity step);
}

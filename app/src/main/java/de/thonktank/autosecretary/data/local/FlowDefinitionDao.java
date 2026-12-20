package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/** Only reusable definitions and editor receipts. Executions have their own frozen rows. */
@Dao
public interface FlowDefinitionDao {
    @Query("SELECT EXISTS(SELECT 1 FROM tasks WHERE id=:task AND taskKind='FLOW')")
    boolean isFlow(String task);

    @Query("UPDATE tasks SET taskKind='FLOW' WHERE id=:task")
    void markFlow(String task);

    @Query("SELECT id FROM task_steps WHERE taskId=:task")
    List<String> templateIds(String task);

    @Query("SELECT w.* FROM flow_step_waits w JOIN task_steps s ON s.id=w.stepId WHERE s.taskId=:task")
    List<FlowStepWaitEntity> waits(String task);

    @Query("SELECT t.* FROM step_transitions t JOIN task_steps s ON s.id=t.sourceStepId "
            + "WHERE s.taskId=:task ORDER BY s.position,t.targetStepId")
    List<FlowDefinitionEdgeEntity> edges(String task);

    @Query("SELECT * FROM step_resource_leases WHERE taskId=:task ORDER BY id")
    List<StepResourceLeaseEntity> leases(String task);

    @Insert void insertWaits(List<FlowStepWaitEntity> waits);
    @Update int updateWaits(List<FlowStepWaitEntity> waits);
    @Insert void insertEdges(List<FlowDefinitionEdgeEntity> edges);
    @Delete int deleteEdges(List<FlowDefinitionEdgeEntity> edges);
    @Insert void insertLeases(List<StepResourceLeaseEntity> leases);
    @Update int updateLeases(List<StepResourceLeaseEntity> leases);
    @Delete int deleteLeases(List<StepResourceLeaseEntity> leases);

    @Query("UPDATE flow_step_waits SET lastUsedDelayMillis=:chosen WHERE stepId=:step "
            + "AND mode='REMEMBER_LAST' AND defaultDelayMillis=:expected AND lastUsedDelayMillis IS NOT :chosen "
            + "AND EXISTS (SELECT 1 FROM task_steps s JOIN tasks t ON t.id=s.taskId "
            + "WHERE s.id=flow_step_waits.stepId AND t.id=:task AND t.taskKind='FLOW')")
    void rememberDelay(String task, String step, long expected, Long chosen);

    @Query("SELECT taskId FROM flow_editor_saves WHERE requestKey=:key")
    String saveResult(String key);
    @Insert void recordSave(FlowEditorSaveEntity receipt);
}

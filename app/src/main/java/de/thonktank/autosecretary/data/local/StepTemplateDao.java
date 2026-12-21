package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface StepTemplateDao {
    @Insert void insertTemplates(List<TaskStepEntity> steps);
    @Update int updateTemplates(List<TaskStepEntity> steps);
    @Query("UPDATE task_steps SET position = :position WHERE id = :stepId")
    int updateTemplatePosition(String stepId, int position);
    @Query("DELETE FROM task_steps WHERE id IN (:ids)") void deleteTemplates(List<String> ids);
    default void deleteTemplate(String id) { deleteTemplates(List.of(id)); }
    @Query("SELECT * FROM task_steps WHERE taskId = :taskId ORDER BY position")
    List<TaskStepEntity> templates(String taskId);
    @Query("SELECT * FROM task_steps WHERE id = :id LIMIT 1") TaskStepEntity template(String id);
    @Query("SELECT * FROM task_steps ORDER BY taskId, position")
    List<TaskStepEntity> allTemplates();
    @Query("SELECT * FROM task_steps WHERE taskId IN (:taskIds) ORDER BY taskId, position")
    List<TaskStepEntity> templatesFor(List<String> taskIds);

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM task_steps WHERE taskId=:taskId")
    int nextTemplatePosition(String taskId);

    final class Position {
        public String id;
        public int position;
    }

    @Query("SELECT id, position FROM task_steps WHERE taskId=:taskId ORDER BY position")
    List<Position> positions(String taskId);
}

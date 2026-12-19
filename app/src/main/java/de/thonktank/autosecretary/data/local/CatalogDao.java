package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface CatalogDao {
    @Query("SELECT createdIds FROM task_write_receipts WHERE scope=:scope AND requestId=:requestId")
    String createdTaskIds(String scope, String requestId);
    @Insert void insertReceipt(TaskWriteReceiptEntity receipt);

    @Insert void insertTask(TaskEntity task);
    @Update void updateTask(TaskEntity task);
    @Query("UPDATE tasks SET nextDueOn=:nextDueOn, remainingCount=:remainingCount WHERE id=:id")
    void updatePlanningProgress(String id, String nextDueOn, Integer remainingCount);
    @Query("SELECT * FROM tasks WHERE archived = 0 AND conditionDone = 0")
    List<TaskEntity> activeTasks();
    @Query("SELECT COALESCE(MAX(catalogOrder), 0) FROM tasks") long maxCatalogOrder();
    String QUEUE_EXTRAS = "SELECT * FROM tasks WHERE (archived=0 AND conditionDone=0 "
            + "AND (taskKind='FLOW' OR (ongoing=1 AND conditionText!='')))";
    @Query(QUEUE_EXTRAS + " OR (archived=1 AND lastCompletedOn=:day)")
    List<TaskEntity> dashboardExtras(String day);
    @Query("SELECT * FROM tasks") List<TaskEntity> allTasks();
    String ASSISTANT_NAMES = "SELECT id, title, (SELECT slot FROM task_schedule_entries "
            + "WHERE taskId=tasks.id ORDER BY CASE slot WHEN 'MORNING' THEN 0 WHEN 'MIDDAY' THEN 1 "
            + "WHEN 'EVENING' THEN 2 ELSE 3 END, displayOrder, id LIMIT 1) FROM tasks "
            + "WHERE taskKind='TASK' AND archived=0 AND conditionDone=0 ";
    @Query(ASSISTANT_NAMES
            + "AND (instr(:search, lower(title))>0 OR instr(:search, '#' || lower(id))>0 OR title GLOB '*[^ -~]*') "
            + "ORDER BY (instr(:search, '#' || lower(id))>0) DESC, length(title) DESC, catalogOrder, id")
    android.database.Cursor namedAssistantTasks(String search);

    @Query(ASSISTANT_NAMES
            + "ORDER BY catalogOrder, id LIMIT :limit")
    android.database.Cursor assistantTaskExcerpt(int limit);

    @Query("SELECT title FROM tasks WHERE taskKind='TASK' AND archived=0 AND conditionDone=0")
    android.database.Cursor activeAssistantTitles();

    @Query("SELECT * FROM tasks WHERE id IN (:ids) ORDER BY id")
    List<TaskEntity> tasksFor(List<String> ids);
    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1") TaskEntity task(String id);
    @Query("DELETE FROM tasks WHERE id = :id") void deleteTask(String id);
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putScheduleEntries(List<TaskScheduleEntity> entries);
    @Query("DELETE FROM task_schedule_entries WHERE id = :id")
    void deleteScheduleEntry(String id);
    @Query("SELECT COALESCE(MAX(displayOrder), 0) FROM task_schedule_entries WHERE slot = :slot")
    long maxScheduleOrder(String slot);
    @Query("SELECT * FROM task_schedule_entries ORDER BY slot, displayOrder, id")
    List<TaskScheduleEntity> scheduleEntries();
    @Query("SELECT * FROM task_schedule_entries WHERE taskId = :taskId "
            + "ORDER BY slot, displayOrder, id")
    List<TaskScheduleEntity> scheduleEntries(String taskId);
    @Query("SELECT * FROM task_schedule_entries WHERE id = :id LIMIT 1")
    TaskScheduleEntity scheduleEntry(String id);
    @Query("SELECT * FROM task_schedule_entries WHERE slot = :slot ORDER BY displayOrder, id")
    List<TaskScheduleEntity> scheduleEntriesInSlot(String slot);
    @Query("SELECT * FROM task_schedule_entries WHERE taskId IN (:taskIds) "
            + "ORDER BY slot, displayOrder, id")
    List<TaskScheduleEntity> scheduleEntriesFor(List<String> taskIds);
}

package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface CatalogDao {
    @Query("SELECT createdIds FROM task_write_receipts WHERE scope=:scope AND requestId=:requestId")
    String createdTaskIds(String scope, String requestId);
    @Insert void insertReceipt(TaskWriteReceiptEntity receipt);

    // A missing anchor must still fail planning even if only a descendant has an interval.
    @Query("SELECT s.* FROM task_steps s JOIN tasks t ON t.id=s.taskId WHERE s.taskId IN (:taskIds) "
            + "AND (t.taskKind!='FLOW' OR (s.intervalDays>0 AND COALESCE(t.cadenceAnchorOn,'')='') "
            + "OR " + FlowOfferDao.ROOT + ") ORDER BY s.taskId, s.position")
    List<TaskStepEntity> planningTemplatesFor(List<String> taskIds);

    @Insert void insertTask(TaskEntity task);
    @Query("UPDATE tasks SET note=:note WHERE id=:id")
    void updateNote(String id, String note);
    @Query("UPDATE tasks SET estimatedMinutes=:minutes WHERE id=:id")
    void updateEstimate(String id, Integer minutes);
    @Query("UPDATE tasks SET recurrence=:recurrence, intervalDays=:interval, weekdayMask=:weekdays, "
            + "nextDueOn=:next, boundKind=:bound, boundUntilOn=:until, boundWeeks=:weeks, "
            + "remainingCount=:remaining, deadlineOn=:deadline, missedOccurrenceMode=:missed WHERE id=:id")
    void updateCalendar(String id, String recurrence, int interval, int weekdays, String next,
                        String bound, String until, Integer weeks, Integer remaining, String deadline, String missed);
    @Query("UPDATE tasks SET conditionDone=:conditionDone, archived=:archived, lastScheduledOn=:scheduled, "
            + "lastCompletedOn=:completed, hasCompletedOccurrence=:hasCompleted WHERE id=:id "
            + "AND (conditionDone IS NOT :conditionDone OR archived IS NOT :archived "
            + "OR lastScheduledOn IS NOT :scheduled OR lastCompletedOn IS NOT :completed "
            + "OR hasCompletedOccurrence IS NOT :hasCompleted)")
    void updateCompletion(String id, boolean conditionDone, boolean archived, String scheduled,
                          String completed, boolean hasCompleted);
    @Query("UPDATE tasks SET priority=:priority WHERE id=:id AND priority!=:priority")
    void updatePriority(String id, String priority);
    class OrderRow {
        public String id, priority;
        public long catalogOrder;
    }

    @Query("SELECT id, priority, catalogOrder FROM tasks")
    List<OrderRow> catalogOrder();
    @Query("UPDATE tasks SET catalogOrder=:rank WHERE id=:id")
    void updateCatalogOrder(String id, long rank);
    @Query("UPDATE tasks SET title=:title WHERE id=:id")
    void renameTask(String id, String title);

    @Query("UPDATE tasks SET nextDueOn=:nextDueOn, remainingCount=:remainingCount WHERE id IN (:ids)")
    void updatePlanningProgress(List<String> ids, String nextDueOn, Integer remainingCount);
    @Query("UPDATE tasks SET archived=1, nextDueOn='' WHERE id IN (:ids)")
    void archiveOnce(List<String> ids);

    class CalendarRow {
        public String id, taskKind, recurrence, nextDueOn, cadenceAnchorOn, boundKind, boundUntilOn, missedOccurrenceMode;
        public int intervalDays, weekdayMask;
        public Integer boundWeeks, remainingCount;
    }

    String ACTIVE = " FROM tasks t WHERE t.archived=0 AND t.conditionDone=0";
    @Query("SELECT id, taskKind, recurrence, intervalDays, weekdayMask, nextDueOn, cadenceAnchorOn, "
            + "boundKind, boundUntilOn, boundWeeks, remainingCount, missedOccurrenceMode"
            + ACTIVE + " ORDER BY catalogOrder, rowid")
    List<CalendarRow> activeCalendars();

    @Query("SELECT * FROM task_schedule_entries WHERE taskId IN (SELECT id" + ACTIVE + ")")
    List<TaskScheduleEntity> activePlacements();

    @Query("SELECT COALESCE(MAX(catalogOrder), 0) FROM tasks") long maxCatalogOrder();
    String DASHBOARD_EXTRAS = "SELECT t.* FROM tasks t WHERE (" + FlowOfferDao.SHEET_TASK + ") "
            + "OR (t.archived=0 AND t.conditionDone=0 AND t.ongoing=1 AND t.conditionText!='') "
            + "OR (t.archived=1 AND t.lastCompletedOn=:day)";
    @Query(DASHBOARD_EXTRAS)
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
    @Insert void insertScheduleEntries(List<TaskScheduleEntity> entries);
    @Query("UPDATE task_schedule_entries SET slot=:slot, displayOrder=:rank WHERE id=:id AND taskId=:task")
    int moveScheduleEntry(String id, String task, String slot, long rank);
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

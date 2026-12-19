package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.List;

/** Tasks, catalog queries, schedules and reusable task definitions. */
public interface CatalogRepository {
    void insertTask(Task task);
    void updateTask(Task task);
    /** Only the next due date and remaining allowance change when a plan advances. */
    void updatePlanningProgress(Task planned);
    Task findTask(TaskId id);
    List<Task> activeTasks();
    /** Definitions that can contribute without an ordinary occurrence on the requested day. */
    List<Task> dashboardExtras(LocalDate day);
    List<Task> allTasks();
    List<Task> tasksFor(List<TaskId> ids);
    long maxCatalogOrder();
    long maxScheduleOrder(TaskSlot slot);
    void deleteTask(TaskId id);
    void putScheduleEntries(List<TaskScheduleEntry> entries);
    void deleteScheduleEntry(String id);
    List<TaskScheduleEntry> scheduleEntries();
    List<TaskScheduleEntry> scheduleEntries(TaskId taskId);
    List<TaskScheduleEntry> scheduleEntries(TaskSlot slot);
    List<TaskScheduleEntry> scheduleEntriesFor(List<TaskId> taskIds);
    TaskScheduleEntry findScheduleEntry(String id);
}

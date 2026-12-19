package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.List;

/** Tasks, catalog queries, schedules and reusable task definitions. */
public interface CatalogRepository extends PlanningCatalog {
    void insertTask(Task task);
    /** Full definition replacement after merging the live calendar with the edited fields. */
    void updateTask(Task task);
    void updateCompletion(Task task);
    void updatePriority(TaskId id, TaskPriority priority);
    List<TaskOrdering.Entry> catalogOrder();
    void updateCatalogOrder(TaskId id, long order);
    void renameTask(TaskId id, String title);
    Task findTask(TaskId id);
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

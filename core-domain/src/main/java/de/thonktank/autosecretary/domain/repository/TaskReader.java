package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;

import java.util.List;

/** Targeted task reads in the caller's transaction. */
public interface TaskReader {
    Task findTask(TaskId id);
    List<Task> tasksFor(List<TaskId> ids);
    List<TaskScheduleEntry> scheduleEntries(TaskId taskId);
}

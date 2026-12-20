package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;

import java.time.LocalDate;
import java.util.List;

/** Read models for the inventory and the dated dashboard. */
public interface CatalogReader extends TaskReader {
    List<Task> allTasks();
    List<TaskScheduleEntry> scheduleEntries();
    List<TaskScheduleEntry> scheduleEntriesFor(List<TaskId> taskIds);
    /** Definitions that can contribute without an ordinary occurrence on the requested day. */
    List<Task> dashboardExtras(LocalDate day);
}

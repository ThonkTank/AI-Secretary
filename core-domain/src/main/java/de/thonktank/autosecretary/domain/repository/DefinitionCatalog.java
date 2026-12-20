package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.List;

/** Reusable definitions and their initial placements. Existing executions and completion history are independent. */
public interface DefinitionCatalog extends TaskReader {
    void insertTask(Task task);
    void deleteTask(TaskId id);
    void renameTask(TaskId id, String title);
    void updateNote(TaskId id, String note);
    void updateEstimate(TaskId id, Integer minutes);
    void updateCalendar(TaskCalendar calendar, LocalDate deadline);

    void updatePriority(TaskId id, TaskPriority priority);
    List<TaskOrdering.Entry> catalogOrder();
    void updateCatalogOrder(TaskId id, long order);
    long maxCatalogOrder();

    long maxScheduleOrder(TaskSlot slot);
    void insertScheduleEntries(List<TaskScheduleEntry> entries);
    void deleteScheduleEntry(String id);
}

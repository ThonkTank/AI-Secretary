package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.util.List;

/** Move existing placements without creating, removing or reassigning them. */
public interface ScheduleCatalog extends TaskReader {
    TaskScheduleEntry findScheduleEntry(String id);
    List<TaskScheduleEntry> scheduleEntries(TaskSlot slot);
    void moveScheduleEntries(List<TaskScheduleEntry> entries);
}

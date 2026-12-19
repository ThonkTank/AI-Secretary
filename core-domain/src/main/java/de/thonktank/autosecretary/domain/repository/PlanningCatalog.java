package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;

import java.util.List;

/** Calendar inputs and the only task writes allowed during day preparation. */
public interface PlanningCatalog {
    List<TaskCalendar> activeCalendars();
    /** Includes idle tasks because every active placement contributes to the slot rank. */
    List<TaskScheduleEntry> activePlacements();
    void updatePlanningProgress(TaskCalendar planned);
    void archiveOnce(TaskId taskId);
}

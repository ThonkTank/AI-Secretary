package de.thonktank.autosecretary.domain.steps;

import de.thonktank.autosecretary.domain.model.TaskId;

/** A transfer can reset cadence for a one-off target, but cannot edit step content. */
public final class TemplatePlacement {
    public final String id;
    public final TaskId taskId;
    public final int position, weekdayMask, intervalDays;

    public TemplatePlacement(String id, TaskId taskId, int position, int weekdayMask, int intervalDays) {
        this.id = id;
        this.taskId = taskId;
        this.position = position;
        this.weekdayMask = weekdayMask;
        this.intervalDays = intervalDays;
    }
}

package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;

/** A transfer changes only the task of an existing account and the effective execution of its bookings. */
public interface StepRewardTransfer {
    void moveStepAccount(String templateId, TaskId target);
    void assignRewardBookings(String occurrenceStepId, String occurrenceId);
}

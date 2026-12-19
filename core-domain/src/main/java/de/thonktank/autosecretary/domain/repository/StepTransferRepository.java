package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.steps.TemplatePlacement;

import java.util.List;

/** Transfer of ownership and order only, within the same transaction as the reward transfer. */
public interface StepTransferRepository {
    TemplatePlacement placement(String id);
    List<TemplatePlacement> placements(TaskId source, TaskId target);
    void placeTemplate(TemplatePlacement change);
    /** Open non-flow executions, oldest first per slot, with steps in position order. */
    List<OpenStepOrder> openStepOrders(TaskId source, TaskId target);
    void relocateOccurrenceStep(String stepId, String occurrenceId, int position);
}

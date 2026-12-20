package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.today.TodayStepPositionUpdate;

import java.util.List;

/** Execution writes never change a reusable definition. */
public interface ExecutionStepRepository extends ExecutionStepReader {
    void insertOccurrenceSteps(List<OccurrenceStep> steps);
    int nextExecutionPosition(String occurrenceId);
    /** Both snapshots must belong to the same step in the current execution transaction. */
    default void updateExecutionProgress(OccurrenceStep before, OccurrenceStep step) {
        updateExecutionProgress(List.of(new OccurrenceStep.ProgressChange(before, step)));
    }
    /** One final change per touched step, within a single execution transaction. */
    void updateExecutionProgress(List<OccurrenceStep.ProgressChange> changes);
    void deleteOccurrenceStep(String id);
    void updateOccurrenceStepPositions(List<TodayStepPositionUpdate> updates);
    /** Normal execution only; never change a group containing a frozen flow step. */
    void compactOccurrenceStepPositions(String occurrenceId);
}

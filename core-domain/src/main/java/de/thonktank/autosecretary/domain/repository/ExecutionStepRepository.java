package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.today.TodayStepPositionUpdate;

import java.util.List;

/** Execution writes never change a reusable definition. */
public interface ExecutionStepRepository extends ExecutionStepReader {
    void insertOccurrenceSteps(List<OccurrenceStep> steps);
    int nextExecutionPosition(String occurrenceId);
    /** Both snapshots must belong to the same step in the current execution transaction. */
    void updateExecutionProgress(OccurrenceStep before, OccurrenceStep step);
    void deleteOccurrenceStep(String id);
    void updateOccurrenceStepPositions(List<TodayStepPositionUpdate> updates);
    /** Normal execution only; never change a group containing a frozen flow step. */
    void compactOccurrenceStepPositions(String occurrenceId);
}

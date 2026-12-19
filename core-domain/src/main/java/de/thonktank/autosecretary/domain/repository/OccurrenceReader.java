package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OpenWork;
import de.thonktank.autosecretary.domain.model.SettlementCandidate;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Execution state and planning history within the current transaction. */
public interface OccurrenceReader {
    List<Occurrence> openOccurrences();
    List<Occurrence> completedOccurrences(LocalDate date);
    Occurrence findOccurrence(String id);
    Occurrence openOccurrence(TaskId taskId, TaskSlot slot);
    Occurrence openOccurrence(TaskId taskId);
    boolean hasOpenOccurrenceIncludingFlow(TaskId taskId, TaskSlot slot);
    /** Older open non-flow executions in settlement order that may require settlement or timer reconciliation. */
    List<SettlementCandidate> settlementCandidates(LocalDate day);
    /** Read in the same transaction as the planning candidates. */
    OpenWork openWork();
    /** Due collisions, today's endings and the latest open and latest overall collapse rows per slot. */
    List<Occurrence> planningOccurrences(LocalDate day);
    List<Occurrence> pendingAccumulatedCarries(LocalDate day);
    Occurrence earliestOpenOccurrence(TaskId taskId);
    /** Final non-flow state per task, latest harvest ordered by completion day then scheduled day. */
    Map<TaskId, ScheduleProjector.Input> scheduleInputs(List<TaskId> taskIds);
    /** Most recent genuine task schedule date, including dates collapsed into one execution. */
    Map<TaskId, LocalDate> lastPlannedOn(List<TaskId> taskIds);
}

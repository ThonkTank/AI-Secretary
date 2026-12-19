package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Queue placement, visibility and resumption markers for Today's existing executions. */
public interface TodayPlacementRepository {
    TodayQueue.AccumulatedSlots endedSlots(LocalDate day);
    List<TaskResumption> resumptions();
    /** Only step markers of the specified open occurrence, including skipped and returned steps. */
    List<TaskResumption> stepResumptions(String occurrenceId);
    /** Whole or step markers preserve open occurrences even after their return date. */
    Set<String> preservedOccurrenceIds();
    void putResumptions(List<TaskResumption> values, LocalDate day);
    default void putResumption(TaskResumption value, LocalDate day) {
        putResumptions(java.util.Collections.singletonList(value), day);
    }
    List<TodayPlacement> todayPlacements();
    Set<String> hiddenToday(LocalDate day);
    void setTodayHidden(TodayPlacement.Kind kind, String id, LocalDate day, boolean hidden);
    void putTodayPlacements(List<TodayPlacement> placements);
    void pruneTodayPlacements();
}

package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TaskResumption;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Queue placement, visibility and resumption markers for Today's existing executions. */
public interface TodayPlacementRepository {
    List<TaskResumption> resumptions();
    default boolean preservesOccurrence(String occurrenceId) {
        return TaskResumption.occurrencesToPreserve(resumptions()).contains(occurrenceId);
    }
    void putResumption(TaskResumption value, LocalDate day);
    List<TodayPlacement> todayPlacements();
    Set<String> hiddenToday(LocalDate day);
    void setTodayHidden(TodayPlacement.Kind kind, String id, LocalDate day, boolean hidden);
    void putTodayPlacement(TodayPlacement placement);
    void pruneTodayPlacements();
}

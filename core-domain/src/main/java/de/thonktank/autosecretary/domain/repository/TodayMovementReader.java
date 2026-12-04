package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.List;

/** Actionable queue identities and slots as read within the caller's write transaction. */
public interface TodayMovementReader {
    List<TodayQueue.Position> positions(LocalDate day, List<TaskResumption> resumptions);
    boolean canDefer(TaskResumption target, LocalDate day);
}

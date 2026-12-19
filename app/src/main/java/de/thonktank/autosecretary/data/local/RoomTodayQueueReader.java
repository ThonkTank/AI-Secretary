package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.TodayQueueReader;

import java.time.LocalDate;
import java.util.*;

public final class RoomTodayQueueReader implements TodayQueueReader {
    private final TodayPlacementDao dao;
    private final RoomIdQueries ids;
    private final TaskEntityMapper taskMapper = new TaskEntityMapper();

    public RoomTodayQueueReader(AppDatabase database) {
        dao = database.todayPlacements();
        ids = new RoomIdQueries(database);
    }

    @Override public List<Open> openTasks() {
        List<Open> result = new ArrayList<>();
        Map<String, LocalDate> dates = new HashMap<>();
        for (var row : dao.openQueueRows())
            result.add(new Open(row.id, TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot),
                    dates.computeIfAbsent(row.scheduledOn, LocalDate::parse), row.sortOrder,
                    MissedOccurrenceMode.valueOf(row.missedOccurrenceMode)));
        return result;
    }

    @Override public Map<TaskId, TaskSlot> ongoingTasks() {
        Map<TaskId, TaskSlot> tasks = new HashMap<>();
        for (var row : dao.ongoingQueueTasks())
            tasks.put(TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot));
        return tasks;
    }

    @Override public Map<TaskId, Task> actionableFlows(LocalDate day) {
        Map<TaskId, Task> tasks = new HashMap<>();
        for (TaskEntity entity : dao.actionableFlowTasks(day.toString())) {
            Task task = taskMapper.toDomain(entity);
            tasks.put(task.id, task);
        }
        return tasks;
    }

    @Override public List<FlowRow> flowRows() {
        List<FlowRow> result = new ArrayList<>();
        for (var row : dao.flowRows())
            result.add(new FlowRow(TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot), row.runId,
                    row.seedTitle, row.stepId, row.stepTitle, row.readyAt));
        return result;
    }

    @Override public Map<String, List<String>> openStepIds(List<String> owners) {
        Map<String, List<String>> result = new HashMap<>();
        for (var step : ids.byId(owners, dao::openStepsOfHeldOccurrences))
            result.computeIfAbsent(step.occurrenceId, key -> new ArrayList<>()).add(step.id);
        return result;
    }

    @Override public boolean canDeferOccurrence(String id, String stepId) {
        return dao.canDeferOccurrence(id, stepId);
    }
}

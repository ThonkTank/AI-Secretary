package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.TodayMovementReader;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RoomTodayMovementReader implements TodayMovementReader {
    private final TodayPlacementDao dao;
    private final LoadGraphFlowSheets flows;
    private final RoomIdQueries ids;
    private final TaskEntityMapper taskMapper = new TaskEntityMapper();

    public RoomTodayMovementReader(AppDatabase database, LoadGraphFlowSheets flows) {
        this.dao = database.todayPlacements();
        this.ids = new RoomIdQueries(database);
        this.flows = flows;
    }

    @Override public boolean canDefer(TaskResumption target, LocalDate day) {
        if (target.kind() == TodayPlacement.Kind.OCCURRENCE)
            return dao.canDeferOccurrence(target.ownerId(), target.stepId());
        return flowSheets(day).stream().anyMatch(sheet -> sheet.placement().id.equals(target.ownerId())
                && (target.isWholeExecution() || sheet.targetIds().contains(target.stepId())));
    }

    @Override public List<TodayQueue.Position> positions(LocalDate day, List<TaskResumption> resumptions) {
        List<TodayQueue.Position> result = new ArrayList<>();
        Set<String> includedTasks = new HashSet<>();
        for (var sheet : flowSheets(day)) {
            var placement = sheet.placement();
            includedTasks.add(placement.taskId.value);
            result.add(new TodayQueue.Position(TodayPlacement.Kind.FLOW_TASK_SHEET, placement.id,
                    placement.slot, placement.displayOn, placement.sortOrder, sheet.targetIds()));
        }

        var accumulated = new TodayQueue.AccumulatedSlots();
        for (var ended : dao.endedSlots(day.toString())) accumulated.ended(ended.taskId, TaskSlot.fromStorage(ended.slot));
        var open = dao.openQueueRows();
        Map<String, LocalDate> dates = new HashMap<>();
        for (var row : open) dates.computeIfAbsent(row.scheduledOn, LocalDate::parse);
        open.sort(Comparator.comparing((TodayPlacementDao.OpenRow row) -> dates.get(row.scheduledOn))
                .thenComparingInt(row -> row.sortOrder).thenComparing(row -> row.id));
        Map<String, List<String>> steps = heldOccurrenceSteps(day, resumptions);
        for (var row : open) {
            TaskSlot slot = TaskSlot.fromStorage(row.slot);
            if (!accumulated.include(row.taskId, slot, MissedOccurrenceMode.valueOf(row.missedOccurrenceMode))) continue;
            includedTasks.add(row.taskId);
            result.add(new TodayQueue.Position(TodayPlacement.Kind.OCCURRENCE, row.id, slot,
                    dates.get(row.scheduledOn), row.sortOrder, steps.getOrDefault(row.id, Collections.emptyList())));
        }
        for (var row : dao.ongoingQueueTasks()) if (!includedTasks.contains(row.taskId))
            result.add(new TodayQueue.Position(TodayPlacement.Kind.TASK, row.taskId, TaskSlot.fromStorage(row.slot),
                    LocalDate.MAX, Integer.MAX_VALUE, Collections.emptyList()));
        return result;
    }

    private List<LoadGraphFlowSheets.MovementSheet> flowSheets(LocalDate day) {
        Map<TaskId, Task> tasks = new HashMap<>();
        for (TaskEntity entity : dao.actionableFlowTasks(day.toString())) {
            Task task = taskMapper.toDomain(entity);
            tasks.put(task.id, task);
        }
        return flows.movementSheets(day, tasks);
    }

    private Map<String, List<String>> heldOccurrenceSteps(LocalDate day, List<TaskResumption> resumptions) {
        Map<String, List<String>> result = new HashMap<>();
        Set<String> owners = new HashSet<>();
        for (TaskResumption row : resumptions)
            if (row.kind() == TodayPlacement.Kind.OCCURRENCE && row.isHeldOn(day) && !row.isWholeExecution())
                owners.add(row.ownerId());
        for (var step : ids.byId(new ArrayList<>(owners), dao::openStepsOfHeldOccurrences))
            result.computeIfAbsent(step.occurrenceId, key -> new ArrayList<>()).add(step.id);
        return result;
    }
}

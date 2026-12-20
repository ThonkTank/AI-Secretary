package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.today.DayResumptions;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.*;
import java.util.function.Predicate;

/** Transaction-local queue for commands, widget and assistant. Room supplies facts, never a filtered order. */
public final class LoadTodayQueue {
    private final TodayQueueReader reader;
    private final TodayPlacementRepository placements;
    private final LoadGraphFlowSheets flows;

    public LoadTodayQueue(TodayQueueReader reader, TodayPlacementRepository placements, LoadGraphFlowSheets flows) {
        this.reader = reader;
        this.placements = placements;
        this.flows = flows;
    }

    boolean canDefer(TaskResumption target, LocalDate day) {
        // Additional accumulated executions in All can also be deferred.
        if (target.kind() == TodayPlacement.Kind.OCCURRENCE)
            return reader.canDeferOccurrence(target.ownerId(), target.stepId());
        var sheet = actions(day).sheets.get(target.ownerId());
        return sheet != null && (target.isWholeExecution() || sheet.ids().contains(target.stepId()));
    }

    private FlowAgenda actions(LocalDate day) {
        return flows.actions(day, reader);
    }

    AgendaSelection agenda(LocalDate day, TaskReader catalog, ExecutionStepReader steps) {
        var graph = actions(day);
        return new AgendaSelection(day, catalog, steps, graph, select(day, graph));
    }

    TodayQueue.Selection movement(LocalDate day) {
        return select(day, actions(day));
    }

    private TodayQueue.Selection select(LocalDate day, FlowAgenda graph) {
        var holds = new DayResumptions(day, placements.resumptions());
        var hidden = placements.hiddenToday(day);
        var rows = positions(day, graph, id -> holds.needsOpenSteps(id, hidden));
        return new TodayQueue.Selection(rows, placements.todayPlacements(), hidden, holds);
    }

    List<TodayQueue.Position> hidden(LocalDate day) {
        var hidden = placements.hiddenToday(day);
        if (hidden.isEmpty()) return Collections.emptyList();
        var saved = TodayQueue.placementsByKey(placements.todayPlacements());
        return TodayQueue.hiddenPositions(positions(day, actions(day), id -> false), saved, hidden, day);
    }

    private List<TodayQueue.Position> positions(LocalDate day, FlowAgenda graph,
                                                 Predicate<String> needsStepIds) {
        List<TodayQueue.Position> result = new ArrayList<>();
        Set<TaskId> represented = new HashSet<>();
        for (var sheet : graph.sheets.values()) {
            var p = sheet.placement;
            represented.add(p.taskId);
            result.add(new TodayQueue.Position(TodayPlacement.Kind.FLOW_TASK_SHEET, p.id, p.taskId,
                    p.slot, p.displayOn, p.sortOrder, sheet.ids()));
        }

        var slots = placements.endedSlots(day);
        var open = reader.openTasks();
        open.sort(Comparator.comparing((TodayQueueReader.Open row) -> row.scheduledOn)
                .thenComparingInt(row -> row.sortOrder).thenComparing(row -> row.id));
        List<TodayQueueReader.Open> selected = new ArrayList<>();
        List<String> held = new ArrayList<>();
        for (var row : open) {
            if (!slots.include(row.taskId.value, row.slot, row.mode)) continue;
            selected.add(row);
            if (needsStepIds.test(row.id)) held.add(row.id);
        }
        Map<String, List<String>> steps = held.isEmpty() ? Collections.emptyMap() : reader.openStepIds(held);
        for (var row : selected) {
            represented.add(row.taskId);
            result.add(new TodayQueue.Position(TodayPlacement.Kind.OCCURRENCE, row.id, row.taskId,
                    row.slot, row.scheduledOn, row.sortOrder, steps.getOrDefault(row.id, Collections.emptyList())));
        }
        reader.ongoingTasks().forEach((task, slot) -> {
            if (!represented.contains(task)) result.add(new TodayQueue.Position(TodayPlacement.Kind.TASK,
                    task.value, task, slot, LocalDate.MAX, Integer.MAX_VALUE, Collections.emptyList()));
        });
        return result;
    }
}

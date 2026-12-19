package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepReader;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.*;

/** Load details for the selected positions inside the read transaction, without partial dashboard cards. */
final class AgendaSelection {
    private final LocalDate day;
    private final CatalogRepository catalog;
    private final ExecutionStepReader steps;
    private final FlowAgenda graph;
    private final TodayQueue.Selection selection;

    AgendaSelection(LocalDate day, CatalogRepository catalog, ExecutionStepReader steps,
                    FlowAgenda graph, TodayQueue.Selection selection) {
        this.day = day;
        this.catalog = catalog;
        this.steps = steps;
        this.graph = graph;
        this.selection = selection;
    }

    TodayAgenda all() {
        var rows = selection.visible();
        return new TodayAgenda(day, items(rows, tasks(rows)));
    }

    TodayAgenda.Focus focus() {
        var rows = selection.visible();
        var tasks = tasks(rows.subList(0, Math.min(2, rows.size())));
        var first = rows.isEmpty() ? null : items(rows.subList(0, 1), tasks).get(0);
        String after = rows.size() > 1 ? tasks.get(rows.get(1).taskId).title : null;
        return new TodayAgenda.Focus(day, first, after, graph.nextDeadline());
    }

    private Map<TaskId, Task> tasks(List<TodayQueue.Position> rows) {
        Set<TaskId> ids = new LinkedHashSet<>();
        Map<TaskId, Task> result = new HashMap<>();
        for (var row : rows) {
            if (row.kind == TodayPlacement.Kind.FLOW_TASK_SHEET)
                result.put(row.taskId, graph.sheets.get(row.id).task);
            else ids.add(row.taskId);
        }
        for (Task task : catalog.tasksFor(new ArrayList<>(ids))) result.put(task.id, task);
        return result;
    }

    private List<TodayAgenda.Item> items(List<TodayQueue.Position> rows, Map<TaskId, Task> tasks) {
        List<String> ids = new ArrayList<>();
        for (var row : rows) if (row.kind == TodayPlacement.Kind.OCCURRENCE) ids.add(row.id);
        var details = OccurrenceStep.byOccurrence(steps.occurrenceStepsFor(ids));
        var offers = graph.details(rows, selection, steps);
        List<TodayAgenda.Item> result = new ArrayList<>();
        for (var row : rows) {
            var held = selection.heldSteps(row);
            if (row.kind == TodayPlacement.Kind.FLOW_TASK_SHEET)
                result.add(graph.sheets.get(row.id).item(row, held, offers));
            else {
                List<OccurrenceStep> values = row.kind == TodayPlacement.Kind.OCCURRENCE
                        ? details.getOrDefault(row.id, Collections.emptyList()) : Collections.emptyList();
                result.add(TodayAgenda.Item.task(row, tasks.get(row.taskId), day, values, held));
            }
        }
        return result;
    }
}

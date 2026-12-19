package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.*;

/** Select inside the read transaction. No partially loaded row escapes as a dashboard card. */
final class AgendaSelection {
    private final LocalDate day;
    private final StepRepository steps;
    private final List<FlowRunSummary> runs;
    private final Set<String> held;
    private final List<TodayQueue.Entry> visible;

    AgendaSelection(LocalDate day, List<Occurrence> primary, Map<TaskId, Task> tasks,
                    List<TaskScheduleEntry> conditions, LoadGraphFlowSheets.Result graph,
                    TodayPlacementRepository placements, StepRepository steps) {
        this.day = day;
        this.steps = steps;
        runs = graph.runs;
        var holds = placements.resumptions();
        held = TodayQueue.heldOccurrences(holds, day);

        // A held step may hide its entire execution. Resolve these before choosing the focus.
        List<String> ids = new ArrayList<>();
        for (var row : primary) if (held.contains(row.id)) ids.add(row.id);
        var progress = OccurrenceStep.byOccurrence(steps.occurrenceStepsFor(ids));
        List<DashboardTask> rows = new ArrayList<>();
        for (var row : primary)
            rows.add(new DashboardTask(tasks.get(row.taskId), row,
                    progress.getOrDefault(row.id, Collections.emptyList()), false));
        for (var condition : conditions)
            rows.add(new DashboardTask(tasks.get(condition.taskId), null,
                    Collections.emptyList(), false, condition.slot));
        visible = new TodayQueue(day, rows, graph.sheets, placements.todayPlacements(),
                placements.hiddenToday(day), holds).visible();
    }

    TodayAgenda all() { return new TodayAgenda(day, items(visible)); }

    TodayAgenda.Focus focus() {
        Long next = null;
        for (var run : runs) {
            Long deadline = run.readyAtEpochMillis;
            if (deadline != null && (next == null || deadline < next)) next = deadline;
        }
        var first = visible.isEmpty() ? null : items(visible.subList(0, 1)).get(0);
        return new TodayAgenda.Focus(day, first, visible.size() > 1 ? visible.get(1).title() : null, next);
    }

    private List<TodayAgenda.Item> items(List<TodayQueue.Entry> rows) {
        List<String> ids = new ArrayList<>();
        for (var row : rows)
            if (needsSteps(row)) ids.add(row.id);
        var details = OccurrenceStep.byOccurrence(steps.occurrenceStepsFor(ids));
        List<TodayAgenda.Item> result = new ArrayList<>();
        for (var row : rows) {
            var values = row.sheet == null ? details.getOrDefault(row.id, row.task.steps)
                    : Collections.<OccurrenceStep>emptyList();
            result.add(new TodayAgenda.Item(row, day, values));
        }
        return result;
    }

    private boolean needsSteps(TodayQueue.Entry row) {
        return row.kind == TodayPlacement.Kind.OCCURRENCE && !held.contains(row.id);
    }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.DashboardRow;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceReader;
import de.thonktank.autosecretary.domain.repository.RewardReader;
import de.thonktank.autosecretary.domain.repository.ExecutionStepReader;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class LoadDashboard {
    private final CatalogRepository catalog;
    private final ExecutionStepReader steps;
    private final OccurrenceReader occurrences;
    private final RewardReader balances;
    private final TodayPlacementRepository placements;
    private final LoadGraphFlowSheets graphSheets;
    private final LoadTodayQueue queue;
    private final TransactionRunner transactions;

    public LoadDashboard(CatalogRepository catalog, ExecutionStepReader steps,
                         OccurrenceReader occurrences, RewardReader balances,
                         TodayPlacementRepository placements,
                         TransactionRunner transactions,
                         LoadGraphFlowSheets graphSheets, LoadTodayQueue queue) {
        this.queue = queue;
        this.catalog = catalog;
        this.steps = steps;
        this.occurrences = occurrences;
        this.balances = balances;
        this.placements = placements;
        this.graphSheets = Objects.requireNonNull(graphSheets);
        this.transactions = Objects.requireNonNull(transactions);
    }

    public Dashboard execute(LocalDate today) {
        return transactions.inTransaction(() -> read(today));
    }

    public TodayAgenda agenda(LocalDate day) {
        return transactions.inTransaction(() -> queue.agenda(day, catalog, steps).all());
    }

    public TodayAgenda.Focus focus(LocalDate day) {
        return transactions.inTransaction(() -> queue.agenda(day, catalog, steps).focus());
    }

    private List<TaskScheduleEntry> primaryPlacements(List<TaskId> ids) {
        if (ids.isEmpty()) return Collections.emptyList();
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntriesFor(ids));
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskId id : ids) result.add(schedule.primary(id));
        return result;
    }

    private Dashboard read(LocalDate today) {
        List<Occurrence> open = occurrences.openOccurrences();
        List<Occurrence> completed = occurrences.completedOccurrences(today);
        Map<TaskId, Task> tasks = dashboardTasks(catalog.dashboardExtras(today), open, completed);
        var selected = new DashboardSelection(today, tasks, open, completed);
        var steps = OccurrenceStep.byOccurrence(this.steps.occurrenceStepsFor(selected.openIds));
        Set<String> comboOwners = selected.cardComboOwners();
        for (List<OccurrenceStep> group : steps.values())
            for (OccurrenceStep step : group) comboOwners.add(step.comboOwnerId);
        var prepared = graphSheets.prepare(today, tasks);
        prepared.addComboOwners(comboOwners);
        Map<String, ComboProgress> combos = new HashMap<>();
        for (ComboProgress combo : balances.combosFor(new ArrayList<>(comboOwners)))
            combos.put(combo.ownerId, combo);
        var rewards = balances.displayRewards(selected.openIds);
        LoadGraphFlowSheets.Result graph = prepared.display(combos);

        List<DashboardTask> additional = new ArrayList<>();
        List<DashboardTask> result = new ArrayList<>();
        for (var row : selected.primary) {
            Task task = tasks.get(row.taskId);
            result.add(item(task, row, steps, rewards, selected.backlog(row, task)));
        }
        for (var row : selected.additional)
            additional.add(item(tasks.get(row.taskId), row, steps, rewards, 0));

        var awards = balances.historyXp(selected.closedIds);
        List<DashboardRow.History> history = new ArrayList<>();
        for (var row : selected.history) {
            Task task = tasks.get(row.taskId);
            history.add(new DashboardRow.History(task, row, awards.getOrDefault(row.id, 0L), selected.canUndo(row, task)));
        }
        for (var placement : primaryPlacements(selected.withoutOccurrence(graph.sheets))) {
            Task task = tasks.get(placement.taskId);
            if (task.archived) history.add(new DashboardRow.History(task, placement.slot));
            else result.add(new DashboardTask(task, placement.slot));
        }
        result.sort(DashboardRow.ORDER);
        history.sort(DashboardRow.ORDER);
        return new Dashboard(balances.xp(), result, combos, graph.runs, graph.sheets,
                placements.todayPlacements(), placements.hiddenToday(today), additional, placements.resumptions(), history);
    }

    private Map<TaskId, Task> dashboardTasks(List<Task> extras, List<Occurrence> open,
                                              List<Occurrence> completed) {
        Map<TaskId, Task> tasks = new HashMap<>();
        for (Task task : extras) tasks.put(task.id, task);
        Set<TaskId> referenced = new HashSet<>();
        for (Occurrence row : open)
            if (row.kind != OccurrenceKind.FLOW_STEP) referenced.add(row.taskId);
        for (Occurrence row : completed)
            if (row.kind != OccurrenceKind.FLOW_STEP) referenced.add(row.taskId);
        referenced.removeAll(tasks.keySet());
        for (Task task : catalog.tasksFor(new ArrayList<>(referenced))) tasks.put(task.id, task);
        return tasks;
    }

    private static DashboardTask item(Task task, Occurrence occurrence,
                                      Map<String, List<OccurrenceStep>> steps,
                                      Map<String, RewardLedger.Display> rewards, int backlogCount) {
        return new DashboardTask(task, occurrence, steps.getOrDefault(occurrence.id, Collections.emptyList()),
                rewards.getOrDefault(occurrence.id, RewardLedger.Display.EMPTY), backlogCount);
    }
}

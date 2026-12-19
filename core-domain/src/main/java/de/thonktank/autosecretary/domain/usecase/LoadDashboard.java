package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.DashboardReader;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public final class LoadDashboard {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final DashboardReader today;
    private final TodayPlacementRepository placements;
    private final LoadGraphFlowSheets graphSheets;
    private final TransactionRunner transactions;

    public LoadDashboard(CatalogRepository catalog, StepRepository steps,
                         DashboardReader today, TodayPlacementRepository placements,
                         TransactionRunner transactions,
                         LoadGraphFlowSheets graphSheets) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.graphSheets = Objects.requireNonNull(graphSheets);
        this.transactions = Objects.requireNonNull(transactions);
    }

    public Dashboard execute(LocalDate today) {
        return transactions.inTransaction(() -> read(today));
    }

    public TodayAgenda agenda(LocalDate day) {
        return transactions.inTransaction(() -> select(day).all());
    }

    public TodayAgenda.Focus focus(LocalDate day) {
        return transactions.inTransaction(() -> select(day).focus());
    }

    private AgendaSelection select(LocalDate day) {
        List<Occurrence> open = today.openOccurrences();
        var tasks = dashboardTasks(catalog.queueExtras(), open, Collections.emptyList());
        var selected = new DashboardSelection(open, tasks, placements.endedSlots(day));
        var graph = graphSheets.prepare(day, tasks).actions();
        var conditions = primaryPlacements(selected.conditions(tasks, graph.sheets));
        return new AgendaSelection(day, selected.primary, tasks, conditions, graph, placements, steps);
    }

    private List<TaskScheduleEntry> primaryPlacements(List<TaskId> ids) {
        if (ids.isEmpty()) return Collections.emptyList();
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntriesFor(ids));
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskId id : ids) result.add(schedule.primary(id));
        return result;
    }

    private Dashboard read(LocalDate today) {
        List<Occurrence> open = this.today.openOccurrences();
        List<Occurrence> completed = this.today.completedOccurrences(today);
        Map<TaskId, Task> tasks = dashboardTasks(catalog.dashboardExtras(today), open, completed);
        var slots = new TodayQueue.AccumulatedSlots();
        for (Occurrence row : completed)
            if (row.state == OccurrenceState.ENDED_FOR_TODAY) slots.ended(row.taskId.value, row.slot);
        var selected = new DashboardSelection(open, tasks, slots);
        List<String> taskOccurrenceIds = new ArrayList<>();
        for (var row : selected.primary) taskOccurrenceIds.add(row.id);
        for (var row : selected.additional) taskOccurrenceIds.add(row.id);
        for (Occurrence row : completed)
            if (row.kind != OccurrenceKind.FLOW_STEP) taskOccurrenceIds.add(row.id);
        Map<String, List<OccurrenceStep>> steps = OccurrenceStep.byOccurrence(this.steps.occurrenceStepsFor(taskOccurrenceIds));
        Set<String> comboOwners = new HashSet<>();
        for (TaskId id : tasks.keySet()) comboOwners.add(ComboProgress.taskOwner(id));
        for (List<OccurrenceStep> group : steps.values())
            for (OccurrenceStep step : group) comboOwners.add(step.comboOwnerId);
        var prepared = graphSheets.prepare(today, tasks);
        prepared.addComboOwners(comboOwners);
        Map<String, ComboProgress> combos = new HashMap<>();
        for (ComboProgress combo : this.today.combosFor(new ArrayList<>(comboOwners)))
            combos.put(combo.ownerId, combo);
        var rewards = this.today.displayRewards(taskOccurrenceIds);
        LoadGraphFlowSheets.Result graph = prepared.display(combos);

        List<DashboardTask> additional = new ArrayList<>();
        List<DashboardTask> result = new ArrayList<>();
        for (var row : selected.primary) {
            Task task = tasks.get(row.taskId);
            result.add(item(task, row, steps, rewards, false, selected.backlog(row, task), false));
        }
        for (var row : selected.additional)
            additional.add(item(tasks.get(row.taskId), row, steps, rewards, false, 0, false));

        List<TaskId> withoutOccurrence = selected.conditions(tasks, graph.sheets);
        Set<TaskId> history = new HashSet<>();
        for (var row : completed) {
            if (row.kind == OccurrenceKind.FLOW_STEP) continue;
            Task task = tasks.get(row.taskId);
            if (task == null) continue;
            result.add(item(task, row, steps, rewards, true, 0, selected.canUndo(row, task)));
            history.add(task.id);
        }
        for (Task task : tasks.values())
            if (task.archived && today.equals(task.lastCompletedOn) && !history.contains(task.id))
                withoutOccurrence.add(task.id);
        for (var placement : primaryPlacements(withoutOccurrence)) {
            Task task = tasks.get(placement.taskId);
            result.add(new DashboardTask(task, null, Collections.emptyList(), task.archived, placement.slot));
        }
        result.sort(Comparator.comparingInt((DashboardTask item) -> item.done ? 1 : 0)
                .thenComparing(item -> item.occurrence == null
                        ? LocalDate.MAX : item.occurrence.scheduledOn)
                .thenComparingInt(item -> item.occurrence == null
                        ? item.displaySlot.rank : item.occurrence.slot.rank)
                .thenComparingInt(item -> item.occurrence == null
                        ? Integer.MAX_VALUE : item.occurrence.sortOrder)
                .thenComparingLong(item -> item.task.catalogOrder));
        return new Dashboard(this.today.xp(), result, combos, graph.runs, graph.sheets,
                this.placements.todayPlacements(), this.placements.hiddenToday(today), additional, this.placements.resumptions());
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
                                      Map<String, RewardLedger.Display> rewards, boolean done,
                                      int backlogCount, boolean undoAvailable) {
        List<OccurrenceStep> values = steps.get(occurrence.id);
        return new DashboardTask(task, occurrence, values == null ? new ArrayList<>() : values,
                done, rewards.getOrDefault(occurrence.id, RewardLedger.Display.EMPTY), occurrence.slot,
                backlogCount, undoAvailable);
    }
}

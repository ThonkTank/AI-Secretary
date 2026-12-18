package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.time.LocalDate;
import java.util.ArrayList;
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
    private final TodayRepository today;
    private final TodayPlacementRepository placements;
    private final LoadGraphFlowSheets graphSheets;
    private final TransactionRunner transactions;

    public LoadDashboard(CatalogRepository catalog, StepRepository steps,
                         TodayRepository today, TodayPlacementRepository placements,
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

    private Dashboard read(LocalDate today) {
        Map<TaskId, Task> tasks = new HashMap<>();
        for (Task task : catalog.allTasks()) tasks.put(task.id, task);
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntries());
        List<Occurrence> open = this.today.openOccurrences();
        List<Occurrence> completed = this.today.completedOccurrences(today);
        // Graph sheets load their own validated offers. Only open offers need the shared ledger.
        List<String> taskOccurrenceIds = new ArrayList<>();
        List<String> rewardIds = new ArrayList<>();
        for (Occurrence occurrence : open) {
            if (occurrence.kind != OccurrenceKind.FLOW_STEP) taskOccurrenceIds.add(occurrence.id);
            rewardIds.add(occurrence.id);
        }
        for (Occurrence occurrence : completed) {
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) continue;
            taskOccurrenceIds.add(occurrence.id);
            rewardIds.add(occurrence.id);
        }
        Map<String, List<OccurrenceStep>> steps = groupSteps(this.steps.occurrenceStepsFor(taskOccurrenceIds));
        Map<String, List<RewardBooking>> rewards = groupRewards(this.today.rewardBookings(rewardIds));

        Map<String, ComboProgress> combos = new HashMap<>();
        for (ComboProgress combo : this.today.combos()) combos.put(combo.ownerId, combo);
        LoadGraphFlowSheets.Result graph = graphSheets.execute(today, tasks, combos, rewards);
        List<DashboardTask> additional = new ArrayList<>();
        List<DashboardTask> result = new ArrayList<>();
        Set<TaskId> included = new HashSet<>();
        open.sort(Comparator.comparing((Occurrence value) -> value.scheduledOn)
                .thenComparingInt(value -> value.sortOrder).thenComparing(value -> value.id));
        Map<String, Integer> openCounts = new HashMap<>();
        Set<TaskId> openTasks = new HashSet<>();
        Set<String> flowOpenSlots = new HashSet<>();
        for (Occurrence occurrence : open) {
            String key = occurrence.taskId.value + '|' + occurrence.slot.name();
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) {
                flowOpenSlots.add(key);
                continue;
            }
            openTasks.add(occurrence.taskId);
            openCounts.put(key, openCounts.getOrDefault(key, 0) + 1);
        }
        var accumulatedSlots = new TodayQueue.AccumulatedSlots();
        for (Occurrence occurrence : completed)
            if (occurrence.state == de.thonktank.autosecretary.domain.model.OccurrenceState.ENDED_FOR_TODAY)
                accumulatedSlots.ended(occurrence.taskId.value, occurrence.slot);
        for (FlowTaskSheet sheet : graph.sheets) included.add(sheet.task.id);
        for (Occurrence occurrence : open) {
            Task task = tasks.get(occurrence.taskId);
            if (task == null || task.archived || task.conditionDone) continue;
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) continue;
            if (task.kind == TaskKind.FLOW) continue;
            String key = occurrence.taskId.value + '|' + occurrence.slot.name();
            if (!accumulatedSlots.include(task.id.value, occurrence.slot, task.missedOccurrenceMode)) {
                additional.add(item(task, occurrence, steps, rewards, false, 0, false));
                continue;
            }
            int backlog = task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE
                    ? Math.max(0, openCounts.getOrDefault(key, 1) - 1) : 0;
            result.add(item(task, occurrence, steps, rewards, false, backlog, false));
            included.add(task.id);
        }
        for (Task task : tasks.values())
            if (task.ongoing && !task.conditionText.isEmpty() && !task.archived
                    && !task.conditionDone && !included.contains(task.id)) {
                result.add(new DashboardTask(task, null, new ArrayList<>(), false,
                        schedule.primary(task.id).slot));
                included.add(task.id);
            }
        for (Occurrence occurrence : completed) {
            if (occurrence.kind == OccurrenceKind.FLOW_STEP) continue;
            Task task = tasks.get(occurrence.taskId);
            if (task == null) continue;
            String key = occurrence.taskId.value + '|' + occurrence.slot.name();
            boolean blocked = switch (UndoQueueConflict.scope(occurrence, task)) {
                case NONE -> false;
                case TASK -> openTasks.contains(task.id);
                case SLOT -> openCounts.containsKey(key);
                case SLOT_INCLUDING_FLOW -> openCounts.containsKey(key) || flowOpenSlots.contains(key);
            };
            result.add(item(task, occurrence, steps, rewards, true, 0, !blocked));
            included.add(task.id);
        }
        for (Task task : tasks.values())
            if (task.archived && today.equals(task.lastCompletedOn) && !included.contains(task.id))
                result.add(new DashboardTask(task, null, new ArrayList<>(), true,
                        schedule.primary(task.id).slot));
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

    private static DashboardTask item(Task task, Occurrence occurrence,
                                      Map<String, List<OccurrenceStep>> steps,
                                      Map<String, List<RewardBooking>> rewards, boolean done,
                                      int backlogCount, boolean undoAvailable) {
        List<OccurrenceStep> values = steps.get(occurrence.id);
        RewardLedger ledger = new RewardLedger(rewards.getOrDefault(occurrence.id, java.util.Collections.emptyList()));
        return new DashboardTask(task, occurrence, values == null ? new ArrayList<>() : values,
                done, ledger, occurrence.slot, backlogCount, undoAvailable);
    }

    private static Map<String, List<OccurrenceStep>> groupSteps(List<OccurrenceStep> values) {
        Map<String, List<OccurrenceStep>> result = new HashMap<>();
        for (OccurrenceStep step : values)
            result.computeIfAbsent(step.occurrenceId, ignored -> new ArrayList<>()).add(step);
        return result;
    }

    private static Map<String, List<RewardBooking>> groupRewards(List<RewardBooking> values) {
        Map<String, List<RewardBooking>> result = new HashMap<>();
        for (RewardBooking booking : values)
            result.computeIfAbsent(booking.effectiveOccurrenceId, ignored -> new ArrayList<>()).add(booking);
        return result;
    }

}

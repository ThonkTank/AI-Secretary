package de.thonktank.autosecretary.presentation.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBreakdown;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.today.TodayQueue;

/** Computes Today and All from one domain snapshot. Only paired rows share projected steps. */
public final class DashboardProjection {
    public interface Labels {
        String markDone();
        String allDone();
        String tomorrow();
        String compactAmount(StepAmount amount);
        String tau(int xp);
        String placement(TaskSlot slot);
        String softTime(TaskSlot slot, boolean ongoing);
    }

    private final Labels texts;

    public DashboardProjection(Labels texts) {
        this.texts = java.util.Objects.requireNonNull(texts);
    }

    public TodayUiModel mapOverview(Dashboard dashboard, LocalDate today) {
        ProjectionIndex index = new ProjectionIndex(dashboard, today, texts);
        List<CompletedTaskUiModel> completed = new ArrayList<>();
        List<TodayUiModel.OpenTask> choices = new ArrayList<>();
        List<TodayUiModel.OpenTask> other = new ArrayList<>();
        for (var item : index.queue.visible()) {
            var visible = open(item, index, TaskListScope.TODAY, Collections.emptyMap());
            choices.add(visible);
            if (index.queue.holds(item.key()).hasDeferredSteps()) {
                Map<String, FocusStepUiModel> shared = new HashMap<>();
                for (var step : visible.detail.steps) shared.put(step.id, step);
                other.add(open(item.original(), index, TaskListScope.ALL, shared));
            }
        }
        for (var item : index.queue.additional())
            other.add(open(item, index, TaskListScope.ALL, Collections.emptyMap()));
        List<TodayUiModel.HiddenTask> hidden = new ArrayList<>();
        for (TodayQueue.Entry item : index.queue.hidden()) {
            var target = item.sheet == null ? itemTarget(item.task) : TodayItemTarget.flowTaskSheet(item.id);
            hidden.add(new TodayUiModel.HiddenTask(target, item.title(), item.slot));
        }
        for (var item : dashboard.history) {
            if (item.occurrence == null) continue;
            completed.add(item.occurrence.state == OccurrenceState.ENDED_FOR_TODAY
                    ? CompletedTaskUiModel.endedForToday(item.occurrence.id, item.task.title, item.awardedXp, item.undoAvailable)
                    : CompletedTaskUiModel.of(item.occurrence.id, item.task.title, item.awardedXp, item.undoAvailable));
        }
        return TodayUiModel.overview(new XpProgress(dashboard.xp), completed, dashboard.flowRuns, choices, hidden, other);
    }

    private TodayUiModel.OpenTask open(TodayQueue.Entry item, ProjectionIndex index,
                                       TaskListScope scope, Map<String, FocusStepUiModel> shared) {
        boolean postponed = index.queue.postponed(item);
        if (item.sheet != null) {
            var detail = focus(item.sheet, index, index.steps.forFlow(item.sheet, shared));
            return new TodayUiModel.OpenTask(detail, item.slot, texts.softTime(item.slot, false),
                    item.sheet.placement.displayOn, postponed, false);
        }
        boolean deferred = scope == TaskListScope.ALL && index.queue.holds(item.key()).hasDeferredSteps();
        var task = item.task;
        var detail = focus(task, index, index.steps.forTask(task, shared));
        return new TodayUiModel.OpenTask(detail, item.slot, texts.softTime(item.slot, task.task.ongoing),
                task.occurrence == null ? null : task.occurrence.scheduledOn, postponed, deferred);
    }

    private FocusTaskUiModel focus(DashboardTask item, ProjectionIndex index, List<FocusStepUiModel> steps) {
        Task task = item.task;
        var target = TaskActionTarget.of(task.id.value, itemTarget(item), task.title,
                item.displaySlot, task.calendar.recurrence != Recurrence.ONCE, !task.conditionText.isEmpty());
        ComboProgress combo = index.dashboard.combos.get(ComboProgress.taskOwner(task.id));
        long late = RewardPolicy.lateDays(task, item.occurrence, index.today);
        boolean overdue = late > 0;
        var reward = item.routine ? RewardPolicy.routine(item.remainingVesselXp, combo)
                : RewardPolicy.singleTask(late, combo);
        int remaining = 0;
        String next = task.conditionText;
        int earned = 0;
        int planned = 0;
        for (FocusStepUiModel step : steps) {
            earned += step.earnedXp;
            planned += step.plannedXp;
            if (!step.isDone()) {
                remaining++;
                if (remaining == 1) next = step.title;
            }
        }
        if (next == null || next.isEmpty())
            next = steps.isEmpty() ? texts.markDone() : texts.allDone();
        // Visible water level is deliberately separate from the full ledger reward basis.
        int visibleEarned = Math.max(0, earned - item.collectedStepXp);
        planned = Math.max(0, planned - item.collectedStepXp);
        int done = steps.size() - remaining;
        return FocusTaskUiModel.builder(target)
                .nextAction(next)
                .steps(steps)
                .ongoing(task.ongoing)
                .overdue(overdue)
                .backlogCount(item.backlogCount)
                .placementLabel(placementLabel(target.item, index))
                .allowDefer(true)
                .allowBulkComplete(true)
                .vessel(XpVesselUiModel.quantitative(reward, done, steps.size(),
                        visibleEarned, planned, !steps.isEmpty() && visibleEarned > 0, index.rewards))
                .build();
    }

    private FocusTaskUiModel focus(FlowTaskSheet sheet, ProjectionIndex index, List<FocusStepUiModel> steps) {
        var target = actionTarget(sheet);
        String next = steps.isEmpty() ? texts.allDone() : steps.get(0).title;
        RewardBreakdown reward = RewardPolicy.routine(0, null);
        return FocusTaskUiModel.builder(target)
                .nextAction(next)
                .steps(steps)
                .ongoing(false)
                .overdue(false)
                .placementLabel(placementLabel(target.item, index))
                .allowDefer(true)
                .allowBulkComplete(false)
                .chains(flowChains(sheet, index.dashboard, index.rewards))
                .vessel(XpVesselUiModel.quantitative(reward, 0, steps.size(),
                        0, plannedXp(steps), false, index.rewards))
                .build();
    }

    private List<FlowChainUiModel> flowChains(
            FlowTaskSheet sheet, Dashboard dashboard, RewardTextFormatter rewardTexts) {
        List<FlowRunSummary> runs = new ArrayList<>(sheet.running);
        runs.sort(Comparator.comparingLong((FlowRunSummary run) -> run.queueOrder)
                .thenComparing(run -> run.id));
        List<FlowChainUiModel> result = new ArrayList<>();
        Set<String> collections = new HashSet<>();
        for (var entry : sheet.entries) {
            if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION) collections.add(entry.targetId);
        }
        for (FlowRunSummary run : runs) {
            if (run.collectionAvailable && !collections.contains(run.id)) continue;
            result.add(
                new FlowChainUiModel(run, dashboard.combos, rewardTexts));
        }
        return result;
    }

    private static int plannedXp(List<FocusStepUiModel> steps) {
        int planned = 0;
        for (FocusStepUiModel step : steps) planned += step.plannedXp;
        return planned;
    }

    private static TodayItemTarget itemTarget(DashboardTask item) {
        return item.occurrence == null ? TodayItemTarget.task(item.task.id.value)
                : TodayItemTarget.occurrence(item.occurrence.id);
    }

    private static TaskActionTarget actionTarget(FlowTaskSheet sheet) {
        return TaskActionTarget.of(sheet.task.id.value, TodayItemTarget.flowTaskSheet(sheet.placement.id),
                sheet.task.title, sheet.placement.slot, sheet.task.calendar.recurrence != Recurrence.ONCE, false);
    }

    private String placementLabel(TodayItemTarget target, ProjectionIndex index) {
        TaskSlot slot = index.queue.placementSlot(target.key());
        return slot == null ? "" : texts.placement(slot);
    }

    private static final class ProjectionIndex {
        final Dashboard dashboard;
        final LocalDate today;
        final DashboardSteps steps;
        final TodayQueue queue;
        final RewardTextFormatter rewards = new RewardTextFormatter(Locale.GERMANY);

        ProjectionIndex(Dashboard dashboard, LocalDate today, Labels texts) {
            this.dashboard = dashboard;
            this.today = today;
            queue = new TodayQueue(dashboard, today);
            steps = new DashboardSteps(dashboard, queue, texts);
        }
    }
}

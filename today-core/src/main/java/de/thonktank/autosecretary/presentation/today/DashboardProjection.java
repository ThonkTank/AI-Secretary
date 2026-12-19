package de.thonktank.autosecretary.presentation.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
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

/** Computes Today and All from one domain snapshot. All caches are local to a single projection. */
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

    public TodayUiModel map(Dashboard dashboard, LocalDate today) {
        return map(dashboard, today, false);
    }

    public TodayUiModel mapOverview(Dashboard dashboard, LocalDate today) {
        return map(dashboard, today, true);
    }

    private TodayUiModel map(Dashboard dashboard, LocalDate today, boolean overview) {
        ProjectionIndex index = new ProjectionIndex(dashboard, today, texts);
        List<TodayQueue.Entry> open = index.queue.visible();
        TodayQueue.Entry first = overview || open.isEmpty() ? null : open.get(0);
        FocusTaskUiModel focus = first == null ? null : first.sheet == null
                ? new TaskRow(first.task, today, dashboard, index).focus(index)
                : focus(first.sheet, dashboard, index, actionTarget(first.sheet));
        List<TimelineItemUiModel> timeline = new ArrayList<>();
        List<CompletedTaskUiModel> completed = new ArrayList<>();
        List<TodayUiModel.OpenTask> choices = new ArrayList<>();
        for (TodayQueue.Entry item : open) {
            if (first != null && item.key().equals(first.key())) continue;
            FocusTaskUiModel detail = null;
            TimelineTaskUiModel row;
            if (item.sheet == null) {
                TaskRow task = new TaskRow(item.task, today, dashboard, index);
                row = task.timeline(item.slot);
                if (overview) detail = task.focus(index);
            } else {
                row = timeline(item.sheet, item.slot);
                if (overview) detail = focus(item.sheet, dashboard, index, row.actionTarget);
            }
            if (overview) choices.add(new TodayUiModel.OpenTask(row, detail, item.sheet != null
                    ? item.sheet.placement.displayOn : item.task.occurrence == null ? null
                    : item.task.occurrence.scheduledOn, false));
            else timeline.add(TimelineItemUiModel.task(row));
        }
        List<TimelineTaskUiModel> hidden = new ArrayList<>();
        if (overview) {
            for (TodayQueue.Entry item : index.queue.hidden()) {
                hidden.add(item.sheet == null
                        ? new TaskRow(item.task, today, dashboard, index).timeline(item.slot)
                        : timeline(item.sheet, item.slot));
            }
        }
        for (DashboardTask item : dashboard.tasks) {
            if (item.done) {
                if (item.occurrence != null)
                    completed.add(item.occurrence.state
                            == OccurrenceState.ENDED_FOR_TODAY
                            ? CompletedTaskUiModel.endedForToday(item.occurrence.id, item.task.title, item.awardedXp, item.undoAvailable)
                            : CompletedTaskUiModel.of(item.occurrence.id, item.task.title, item.awardedXp, item.undoAvailable));
            }
        }
        List<TodayUiModel.OpenTask> other = new ArrayList<>();
        if (overview) {
            Set<String> visible = new HashSet<>();
            for (var choice : choices) visible.add(choice.key());
            Set<String> postponed = new HashSet<>();
            for (var placement : dashboard.todayPlacements)
                if (placement.displayOn.isAfter(today)) postponed.add(placement.key());
            Set<String> withHeldSteps = new HashSet<>();
            for (var row : dashboard.resumptions) if (row.isHeldOn(today)) {
                String key = row.ownerKey();
                if (row.isWholeExecution() || !visible.contains(key)) postponed.add(key);
                if (row.isDeferredStepOn(today)) withHeldSteps.add(key);
            }
            List<DashboardTask> executions = new ArrayList<>(dashboard.tasks);
            executions.addAll(dashboard.additionalExecutions);
            for (DashboardTask task : executions) {
                if (task.done) continue;
                String key = itemTarget(task).key();
                if (visible.contains(key) && !withHeldSteps.contains(key)) continue;
                TaskRow row = new TaskRow(task, today, dashboard, index);
                other.add(new TodayUiModel.OpenTask(row.timeline(task.displaySlot), row.focus(index),
                        task.occurrence == null ? null : task.occurrence.scheduledOn,
                        postponed.contains(key), withHeldSteps.contains(key)));
            }
            for (var sheet : dashboard.flowTaskSheets) {
                String key = TodayItemTarget.flowTaskSheet(sheet.placement.id).key();
                if (visible.contains(key) && !withHeldSteps.contains(key)) continue;
                var row = timeline(sheet, sheet.placement.slot);
                other.add(new TodayUiModel.OpenTask(row, focus(sheet, dashboard, index, row.actionTarget),
                        sheet.placement.displayOn, postponed.contains(key)));
            }
        }
        var xp = new XpProgress(dashboard.xp);
        return overview ? TodayUiModel.overview(xp, completed, dashboard.flowRuns, choices, hidden, other)
                : new TodayUiModel(xp, focus, timeline, completed, dashboard.flowRuns);
    }

    /** A row and its expanded card share the action identity, due state and complete ledger reward. */
    private final class TaskRow {
        final DashboardTask item;
        final List<FocusStepUiModel> steps;
        final TaskActionTarget target;
        final RewardBreakdown reward;
        final boolean overdue;

        TaskRow(DashboardTask item, LocalDate today, Dashboard dashboard, ProjectionIndex index) {
            this.item = item;
            steps = index.steps.forTask(item);
            Task task = item.task;
            target = TaskActionTarget.of(task.id.value, itemTarget(item), task.title,
                    item.displaySlot, task.calendar.recurrence != Recurrence.ONCE, !task.conditionText.isEmpty());
            ComboProgress combo = dashboard.combos.get(ComboProgress.taskOwner(task.id));
            long late = RewardPolicy.lateDays(task, item.occurrence, today);
            overdue = !item.done && late > 0;
            reward = item.routine ? RewardPolicy.routine(item.remainingVesselXp, combo)
                    : RewardPolicy.singleTask(late, combo);
        }

        TimelineTaskUiModel timeline(TaskSlot slot) {
            List<TimelineStepUiModel> progress = new ArrayList<>(steps.size());
            for (FocusStepUiModel step : steps) progress.add(TimelineStepUiModel.completion(step.isDone()));
            return TimelineTaskUiModel.of(target, target.taskId, target.title, slot,
                    texts.softTime(slot, item.task.ongoing), progress, target.terminalCondition,
                    overdue, item.task.catalogOrder, reward);
        }

        FocusTaskUiModel focus(ProjectionIndex index) {
            Task task = item.task;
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
                    .steps(steps, remaining)
                    .ongoing(task.ongoing)
                    .overdue(overdue)
                    .backlogCount(item.backlogCount)
                    .placementLabel(placementLabel(target.item, index))
                    .allowDefer(true)
                    .allowBulkComplete(true)
                    .harvestReady(!steps.isEmpty() && visibleEarned > 0)
                    .reward(reward, XpVesselUiModel.quantitative(reward, done, steps.size(),
                            visibleEarned, planned, !steps.isEmpty() && visibleEarned > 0, index.rewards))
                    .build();
        }
    }

    private FocusTaskUiModel focus(FlowTaskSheet sheet, Dashboard dashboard,
                                   ProjectionIndex index, TaskActionTarget target) {
        List<FocusStepUiModel> steps = index.steps.forFlow(sheet);
        int remaining = steps.size();
        String next = steps.isEmpty() ? texts.allDone() : steps.get(0).title;
        RewardBreakdown reward = RewardPolicy.routine(0, null);
        return FocusTaskUiModel.builder(target)
                .nextAction(next)
                .steps(steps, remaining)
                .ongoing(false)
                .overdue(false)
                .placementLabel(placementLabel(target.item, index))
                .allowDefer(true)
                .allowBulkComplete(false)
                .chains(flowChains(sheet, dashboard, index.rewards))
                .harvestReady(false)
                .reward(reward, XpVesselUiModel.quantitative(reward, 0, steps.size(),
                        0, plannedXp(steps), false, index.rewards))
                .build();
    }

    private TimelineTaskUiModel timeline(FlowTaskSheet sheet, TaskSlot displaySlot) {
        List<TimelineStepUiModel> steps = new ArrayList<>();
        for (int index = 0; index < sheet.entries.size(); index++)
            steps.add(TimelineStepUiModel.completion(false));
        return TimelineTaskUiModel.of(actionTarget(sheet),
                sheet.task.id.value, sheet.task.title, displaySlot,
                texts.softTime(displaySlot, false), steps, false, false,
                sheet.placement.sortOrder, RewardBreakdown.fromStage(0, 0));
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
        final DashboardSteps steps;
        final TodayQueue queue;
        final RewardTextFormatter rewards = new RewardTextFormatter(Locale.GERMANY);

        ProjectionIndex(Dashboard dashboard, LocalDate today, Labels texts) {
            steps = new DashboardSteps(dashboard, today, texts);
            queue = new TodayQueue(dashboard, today);
        }
    }
}

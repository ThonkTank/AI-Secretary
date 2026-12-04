package de.thonktank.autosecretary.presentation;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBreakdown;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.presentation.today.CompletedTaskUiModel;
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel;
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel;
import de.thonktank.autosecretary.presentation.today.RewardTextFormatter;
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction;
import de.thonktank.autosecretary.presentation.today.TaskActionTarget;
import de.thonktank.autosecretary.presentation.today.TimelineItemUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineStepUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.XpVesselUiModel;

public final class DashboardUiMapper {
    private final UiTextProvider texts;
    private final StepTextFormatter stepTexts;
    private final RewardTextFormatter rewardTexts;

    public DashboardUiMapper(UiTextProvider texts) {
        this(texts, new RewardTextFormatter(Locale.GERMANY));
    }

    public DashboardUiMapper(UiTextProvider texts, RewardTextFormatter rewardTexts) {
        if (texts == null || rewardTexts == null)
            throw new IllegalArgumentException("Dashboard formatters are required");
        this.texts = texts;
        this.stepTexts = new StepTextFormatter(texts);
        this.rewardTexts = rewardTexts;
    }

    public TodayUiModel map(Dashboard dashboard, LocalDate today) {
        return map(dashboard, today, false);
    }

    public TodayUiModel mapOverview(Dashboard dashboard, LocalDate today) {
        return map(dashboard, today, true);
    }

    private TodayUiModel map(Dashboard dashboard, LocalDate today, boolean overview) {
        ProjectionIndex index = new ProjectionIndex(dashboard, today);
        List<TodayQueue.Entry> open = TodayQueue.visible(dashboard, today);
        TodayQueue.Entry first = overview || open.isEmpty() ? null : open.get(0);
        FocusTaskUiModel focus = first == null ? null : first.sheet == null
                ? focus(first.task, today, dashboard, index)
                : focus(first.sheet, dashboard, index);
        List<TimelineItemUiModel> timeline = new ArrayList<>();
        List<CompletedTaskUiModel> completed = new ArrayList<>();
        List<TodayUiModel.OpenTask> choices = new ArrayList<>();
        for (TodayQueue.Entry item : open) {
            if (first != null && item.key().equals(first.key())) continue;
            FocusTaskUiModel detail = null;
            TimelineTaskUiModel row;
            if (item.sheet == null) {
                List<FocusStepUiModel> steps = focusSteps(item.task, dashboard, index);
                row = timeline(item.task, today, dashboard, item.slot, steps);
                if (overview) detail = focus(item.task, today, dashboard, index, steps);
            } else {
                row = timeline(item.sheet, item.slot);
                if (overview) detail = focus(item.sheet, dashboard, index);
            }
            timeline.add(TimelineItemUiModel.task(row));
            if (overview) choices.add(new TodayUiModel.OpenTask(row, detail, item.sheet != null
                    ? item.sheet.placement.displayOn : item.task.occurrence == null ? null
                    : item.task.occurrence.scheduledOn, false));
        }
        List<TimelineTaskUiModel> hidden = new ArrayList<>();
        if (overview) {
            for (TodayQueue.Entry item : TodayQueue.hidden(dashboard, today)) {
                hidden.add(item.sheet == null
                        ? timeline(item.task, today, dashboard, item.slot, focusSteps(item.task, dashboard, index))
                        : timeline(item.sheet, item.slot));
            }
        }
        for (DashboardTask item : dashboard.tasks) {
            if (item.done) {
                if (item.occurrence != null)
                    completed.add(item.occurrence.state
                            == OccurrenceState.ENDED_FOR_TODAY
                            ? CompletedTaskUiModel.endedForToday(item.occurrence.id, item.task.title, item.awardedXp)
                            : CompletedTaskUiModel.of(item.occurrence.id, item.task.title, item.awardedXp, true));
            }
        }
        List<TodayUiModel.OpenTask> other = new ArrayList<>();
        if (overview) {
            Set<String> visible = new HashSet<>();
            for (var choice : choices) visible.add(choice.row.actionTarget.item.key());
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
                String key = actionTarget(task).item.key();
                if (task.done || (visible.contains(key) && !withHeldSteps.contains(key))) continue;
                var steps = focusSteps(task, dashboard, index);
                var row = timeline(task, today, dashboard, task.displaySlot, steps);
                other.add(new TodayUiModel.OpenTask(row, focus(task, today, dashboard, index, steps),
                        task.occurrence == null ? null : task.occurrence.scheduledOn,
                        postponed.contains(key), withHeldSteps.contains(key)));
            }
            for (var sheet : dashboard.flowTaskSheets) {
                String key = TodayItemTarget.flowTaskSheet(sheet.placement.id).key();
                if (!visible.contains(key) || withHeldSteps.contains(key)) other.add(new TodayUiModel.OpenTask(
                        timeline(sheet, sheet.placement.slot), focus(sheet, dashboard, index),
                        sheet.placement.displayOn, postponed.contains(key)));
            }
        }
        return new TodayUiModel(new XpProgress(dashboard.xp), focus,
                timeline, completed, dashboard.flowRuns, choices, hidden, other);
    }

    private FocusTaskUiModel focus(DashboardTask item, LocalDate today, Dashboard dashboard,
                                   ProjectionIndex index) {
        return focus(item, today, dashboard, index, focusSteps(item, dashboard, index));
    }

    private FocusTaskUiModel focus(DashboardTask item, LocalDate today, Dashboard dashboard,
                                   ProjectionIndex index, List<FocusStepUiModel> steps) {
        Task task = item.task;
        int remaining = 0;
        String next = task.conditionText;
        for (FocusStepUiModel step : steps) {
            if (!step.isDone()) {
                remaining++;
                if (remaining == 1) next = step.title;
            }
        }
        if (next == null || next.isEmpty())
            next = texts.text(steps.isEmpty() ? R.string.next_mark_done : R.string.next_all_done);
        ComboProgress taskCombo = dashboard.combos.get(ComboProgress.taskOwner(task.id));
        int collected = Math.max(0, collectedXp(steps) - item.collectedStepXp);
        int planned = Math.max(0, plannedXp(steps) - item.collectedStepXp);
        RewardBreakdown reward = taskReward(item, today, taskCombo, steps, collected);
        int done = steps.size() - remaining;
        TaskActionTarget target = actionTarget(item);
        return FocusTaskUiModel.builder(target)
                .nextAction(next)
                .steps(steps, remaining)
                .ongoing(task.ongoing)
                .overdue(overdue(item, today))
                .backlogCount(item.backlogCount)
                .placementLabel(placementLabel(target.item, index))
                .allowDefer(true)
                .allowBulkComplete(true)
                .harvestReady(!steps.isEmpty() && collected > 0)
                .reward(reward, XpVesselUiModel.quantitative(reward, done, steps.size(),
                        collected, planned, !steps.isEmpty() && collected > 0, rewardTexts))
                .build();
    }

    private FocusTaskUiModel focus(FlowTaskSheet sheet, Dashboard dashboard,
                                   ProjectionIndex index) {
        List<FocusStepUiModel> steps = flowSteps(sheet, dashboard, index);
        int remaining = steps.size();
        String next = steps.isEmpty() ? texts.text(R.string.next_all_done) : steps.get(0).title;
        RewardBreakdown reward = RewardPolicy.routine(0, null);
        return FocusTaskUiModel.builder(TaskActionTarget.of(sheet.task.id.value,
                        TodayItemTarget.flowTaskSheet(sheet.placement.id), sheet.task.title,
                        sheet.placement.slot, sheet.task.recurrence != Recurrence.ONCE, false))
                .nextAction(next)
                .steps(steps, remaining)
                .ongoing(false)
                .overdue(false)
                .placementLabel(placementLabel(TodayItemTarget.flowTaskSheet(sheet.placement.id), index))
                .allowDefer(true)
                .allowBulkComplete(false)
                .chains(flowChains(sheet, dashboard))
                .harvestReady(false)
                .reward(reward, XpVesselUiModel.quantitative(reward, 0, steps.size(),
                        0, plannedXp(steps), false, rewardTexts))
                .build();
    }

    private TimelineTaskUiModel timeline(DashboardTask item, LocalDate today,
                                         Dashboard dashboard, TaskSlot displaySlot, List<FocusStepUiModel> focusSteps) {
        List<TimelineStepUiModel> steps = new ArrayList<>();
        for (FocusStepUiModel step : focusSteps)
            steps.add(TimelineStepUiModel.completion(step.isDone()));
        ComboProgress taskCombo = dashboard.combos.get(ComboProgress.taskOwner(item.task.id));
        RewardBreakdown reward = taskReward(item, today, taskCombo, focusSteps,
                Math.max(0, collectedXp(focusSteps) - item.collectedStepXp));
        TaskSlot slot = displaySlot;
        return TimelineTaskUiModel.of(actionTarget(item), item.task.id.value,
                item.task.title, slot,
                softTime(slot, item.task.ongoing), steps, !item.task.conditionText.isEmpty(),
                overdue(item, today), item.task.catalogOrder, reward);
    }

    private TimelineTaskUiModel timeline(FlowTaskSheet sheet, TaskSlot displaySlot) {
        List<TimelineStepUiModel> steps = new ArrayList<>();
        for (int index = 0; index < sheet.entries.size(); index++)
            steps.add(TimelineStepUiModel.completion(false));
        return TimelineTaskUiModel.of(TaskActionTarget.of(sheet.task.id.value,
                        TodayItemTarget.flowTaskSheet(sheet.placement.id), sheet.task.title,
                        sheet.placement.slot, sheet.task.recurrence != Recurrence.ONCE, false),
                sheet.task.id.value, sheet.task.title, displaySlot,
                softTime(displaySlot, false), steps, false, false,
                sheet.placement.sortOrder, RewardBreakdown.fromStage(0, 0));
    }

    private List<FocusStepUiModel> focusSteps(DashboardTask item, Dashboard dashboard, ProjectionIndex index) {
        List<FocusStepUiModel> steps = new ArrayList<>();
        for (OccurrenceStep step : item.steps) {
            if (index.skipped.contains(new StepKey(TodayPlacement.Kind.OCCURRENCE, step.occurrenceId, step.id))) continue;
            if (item.done && !step.done) continue;
            // Hidden and partially deferred tasks also have a full row under "Alle".
            steps.add(index.normalSteps.computeIfAbsent(step.id, id -> stepModel(item, step, dashboard, index)));
        }
        return steps;
    }

    private FocusStepUiModel stepModel(DashboardTask item, OccurrenceStep step, Dashboard dashboard,
                                       ProjectionIndex index) {
        boolean done = item.done || step.done;
        ComboProgress combo = dashboard.combos.get(step.comboOwnerId);
        RewardBreakdown reward = RewardPolicy.step(combo);
        RepetitionProgressUiModel repetition = repetition(step);
        StepExecutionUiAction action;
        if (done) action = StepExecutionUiAction.none();
        else if (repetition != null)
            action = StepExecutionUiAction.submitRepetition(step.id);
        else action = StepExecutionUiAction.toggle(step.id);
        int earnedXp = item.earnedXp(step.id);
        int plannedXp = item.plannedXp(step.id,
                earnedXp > 0 ? earnedXp : reward.resultXp);
        FocusStepUiModel mapped = FocusStepUiModel.executable(step.id, step.text,
                resumptionLabel(index, TodayPlacement.Kind.OCCURRENCE, step.occurrenceId, step.id,
                        stepTexts.compactAmount(step.prescription.amount)), step.note, done, action,
                repetition, reward, earnedXp, plannedXp);
        if (step.prescription.amount instanceof StepAmount.Duration)
            mapped = mapped.withDurationSeconds(
                    ((StepAmount.Duration) step.prescription.amount).seconds);
        return mapped;
    }

    private String resumptionLabel(ProjectionIndex index, TodayPlacement.Kind kind, String owner,
                                   String stepId, String amount) {
        if (!index.deferred.contains(new StepKey(kind, owner, stepId))) return amount;
        String label = texts.text(R.string.task_tomorrow);
        return amount.isEmpty() ? label : label + " · " + amount;
    }

    private List<FocusStepUiModel> flowSteps(FlowTaskSheet sheet, Dashboard dashboard, ProjectionIndex index) {
        List<FocusStepUiModel> result = new ArrayList<>();
        for (FlowTaskSheet.Entry entry : sheet.entries) {
            if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION && sheet.entries.size() == 1) continue;
            var key = new StepKey(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id, entry.targetId);
            result.add(index.flowSteps.computeIfAbsent(key, id -> flowStep(sheet, entry, dashboard, index)));
        }
        return result;
    }

    private FocusStepUiModel flowStep(FlowTaskSheet sheet, FlowTaskSheet.Entry entry,
                                      Dashboard dashboard, ProjectionIndex index) {
        if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION) {
            RewardBreakdown reward = RewardPolicy.routine(Math.toIntExact(entry.run.uncollectedTau),
                    dashboard.combos.get(ComboProgress.taskOwner(sheet.task.id)));
            return FocusStepUiModel.executable(entry.targetId, entry.title,
                    resumptionLabel(index, TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id,
                            entry.targetId, ""), "", false, StepExecutionUiAction.collectFlow(entry.targetId),
                    null, reward, 0, reward.resultXp);
        }
        StepPrescription prescription;
        String note;
        String id = entry.targetId;
        StepExecutionUiAction action;
        if (entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE) {
            prescription = entry.candidateTemplate.prescription;
            note = entry.candidateTemplate.note;
            action = entry.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST
                    ? StepExecutionUiAction.startFlowCandidateWithDelay(id, entry.waitAfter.proposedDelayMillis())
                    : StepExecutionUiAction.startFlowCandidate(id);
        } else {
            prescription = entry.runStep.prescription;
            note = entry.runStep.note;
            action = entry.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST
                    ? StepExecutionUiAction.toggleFlowRunStepWithDelay(id, entry.waitAfter.proposedDelayMillis())
                    : StepExecutionUiAction.toggleFlowRunStep(id);
        }
        ComboProgress combo = dashboard.combos.get(ComboProgress.stepOwner(
                entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                        ? entry.candidateTemplate.id : entry.runStep.sourceTemplateId));
        RewardBreakdown reward = entry.finalTau == null ? RewardBreakdown.fromStage(0, 0)
                : RewardPolicy.routine(Math.toIntExact(entry.finalTau),
                dashboard.combos.get(ComboProgress.taskOwner(sheet.task.id)));
        String amount = resumptionLabel(index, TodayPlacement.Kind.FLOW_TASK_SHEET,
                sheet.placement.id, id, stepTexts.compactAmount(prescription.amount));
        if (entry.finalTau != null) amount = (amount.isEmpty() ? "" : amount + " · ") + reward.resultXp + " Tau";
        FocusStepUiModel mapped = FocusStepUiModel.executableWithGrainLevel(id, entry.title,
                amount, note, false, action,
                null, reward, RewardPolicy.step(combo).comboStage, 0);
        return mapped.withNoteTarget(entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                ? entry.candidateTemplate.id : id);
    }

    private List<FlowChainUiModel> flowChains(
            FlowTaskSheet sheet, Dashboard dashboard) {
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

    private static RepetitionProgressUiModel repetition(OccurrenceStep step) {
        if (step.prescription.amount instanceof StepAmount.SetsReps) {
            StepAmount.SetsReps amount = (StepAmount.SetsReps) step.prescription.amount;
            return RepetitionProgressUiModel.sets(amount.sets, amount.repetitions,
                    step.repetitionProgress.repetitions());
        }
        if (step.prescription.amount instanceof StepAmount.Repetitions)
            return RepetitionProgressUiModel.single(
                    ((StepAmount.Repetitions) step.prescription.amount).repetitions,
                    step.repetitionProgress.repetitions());
        return null;
    }

    private RewardBreakdown taskReward(DashboardTask item, LocalDate today,
                                       ComboProgress taskCombo, List<FocusStepUiModel> steps,
                                       int collected) {
        if (steps.isEmpty()) {
            long late = item.occurrence == null ? 0
                    : RewardPolicy.lateDays(item.task, item.occurrence, today);
            return RewardPolicy.singleTask(late, taskCombo);
        }
        return RewardPolicy.routine(collected, taskCombo);
    }

    private static int collectedXp(List<FocusStepUiModel> steps) {
        int collected = 0;
        for (FocusStepUiModel step : steps) collected += step.earnedXp;
        return collected;
    }

    private static int plannedXp(List<FocusStepUiModel> steps) {
        int planned = 0;
        for (FocusStepUiModel step : steps) planned += step.plannedXp;
        return planned;
    }

    private static TaskActionTarget actionTarget(DashboardTask item) {
        return TaskActionTarget.of(item.task.id.value,
                item.occurrence == null ? TodayItemTarget.task(item.task.id.value)
                        : TodayItemTarget.occurrence(item.occurrence.id), item.task.title,
                item.displaySlot, item.task.recurrence != Recurrence.ONCE,
                !item.task.conditionText.isEmpty());
    }

    private static boolean overdue(DashboardTask item, LocalDate today) {
        LocalDate due = item.task.deadlineOn == null || item.occurrence == null
                ? item.occurrence == null ? null : item.occurrence.scheduledOn
                : item.task.deadlineOn;
        return !item.done && due != null && due.isBefore(today);
    }

    private String placementLabel(TodayItemTarget target, ProjectionIndex index) {
        TaskSlot slot = index.placements.get(target.key());
        if (slot == null) return "";
        int label = switch (slot) {
            case MORNING -> R.string.slot_morning;
            case MIDDAY -> R.string.slot_midday;
            case EVENING -> R.string.slot_evening;
            case LATER -> R.string.slot_later;
        };
        return texts.text(R.string.today_placement_label, texts.text(label));
    }

    public String softTime(TaskSlot slot, boolean ongoing) {
        if (ongoing) return texts.text(R.string.soft_time_ongoing);
        if (slot == TaskSlot.MORNING) return texts.text(R.string.soft_time_morning);
        if (slot == TaskSlot.MIDDAY) return texts.text(R.string.soft_time_midday);
        if (slot == TaskSlot.EVENING) return texts.text(R.string.soft_time_evening);
        return texts.text(R.string.soft_time_later);
    }

    private static final class StepKey {
        final TodayPlacement.Kind kind;
        final String owner;
        final String stepId;

        StepKey(TodayPlacement.Kind kind, String owner, String stepId) {
            this.kind = kind;
            this.owner = owner;
            this.stepId = stepId;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof StepKey key)) return false;
            return kind == key.kind && owner.equals(key.owner) && stepId.equals(key.stepId);
        }

        @Override public int hashCode() {
            return 31 * (31 * kind.hashCode() + owner.hashCode()) + stepId.hashCode();
        }
    }

    private static final class ProjectionIndex {
        final Map<String, FocusStepUiModel> normalSteps = new HashMap<>();
        final Map<StepKey, FocusStepUiModel> flowSteps = new HashMap<>();
        final Set<StepKey> skipped = new HashSet<>();
        final Set<StepKey> deferred = new HashSet<>();
        final Map<String, TaskSlot> placements = new HashMap<>();

        ProjectionIndex(Dashboard dashboard, LocalDate today) {
            for (var row : dashboard.resumptions) {
                if (row.isSkippedStep()) skipped.add(new StepKey(row.kind(), row.ownerId(), row.stepId()));
                if (row.isDeferredStepOn(today)) deferred.add(new StepKey(row.kind(), row.ownerId(), row.stepId()));
            }
            for (var placement : dashboard.todayPlacements)
                placements.put(placement.key(), placement.slot);
        }
    }
}

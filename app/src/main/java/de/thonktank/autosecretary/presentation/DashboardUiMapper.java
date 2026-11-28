package de.thonktank.autosecretary.presentation;

import java.time.LocalDate;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBreakdown;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.presentation.today.CompletedTaskUiModel;
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel;
import de.thonktank.autosecretary.presentation.today.RewardTextFormatter;
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction;
import de.thonktank.autosecretary.presentation.today.TaskActionTarget;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import de.thonktank.autosecretary.presentation.today.TimelineItemUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineStepUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel;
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
        List<TodaySource> open = new ArrayList<>();
        for (de.thonktank.autosecretary.domain.today.TodayQueue.Entry entry :
                de.thonktank.autosecretary.domain.today.TodayQueue.visible(dashboard, today))
            open.add(new TodaySource(entry.task, entry.sheet, entry.slot));
        TodaySource focusSource = overview || open.isEmpty() ? null : open.get(0);

        FocusTaskUiModel focus = focusSource == null ? null
                : focusSource.sheet == null
                ? focus(focusSource.task, today, dashboard, true)
                : focus(focusSource.sheet, today, dashboard, true);
        String focusId = focusSource == null ? null : focusSource.id();
        List<TimelineItemUiModel> timeline = new ArrayList<>();
        List<CompletedTaskUiModel> completed = new ArrayList<>();
        List<TodayUiModel.OpenTask> choices = new ArrayList<>();
        for (TodaySource item : open) if (!item.id().equals(focusId)) {
            TimelineTaskUiModel row = item.sheet == null
                    ? timeline(item.task, today, dashboard, item.displaySlot)
                    : timeline(item.sheet, dashboard, item.displaySlot);
            timeline.add(TimelineItemUiModel.task(row));
            if (overview) choices.add(new TodayUiModel.OpenTask(row, item.sheet == null
                    ? focus(item.task, today, dashboard, true)
                    : focus(item.sheet, today, dashboard, true), item.sheet != null ? item.sheet.placement.displayOn
                    : item.task.occurrence == null ? null : item.task.occurrence.scheduledOn, false));
        }
        List<TimelineTaskUiModel> hidden = new ArrayList<>();
        if (overview) {
            for (de.thonktank.autosecretary.domain.today.TodayQueue.Entry item :
                    de.thonktank.autosecretary.domain.today.TodayQueue.hidden(dashboard, today)) {
                hidden.add(item.sheet == null
                        ? timeline(item.task, today, dashboard, item.slot)
                        : timeline(item.sheet, dashboard, item.slot));
            }
        }
        for (DashboardTask item : dashboard.tasks) {
            if (item.done) {
                if (item.occurrence != null)
                    completed.add(item.occurrence.state
                            == de.thonktank.autosecretary.domain.model.OccurrenceState.ENDED_FOR_TODAY
                            ? CompletedTaskUiModel.endedForToday(item.occurrence.id, item.task.title, item.awardedXp)
                            : CompletedTaskUiModel.of(item.occurrence.id, item.task.title, item.awardedXp, true));
            }
        }
        List<TodayUiModel.OpenTask> other = new ArrayList<>();
        if (overview) {
            Set<String> visible = new java.util.HashSet<>();
            for (var choice : choices) visible.add(choice.row.actionTarget.item.key());
            Set<String> postponed = new java.util.HashSet<>();
            for (var placement : dashboard.todayPlacements)
                if (placement.displayOn.isAfter(today)) postponed.add(placement.key());
            Set<String> withHeldSteps = new java.util.HashSet<>();
            for (var row : dashboard.resumptions) if (row.pending(today)) {
                String key = row.kind().name() + ":" + row.ownerId();
                if (row.stepId().isEmpty() || !visible.contains(key)) postponed.add(key);
                if (!row.stepId().isEmpty() && !row.resumeOn().equals(LocalDate.MAX)) withHeldSteps.add(key);
            }
            List<DashboardTask> executions = new ArrayList<>(dashboard.tasks);
            executions.addAll(dashboard.additionalExecutions);
            for (DashboardTask task : executions) {
                String key = actionTarget(task).item.key();
                if (task.done || (visible.contains(key) && !withHeldSteps.contains(key))) continue;
                var row = timeline(task, today, dashboard, task.displaySlot);
                other.add(new TodayUiModel.OpenTask(row, focus(task, today, dashboard, true),
                        task.occurrence == null ? null : task.occurrence.scheduledOn,
                        postponed.contains(key), withHeldSteps.contains(key)));
            }
            for (var sheet : dashboard.flowTaskSheets) {
                String key = TodayItemTarget.flowTaskSheet(sheet.placement.id).key();
                if (!visible.contains(key) || withHeldSteps.contains(key)) other.add(new TodayUiModel.OpenTask(
                        timeline(sheet, dashboard, sheet.placement.slot), focus(sheet, today, dashboard, true),
                        sheet.placement.displayOn, postponed.contains(key)));
            }
        }
        return new TodayUiModel(new XpProgress(dashboard.xp), focus,
                timeline, completed, dashboard.flowRuns, choices, hidden, other);
    }

    private FocusTaskUiModel focus(DashboardTask item, LocalDate today, Dashboard dashboard,
                                   boolean allowDefer) {
        Task task = item.task;
        List<FocusStepUiModel> steps = focusSteps(item, today, dashboard);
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
                .placementLabel(placementLabel(target.item, dashboard))
                .allowDefer(allowDefer)
                .allowBulkComplete(true)
                .harvestReady(!steps.isEmpty() && collected > 0)
                .reward(reward, XpVesselUiModel.quantitative(reward, done, steps.size(),
                        collected, planned, !steps.isEmpty() && collected > 0, rewardTexts))
                .build();
    }

    private FocusTaskUiModel focus(FlowTaskSheet sheet, LocalDate today, Dashboard dashboard,
                                   boolean allowDefer) {
        List<FocusStepUiModel> steps = flowSteps(sheet, today, dashboard);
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
                .placementLabel(placementLabel(TodayItemTarget.flowTaskSheet(sheet.placement.id), dashboard))
                .allowDefer(allowDefer)
                .allowBulkComplete(false)
                .chains(flowChains(sheet, dashboard))
                .harvestReady(false)
                .reward(reward, XpVesselUiModel.quantitative(reward, 0, steps.size(),
                        0, plannedXp(steps), false, rewardTexts))
                .build();
    }

    private TimelineTaskUiModel timeline(DashboardTask item, LocalDate today,
                                         Dashboard dashboard, TaskSlot displaySlot) {
        List<FocusStepUiModel> focusSteps = focusSteps(item, today, dashboard);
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

    private TimelineTaskUiModel timeline(FlowTaskSheet sheet, Dashboard dashboard, TaskSlot displaySlot) {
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

    private List<FocusStepUiModel> focusSteps(DashboardTask item, LocalDate today, Dashboard dashboard) {
        List<FocusStepUiModel> steps = new ArrayList<>();
        for (OccurrenceStep step : item.steps) {
            if (dashboard.resumptions.stream().anyMatch(row -> row.ownerId().equals(step.occurrenceId)
                    && row.stepId().equals(step.id) && row.resumeOn().equals(LocalDate.MAX))) continue;
            if (item.done && !step.done) continue;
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
                    resumptionLabel(dashboard, TodayPlacement.Kind.OCCURRENCE, step.occurrenceId, step.id, today,
                            stepTexts.compactAmount(step.prescription.amount)), step.note, done, action,
                    repetition, reward, earnedXp, plannedXp);
            if (step.prescription.amount instanceof StepAmount.Duration)
                mapped = mapped.withDurationSeconds(
                        ((StepAmount.Duration) step.prescription.amount).seconds);
            steps.add(mapped);
        }
        return steps;
    }

    private String resumptionLabel(Dashboard dashboard, TodayPlacement.Kind kind, String owner,
                                   String stepId, LocalDate date, String amount) {
        boolean tomorrow = dashboard.resumptions.stream().anyMatch(row -> row.kind() == kind
                && row.ownerId().equals(owner) && row.stepId().equals(stepId) && row.pending(date));
        if (!tomorrow) return amount;
        String label = texts.text(R.string.task_tomorrow);
        return amount.isEmpty() ? label : label + " · " + amount;
    }

    private List<FocusStepUiModel> flowSteps(FlowTaskSheet sheet, LocalDate today, Dashboard dashboard) {
        List<FocusStepUiModel> result = new ArrayList<>();
        for (FlowTaskSheet.Entry entry : sheet.entries) {
            if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION) {
                if (sheet.entries.size() > 1) {
                    RewardBreakdown reward = RewardPolicy.routine(Math.toIntExact(entry.run.uncollectedTau),
                            dashboard.combos.get(ComboProgress.taskOwner(sheet.task.id)));
                    result.add(FocusStepUiModel.executable(entry.targetId, entry.title,
                            resumptionLabel(dashboard, TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id,
                                    entry.targetId, today, ""), "", false, StepExecutionUiAction.collectFlow(entry.targetId),
                            null, reward, 0, reward.resultXp));
                }
                continue;
            }
            de.thonktank.autosecretary.domain.model.StepPrescription prescription;
            String note;
            String id;
            StepExecutionUiAction action;
            if (entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE) {
                prescription = entry.candidateTemplate.prescription;
                note = entry.candidateTemplate.note;
                id = entry.targetId;
                action = entry.waitAfter != null
                        ? entry.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST
                            ? StepExecutionUiAction.startFlowCandidateWithDelay(entry.targetId, entry.waitAfter.proposedDelayMillis())
                            : StepExecutionUiAction.startFlowCandidate(entry.targetId)
                        : prescription.amount instanceof StepAmount.Duration
                        ? StepExecutionUiAction.startFlowCandidateWithDelay(entry.targetId,
                        ((StepAmount.Duration) prescription.amount).seconds * 1_000L)
                        : StepExecutionUiAction.startFlowCandidate(entry.targetId);
            } else {
                prescription = entry.runStep.prescription;
                note = entry.runStep.note;
                id = entry.run.steps.isEmpty() ? entry.runStep.id : entry.targetId;
                action = entry.waitAfter != null && entry.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST
                        ? StepExecutionUiAction.toggleFlowRunStepWithDelay(id, entry.waitAfter.proposedDelayMillis())
                        : StepExecutionUiAction.toggleFlowRunStep(id);
            }
            ComboProgress combo = dashboard.combos.get(ComboProgress.stepOwner(
                    entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                            ? entry.candidateTemplate.id : entry.runStep.sourceTemplateId));
            RewardBreakdown reward = entry.finalTau == null ? RewardBreakdown.fromStage(0, 0)
                    : RewardPolicy.routine(Math.toIntExact(entry.finalTau),
                    dashboard.combos.get(ComboProgress.taskOwner(sheet.task.id)));
            String amount = resumptionLabel(dashboard, TodayPlacement.Kind.FLOW_TASK_SHEET,
                    sheet.placement.id, id, today, stepTexts.compactAmount(prescription.amount));
            if (entry.finalTau != null) amount = (amount.isEmpty() ? "" : amount + " · ") + reward.resultXp + " Tau";
            FocusStepUiModel mapped = FocusStepUiModel.executableWithGrainLevel(id, entry.title,
                    amount, note, false, action,
                    null, reward, RewardPolicy.step(combo).comboStage, 0);
            result.add(mapped.withNoteTarget(entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                    ? entry.candidateTemplate.id : id));
        }
        return result;
    }

    private List<de.thonktank.autosecretary.presentation.today.FlowChainUiModel> flowChains(
            FlowTaskSheet sheet, Dashboard dashboard) {
        List<FlowRunSummary> runs = new ArrayList<>(sheet.running);
        runs.sort(java.util.Comparator.comparingLong((FlowRunSummary run) -> run.queueOrder)
                .thenComparing(run -> run.id));
        List<de.thonktank.autosecretary.presentation.today.FlowChainUiModel> result = new ArrayList<>();
        for (FlowRunSummary run : runs) {
            if (run.collectionAvailable && sheet.entries.stream().noneMatch(entry ->
                    entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION && entry.targetId.equals(run.id))) continue;
            result.add(
                new de.thonktank.autosecretary.presentation.today.FlowChainUiModel(run, dashboard.combos, rewardTexts));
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

    private static String stableId(DashboardTask item) {
        return item.occurrence == null ? "task:" + item.task.id.value
                : "occurrence:" + item.occurrence.id;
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

    private String placementLabel(TodayItemTarget target, Dashboard dashboard) {
        for (de.thonktank.autosecretary.domain.model.TodayPlacement p : dashboard.todayPlacements) {
            if (!p.kind.name().equals(target.kind.name()) || !p.id.equals(target.id)) continue;
            int label = p.slot == TaskSlot.MORNING ? R.string.slot_morning
                    : p.slot == TaskSlot.MIDDAY ? R.string.slot_midday
                    : p.slot == TaskSlot.EVENING ? R.string.slot_evening : R.string.slot_later;
            return texts.text(R.string.today_placement_label, texts.text(label));
        }
        return "";
    }

    public String softTime(TaskSlot slot, boolean ongoing) {
        if (ongoing) return texts.text(R.string.soft_time_ongoing);
        if (slot == TaskSlot.MORNING) return texts.text(R.string.soft_time_morning);
        if (slot == TaskSlot.MIDDAY) return texts.text(R.string.soft_time_midday);
        if (slot == TaskSlot.EVENING) return texts.text(R.string.soft_time_evening);
        return texts.text(R.string.soft_time_later);
    }

    private static final class TodaySource {
        final DashboardTask task;
        final FlowTaskSheet sheet;
        final TaskSlot displaySlot;
        TodaySource(DashboardTask task, FlowTaskSheet sheet, TaskSlot displaySlot) {
            this.task = task; this.sheet = sheet; this.displaySlot = displaySlot;
        }
        String id() { return sheet == null ? stableId(task) : "flow-sheet:" + sheet.placement.id; }
    }
}

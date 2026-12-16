package de.thonktank.autosecretary.presentation.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBreakdown;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.TodayPlacement;

/** Resolves each executable step once, including rows shared across the Today and All filters. */
final class DashboardSteps {
    private final Dashboard dashboard;
    private final DashboardProjection.Labels texts;
    private final Map<String, FocusStepUiModel> normalSteps = new HashMap<>();
    private final Map<StepKey, FocusStepUiModel> flowSteps = new HashMap<>();
    private final Set<StepKey> skipped = new HashSet<>();
    private final Set<StepKey> deferred = new HashSet<>();

    DashboardSteps(Dashboard dashboard, LocalDate today, DashboardProjection.Labels texts) {
        this.dashboard = dashboard;
        this.texts = texts;
        for (var row : dashboard.resumptions) {
            if (row.isSkippedStep()) skipped.add(new StepKey(row.kind(), row.ownerId(), row.stepId()));
            if (row.isDeferredStepOn(today)) deferred.add(new StepKey(row.kind(), row.ownerId(), row.stepId()));
        }
    }

    List<FocusStepUiModel> forTask(DashboardTask item) {
        List<FocusStepUiModel> steps = new ArrayList<>();
        for (OccurrenceStep step : item.steps) {
            if (skipped.contains(new StepKey(TodayPlacement.Kind.OCCURRENCE, step.occurrenceId, step.id))) continue;
            if (item.done && !step.done) continue;
            // Hidden and partially deferred tasks also have a full row under "Alle".
            steps.add(normalSteps.computeIfAbsent(step.id, id -> stepModel(item, step)));
        }
        return steps;
    }

    private FocusStepUiModel stepModel(DashboardTask item, OccurrenceStep step) {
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
                resumptionLabel(TodayPlacement.Kind.OCCURRENCE, step.occurrenceId, step.id,
                        texts.compactAmount(step.prescription.amount)), step.note, done, action,
                repetition, reward, earnedXp, plannedXp);
        if (step.prescription.amount instanceof StepAmount.Duration)
            mapped = mapped.withDurationSeconds(
                    ((StepAmount.Duration) step.prescription.amount).seconds);
        return mapped;
    }

    private String resumptionLabel(TodayPlacement.Kind kind, String owner,
                                   String stepId, String amount) {
        if (!deferred.contains(new StepKey(kind, owner, stepId))) return amount;
        String label = texts.tomorrow();
        return amount.isEmpty() ? label : label + " · " + amount;
    }

    List<FocusStepUiModel> forFlow(FlowTaskSheet sheet) {
        List<FocusStepUiModel> result = new ArrayList<>();
        for (FlowTaskSheet.Entry entry : sheet.entries) {
            if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION && sheet.entries.size() == 1) continue;
            var key = new StepKey(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id, entry.targetId);
            result.add(flowSteps.computeIfAbsent(key, id -> flowStep(sheet, entry)));
        }
        return result;
    }

    private FocusStepUiModel flowStep(FlowTaskSheet sheet, FlowTaskSheet.Entry entry) {
        if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION) {
            RewardBreakdown reward = RewardPolicy.routine(Math.toIntExact(entry.run.uncollectedTau),
                    dashboard.combos.get(ComboProgress.taskOwner(sheet.task.id)));
            return FocusStepUiModel.executable(entry.targetId, entry.title,
                    resumptionLabel(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id,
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
        String amount = resumptionLabel(TodayPlacement.Kind.FLOW_TASK_SHEET,
                sheet.placement.id, id, texts.compactAmount(prescription.amount));
        if (entry.finalTau != null) amount = (amount.isEmpty() ? "" : amount + " · ") + texts.tau(reward.resultXp);
        FocusStepUiModel mapped = FocusStepUiModel.executableWithGrainLevel(id, entry.title,
                amount, note, false, action,
                null, reward, RewardPolicy.step(combo).comboStage, 0);
        return mapped.withNoteTarget(entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                ? entry.candidateTemplate.id : id);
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
}

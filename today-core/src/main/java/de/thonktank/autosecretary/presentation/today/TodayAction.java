package de.thonktank.autosecretary.presentation.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable inputs shared by the task list, card and dialogs. No view or mutable draft crosses this boundary. */
public sealed interface TodayAction {
    sealed interface ListAction extends TodayAction {}
    record AddTask() implements ListAction {}
    record ShowOverview() implements ListAction {}
    record SelectTask(TodayItemTarget item) implements ListAction {
        public SelectTask { requireItem(item); }
    }
    record HideTask(TodayItemTarget item) implements ListAction {
        public HideTask { requireItem(item); }
    }
    record RestoreTask(TodayItemTarget item) implements ListAction {
        public RestoreTask { requireItem(item); }
    }
    record Defer(TodayItemTarget item) implements ListAction {
        public Defer { requireItem(item); }
    }
    record Tomorrow(TodayItemTarget item, String stepId) implements ListAction {
        public Tomorrow {
            requireItem(item);
            stepId = emptyToNull(stepId);
        }
    }
    record ReorderTask(TodayItemTarget source, TodayItemTarget anchor, boolean after) implements ListAction {
        public ReorderTask {
            requireItem(source);
            requireItem(anchor);
        }
    }

    sealed interface Dialog extends TodayAction {}
    record OpenTaskMenu(TaskActionTarget target) implements Dialog {
        public OpenTaskMenu { requireTarget(target); }
    }
    record RequestClose(String taskId, String title) implements Dialog {
        public RequestClose {
            requireId(taskId);
            if (title == null) title = "";
        }
    }
    record RequestEndDay(TaskActionTarget target) implements Dialog {
        public RequestEndDay { requireTarget(target); }
    }
    record EndDayHint(String occurrenceId) implements Dialog {
        public EndDayHint { requireId(occurrenceId); }
    }
    record EditTask(String requestId) implements Dialog {
        public EditTask { requireId(requestId); }
    }
    record RequestDeleteTask(String requestId) implements Dialog {
        public RequestDeleteTask { requireId(requestId); }
    }
    record ConfirmDeleteTask(String requestId) implements Dialog {
        public ConfirmDeleteTask { requireId(requestId); }
    }
    record ConfirmCloseTask(String requestId) implements Dialog {
        public ConfirmCloseTask { requireId(requestId); }
    }
    record ConfirmEndDay(String requestId) implements Dialog {
        public ConfirmEndDay { requireId(requestId); }
    }
    record AcknowledgeRequest(String requestId) implements Dialog {
        public AcknowledgeRequest { requireId(requestId); }
    }

    record AcknowledgeReward(String rewardId) implements TodayAction {
        public AcknowledgeReward { requireId(rewardId); }
    }

    sealed interface Occurrence extends TodayAction { String occurrenceId(); }
    record CompleteOccurrence(String occurrenceId) implements Occurrence {
        public CompleteOccurrence { requireId(occurrenceId); }
    }
    record CompleteRemaining(String occurrenceId) implements Occurrence {
        public CompleteRemaining { requireId(occurrenceId); }
    }
    record Harvest(String occurrenceId) implements Occurrence {
        public Harvest { requireId(occurrenceId); }
    }
    record CollectReady(String occurrenceId) implements Occurrence {
        public CollectReady { requireId(occurrenceId); }
    }
    record UndoOccurrence(String occurrenceId) implements Occurrence {
        public UndoOccurrence { requireId(occurrenceId); }
    }

    sealed interface Step extends TodayAction {}
    record CreateStep(String occurrenceId) implements Step {
        public CreateStep { requireId(occurrenceId); }
    }
    record RemoveTodayStep(String stepId) implements Step {
        public RemoveTodayStep { requireId(stepId); }
    }
    record EditStep(String stepId) implements Step {
        public EditStep { requireId(stepId); }
    }
    record FinishStep(String stepId) implements Step {
        public FinishStep { requireId(stepId); }
    }
    record AdvanceStep(String stepId) implements Step {
        public AdvanceStep { requireId(stepId); }
    }

    // Only an explicit choice overrides the proposed delay. Zero is a valid choice.
    record ToggleStep(String stepId, Long delayMillis) implements Step {
        public ToggleStep(String stepId) { this(stepId, null); }
        public ToggleStep { requireId(stepId); requireDelay(delayMillis); }
    }

    sealed interface Flow extends TodayAction {}
    record StartFlowCandidate(String candidateId, Long delayMillis) implements Flow {
        public StartFlowCandidate(String candidateId) { this(candidateId, null); }
        public StartFlowCandidate { requireId(candidateId); requireDelay(delayMillis); }
    }
    record CompleteFlowStep(String runtimeStepId, Long delayMillis) implements Flow {
        public CompleteFlowStep(String runtimeStepId) { this(runtimeStepId, null); }
        public CompleteFlowStep { requireId(runtimeStepId); requireDelay(delayMillis); }
    }
    record CollectFlow(String runId) implements Flow {
        public CollectFlow { requireId(runId); }
    }
    record AdjustFlowWait(String runId, String waitId, long readyAtEpochMillis) implements Flow {
        public AdjustFlowWait {
            requireId(runId);
            requireId(waitId);
            if (readyAtEpochMillis < 0) throw new IllegalArgumentException("Ready time must not be negative");
        }
    }

    sealed interface Repetition extends TodayAction { String stepId(); }
    record AdjustRepetition(String stepId, int delta) implements Repetition {
        public AdjustRepetition {
            requireId(stepId);
            if (delta == 0) throw new IllegalArgumentException("Adjustment must not be zero");
        }
    }
    record EditRepetition(String stepId, int index) implements Repetition {
        public EditRepetition {
            requireId(stepId);
            if (index < 0) throw new IllegalArgumentException("Saved result index is required");
        }
    }
    sealed interface Submission extends Repetition {}
    record SubmitRepetition(String stepId) implements Submission {
        public SubmitRepetition { requireId(stepId); }
    }
    record SubmitNextRepetition(String stepId) implements Submission {
        public SubmitNextRepetition { requireId(stepId); }
    }

    record StartDurationTimer(String stepId, String title, int seconds) implements TodayAction {
        public StartDurationTimer {
            requireId(stepId);
            if (title == null) title = "";
            if (seconds < 1) throw new IllegalArgumentException("Timer duration is required");
        }
    }
    sealed interface Timer extends TodayAction { String timerId(); }
    record PauseTimer(String timerId) implements Timer {
        public PauseTimer { requireId(timerId); }
    }
    record ResumeTimer(String timerId) implements Timer {
        public ResumeTimer { requireId(timerId); }
    }
    record ResetTimer(String timerId) implements Timer {
        public ResetTimer { requireId(timerId); }
    }
    record ObserveTimer(String timerId) implements Timer {
        public ObserveTimer { requireId(timerId); }
    }

    sealed interface StepInteraction extends TodayAction { String stepId(); }
    record SelectStep(String stepId) implements StepInteraction {
        public SelectStep { requireId(stepId); }
    }
    sealed interface Reorder extends StepInteraction {}
    record BeginReorder(String stepId, List<String> canonicalOrder) implements Reorder {
        public BeginReorder { requireId(stepId); canonicalOrder = snapshot(canonicalOrder); }
    }
    record PreviewReorder(String stepId, List<String> previewOrder) implements Reorder {
        public PreviewReorder { requireId(stepId); previewOrder = snapshot(previewOrder); }
    }
    record CancelReorder(String stepId) implements Reorder {
        public CancelReorder { requireId(stepId); }
    }
    record DropReorder(String stepId, String beforeStepId) implements Reorder {
        public DropReorder { requireId(stepId); beforeStepId = emptyToNull(beforeStepId); }
    }

    private static List<String> snapshot(List<String> order) {
        if (order == null) throw new IllegalArgumentException("Step order is required");
        var copy = new ArrayList<>(order);
        copy.forEach(TodayAction::requireId);
        return Collections.unmodifiableList(copy);
    }

    private static void requireDelay(Long delayMillis) {
        if (delayMillis != null && delayMillis < 0) throw new IllegalArgumentException("Delay must not be negative");
    }

    private static void requireItem(TodayItemTarget item) {
        if (item == null) throw new IllegalArgumentException("Today item is required");
    }

    private static void requireTarget(TaskActionTarget target) {
        if (target == null) throw new IllegalArgumentException("Today target is required");
    }

    private static void requireId(String value) {
        if (value == null || value.trim().isEmpty())
            throw new IllegalArgumentException("Today action identity is required");
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}

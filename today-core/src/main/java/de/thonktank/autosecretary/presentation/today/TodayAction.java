package de.thonktank.autosecretary.presentation.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Immutable inputs shared by the task list, card and dialogs. No view or mutable draft crosses this boundary. */
public sealed interface TodayAction {
    sealed interface ListAction extends TodayAction {}
    final class AddTask implements ListAction {}
    final class ChooseScope implements ListAction {
        public final TaskListScope scope;
        public ChooseScope(TaskListScope scope) { this.scope = java.util.Objects.requireNonNull(scope); }
    }
    final class ShowOverview implements ListAction {}
    abstract sealed class ItemAction implements ListAction {
        public final TodayItemTarget item;
        private ItemAction(TodayItemTarget item) { this.item = requireItem(item); }
    }
    final class SelectTask extends ItemAction {
        public SelectTask(TodayItemTarget item) { super(item); }
    }
    final class HideTask extends ItemAction {
        public HideTask(TodayItemTarget item) { super(item); }
    }
    final class RestoreTask extends ItemAction {
        public RestoreTask(TodayItemTarget item) { super(item); }
    }
    final class Defer extends ItemAction {
        public Defer(TodayItemTarget item) { super(item); }
    }
    final class Tomorrow extends ItemAction {
        public final String stepId;
        public Tomorrow(TodayItemTarget item, String stepId) {
            super(item);
            this.stepId = emptyToNull(stepId);
        }
    }
    final class ReorderTask implements ListAction {
        public final TodayItemTarget source;
        public final TodayItemTarget anchor;
        public final boolean after;
        public ReorderTask(TodayItemTarget source, TodayItemTarget anchor, boolean after) {
            this.source = requireItem(source);
            this.anchor = requireItem(anchor);
            this.after = after;
        }
    }

    sealed interface Dialog extends TodayAction {}
    final class OpenTaskMenu implements Dialog {
        public final TaskActionTarget target;
        public OpenTaskMenu(TaskActionTarget target) { this.target = requireTarget(target); }
    }
    final class RequestClose implements Dialog {
        public final String taskId;
        public final String title;
        public RequestClose(String taskId, String title) {
            this.taskId = requireId(taskId);
            this.title = title == null ? "" : title;
        }
    }
    final class RequestEndDay implements Dialog {
        public final TaskActionTarget target;
        public RequestEndDay(TaskActionTarget target) { this.target = requireTarget(target); }
    }
    final class EndDayHint implements Dialog {
        public final String occurrenceId;
        public EndDayHint(String occurrenceId) { this.occurrenceId = requireId(occurrenceId); }
    }
    abstract sealed class RequestResponse implements Dialog {
        public final String requestId;
        private RequestResponse(String requestId) { this.requestId = requireId(requestId); }
    }
    final class EditTask extends RequestResponse {
        public EditTask(String requestId) { super(requestId); }
    }
    final class RequestDeleteTask extends RequestResponse {
        public RequestDeleteTask(String requestId) { super(requestId); }
    }
    final class ConfirmDeleteTask extends RequestResponse {
        public ConfirmDeleteTask(String requestId) { super(requestId); }
    }
    final class ConfirmCloseTask extends RequestResponse {
        public ConfirmCloseTask(String requestId) { super(requestId); }
    }
    final class ConfirmEndDay extends RequestResponse {
        public ConfirmEndDay(String requestId) { super(requestId); }
    }
    final class AcknowledgeRequest extends RequestResponse {
        public AcknowledgeRequest(String requestId) { super(requestId); }
    }

    final class AcknowledgeReward implements TodayAction {
        public final String rewardId;
        public AcknowledgeReward(String rewardId) { this.rewardId = requireId(rewardId); }
    }

    abstract sealed class Occurrence implements TodayAction {
        public final String occurrenceId;
        private Occurrence(String occurrenceId) { this.occurrenceId = requireId(occurrenceId); }
    }
    final class CompleteOccurrence extends Occurrence {
        public CompleteOccurrence(String occurrenceId) { super(occurrenceId); }
    }
    final class CompleteRemaining extends Occurrence {
        public CompleteRemaining(String occurrenceId) { super(occurrenceId); }
    }
    final class Harvest extends Occurrence {
        public Harvest(String occurrenceId) { super(occurrenceId); }
    }
    final class CollectReady extends Occurrence {
        public CollectReady(String occurrenceId) { super(occurrenceId); }
    }
    final class UndoOccurrence extends Occurrence {
        public UndoOccurrence(String occurrenceId) { super(occurrenceId); }
    }

    sealed interface Step extends TodayAction {}
    final class CreateStep implements Step {
        public final String occurrenceId;
        public CreateStep(String occurrenceId) { this.occurrenceId = requireId(occurrenceId); }
    }
    final class RemoveTodayStep implements Step {
        public final String stepId;
        public RemoveTodayStep(String stepId) { this.stepId = requireId(stepId); }
    }
    final class EditStep implements Step {
        public final String stepId;
        public EditStep(String stepId) { this.stepId = requireId(stepId); }
    }
    final class FinishStep implements Step {
        public final String stepId;
        public FinishStep(String stepId) { this.stepId = requireId(stepId); }
    }
    final class AdvanceStep implements Step {
        public final String stepId;
        public AdvanceStep(String stepId) { this.stepId = requireId(stepId); }
    }

    // Only an explicit choice overrides the proposed delay. Zero is a valid choice.
    final class ToggleStep implements Step {
        public final String stepId;
        public final Long delayMillis;
        public ToggleStep(String stepId) { this(stepId, null); }
        public ToggleStep(String stepId, Long delayMillis) {
            this.stepId = requireId(stepId);
            this.delayMillis = requireDelay(delayMillis);
        }
    }

    sealed interface Flow extends TodayAction {}
    final class StartFlowCandidate implements Flow {
        public final String candidateId;
        public final Long delayMillis;
        public StartFlowCandidate(String candidateId) { this(candidateId, null); }
        public StartFlowCandidate(String candidateId, Long delayMillis) {
            this.candidateId = requireId(candidateId);
            this.delayMillis = requireDelay(delayMillis);
        }
    }
    final class CompleteFlowStep implements Flow {
        public final String runtimeStepId;
        public final Long delayMillis;
        public CompleteFlowStep(String runtimeStepId) { this(runtimeStepId, null); }
        public CompleteFlowStep(String runtimeStepId, Long delayMillis) {
            this.runtimeStepId = requireId(runtimeStepId);
            this.delayMillis = requireDelay(delayMillis);
        }
    }
    final class CollectFlow implements Flow {
        public final String runId;
        public CollectFlow(String runId) { this.runId = requireId(runId); }
    }
    final class AdjustFlowWait implements Flow {
        public final String runId;
        public final String waitId;
        public final long readyAtEpochMillis;
        public AdjustFlowWait(String runId, String waitId, long readyAtEpochMillis) {
            this.runId = requireId(runId);
            this.waitId = requireId(waitId);
            if (readyAtEpochMillis < 0) throw new IllegalArgumentException("Ready time must not be negative");
            this.readyAtEpochMillis = readyAtEpochMillis;
        }
    }

    abstract sealed class Repetition implements TodayAction {
        public final String stepId;
        private Repetition(String stepId) { this.stepId = requireId(stepId); }
    }
    final class AdjustRepetition extends Repetition {
        public final int delta;
        public AdjustRepetition(String stepId, int delta) {
            super(stepId);
            if (delta == 0) throw new IllegalArgumentException("Adjustment must not be zero");
            this.delta = delta;
        }
    }
    final class EditRepetition extends Repetition {
        public final int index;
        public EditRepetition(String stepId, int index) {
            super(stepId);
            if (index < 0) throw new IllegalArgumentException("Saved result index is required");
            this.index = index;
        }
    }
    abstract sealed class Submission extends Repetition {
        private Submission(String stepId) { super(stepId); }
    }
    final class SubmitRepetition extends Submission {
        public SubmitRepetition(String stepId) { super(stepId); }
    }
    final class SubmitNextRepetition extends Submission {
        public SubmitNextRepetition(String stepId) { super(stepId); }
    }

    final class StartDurationTimer implements TodayAction {
        public final String stepId;
        public final String title;
        public final int seconds;
        public StartDurationTimer(String stepId, String title, int seconds) {
            this.stepId = requireId(stepId);
            this.title = title == null ? "" : title;
            if (seconds < 1) throw new IllegalArgumentException("Timer duration is required");
            this.seconds = seconds;
        }
    }
    abstract sealed class Timer implements TodayAction {
        public final String timerId;
        private Timer(String timerId) { this.timerId = requireId(timerId); }
    }
    final class PauseTimer extends Timer {
        public PauseTimer(String timerId) { super(timerId); }
    }
    final class ResumeTimer extends Timer {
        public ResumeTimer(String timerId) { super(timerId); }
    }
    final class ResetTimer extends Timer {
        public ResetTimer(String timerId) { super(timerId); }
    }
    final class ObserveTimer extends Timer {
        public ObserveTimer(String timerId) { super(timerId); }
    }

    abstract sealed class StepInteraction implements TodayAction {
        public final String stepId;
        private StepInteraction(String stepId) { this.stepId = requireId(stepId); }
    }
    final class SelectStep extends StepInteraction {
        public SelectStep(String stepId) { super(stepId); }
    }
    abstract sealed class Reorder extends StepInteraction {
        private Reorder(String stepId) { super(stepId); }
    }
    final class BeginReorder extends Reorder {
        public final List<String> canonicalOrder;
        public BeginReorder(String stepId, List<String> canonicalOrder) {
            super(stepId);
            this.canonicalOrder = snapshot(canonicalOrder);
        }
    }
    final class PreviewReorder extends Reorder {
        public final List<String> previewOrder;
        public PreviewReorder(String stepId, List<String> previewOrder) {
            super(stepId);
            this.previewOrder = snapshot(previewOrder);
        }
    }
    final class CancelReorder extends Reorder {
        public CancelReorder(String stepId) { super(stepId); }
    }
    final class DropReorder extends Reorder {
        public final String beforeStepId;
        public DropReorder(String stepId, String beforeStepId) {
            super(stepId);
            this.beforeStepId = emptyToNull(beforeStepId);
        }
    }

    private static List<String> snapshot(List<String> order) {
        if (order == null) throw new IllegalArgumentException("Step order is required");
        var copy = new ArrayList<>(order);
        copy.forEach(TodayAction::requireId);
        return Collections.unmodifiableList(copy);
    }

    private static Long requireDelay(Long delayMillis) {
        if (delayMillis != null && delayMillis < 0) throw new IllegalArgumentException("Delay must not be negative");
        return delayMillis;
    }

    private static TodayItemTarget requireItem(TodayItemTarget item) {
        if (item == null) throw new IllegalArgumentException("Today item is required");
        return item;
    }

    private static TaskActionTarget requireTarget(TaskActionTarget target) {
        if (target == null) throw new IllegalArgumentException("Today target is required");
        return target;
    }

    private static String requireId(String value) {
        if (value == null || value.trim().isEmpty())
            throw new IllegalArgumentException("Today action identity is required");
        return value;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}

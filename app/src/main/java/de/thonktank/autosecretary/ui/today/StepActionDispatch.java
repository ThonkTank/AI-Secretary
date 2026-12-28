package de.thonktank.autosecretary.ui.today;

import android.content.Context;

import de.thonktank.autosecretary.FlowDurationDialog;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

/** The list, swipe actions and menu must dispatch the same projected action. */
public final class StepActionDispatch {
    private StepActionDispatch() {}

    public static void emit(Context context, StepExecutionUiAction action, TodayActionSink events) {
        switch (action.kind) {
            case TOGGLE:
                events.emit(new TodayAction.ToggleStep(action.stepId));
                return;
            case TOGGLE_FLOW_RUN_STEP:
                events.emit(new TodayAction.CompleteFlowStep(action.stepId)); return;
            case COLLECT_FLOW:
                events.emit(new TodayAction.CollectFlow(action.stepId)); return;
            case TOGGLE_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(
                                R.string.flow_delay_prompt_title), action.proposedDelayMillis,
                        delay -> events.emit(new TodayAction.ToggleStep(action.stepId, delay)));
                return;
            case TOGGLE_FLOW_RUN_STEP_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(R.string.flow_delay_prompt_title),
                        action.proposedDelayMillis, delay -> events.emit(new TodayAction.CompleteFlowStep(action.stepId, delay)));
                return;
            case START_FLOW_CANDIDATE:
                events.emit(new TodayAction.StartFlowCandidate(action.stepId));
                return;
            case START_FLOW_CANDIDATE_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(
                                R.string.flow_delay_prompt_title), action.proposedDelayMillis,
                        delay -> events.emit(new TodayAction.StartFlowCandidate(
                                action.stepId, delay)));
                return;
            case SUBMIT_REPETITION:
                events.emit(new TodayAction.SubmitRepetition(action.stepId));
                return;
            case ADVANCE_PLANNED_REPETITIONS:
                events.emit(new TodayAction.AdvanceStep(action.stepId));
                return;
            case NONE:
                return;
        }
        throw new AssertionError("Unhandled step action " + action.kind);
    }

    public static int label(StepExecutionUiAction action) {
        return switch (action.kind) {
            case ADVANCE_PLANNED_REPETITIONS, SUBMIT_REPETITION -> R.string.swipe_record_set;
            case START_FLOW_CANDIDATE, START_FLOW_CANDIDATE_WITH_DELAY -> R.string.swipe_start_flow;
            case COLLECT_FLOW -> R.string.swipe_collect;
            default -> R.string.action_complete;
        };
    }
}

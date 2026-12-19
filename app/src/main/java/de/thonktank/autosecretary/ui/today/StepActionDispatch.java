package de.thonktank.autosecretary.ui.today;

import android.content.Context;
import de.thonktank.autosecretary.FlowDurationDialog;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.presentation.today.*;

/** Executes projected card/step actions; delays write only after dialog confirmation. */
public final class StepActionDispatch {
    public static void perform(Context context, NormalTaskActions.Choice choice, TodayActionSink events) {
        if (choice.stepAction() != null) emit(context, choice.stepAction(), events);
        else events.emit(choice.action());
    }

    public static void emit(Context context, StepExecutionUiAction action, TodayActionSink events) {
        switch (action.kind) {
            case TOGGLE:
                events.emit(TodayAction.toggleStep(action.stepId));
                return;
            case TOGGLE_FLOW_RUN_STEP:
                events.emit(TodayAction.completeFlowStep(action.stepId)); return;
            case COLLECT_FLOW:
                events.emit(TodayAction.collectFlow(action.stepId)); return;
            case TOGGLE_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(
                                R.string.flow_delay_prompt_title), action.proposedDelayMillis,
                        delay -> events.emit(TodayAction.toggleStep(action.stepId, delay)));
                return;
            case TOGGLE_FLOW_RUN_STEP_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(R.string.flow_delay_prompt_title),
                        action.proposedDelayMillis, delay -> events.emit(TodayAction.completeFlowStep(action.stepId, delay)));
                return;
            case START_FLOW_CANDIDATE:
                events.emit(TodayAction.startFlowCandidate(action.stepId));
                return;
            case START_FLOW_CANDIDATE_WITH_DELAY:
                FlowDurationDialog.show(context, context.getString(
                                R.string.flow_delay_prompt_title), action.proposedDelayMillis,
                        delay -> events.emit(TodayAction.startFlowCandidate(
                                action.stepId, delay)));
                return;
            case SUBMIT_REPETITION:
                events.emit(TodayAction.submitRepetition(action.stepId));
                return;
            case ADVANCE_PLANNED_REPETITIONS:
                events.emit(TodayAction.advanceStep(action.stepId));
                return;
            case NONE:
                return;
        }
        throw new AssertionError("Unhandled step action " + action.kind);
    }

    private StepActionDispatch() {}
}

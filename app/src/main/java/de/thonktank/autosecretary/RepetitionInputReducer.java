package de.thonktank.autosecretary;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.today.FocusStepListUiModel;
import de.thonktank.autosecretary.presentation.today.FocusStepRowUiModel;
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;

/** Pure reducer for repetition drafts and submissions. */
public final class RepetitionInputReducer {
    public static final class Submission {
        public final String stepId;
        public final int value;
        public final int editingIndex;

        private Submission(String stepId, int value, int editingIndex) {
            this.stepId = stepId;
            this.value = value;
            this.editingIndex = editingIndex;
        }

        public boolean correction() { return editingIndex >= 0; }
    }

    public static final class Result {
        public final RepetitionInputState state;
        @Nullable public final Submission submission;

        private Result(RepetitionInputState state, @Nullable Submission submission) {
            this.state = state;
            this.submission = submission;
        }
    }

    public Result reduce(RepetitionInputState current, FocusStepListUiModel focus,
                         TodayAction action) {
        if (current == null || focus == null || action == null)
            throw new IllegalArgumentException("Reducer state, focus and event are required");
        String stepId = stepId(action);
        FocusStepUiModel active = activeRepetitionStep(focus);
        if (stepId == null || active == null || !active.id.equals(stepId))
            return new Result(current.reconcile(focus), null);
        if (action.kind == TodayAction.Kind.ADJUST_REPETITION) {
            return new Result(current.adjust(active, action.value), null);
        }
        if (action.kind == TodayAction.Kind.EDIT_REPETITION) {
            return new Result(current.edit(active, action.value), null);
        }
        if (action.kind == TodayAction.Kind.SUBMIT_REPETITION || action.kind == TodayAction.Kind.SUBMIT_NEXT_REPETITION) {
            return new Result(RepetitionInputState.idle(), new Submission(active.id,
                    current.valueFor(active), action.kind == TodayAction.Kind.SUBMIT_NEXT_REPETITION
                    ? -1 : current.editingIndexFor(active)));
        }
        return new Result(current, null);
    }

    @Nullable private static String stepId(TodayAction action) {
        switch (action.kind) {
            case ADJUST_REPETITION:
            case EDIT_REPETITION:
            case SUBMIT_REPETITION:
            case SUBMIT_NEXT_REPETITION:
                return action.id;
            default:
                return null;
        }
    }

    @Nullable private static FocusStepUiModel activeRepetitionStep(FocusStepListUiModel focus) {
        FocusStepRowUiModel row = focus.expandedRow();
        return row == null || row.step.repetitionProgress == null ? null : row.step;
    }
}

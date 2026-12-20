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
                         TodayAction.Repetition action) {
        if (current == null || focus == null || action == null)
            throw new IllegalArgumentException("Reducer state, focus and event are required");
        FocusStepUiModel active = activeRepetitionStep(focus);
        if (active == null || !active.id.equals(action.stepId()))
            return new Result(current.reconcile(focus), null);
        if (action instanceof TodayAction.AdjustRepetition adjust)
            return new Result(current.adjust(active, adjust.delta()), null);
        if (action instanceof TodayAction.EditRepetition edit)
            return new Result(current.edit(active, edit.index()), null);
        if (action instanceof TodayAction.Submission)
            return new Result(RepetitionInputState.idle(), new Submission(active.id,
                    current.valueFor(active), action instanceof TodayAction.SubmitNextRepetition
                    ? -1 : current.editingIndexFor(active)));
        throw new AssertionError(action.getClass());
    }

    @Nullable private static FocusStepUiModel activeRepetitionStep(FocusStepListUiModel focus) {
        FocusStepRowUiModel row = focus.expandedRow();
        return row == null || row.step.repetitionProgress == null ? null : row.step;
    }
}

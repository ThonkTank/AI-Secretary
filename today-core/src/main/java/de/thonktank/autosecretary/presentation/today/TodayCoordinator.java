package de.thonktank.autosecretary.presentation.today;

import java.util.Objects;
import java.util.function.Consumer;

import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;

/** Owns the local step selection and the drag and accessibility reorder lifecycle. */
public final class TodayCoordinator {
    private final TodayReducer reducer = new TodayReducer();
    private final Consumer<TodayReducer.ReorderWrite> persist;
    private final Consumer<TodayFeatureState> publish;
    private long sequence;
    private TodayFeatureState state;

    public TodayCoordinator(TodayUiModel initial, Consumer<TodayReducer.ReorderWrite> persist,
                            Consumer<TodayFeatureState> publish) {
        this.persist = Objects.requireNonNull(persist);
        this.publish = Objects.requireNonNull(publish);
        state = TodayFeatureState.idle(initial);
    }

    public synchronized TodayFeatureState state() { return state; }

    public synchronized void applyStepAction(TodayAction.StepInteraction action) {
        if (action == null) throw new IllegalArgumentException("Today action is required");
        String stepId = action.stepId();
        if (action instanceof TodayAction.SelectStep) apply(reducer.select(state, stepId));
        else if (action instanceof TodayAction.BeginReorder begin)
            apply(reducer.begin(state, stepId, begin.canonicalOrder()));
        else if (action instanceof TodayAction.PreviewReorder preview)
            apply(reducer.preview(state, stepId, preview.previewOrder()));
        else if (action instanceof TodayAction.CancelReorder) apply(reducer.cancel(state, stepId));
        else if (action instanceof TodayAction.DropReorder drop)
            apply(reducer.drop(state, stepId, drop.beforeStepId(), nextCommandId()));
        else throw new AssertionError(action.getClass());
    }

    public synchronized void rebind(TodayUiModel today) {
        apply(reducer.rebind(state, today));
    }

    public synchronized void reorderSucceeded(String commandId, TodayStepMoveResult result) {
        apply(reducer.succeeded(state, commandId, result));
    }

    public synchronized void reorderFailed(String commandId) {
        apply(reducer.failed(state, commandId));
    }

    private String nextCommandId() { return "today-reorder-" + ++sequence; }

    private void apply(TodayReducer.Result result) {
        if (result.state != state) {
            state = result.state;
            publish.accept(state);
        }
        if (result.write != null) persist.accept(result.write);
    }
}

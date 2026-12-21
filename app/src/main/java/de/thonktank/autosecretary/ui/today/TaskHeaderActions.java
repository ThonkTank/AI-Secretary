package de.thonktank.autosecretary.ui.today;

import android.content.Context;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.RewardAnchorKey;
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

/** Android labels and dispatch for the same row in a gesture, accessibility action or menu. */
public final class TaskHeaderActions {
    public final SwipeHeader.Action right;
    public final SwipeHeader.Action left;

    public TaskHeaderActions(Context context, TimelineTaskUiModel row, boolean expanded, TodayActionSink sink) {
        var step = row.singleFlowAction;
        right = step == null ? bind(row.swipeRight(expanded), sink)
                : new SwipeHeader.Action(FocusStepRowView.label(step),
                        () -> FocusStepRowView.emitExecution(context, step, sink));
        left = bind(row.swipeLeft(), sink);
    }

    private static SwipeHeader.Action bind(TodayAction action, TodayActionSink sink) {
        if (action == null) return null;
        int label;
        if (action instanceof TodayAction.RequestClose) label = R.string.condition_met;
        else if (action instanceof TodayAction.RequestEndDay) label = R.string.today_end_day;
        else if (action instanceof TodayAction.CollectReady) label = R.string.action_complete;
        else if (action instanceof TodayAction.SelectTask) label = R.string.swipe_open_steps;
        else if (action instanceof TodayAction.Tomorrow) label = R.string.swipe_tomorrow;
        else throw new IllegalArgumentException("Unknown task swipe: " + action);
        return new SwipeHeader.Action(label, () -> sink.emit(action));
    }

    public static RewardAnchorKey rewardAnchor(TimelineTaskUiModel row) {
        if (row.terminalCondition) return new RewardAnchorKey(RewardAnchorKey.Kind.TASK, row.taskId);
        return new RewardAnchorKey(row.total > 0 ? RewardAnchorKey.Kind.VESSEL : RewardAnchorKey.Kind.OCCURRENCE,
                row.itemId);
    }
}

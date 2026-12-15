package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;

/** Normal execution actions shared by both renderers, accessibility and the task menu. */
public final class NormalTaskActions {
    // Use the ordinary presentation value type: the Android test APK must not
    // require D8's generated RecordTag for this UI-only pair.
    public static final class Choice {
        private final int label;
        private final TodayAction action;

        private Choice(int label, TodayAction action) {
            this.label = label;
            this.action = action;
        }

        public int label() { return label; }
        public TodayAction action() { return action; }
    }

    /** TASK cards use their vessel and menu, never header swipes. */
    public static boolean hasHeaderSwipes(TimelineTaskUiModel row) {
        return row.actionTarget.item.kind != TodayItemTarget.Kind.TASK;
    }

    public static Choice right(TimelineTaskUiModel row) {
        if (row.terminalCondition)
            return new Choice(R.string.condition_met, TodayAction.requestClose(row.taskId, row.title));
        if (row.steps.stream().allMatch(step -> step.done))
            return new Choice(R.string.action_complete, TodayAction.collectReady(row.itemId));
        return new Choice(R.string.today_end_day, TodayAction.requestEndDay(row.actionTarget));
    }

    public static Choice left(TimelineTaskUiModel row) {
        return new Choice(R.string.swipe_tomorrow, TodayAction.tomorrow(row.actionTarget, null));
    }

    /** Resolve at dialog creation, not from a recycled or not-yet-mounted card. */
    public static TimelineTaskUiModel menuRow(TodayUiModel today, TaskListCatalog catalog,
                                               boolean all, String key) {
        for (var projected : TaskListProjection.rows(today, catalog, all, false)) {
            var entry = projected.entry();
            if (entry != null && entry.task != null
                    && entry.task.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE
                    && entry.task.actionTarget.item.key().equals(key)) return entry.task;
        }
        return null;
    }

    private NormalTaskActions() {}
}

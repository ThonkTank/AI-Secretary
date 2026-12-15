package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;

/** Normal execution actions shared by both renderers, accessibility and the task menu. */
public final class NormalTaskActions {
    public record Choice(int label, TodayAction action) {}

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

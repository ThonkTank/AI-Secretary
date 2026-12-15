package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;

/** Card actions shared by both renderers, accessibility and the task menu. */
public final class NormalTaskActions {
    // Use the ordinary presentation value type: the Android test APK must not
    // require D8's generated RecordTag for this UI-only pair.
    public static final class Choice {
        private final int label;
        private final TodayAction action;
        private final StepExecutionUiAction stepAction;

        private Choice(int label, TodayAction action) {
            this.label = label;
            this.action = action;
            this.stepAction = null;
        }

        private Choice(StepExecutionUiAction action) {
            this.label = stepLabel(action);
            this.action = null;
            this.stepAction = action;
        }

        public int label() { return label; }
        public TodayAction action() { return action; }
        public StepExecutionUiAction stepAction() { return stepAction; }
    }

    /** TASK cards use their vessel and menu, never header swipes. */
    public static boolean hasHeaderSwipes(TimelineTaskUiModel row) {
        return row.actionTarget.item.kind != TodayItemTarget.Kind.TASK;
    }

    public static Choice right(TimelineTaskUiModel row) {
        return right(row, null, false);
    }

    public static Choice right(TimelineTaskUiModel row, FocusTaskUiModel detail, boolean expanded) {
        if (!hasHeaderSwipes(row)) return null;
        if (row.actionTarget.item.kind == TodayItemTarget.Kind.FLOW_TASK_SHEET) {
            if (detail == null) return null;
            var choices = new java.util.ArrayList<Choice>();
            for (var step : detail.steps) if (!step.done)
                choices.add(new Choice(step.activeAction));
            for (var chain : detail.chains)
                if (chain.mode == FlowChainUiModel.Mode.READY
                        && detail.steps.stream().noneMatch(step -> step.id.equals(chain.runId)))
                    choices.add(new Choice(R.string.swipe_collect, TodayAction.collectFlow(chain.runId)));
            if (choices.size() == 1) return choices.get(0);
            return expanded ? null : new Choice(R.string.swipe_open_steps, TodayAction.selectTask(row.actionTarget));
        }
        if (row.terminalCondition)
            return new Choice(R.string.condition_met, TodayAction.requestClose(row.taskId, row.title));
        if (row.steps.stream().allMatch(step -> step.done))
            return new Choice(R.string.action_complete, TodayAction.collectReady(row.itemId));
        return new Choice(R.string.today_end_day, TodayAction.requestEndDay(row.actionTarget));
    }

    public static Choice left(TimelineTaskUiModel row) {
        return hasHeaderSwipes(row) ? new Choice(R.string.swipe_tomorrow, TodayAction.tomorrow(row.actionTarget, null)) : null;
    }

    /** Resolve at dialog creation, not from a recycled or not-yet-mounted card. */
    public static TimelineTaskUiModel menuRow(TodayUiModel today, TaskListCatalog catalog,
                                               boolean all, String key) {
        for (var projected : TaskListProjection.rows(today, catalog, all, false)) {
            var entry = projected.entry();
            if (entry != null && entry.task != null
                    && hasHeaderSwipes(entry.task)
                    && entry.task.actionTarget.item.key().equals(key)) return entry.task;
        }
        return null;
    }

    public static FocusTaskUiModel menuDetail(TodayUiModel today, boolean all, String key) {
        FocusTaskUiModel detail = null;
        for (var entry : today.openTasks)
            if (entry.row.actionTarget.item.key().equals(key)) detail = entry.detail;
        if (all) for (var entry : today.otherTasks)
            if (entry.row.actionTarget.item.key().equals(key)) detail = entry.detail;
        return detail;
    }

    public static int stepLabel(StepExecutionUiAction action) {
        return switch (action.kind) {
            case ADVANCE_PLANNED_REPETITIONS, SUBMIT_REPETITION -> R.string.swipe_record_set;
            case START_FLOW_CANDIDATE, START_FLOW_CANDIDATE_WITH_DELAY -> R.string.swipe_start_flow;
            case COLLECT_FLOW -> R.string.swipe_collect;
            default -> R.string.action_complete;
        };
    }

    private NormalTaskActions() {}
}

package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.domain.model.RewardBreakdown;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.util.List;
import java.util.Objects;

/** Immutable header for one execution in its current scope. No step list or Android callbacks. */
public final class TimelineTaskUiModel {
    public final TaskActionTarget actionTarget;
    public final String taskId;
    public final String itemId;
    public final String title;
    public final TaskSlot slot;
    public final String softTime;
    public final boolean terminalCondition;
    public final boolean overdue;
    public final RewardBreakdown reward;
    public final int backlogCount;
    public final int grainLevel;
    public final XpVesselUiModel vessel;
    public final List<FlowChainUiModel> chains;
    public final int done;
    public final int total;
    public final StepExecutionUiAction singleFlowAction;
    public final boolean canStartFlow;

    TimelineTaskUiModel(FocusTaskUiModel detail, TaskSlot displaySlot, String softTime) {
        actionTarget = detail.actionTarget;
        taskId = detail.taskId();
        itemId = detail.itemId();
        title = detail.title();
        slot = Objects.requireNonNull(displaySlot);
        this.softTime = Objects.requireNonNull(softTime);
        terminalCondition = detail.terminalCondition();
        overdue = detail.overdue;
        reward = detail.reward;
        backlogCount = detail.backlogCount;
        grainLevel = detail.grainLevel;
        chains = detail.chains;
        boolean flow = actionTarget.item.isFlowTaskSheet();
        singleFlowAction = flow ? singleAction(detail) : null;
        canStartFlow = flow && detail.steps.stream().anyMatch(step -> switch (step.activeAction.kind) {
            case START_FLOW_CANDIDATE, START_FLOW_CANDIDATE_WITH_DELAY -> true;
            default -> false;
        });
        // A sole collection lives in the chain strip, so it has no separate step row.
        total = flow && detail.steps.isEmpty() && singleFlowAction != null ? 1 : detail.vessel.total;
        done = flow ? 0 : detail.vessel.done;
        // Partial harvest in the detail and completion of all visible steps are different decisions.
        vessel = detail.vessel.withReady(total > 0 && done == total);
    }

    private static StepExecutionUiAction singleAction(FocusTaskUiModel detail) {
        if (detail.steps.size() == 1) return detail.steps.get(0).activeAction;
        if (detail.steps.isEmpty()) {
            for (var chain : detail.chains)
                if (chain.mode == FlowChainUiModel.Mode.READY)
                    return StepExecutionUiAction.collectFlow(chain.runId);
        }
        return null;
    }

    public TodayAction vesselTap() {
        if (actionTarget.item.isFlowTaskSheet()) return new TodayAction.SelectTask(actionTarget.item);
        if (terminalCondition) return new TodayAction.RequestClose(taskId, title);
        return done == total ? new TodayAction.CollectReady(itemId) : new TodayAction.EndDayHint(itemId);
    }

    public boolean canEndDay() {
        return actionTarget.item.isOccurrence() && !terminalCondition && !vessel.ready;
    }

    /** Single flow actions use the step's delay prompt. Multiple actions require an open sheet. */
    public TodayAction swipeRight(boolean expanded) {
        if (actionTarget.item.isTask()) return null;
        if (actionTarget.item.isFlowTaskSheet())
            return singleFlowAction != null || expanded ? null : new TodayAction.SelectTask(actionTarget.item);
        if (!terminalCondition && done < total) return new TodayAction.RequestEndDay(actionTarget);
        return vesselTap();
    }

    public TodayAction.Tomorrow swipeLeft() {
        return actionTarget.item.isTask() ? null : new TodayAction.Tomorrow(actionTarget.item, null);
    }
}

package de.thonktank.autosecretary.presentation.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.RewardBreakdown;

/** Task projection containing exactly the data rendered by a Today timeline leaf. */
public final class TimelineTaskUiModel {
    public final TaskActionTarget actionTarget;
    public final String taskId;
    public final String itemId;
    public final String title;
    public final TaskSlot slot;
    public final String softTime;
    public final List<TimelineStepUiModel> steps;
    public final boolean terminalCondition;
    public final boolean overdue;
    public final int comboStage;
    public final RewardBreakdown reward;

    private TimelineTaskUiModel(TaskActionTarget actionTarget,
                                TaskSlot slot,
                                String softTime, List<TimelineStepUiModel> steps,
                                boolean overdue, RewardBreakdown reward) {
        if (actionTarget == null || slot == null || softTime == null || steps == null)
            throw new IllegalArgumentException("Timeline task content is required");
        this.actionTarget = actionTarget;
        this.taskId = actionTarget.taskId;
        this.itemId = actionTarget.item.id;
        this.title = actionTarget.title;
        this.slot = slot;
        this.softTime = softTime;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.terminalCondition = actionTarget.terminalCondition;
        this.overdue = overdue;
        if (reward == null) throw new IllegalArgumentException("Timeline reward is required");
        this.comboStage = reward.comboStage;
        this.reward = reward;
    }

    public static TimelineTaskUiModel of(TaskActionTarget actionTarget,
                                         TaskSlot slot, String softTime,
                                         List<TimelineStepUiModel> steps,
                                         boolean overdue, RewardBreakdown reward) {
        return new TimelineTaskUiModel(actionTarget, slot, softTime, steps,
                overdue, reward);
    }

}

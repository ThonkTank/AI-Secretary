package de.thonktank.autosecretary.presentation.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.domain.model.RewardBreakdown;

/** Task projection containing exactly the state rendered by the Today focus card. */
public final class FocusTaskUiModel {
    public final TaskActionTarget actionTarget;
    public final String placementLabel;
    public final String nextAction;
    public final List<FocusStepUiModel> steps;
    public final int remainingSteps;
    public final boolean ongoing;
    public final boolean overdue;
    public final boolean allowDefer;
    public final boolean harvestReady;
    public final RewardBreakdown reward;
    public final int grainLevel;
    public final XpVesselUiModel vessel;
    public final int backlogCount;
    public final boolean allowBulkComplete;
    public final List<FlowChainUiModel> chains;

    private FocusTaskUiModel(Builder builder) {
        if (builder.actionTarget == null || builder.nextAction == null || builder.steps == null
                || builder.vessel == null)
            throw new IllegalArgumentException("Complete focus task content is required");
        this.actionTarget = builder.actionTarget;
        this.placementLabel = builder.placementLabel;
        this.nextAction = builder.nextAction;
        this.steps = Collections.unmodifiableList(new ArrayList<>(builder.steps));
        if (builder.vessel.total != steps.size() || builder.vessel.done > steps.size())
            throw new IllegalArgumentException("Vessel progress must describe the visible steps");
        this.remainingSteps = steps.size() - builder.vessel.done;
        this.ongoing = builder.ongoing;
        this.overdue = builder.overdue;
        this.allowDefer = builder.allowDefer;
        this.harvestReady = builder.vessel.ready;
        this.reward = builder.vessel.reward;
        this.grainLevel = builder.grainLevel == null
                ? reward.comboStage : Math.max(0, builder.grainLevel);
        this.vessel = builder.vessel;
        this.backlogCount = Math.max(0, builder.backlogCount);
        this.allowBulkComplete = builder.allowBulkComplete;
        this.chains = Collections.unmodifiableList(new ArrayList<>(builder.chains));
    }

    public String taskId() { return actionTarget.taskId; }
    public String itemId() { return actionTarget.item.id; }
    public boolean occurrenceTarget() {
        return actionTarget.item.isOccurrence();
    }
    public String title() { return actionTarget.title; }
    public boolean terminalCondition() { return actionTarget.terminalCondition; }

    public static Builder builder(TaskActionTarget target) { return new Builder(target); }

    public static final class Builder {
        private final TaskActionTarget actionTarget;
        private String placementLabel = "";
        private String nextAction = "";
        private List<FocusStepUiModel> steps = Collections.emptyList();
        private boolean ongoing;
        private boolean overdue;
        private boolean allowDefer;
        private XpVesselUiModel vessel;
        private Integer grainLevel;
        private int backlogCount;
        private boolean allowBulkComplete = true;
        private List<FlowChainUiModel> chains = Collections.emptyList();

        private Builder(TaskActionTarget target) { this.actionTarget = target; }

        public Builder placementLabel(String value) { placementLabel = value; return this; }
        public Builder nextAction(String value) { nextAction = value; return this; }
        public Builder steps(List<FocusStepUiModel> value) { steps = value; return this; }
        public Builder ongoing(boolean value) { ongoing = value; return this; }
        public Builder overdue(boolean value) { overdue = value; return this; }
        public Builder allowDefer(boolean value) { allowDefer = value; return this; }
        public Builder vessel(XpVesselUiModel value) { vessel = value; return this; }
        public Builder grainLevel(int value) { grainLevel = value; return this; }
        public Builder backlogCount(int value) { backlogCount = value; return this; }
        public Builder allowBulkComplete(boolean value) { allowBulkComplete = value; return this; }
        public Builder chains(List<FlowChainUiModel> value) { chains = value; return this; }
        public FocusTaskUiModel build() { return new FocusTaskUiModel(this); }
    }
}

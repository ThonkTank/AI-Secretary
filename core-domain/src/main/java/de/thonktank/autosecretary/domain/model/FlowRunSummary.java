package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A started, active run in the monitor and on today's sheets. No executable graph. */
public final class FlowRunSummary {
    public static final class Step {
        public final String id;
        public final String waitId;
        public final String sourceTemplateId;
        public final Long actionAtEpochMillis;
        public final long earnedTau;
        public final String title;
        public final FlowGraphRun.State state;
        public final Long readyAtEpochMillis;
        public final boolean canAdjustWait;
        public final FlowDelayPolicy waitAfter;

        public Step(String id, String sourceTemplateId, String title, FlowGraphRun.State state,
                    Long actionAtEpochMillis, Long readyAtEpochMillis, long earnedTau,
                    FlowDelayPolicy waitAfter, Long chosenDelayMillis, boolean successorStarted) {
            this.id = id;
            waitId = FlowGraphRun.waitId(id);
            this.sourceTemplateId = sourceTemplateId;
            this.title = title;
            this.state = state;
            this.actionAtEpochMillis = actionAtEpochMillis;
            this.readyAtEpochMillis = readyAtEpochMillis;
            this.earnedTau = earnedTau;
            this.waitAfter = waitAfter;
            canAdjustWait = !successorStarted && FlowGraphRun.adjustableWait(state, chosenDelayMillis);
        }
    }

    public static final class Resource {
        public final String id;
        public final String name;
        public final int units;
        public final FlowResourceState state;

        public Resource(String id, String name, int units, FlowResourceState state) {
            this.id = id;
            this.name = name == null ? "Entfernte Kapazität" : name.trim();
            this.units = units;
            this.state = state;
        }
    }

    public final String id;
    public final TaskId taskId;
    public final TaskSlot slot;
    public final String taskTitle;
    public final String seedTitle;
    public final Long readyAtEpochMillis;
    public final long queueOrder;
    public final List<Resource> resources;
    public final List<Step> steps;
    public final List<Step> available;
    public final boolean collectionAvailable;
    public final long uncollectedTau;
    private final long earnedTau;
    private final long alreadyPaidTau;

    public FlowRunSummary(String id, TaskId taskId, TaskSlot slot, String taskTitle, String seedTitle,
                          long queueOrder, long alreadyPaidTau, List<Step> steps, List<Resource> resources) {
        this.id = id;
        this.taskId = taskId;
        this.slot = slot;
        this.taskTitle = TaskTitle.requireValid(taskTitle);
        this.seedTitle = seedTitle;
        this.queueOrder = queueOrder;
        this.alreadyPaidTau = alreadyPaidTau;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.resources = Collections.unmodifiableList(new ArrayList<>(resources));
        if (steps.isEmpty()) throw new IllegalArgumentException("A started run needs its frozen steps");
        List<Step> actions = new ArrayList<>();
        long total = 0;
        Long next = null;
        boolean done = true;
        for (Step step : steps) {
            total = Math.addExact(total, step.earnedTau);
            if (step.state == FlowGraphRun.State.AVAILABLE) actions.add(step);
            if (step.state != FlowGraphRun.State.DONE) done = false;
            if (step.readyAtEpochMillis != null && (next == null || step.readyAtEpochMillis < next))
                next = step.readyAtEpochMillis;
        }
        available = Collections.unmodifiableList(actions);
        collectionAvailable = done;
        earnedTau = total;
        uncollectedTau = FlowGraphRun.outstanding(total, alreadyPaidTau);
        readyAtEpochMillis = next;
    }

    /** Completion replaces the snapshot value, including any migrated partial progress. */
    public long uncollectedAfter(Step action, long finalStepTau) {
        return FlowGraphRun.outstanding(Math.addExact(earnedTau - action.earnedTau, finalStepTau), alreadyPaidTau);
    }
}

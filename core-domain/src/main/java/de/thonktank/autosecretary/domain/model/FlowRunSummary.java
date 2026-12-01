package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Read model for the compact running strip and the functional run overview. */
public final class FlowRunSummary {
    /** Every actionable/waiting branch is represented; IDs refer to the frozen execution. */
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

        public Step(FlowGraphRun.Step step, boolean canAdjustWait) {
            id = step.id; waitId = step.waitId(); title = step.source.title;
            sourceTemplateId = step.source.id;
            actionAtEpochMillis = step.actionAtEpochMillis; earnedTau = step.earnedTau;
            state = step.state;
            readyAtEpochMillis = step.readyAtEpochMillis;
            this.canAdjustWait = canAdjustWait;
        }
    }
    public static final class Resource {
        public final String id;
        public final String name;
        public final int units;
        public final FlowResourceState state;

        public Resource(FlowGraphRun.Lease lease, String name) {
            this.id = lease.resourceId;
            this.name = name;
            this.units = lease.units;
            this.state = lease.state;
        }
    }

    public final String id;
    public final TaskId taskId;
    public final String taskTitle;
    public final String seedTitle;
    public final Long readyAtEpochMillis;
    public final long queueOrder;
    public final List<Resource> resources;
    public final List<Step> steps;
    public final boolean collectionAvailable;
    public final long uncollectedTau;

    public FlowRunSummary(FlowGraphRunRecord record, String taskTitle, List<Resource> resources) {
        FlowGraphRun run = record.run;
        FlowGraphRun.Step seed = run.steps.get(run.startStepId);
        this.id = run.id;
        this.taskId = run.taskId;
        this.taskTitle = taskTitle;
        this.seedTitle = seed.source.title;
        List<Step> states = new ArrayList<>();
        for (String stepId : run.graph.stepIds) {
            states.add(new Step(run.steps.get(stepId), run.canAdjustWait(stepId)));
        }
        this.steps = Collections.unmodifiableList(states);
        this.collectionAvailable = run.collectionAvailable();
        this.uncollectedTau = run.uncollectedTau();
        this.queueOrder = record.queueOrder;
        this.resources = Collections.unmodifiableList(new ArrayList<>(resources));
        this.readyAtEpochMillis = run.nextReadyAt();
    }
}

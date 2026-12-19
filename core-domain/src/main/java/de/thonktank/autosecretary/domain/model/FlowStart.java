package de.thonktank.autosecretary.domain.model;

/** Facts about an offered root. Only starting the run freezes the full graph. */
public final class FlowStart {
    public final TaskStepTemplate template;
    public final FlowDelayPolicy waitAfter;
    public final boolean terminal;
    public final FlowStepDemand demand;

    public FlowStart(TaskStepTemplate template, FlowDelayPolicy waitAfter, boolean terminal, FlowStepDemand demand) {
        this.template = template;
        this.waitAfter = waitAfter;
        this.terminal = terminal;
        this.demand = demand;
    }
}

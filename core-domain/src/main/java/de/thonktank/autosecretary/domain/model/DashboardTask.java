package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** An open execution or an ongoing condition. */
public final class DashboardTask extends DashboardRow {
    public final List<OccurrenceStep> steps;
    /** Classification of the full execution, independent of presentation filtering. */
    public final boolean routine;
    private final RewardLedger.Display rewards;
    public final int collectedStepXp;
    public final int remainingVesselXp;
    public final int backlogCount;

    public DashboardTask(Task task, TaskSlot slot) {
        this(task, null, slot, Collections.emptyList(), false, RewardLedger.Display.EMPTY, 0);
    }

    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps) {
        this(task, occurrence, steps, RewardLedger.Display.EMPTY, 0);
    }

    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps,
                         RewardLedger.Display rewards, int backlogCount) {
        this(task, occurrence, occurrence.slot, steps, !steps.isEmpty(), rewards, backlogCount);
        if (occurrence.state != OccurrenceState.OPEN)
            throw new IllegalArgumentException("Expected an open execution");
    }

    private DashboardTask(Task task, Occurrence occurrence, TaskSlot slot, List<OccurrenceStep> steps,
                          boolean routine, RewardLedger.Display rewards, int backlogCount) {
        super(task, occurrence, slot);
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.routine = routine;
        this.rewards = rewards;
        this.collectedStepXp = rewards.collectedStepXp;
        this.remainingVesselXp = rewards.remainingVesselXp;
        this.backlogCount = Math.max(0, backlogCount);
    }

    public DashboardTask withVisibleSteps(List<OccurrenceStep> visible) {
        return new DashboardTask(task, occurrence, displaySlot, visible, routine, rewards, backlogCount);
    }

    public int earnedXp(String stepId) { return rewards.earnedXp(stepId); }
    public int plannedXp(String stepId, int fallback) { return rewards.plannedXp(stepId, fallback); }
}

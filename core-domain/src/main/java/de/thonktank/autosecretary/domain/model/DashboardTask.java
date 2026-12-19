package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class DashboardTask {
    public final Task task;
    public final Occurrence occurrence;
    public final List<OccurrenceStep> steps;
    public final boolean done;
    /** Classification of the full execution, independent of presentation filtering. */
    public final boolean routine;
    private final RewardLedger.Display rewards;
    public final int awardedXp;
    public final int collectedStepXp;
    public final int remainingVesselXp;
    public final TaskSlot displaySlot;
    public final int backlogCount;
    /** Availability with respect to the open queue; the write transaction checks all other conditions. */
    public final boolean undoAvailable;

    /** Explicitly empty ledger, e.g. a template or a widget fixture without bookings. */
    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done) {
        this(task, occurrence, steps, done, occurrence == null ? null : occurrence.slot);
    }

    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done,
                         TaskSlot displaySlot) {
        this(task, occurrence, steps, done, RewardLedger.Display.EMPTY, displaySlot, 0, false);
    }

    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done,
                         RewardLedger.Display rewards, TaskSlot displaySlot, int backlogCount,
                         boolean undoAvailable) {
        this(task, occurrence, steps, done, !steps.isEmpty(), rewards, displaySlot, backlogCount, undoAvailable);
    }

    private DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done,
                          boolean routine, RewardLedger.Display rewards, TaskSlot displaySlot,
                          int backlogCount, boolean undoAvailable) {
        if (task == null) throw new IllegalArgumentException("Dashboard task needs a task");
        if (displaySlot == null)
            throw new IllegalArgumentException("Dashboard task needs its schedule placement");
        this.task = task;
        this.occurrence = occurrence;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.done = done;
        this.routine = routine;
        this.rewards = rewards;
        this.awardedXp = rewards.awardedXp;
        this.collectedStepXp = rewards.collectedStepXp;
        this.remainingVesselXp = rewards.remainingVesselXp;
        this.displaySlot = displaySlot;
        this.backlogCount = Math.max(0, backlogCount);
        this.undoAvailable = undoAvailable;
    }

    public DashboardTask withVisibleSteps(List<OccurrenceStep> visible) {
        return new DashboardTask(task, occurrence, visible, done, routine, rewards, displaySlot,
                backlogCount, undoAvailable);
    }

    public int earnedXp(String stepId) { return rewards.earnedXp(stepId); }
    public int plannedXp(String stepId, int fallback) { return rewards.plannedXp(stepId, fallback); }
}

package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class DashboardTask {
    public final Task task;
    public final Occurrence occurrence;
    public final List<OccurrenceStep> steps;
    public final boolean done;
    /** Classification of the full execution, independent of presentation filtering. */
    public final boolean routine;
    private final Map<String, Integer> stepEarnedXp;
    private final Map<String, Integer> stepPlannedXp;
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
        this(task, occurrence, steps, done, new RewardLedger(Collections.emptyList()), displaySlot, 0, false);
    }

    public DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done,
                         RewardLedger ledger, TaskSlot displaySlot, int backlogCount,
                         boolean undoAvailable) {
        this(task, occurrence, steps, done, !steps.isEmpty(), ledger.stepVesselXp(),
                ledger.netHeadXp(), ledger.stepDisplayPlans(), ledger.collectedStepXp(),
                ledger.remainingVesselXp(), displaySlot, backlogCount, undoAvailable);
    }

    private DashboardTask(Task task, Occurrence occurrence, List<OccurrenceStep> steps, boolean done,
                          boolean routine, Map<String, Integer> stepEarnedXp, int awardedXp,
                          Map<String, Integer> stepPlannedXp, int collectedStepXp,
                          int remainingVesselXp, TaskSlot displaySlot, int backlogCount,
                          boolean undoAvailable) {
        if (task == null) throw new IllegalArgumentException("Dashboard task needs a task");
        if (displaySlot == null)
            throw new IllegalArgumentException("Dashboard task needs its schedule placement");
        this.task = task;
        this.occurrence = occurrence;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
        this.done = done;
        this.routine = routine;
        // The maps come from the immutable ledger evaluation and can be shared with a filtered row.
        this.stepEarnedXp = stepEarnedXp;
        this.stepPlannedXp = stepPlannedXp;
        this.awardedXp = Math.max(0, awardedXp);
        this.collectedStepXp = collectedStepXp;
        this.remainingVesselXp = remainingVesselXp;
        this.displaySlot = displaySlot;
        this.backlogCount = Math.max(0, backlogCount);
        this.undoAvailable = undoAvailable;
    }

    public DashboardTask withVisibleSteps(List<OccurrenceStep> visible) {
        return new DashboardTask(task, occurrence, visible, done, routine, stepEarnedXp,
                awardedXp, stepPlannedXp, collectedStepXp, remainingVesselXp, displaySlot, backlogCount,
                undoAvailable);
    }

    public int earnedXp(String stepId) { return Math.max(0, stepEarnedXp.getOrDefault(stepId, 0)); }
    public int plannedXp(String stepId, int fallback) {
        return Math.max(0, stepPlannedXp.getOrDefault(stepId, fallback));
    }
}

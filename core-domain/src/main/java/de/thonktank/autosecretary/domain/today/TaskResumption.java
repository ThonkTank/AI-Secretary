package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A deferred execution or step, or a step skipped while another step is deferred. */
public final class TaskResumption {
    private static final String WHOLE_EXECUTION = "";
    private static final LocalDate SKIPPED_STEP = LocalDate.MAX;

    private final TodayPlacement.Kind kind;
    private final String ownerId;
    private final String stepId;
    private final LocalDate resumeOn;

    private TaskResumption(TodayPlacement.Kind kind, String ownerId, String stepId, LocalDate resumeOn) {
        if (kind == null || ownerId == null || ownerId.isEmpty() || stepId == null || resumeOn == null)
            throw new IllegalArgumentException("Execution identity and resumption date required");
        this.kind = kind;
        this.ownerId = ownerId;
        this.stepId = stepId;
        this.resumeOn = resumeOn;
    }

    public static TaskResumption deferUntil(TodayPlacement.Kind kind, String ownerId, String stepId,
                                            LocalDate resumeOn) {
        return new TaskResumption(kind, ownerId, stepId == null ? WHOLE_EXECUTION : stepId, resumeOn);
    }

    public static TaskResumption skipOccurrenceStep(String occurrenceId, String stepId) {
        if (stepId == null || WHOLE_EXECUTION.equals(stepId))
            throw new IllegalArgumentException("Step identity required");
        return new TaskResumption(TodayPlacement.Kind.OCCURRENCE, occurrenceId, stepId, SKIPPED_STEP);
    }

    public static TaskResumption fromStorage(TodayPlacement.Kind kind, String ownerId, String stepId,
                                             LocalDate resumeOn) {
        return new TaskResumption(kind, ownerId, stepId, resumeOn);
    }

    public TodayPlacement.Kind kind() { return kind; }
    public String ownerId() { return ownerId; }
    public String stepId() { return stepId; }
    public LocalDate resumeOn() { return resumeOn; }
    public String ownerKey() { return kind.name() + ":" + ownerId; }

    public boolean belongsTo(TodayPlacement.Kind kind, String ownerId) {
        return this.kind == kind && this.ownerId.equals(ownerId);
    }

    public boolean isWholeExecution() { return WHOLE_EXECUTION.equals(stepId); }
    public boolean isSkippedStep() { return !isWholeExecution() && SKIPPED_STEP.equals(resumeOn); }

    /** Skipped steps remain held for the lifetime of the execution. */
    public boolean isHeldOn(LocalDate day) { return isSkippedStep() || resumeOn.isAfter(day); }

    public boolean isDeferredStepOn(LocalDate day) {
        return !isWholeExecution() && !isSkippedStep() && resumeOn.isAfter(day);
    }

    /** Occurrence markers retain the original execution across day changes, including after its return date. */
    public static Set<String> occurrencesToPreserve(List<TaskResumption> rows) {
        Set<String> result = new HashSet<>();
        for (TaskResumption row : rows) {
            if (row.kind == TodayPlacement.Kind.OCCURRENCE) result.add(row.ownerId);
        }
        return result;
    }
}

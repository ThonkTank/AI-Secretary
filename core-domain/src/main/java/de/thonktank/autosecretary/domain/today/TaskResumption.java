package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import java.time.LocalDate;

/** An execution or one of its steps held for an explicit local day. Empty stepId means the whole execution. */
public final class TaskResumption {
    private final TodayPlacement.Kind kind;
    private final String ownerId;
    private final String stepId;
    private final LocalDate resumeOn;

    public TaskResumption(TodayPlacement.Kind kind, String ownerId, String stepId, LocalDate resumeOn) {
        if (kind == null || ownerId == null || ownerId.isEmpty() || stepId == null || resumeOn == null)
            throw new IllegalArgumentException("Execution identity and resumption date required");
        this.kind = kind;
        this.ownerId = ownerId;
        this.stepId = stepId;
        this.resumeOn = resumeOn;
    }

    public TodayPlacement.Kind kind() { return kind; }
    public String ownerId() { return ownerId; }
    public String stepId() { return stepId; }
    public LocalDate resumeOn() { return resumeOn; }
    public boolean pending(LocalDate day) { return resumeOn.isAfter(day); }
}

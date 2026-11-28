package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.TodayPlacement;
import java.time.LocalDate;

/** An execution or one of its steps held for an explicit local day. Empty stepId means the whole execution. */
public record TaskResumption(TodayPlacement.Kind kind, String ownerId, String stepId, LocalDate resumeOn) {
    public TaskResumption {
        if (kind == null || ownerId == null || ownerId.isEmpty() || stepId == null || resumeOn == null)
            throw new IllegalArgumentException("Execution identity and resumption date required");
    }
    public boolean pending(LocalDate day) { return resumeOn.isAfter(day); }
}

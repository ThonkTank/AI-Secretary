package de.thonktank.autosecretary.domain.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Typed outcome and canonical order of a pure Today-step move. */
public final class TodayStepMoveResult {
    public enum Status {
        MOVED,
        NO_CHANGE,
        STEP_ALREADY_DONE,
        OCCURRENCE_CLOSED,
        INVALID_TARGET,
        TARGET_IN_OTHER_OCCURRENCE
    }

    public final Status status;
    public final List<String> orderedStepIds;
    public final List<String> openStepIds;
    public final List<TodayStepPositionUpdate> positionUpdates;

    public TodayStepMoveResult(Status status, List<String> orderedStepIds,
                               List<String> openStepIds,
                               List<TodayStepPositionUpdate> positionUpdates) {
        this.status = status;
        this.orderedStepIds = Collections.unmodifiableList(new ArrayList<>(orderedStepIds));
        this.openStepIds = Collections.unmodifiableList(new ArrayList<>(openStepIds));
        this.positionUpdates = Collections.unmodifiableList(new ArrayList<>(positionUpdates));
    }

    public static TodayStepMoveResult missingStep() {
        return new TodayStepMoveResult(Status.INVALID_TARGET, Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList());
    }

    public boolean moved() { return status == Status.MOVED; }
}

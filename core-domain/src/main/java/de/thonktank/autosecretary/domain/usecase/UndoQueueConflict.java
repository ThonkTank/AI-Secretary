package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.Task;

/** Selects the same open-queue conflict scope for the history snapshot and the undo transaction. */
enum UndoQueueConflict {
    NONE, TASK, SLOT, SLOT_INCLUDING_FLOW;

    static UndoQueueConflict scope(Occurrence occurrence, Task task) {
        if (occurrence.state == OccurrenceState.ENDED_FOR_TODAY)
            return task.calendar.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE ? NONE : SLOT_INCLUDING_FLOW;
        return switch (occurrence.kind) {
            case SCHEDULED -> SLOT;
            case CONDITION -> TASK;
            case FLOW_STEP -> NONE;
        };
    }
}

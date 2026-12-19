package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.StepEditPlan;
import de.thonktank.autosecretary.domain.model.StepEditTarget;
import de.thonktank.autosecretary.domain.model.StepNote;

/** Caller owns the transaction, including the fresh progress/timer check. */
public interface StepEditRepository {
    StepEditTarget findTarget(String id);
    void apply(StepEditPlan edit);

    /** Only an open non-flow execution with a matching, active source can be removed. */
    RemovalTarget removalTarget(String occurrenceStepId);

    final class RemovalTarget {
        public final TaskStepTemplate source;
        public final String occurrenceId;
        public final boolean started, hasRun;

        public RemovalTarget(TaskStepTemplate source, String occurrenceId, boolean started, boolean hasRun) {
            this.source = source;
            this.occurrenceId = occurrenceId;
            this.started = started;
            this.hasRun = hasRun;
        }
    }

    /** Restored note drafts must not require a valid or surviving template. */
    StepNote findNote(String id);
    boolean updateNote(String id, String note);
}

package de.thonktank.autosecretary.domain.steps;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Only the identities and positions needed to transfer steps, including empty executions. */
public final class OpenStepOrder {
    public final TaskId taskId;
    public final TaskSlot slot;
    public final String occurrenceId;
    public final List<Entry> steps;

    public OpenStepOrder(TaskId taskId, TaskSlot slot, String occurrenceId, List<Entry> steps) {
        this.taskId = taskId;
        this.slot = slot;
        this.occurrenceId = occurrenceId;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
    }

    public static final class Entry {
        public final String id;
        public final String templateId;
        public final int position;
        /** Stable storage order when several snapshots of one template converge at the same rank. */
        public final long tieOrder;

        public Entry(String id, String templateId, int position, long tieOrder) {
            this.id = id;
            this.templateId = templateId;
            this.position = position;
            this.tieOrder = tieOrder;
        }
    }
}

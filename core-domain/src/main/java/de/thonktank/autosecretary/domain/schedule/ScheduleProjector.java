package de.thonktank.autosecretary.domain.schedule;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;

import java.time.LocalDate;

/** Pure projection of occurrence state onto task archive and due-date fields. */
public final class ScheduleProjector {
    public Task project(Task task, Input input) {
        if (task == null) throw new IllegalArgumentException("Schedule projection needs a task");
        if (input == null) throw new IllegalArgumentException("Schedule projection needs a snapshot");
        // Materialization advances the calendar cursor. Completion and undo must never
        // rewind it to the date on which the user happened to finish the occurrence.
        LocalDate next = task.nextDueOn;
        boolean archived = task.recurrence == Recurrence.ONCE
                && !input.hasOpen && input.completedOn != null;
        return task.withOccurrenceState(archived, next,
                input.completedOn == null ? task.lastScheduledOn : input.scheduledOn,
                input.completedOn == null ? task.lastCompletedOn : input.completedOn,
                input.completedOn != null || task.hasCompletedOccurrence);
    }

    public static final class Input {
        public final boolean hasOpen;
        public final LocalDate scheduledOn;
        public final LocalDate completedOn;

        public Input(boolean hasOpen, LocalDate scheduledOn, LocalDate completedOn) {
            if ((completedOn == null) != (scheduledOn == null))
                throw new IllegalArgumentException("Expected both dates of the last harvest");
            this.hasOpen = hasOpen;
            this.scheduledOn = scheduledOn;
            this.completedOn = completedOn;
        }
    }
}

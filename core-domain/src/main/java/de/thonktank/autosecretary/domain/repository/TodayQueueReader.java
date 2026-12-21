package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.*;
import java.time.LocalDate;
import java.util.*;

/** Queue inputs only. The caller owns the transaction and chooses the visible executions. */
public interface TodayQueueReader {
    /** For accumulated work only the earliest day per task and slot is required, including every tie. */
    List<Open> openTasks();
    Map<TaskId, TaskSlot> ongoingTasks();
    Map<String, List<String>> openStepIds(List<String> owners);
    boolean canDeferOccurrence(String id, String stepId);

    final class Open {
        public final String id;
        public final TaskId taskId;
        public final TaskSlot slot;
        public final LocalDate scheduledOn;
        public final int sortOrder;
        public final MissedOccurrenceMode mode;

        public Open(String id, TaskId taskId, TaskSlot slot, LocalDate scheduledOn,
                    int sortOrder, MissedOccurrenceMode mode) {
            this.id = id;
            this.taskId = taskId;
            this.slot = slot;
            this.scheduledOn = scheduledOn;
            this.sortOrder = sortOrder;
            this.mode = mode;
        }
    }
}

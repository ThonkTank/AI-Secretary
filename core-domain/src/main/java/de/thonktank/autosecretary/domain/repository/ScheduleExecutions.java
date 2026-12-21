package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.util.List;

/** Only open placement and order can change during a schedule move. */
public interface ScheduleExecutions {
    /** Oldest open non-flow source, with any target conflict on that same scheduled day. */
    MoveSource moveSource(TaskId taskId, TaskSlot from, TaskSlot to);

    final class MoveSource {
        public final String id;
        public final boolean occupied;

        public MoveSource(String id, boolean occupied) {
            this.id = id;
            this.occupied = occupied;
        }
    }

    void moveOpenOccurrence(String id, TaskSlot slot, int rank);

    /** One range per placed task. Unplaced rows keep individual IDs sorted by previous rank, date and ID. */
    List<Order> openOrders(TaskSlot slot);
    void rankOpenTask(TaskId task, TaskSlot slot, int rank);
    void rankOpenOccurrence(String id, int rank);

    final class Order {
        public final TaskId task;
        public final String unplacedId;
        public final int min, max;

        public Order(TaskId task, String unplacedId, int min, int max) {
            this.task = task;
            this.unplacedId = unplacedId;
            this.min = min;
            this.max = max;
        }
    }
}

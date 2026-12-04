package de.thonktank.autosecretary.presentation.tasklist;

import androidx.annotation.Nullable;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Filtered catalog placements used by the execution list and its direct-entry links. */
public final class TaskListCatalog {
    public final TaskListFilter filter;
    @Nullable public final Boolean priorityOrder;
    public final List<Placement> placements;

    public TaskListCatalog(TaskListFilter filter, @Nullable Boolean priorityOrder, List<? extends Placement> placements) {
        this.filter = filter;
        this.priorityOrder = priorityOrder;
        this.placements = Collections.unmodifiableList(new ArrayList<>(placements));
    }

    private static final TaskListCatalog EMPTY = new TaskListCatalog(TaskListFilter.defaults(), null,
            Collections.emptyList());

    public static TaskListCatalog empty() { return EMPTY; }

    public static String cardKey(String taskId, TaskSlot slot) { return taskId + '|' + slot.name(); }

    public static class Placement {
        public final Task task;
        public final TaskSlot slot;
        public final String cardKey;
        public final boolean archived;

        protected Placement(Task task, TaskSlot slot) {
            this.task = task;
            this.slot = slot;
            this.cardKey = cardKey(task.id.value, slot);
            this.archived = task.archived || task.conditionDone;
        }
    }
}

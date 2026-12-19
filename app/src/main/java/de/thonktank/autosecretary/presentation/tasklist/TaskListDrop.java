package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

/** Priority moves the definition and all its placements together. Day order moves one execution. */
public final class TaskListDrop {
    public static boolean movable(TaskListProjection.Row row, boolean priority) {
        return priority ? row.orderingTask() != null : row.inToday;
    }

    public static String group(TaskListProjection.Row row, boolean priority) {
        return priority ? row.orderingTask().id.value : row.key;
    }

    public static boolean compatible(TaskListProjection.Row source, TaskListProjection.Row target,
                                     boolean priority) {
        return source != null && target != null && (!priority
                || source.orderingTask() != null && target.orderingTask() != null
                && source.orderingTask().priority == target.orderingTask().priority);
    }

    public static void commit(TaskListProjection.Row source, TaskListProjection.Row target,
                              boolean after, boolean priority,
                              TodayActionSink today, TaskManagementActionSink catalog) {
        if (priority) {
            catalog.emit(new TaskManagementAction.ReorderPriority(
                    source.orderingTask().id, target.orderingTask().id, after));
        } else {
            today.emit(TodayAction.reorderTask(source.entry().task.actionTarget,
                    target.entry().task.actionTarget.item, after));
        }
    }

    private TaskListDrop() {}
}

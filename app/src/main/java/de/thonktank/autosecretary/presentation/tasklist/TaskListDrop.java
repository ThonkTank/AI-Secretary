package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;

/** Priority moves the definition and all its placements together. Day order moves one execution. */
public final class TaskListDrop {
    public static boolean movable(TaskListProjection.Row row, boolean priority) {
        if (row == null) return false;
        return priority ? row.orderingTask() != null
                : row instanceof TaskListProjection.Execution execution && execution.inToday;
    }

    public static String group(TaskListProjection.Row row, boolean priority) {
        return priority ? row.orderingTask().id.value : row.key;
    }

    public static boolean compatible(TaskListProjection.Row source, TaskListProjection.Row target,
                                     boolean priority) {
        return movable(source, priority) && movable(target, priority)
                && (!priority || source.orderingTask().priority == target.orderingTask().priority);
    }

    public static void commit(TaskListProjection.Row source, TaskListProjection.Row target,
                              boolean after, boolean priority,
                              TodayActionSink today, TaskManagementActionSink catalog) {
        if (!compatible(source, target, priority)) return;
        if (priority) {
            catalog.emit(new TaskManagementAction.ReorderPriority(
                    source.orderingTask().id, target.orderingTask().id, after));
        } else {
            today.emit(new TodayAction.ReorderTask(((TaskListProjection.Execution) source).task.row.actionTarget.item,
                    ((TaskListProjection.Execution) target).task.row.actionTarget.item, after));
        }
    }

    private TaskListDrop() {}
}

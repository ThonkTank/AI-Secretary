package de.thonktank.autosecretary.presentation.tasklist;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

    /** Snapshot of the existing projection; no persisted order or renderer state. */
    public static final class Order {
        private final List<TaskListProjection.Row> rows;
        private final boolean priority;
        private final Map<String, TaskListProjection.Row> eligible = new HashMap<>();
        private final Map<String, Group> groups = new HashMap<>();

        public Order(List<TaskListProjection.Row> rows, boolean priority) {
            this.rows = rows;
            this.priority = priority;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (!movable(row, priority)) continue;
                String key = row.key;
                eligible.put(key, row);
                String owner = TaskListDrop.group(row, priority);
                Group group = groups.get(owner);
                if (group == null) groups.put(owner, new Group(i));
                else group.last = i;
            }
        }

        public boolean eligible(String key) { return eligible.containsKey(key); }

        public Group group(String key) {
            var row = eligible.get(key);
            return row == null ? null : groups.get(TaskListDrop.group(row, priority));
        }

        public boolean allows(String source, String target) {
            return compatible(eligible.get(source), eligible.get(target), priority)
                    && group(source) != group(target);
        }

        public Pending drop(String source, String target, boolean after) {
            if (!allows(source, target)) return null;
            Group from = group(source), to = group(target);
            int insertion = after ? to.last + 1 : to.first;
            if (insertion == from.first || insertion == from.last + 1) {
                // A neighbouring day-order drop can still change the execution slot.
                if (priority || ((TaskListProjection.Execution) eligible.get(source)).task.row.slot
                        == ((TaskListProjection.Execution) eligible.get(target)).task.row.slot) return null;
            }
            return new Pending(source, target, after, from.first);
        }

        public boolean pendingStillApplies(Pending pending) {
            if (pending == null || !allows(pending.source, pending.target)) return false;
            Group from = group(pending.source), to = group(pending.target);
            int insertion = pending.after ? to.last + 1 : to.first;
            return from.first == pending.originalIndex
                    && (insertion < from.first || insertion > from.last + 1);
        }

        public List<TaskListProjection.Row> ordered(Pending pending) {
            if (!pendingStillApplies(pending)) return rows;
            Group from = group(pending.source), to = group(pending.target);
            int insertion = pending.after ? to.last + 1 : to.first;
            var ordered = new ArrayList<>(rows);
            var block = rows.subList(from.first, from.last + 1);
            ordered.subList(from.first, from.last + 1).clear();
            ordered.addAll(insertion < from.first ? insertion : insertion - block.size(), block);
            return ordered;
        }

        public void commit(Pending pending, TodayActionSink today, TaskManagementActionSink catalog) {
            TaskListDrop.commit(eligible.get(pending.source), eligible.get(pending.target),
                    pending.after, priority, today, catalog);
        }
    }

    public static final class Group {
        private final int first;
        private int last;
        private Group(int index) { first = last = index; }
        public int first() { return first; }
        public int last() { return last; }
    }

    /** Local optimistic placement, retained only while the authoritative order is unchanged. */
    public static final class Pending {
        private final String source, target;
        private final boolean after;
        private final int originalIndex;
        private Pending(String source, String target, boolean after, int originalIndex) {
            this.source = source;
            this.target = target;
            this.after = after;
            this.originalIndex = originalIndex;
        }
        public String source() { return source; }
    }

    private TaskListDrop() {}
}

package de.thonktank.autosecretary.presentation.tasklist;

import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Priority moves the definition and all its placements together. Day order moves one execution. */
public final class TaskListDrop {
    public static String rowKey(TaskListProjection.Row row) {
        if (row.entry() == null) return "template:" + row.definition().cardKey;
        return row.entry().task == null ? null : row.entry().task.actionTarget.item.key();
    }

    public static boolean movable(TaskListProjection.Row row, Set<String> today, boolean priority) {
        String key = rowKey(row);
        return key != null && (priority ? row.orderingTask() != null : today.contains(key));
    }

    public static String group(TaskListProjection.Row row, boolean priority) {
        return priority ? row.orderingTask().id.value : rowKey(row);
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

    /** Snapshot of the existing projection; no persisted order or renderer state. */
    public static final class Order {
        private final List<TaskListProjection.Row> rows;
        private final boolean priority;
        private final Map<String, TaskListProjection.Row> eligible = new HashMap<>();
        private final Map<String, Group> groups = new HashMap<>();

        public Order(List<TaskListProjection.Row> rows, Set<String> today, boolean priority) {
            this.rows = rows;
            this.priority = priority;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                if (!movable(row, today, priority)) continue;
                String key = rowKey(row);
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
                if (priority || eligible.get(source).entry().task.slot
                        == eligible.get(target).entry().task.slot) return null;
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

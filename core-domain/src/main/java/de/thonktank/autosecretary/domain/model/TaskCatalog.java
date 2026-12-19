package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Tasks, ordered templates and placements from the same transaction. */
public final class TaskCatalog {
    public final List<Item> items;

    public TaskCatalog(List<Item> items) {
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
    }

    public static final class Item {
        public final Task task;
        public final List<TaskStepTemplate> steps;
        public final List<TaskScheduleEntry> schedule;

        public Item(Task task, List<TaskStepTemplate> steps,
                    List<TaskScheduleEntry> schedule) {
            this.task = task;
            this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
            this.schedule = Collections.unmodifiableList(new ArrayList<>(schedule));
        }

        public TaskSlot primarySlot() {
            if (schedule.isEmpty()) throw new IllegalArgumentException("Task needs a schedule placement");
            return schedule.get(0).slot;
        }

        public int timeOfDayMask() {
            if (task.recurrence == Recurrence.ONCE) return 0;
            int times = 0;
            for (TaskScheduleEntry entry : schedule) times |= TimeOfDay.fromSlot(entry.slot).bit;
            return times;
        }

        /** Includes an exhausted schedule's zero balance. Validate only when editing or fingerprinting. */
        public TaskDefinition definition() {
            List<TaskStepDefinition> definitions = new ArrayList<>(steps.size());
            for (TaskStepTemplate template : steps) definitions.add(template.definition());
            return new TaskDefinition(task.title, task.estimatedMinutes, primarySlot(),
                    task.recurrence, task.intervalDays, task.weekdayMask, timeOfDayMask(), task.boundKind,
                    task.boundUntilOn, task.boundWeeks, task.remainingCount, task.deadlineOn, task.note,
                    task.missedOccurrenceMode, definitions);
        }
    }
}

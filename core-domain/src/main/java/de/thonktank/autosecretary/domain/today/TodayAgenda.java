package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.*;

import java.time.LocalDate;
import java.util.*;

/** Visible work only. Neither rewards nor completed history are part of this contract. */
public final class TodayAgenda {
    private final LocalDate date;
    public final List<Item> items;

    public TodayAgenda(LocalDate date, List<Item> items) {
        this.date = date;
        this.items = Collections.unmodifiableList(new ArrayList<>(items));
    }

    public LocalDate date() { return date; }

    public static final class Item {
        public final String key;
        public final TaskId taskId;
        public final TodayPlacement.Kind kind;
        public final String id;
        public final String title;
        public final boolean overdue;
        public final boolean terminal;
        public final List<Step> steps;

        private Item(TodayQueue.Position row, Task task, boolean overdue, boolean terminal, List<Step> steps) {
            key = row.key();
            kind = row.kind;
            id = row.id;
            title = task.title;
            taskId = task.id;
            this.overdue = overdue;
            this.terminal = terminal;
            this.steps = Collections.unmodifiableList(steps);
        }

        public static Item task(TodayQueue.Position row, Task task, LocalDate day,
                                List<OccurrenceStep> steps, Set<String> held) {
            List<Step> values = new ArrayList<>();
            for (var step : steps)
                if (!held.contains(step.id))
                    values.add(new Step(step.id, step.text, step.prescription.amount, step.note, step.done));
            boolean overdue = row.kind == TodayPlacement.Kind.OCCURRENCE && RewardPolicy.dueOn(task, row.date).isBefore(day);
            return new Item(row, task, overdue, !task.conditionText.isEmpty(), values);
        }

        public static Item flow(TodayQueue.Position row, Task task, List<Step> steps) {
            return new Item(row, task, false, false, new ArrayList<>(steps));
        }
    }

    public static final class Step {
        public final String id;
        public final String title;
        public final StepAmount amount;
        public final String note;
        public final boolean done;

        private Step(String id, String title, StepAmount amount, String note, boolean done) {
            this.id = id;
            this.title = title;
            this.amount = amount;
            this.note = note;
            this.done = done;
        }

        public static Step offer(String id, String title, StepAmount amount, String note) {
            return new Step(id, title, amount, note, false);
        }
    }

    /** The next wake-up belongs to the whole day, even if there is no visible focus. */
    public static final class Focus {
        public final LocalDate date;
        public final Item first;
        public final String afterTitle;
        public final Long nextDeadline;

        public Focus(LocalDate date, Item first, String afterTitle, Long nextDeadline) {
            this.date = date;
            this.first = first;
            this.afterTitle = afterTitle;
            this.nextDeadline = nextDeadline;
        }
    }
}

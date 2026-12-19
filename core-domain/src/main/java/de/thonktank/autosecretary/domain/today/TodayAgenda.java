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
                    values.add(new Step(step.id, step.text, step.prescription.amount, step.note, step.done,
                            step.repetitionProgress == null));
            boolean overdue = row.kind == TodayPlacement.Kind.OCCURRENCE && RewardPolicy.dueOn(task, row.date).isBefore(day);
            return new Item(row, task, overdue, !task.conditionText.isEmpty(), values);
        }

        public static Item flow(TodayQueue.Position row, FlowTaskSheet sheet, Set<String> held) {
            List<Step> values = new ArrayList<>();
            for (var offer : sheet.entries)
                if (!held.contains(offer.targetId)) values.add(Step.offer(offer));
            return new Item(row, sheet.task, false, false, values);
        }
    }

    public static final class Step {
        public final String id;
        public final String title;
        public final StepAmount amount;
        public final String note;
        public final boolean done;
        /** A visible ordinary step can be toggled directly; quantitative and flow offers cannot. */
        public final boolean directlyToggleable;

        private Step(String id, String title, StepAmount amount, String note, boolean done,
                     boolean directlyToggleable) {
            this.id = id;
            this.title = title;
            this.amount = amount;
            this.note = note;
            this.done = done;
            this.directlyToggleable = directlyToggleable;
        }

        private static Step offer(FlowTaskSheet.Entry offer) {
            return switch (offer.kind) {
                case COLLECTION -> new Step(offer.targetId, offer.title, StepAmount.none(), "", false, false);
                case CANDIDATE -> new Step(offer.targetId, offer.title,
                        offer.candidateTemplate.prescription.amount, offer.candidateTemplate.note, false, false);
                case RUN_STEP -> new Step(offer.targetId, offer.title,
                        offer.runStep.prescription.amount, offer.runStep.note, false, false);
            };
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

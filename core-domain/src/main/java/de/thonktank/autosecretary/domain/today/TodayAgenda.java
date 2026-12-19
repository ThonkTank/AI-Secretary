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

        public Item(TodayQueue.Entry entry, LocalDate day, List<OccurrenceStep> ordinarySteps) {
            key = entry.key();
            kind = entry.kind;
            id = entry.id;
            title = entry.title();
            List<Step> values = new ArrayList<>();
            if (entry.sheet == null) {
                var task = entry.task.task;
                taskId = task.id;
                overdue = RewardPolicy.lateDays(task, entry.task.occurrence, day) > 0;
                terminal = !task.conditionText.isEmpty();
                for (var step : ordinarySteps)
                    values.add(new Step(step.id, step.text, step.prescription.amount, step.note, step.done,
                            step.repetitionProgress == null));
            } else {
                taskId = entry.sheet.task.id;
                overdue = false;
                terminal = false;
                for (var offer : entry.sheet.entries) values.add(Step.offer(offer));
            }
            steps = Collections.unmodifiableList(values);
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

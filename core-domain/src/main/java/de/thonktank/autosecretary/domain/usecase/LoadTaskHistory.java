package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.TaskId;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One bounded read for both periods. A late catch-up cannot complete an earlier planned day. */
public final class LoadTaskHistory {
    public interface Reader {
        List<Entry> read(TaskId task, LocalDate start, LocalDate endExclusive);
    }

    public static final class Entry {
        public final LocalDate date;
        public final String slot;
        public final String stepOwner;
        public final String label;
        public final boolean done;

        public Entry(LocalDate date, String slot, String stepOwner, String label, boolean done) {
            this.date = date;
            this.slot = slot;
            this.stepOwner = stepOwner;
            this.label = label;
            this.done = done;
        }
    }

    public static final class Count {
        public final int done;
        public final int planned;

        public Count(int done, int planned) {
            this.done = done;
            this.planned = planned;
        }

        @Override public boolean equals(Object other) {
            return other instanceof Count c && done == c.done && planned == c.planned;
        }

        @Override public int hashCode() { return 31 * done + planned; }
    }

    public static final class Step {
        public final String label;
        public final Count count;

        private Step(String label, Count count) {
            this.label = label;
            this.count = count;
        }
    }

    public static final class Period {
        public final Count days;
        public final Count steps;
        public final List<Step> byStep;
        public final List<Count> weekdays;

        private Period(Count days, Count steps, List<Step> byStep, List<Count> weekdays) {
            this.days = days;
            this.steps = steps;
            this.byStep = byStep;
            this.weekdays = weekdays;
        }
    }

    public static final class History {
        public final Period lastWeek;
        public final Period fourWeeks;

        private History(Period lastWeek, Period fourWeeks) {
            this.lastWeek = lastWeek;
            this.fourWeeks = fourWeeks;
        }
    }

    private final Reader reader;

    public LoadTaskHistory(Reader reader) { this.reader = reader; }

    public History load(TaskId task, LocalDate today) {
        LocalDate end = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var entries = reader.read(task, end.minusWeeks(4), end);
        return new History(summarize(entries, end.minusWeeks(1)), summarize(entries, end.minusWeeks(4)));
    }

    private static Period summarize(List<Entry> entries, LocalDate start) {
        var dates = new LinkedHashMap<LocalDate, Map<String, Visit>>();
        var names = new LinkedHashMap<String, String>();
        var byStep = new LinkedHashMap<String, Counter>();
        var weekdays = new ArrayList<Counter>();
        for (int i = 0; i < 7; i++) weekdays.add(new Counter());
        Counter steps = new Counter();
        for (Entry entry : entries) {
            if (entry.date.isBefore(start)) continue;
            Visit visit = dates.computeIfAbsent(entry.date, k -> new LinkedHashMap<>())
                    .computeIfAbsent(entry.slot, k -> new Visit());
            if (entry.stepOwner == null) {
                visit.taskDone = entry.done;
            } else {
                visit.steps.add(entry.done);
                steps.add(entry.done);
                weekdays.get(entry.date.getDayOfWeek().ordinal()).add(entry.done);
                byStep.computeIfAbsent(entry.stepOwner, k -> new Counter()).add(entry.done);
                if (entry.label != null) names.put(entry.stepOwner, entry.label);
            }
        }
        Counter days = new Counter();
        for (var slots : dates.values()) days.add(slots.values().stream().allMatch(Visit::complete));
        var rows = new ArrayList<Step>();
        byStep.forEach((owner, count) -> rows.add(new Step(names.get(owner), count.value())));
        var totals = new ArrayList<Count>();
        for (Counter day : weekdays) totals.add(day.value());
        return new Period(days.value(), steps.value(), Collections.unmodifiableList(rows),
                Collections.unmodifiableList(totals));
    }

    private static final class Visit {
        boolean taskDone;
        final Counter steps = new Counter();
        boolean complete() { return steps.planned == 0 ? taskDone : steps.done == steps.planned; }
    }

    private static final class Counter {
        int done, planned;
        void add(boolean complete) { planned++; if (complete) done++; }
        Count value() { return new Count(done, planned); }
    }
}

package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.*;
import java.time.LocalDate;
import java.util.*;

/** Shared order and visibility for app, widget and movement commands. */
public final class TodayQueue {
    private final DayResumptions resumptions;
    private final List<Entry> visible;
    private final List<Entry> hidden;
    private final List<Entry> additional;
    private final Set<String> visibleKeys = new HashSet<>();
    private final Map<String, TodayPlacement> placements;

    /** Sort once per dashboard so the overview and its hidden entries use the same positions. */
    public TodayQueue(Dashboard dashboard, LocalDate date) {
        resumptions = new DayResumptions(date, dashboard.resumptions);
        placements = placementsByKey(dashboard.todayPlacements);
        List<Entry> entries = new ArrayList<>();
        for (DashboardTask task : dashboard.tasks) entries.add(new Entry(task));
        for (FlowTaskSheet sheet : dashboard.flowTaskSheets) entries.add(new Entry(sheet));
        var canonical = ordered(entries, placements, date, Entry::new);
        hidden = hiddenRows(canonical, dashboard.hiddenToday);
        var rows = project(canonical, dashboard.hiddenToday, resumptions, Entry::withoutHeldSteps);
        rows.removeIf(row -> !visibleKeys.add(row.key()));
        visible = Collections.unmodifiableList(rows);

        // All keeps the manual queue prefix. Absent executions follow in dashboard order.
        List<Entry> extras = new ArrayList<>();
        for (var entry : entries)
            if (entry.sheet == null && !visibleKeys.contains(entry.key())) extras.add(entry);
        for (var task : dashboard.additionalExecutions) extras.add(new Entry(task));
        for (var entry : entries)
            if (entry.sheet != null && !visibleKeys.contains(entry.key())) extras.add(entry);
        additional = Collections.unmodifiableList(extras);
    }

    /** ACCUMULATE exposes the oldest open occurrence per task and slot, unless that slot was ended today. */
    public static final class AccumulatedSlots {
        private final Map<TaskSlot, Set<String>> occupied = new EnumMap<>(TaskSlot.class);

        private boolean occupy(String taskId, TaskSlot slot) {
            return occupied.computeIfAbsent(slot, ignored -> new HashSet<>()).add(taskId);
        }

        public void ended(String taskId, TaskSlot slot) {
            occupy(taskId, slot);
        }

        public boolean include(String taskId, TaskSlot slot, MissedOccurrenceMode mode) {
            return mode != MissedOccurrenceMode.ACCUMULATE || occupy(taskId, slot);
        }
    }

    /** Queue identity and ordering before loading details. Open step IDs are consulted only for held rows. */
    public static class Position {
        public final TodayPlacement.Kind kind;
        public final String id;
        public final TaskId taskId;
        public final TaskSlot originalSlot;
        public final TaskSlot slot;
        private final String key;
        public final LocalDate date;
        final int order;
        private final List<String> openStepIds;

        public Position(TodayPlacement.Kind kind, String id, TaskId taskId, TaskSlot slot, LocalDate date, int order,
                        List<String> openStepIds) {
            this.kind = kind;
            this.taskId = taskId;
            this.id = id;
            this.originalSlot = slot;
            this.slot = slot;
            this.date = date;
            this.order = order;
            this.openStepIds = openStepIds.isEmpty() ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(openStepIds));
            key = TodayPlacement.key(kind, id);
        }

        Position(Position row, TaskSlot slot) {
            kind = row.kind;
            taskId = row.taskId;
            id = row.id;
            key = row.key;
            originalSlot = row.originalSlot;
            this.slot = slot;
            date = row.date;
            order = row.order;
            openStepIds = row.openStepIds;
        }

        public String key() { return key; }
        List<String> openStepIds() { return openStepIds; }
    }

    public static final class Entry extends Position {
        public final DashboardTask task;
        public final FlowTaskSheet sheet;
        private final Entry original;

        private Entry(DashboardTask task) {
            super(task.occurrence == null ? TodayPlacement.Kind.TASK : TodayPlacement.Kind.OCCURRENCE,
                    task.occurrence == null ? task.task.id.value : task.occurrence.id, task.task.id, task.displaySlot,
                    task.occurrence == null ? LocalDate.MAX : task.occurrence.scheduledOn,
                    task.occurrence == null ? Integer.MAX_VALUE : task.occurrence.sortOrder, Collections.emptyList());
            this.task = task;
            this.sheet = null;
            original = this;
        }

        private Entry(FlowTaskSheet sheet) {
            super(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id, sheet.task.id, sheet.placement.slot,
                    sheet.placement.displayOn, sheet.placement.sortOrder, Collections.emptyList());
            this.task = null;
            this.sheet = sheet;
            original = this;
        }

        private Entry(Entry row, TaskSlot slot) {
            this(row, slot, row.task, row.sheet);
        }

        private Entry(Entry row, TaskSlot slot, DashboardTask task, FlowTaskSheet sheet) {
            super(row, slot);
            this.task = task;
            this.sheet = sheet;
            original = row.original;
        }

        public Entry original() { return original; }

        public String title() { return sheet == null ? task.task.title : sheet.task.title; }

        @Override List<String> openStepIds() {
            List<String> ids = new ArrayList<>();
            if (sheet != null) {
                for (FlowTaskSheet.Entry entry : sheet.entries) ids.add(entry.targetId);
            } else {
                for (OccurrenceStep step : task.steps) if (!step.done) ids.add(step.id);
            }
            return ids;
        }

        private Entry withoutHeldSteps(Set<String> held) {
            if (sheet != null) {
                List<FlowTaskSheet.Entry> visible = new ArrayList<>(sheet.entries);
                visible.removeIf(step -> held.contains(step.targetId));
                return new Entry(this, slot, null, new FlowTaskSheet(sheet.placement, sheet.task, visible, sheet.running));
            }
            List<OccurrenceStep> visible = new ArrayList<>(task.steps);
            visible.removeIf(step -> !step.done && held.contains(step.id));
            return new Entry(this, slot, task.withVisibleSteps(visible), null);
        }
    }

    public static int sectionEnd(List<? extends Position> entries, TaskSlot slot) {
        int insertion = 0;
        int lastInSection = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).slot.rank < slot.rank) insertion = i + 1;
            if (entries.get(i).slot == slot) lastInSection = i;
        }
        return lastInSection < 0 ? insertion : lastInSection + 1;
    }

    public static List<Entry> visible(Dashboard dashboard, LocalDate date) {
        return new TodayQueue(dashboard, date).visible();
    }

    /** Saved override, including a future placement that is absent from the visible order. */
    public TaskSlot placementSlot(String key) {
        TodayPlacement placement = placements.get(key);
        return placement == null ? null : placement.slot;
    }

    public List<Entry> visible() { return visible; }
    public List<Entry> hidden() { return hidden; }

    public DayResumptions.Holds holds(String key) { return resumptions.forOwner(key); }

    public List<Entry> additional() { return additional; }

    /** Only entries absent from today's queue can be postponed as a whole. */
    public boolean postponed(Entry entry) {
        String key = entry.key();
        if (visibleKeys.contains(key)) return false;
        var placement = placements.get(key);
        if (placement != null && placement.displayOn.isAfter(resumptions.day)) return true;
        var holds = holds(key);
        return holds.wholeExecution() || holds.hasHeldSteps();
    }

    public static Map<String, TodayPlacement> placementsByKey(List<TodayPlacement> values) {
        Map<String, TodayPlacement> placements = new HashMap<>();
        for (TodayPlacement p : values) placements.put(p.key(), p);
        return placements;
    }

    public static List<Position> hiddenPositions(List<Position> rows, Map<String, TodayPlacement> placements,
                                                  Set<String> hidden, LocalDate day) {
        return hiddenRows(ordered(rows, placements, day, Position::new), hidden);
    }

    private static <P extends Position> List<P> hiddenRows(List<P> rows, Set<String> hidden) {
        if (hidden.isEmpty()) return Collections.emptyList();
        List<P> result = new ArrayList<>();
        for (P row : rows) if (hidden.contains(row.key())) result.add(row);
        return Collections.unmodifiableList(result);
    }

    /** Movement anchors and agenda selections refer to the same canonical positions. */
    public static final class Selection {
        final LocalDate day;
        final Map<String, TodayPlacement> saved;
        private final List<Position> canonical;
        private final List<Position> visible;
        private final Map<String, Set<String>> heldSteps = new HashMap<>();

        public Selection(List<Position> rows, List<TodayPlacement> placements,
                         Set<String> hidden, DayResumptions resumptions) {
            day = resumptions.day;
            saved = Collections.unmodifiableMap(placementsByKey(placements));
            canonical = Collections.unmodifiableList(ordered(rows, saved, day, Position::new));
            visible = Collections.unmodifiableList(project(canonical, hidden, resumptions, (row, held) -> {
                heldSteps.put(row.key(), Collections.unmodifiableSet(held));
                return row;
            }));
        }

        public List<Position> canonical() { return canonical; }
        public List<Position> visible() { return visible; }
        public Set<String> heldSteps(Position row) {
            return heldSteps.getOrDefault(row.key(), Collections.emptySet());
        }
    }

    private static <P extends Position> List<P> project(List<P> canonical, Set<String> hidden,
            DayResumptions resumptions, java.util.function.BiFunction<P, Set<String>, P> withoutHeldSteps) {
        List<P> result = new ArrayList<>();
        for (P entry : canonical) {
            if (hidden.contains(entry.key())) continue;
            var holds = resumptions.forOwner(entry.key());
            if (holds.wholeExecution()) continue;
            if (!holds.hasHeldSteps()) {
                result.add(entry);
                continue;
            }
            Set<String> heldSteps = new HashSet<>();
            boolean available = false;
            boolean deferred = false;
            for (String id : entry.openStepIds()) {
                if (holds.held(id)) heldSteps.add(id);
                else available = true;
                if (holds.deferred(id)) deferred = true;
            }
            // A skipped-only occurrence can still be collected. An empty flow sheet cannot.
            if (!available && (entry.kind == TodayPlacement.Kind.FLOW_TASK_SHEET || deferred)) continue;
            result.add(heldSteps.isEmpty() ? entry : withoutHeldSteps.apply(entry, heldSteps));
        }
        return result;
    }

    private static <P extends Position> List<P> ordered(List<P> rows, Map<String, TodayPlacement> placements,
            LocalDate date, java.util.function.BiFunction<P, TaskSlot, P> withSlot) {
        List<P> baseline = new ArrayList<>();
        List<P> positioned = new ArrayList<>();
        for (P row : rows) {
            TodayPlacement saved = placements.get(row.key());
            if (saved == null) baseline.add(row);
            else if (!saved.displayOn.isAfter(date))
                positioned.add(saved.slot == row.slot ? row : withSlot.apply(row, saved.slot));
        }
        baseline.sort(Comparator.comparing((Position e) -> e.date)
                .thenComparingInt(e -> e.slot.rank).thenComparingInt(e -> e.order)
                .thenComparing(e -> e.kind == TodayPlacement.Kind.FLOW_TASK_SHEET ? "flow-sheet:" + e.id : e.id));
        if (positioned.isEmpty()) return baseline;
        positioned.sort(Comparator.comparingInt((Position e) -> placements.get(e.key()).position)
                .thenComparing(Position::key));

        // In ascending rank order the prefix before each insertion is final. A new row
        // precedes the remaining suffix, even at a tied rank. Gaps stop at the current end.
        Deque<P> pending = new ArrayDeque<>(baseline);
        List<P> result = new ArrayList<>(baseline.size() + positioned.size());
        Map<TaskSlot, List<P>> returning = new EnumMap<>(TaskSlot.class);
        for (P row : positioned) {
            int rank = placements.get(row.key()).position;
            if (rank == Integer.MAX_VALUE) {
                returning.computeIfAbsent(row.slot, ignored -> new ArrayList<>()).add(row);
            } else {
                while (result.size() < rank && !pending.isEmpty()) result.add(pending.removeFirst());
                pending.addFirst(row);
            }
        }
        result.addAll(pending);
        returning.forEach((slot, group) -> result.addAll(sectionEnd(result, slot), group));
        return result;
    }
}

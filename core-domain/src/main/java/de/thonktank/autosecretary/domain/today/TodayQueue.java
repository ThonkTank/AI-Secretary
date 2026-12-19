package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.*;
import java.time.LocalDate;
import java.util.*;

/** Shared order and visibility for app, widget and movement commands. */
public final class TodayQueue {
    private final Set<String> hidden;
    private final List<TaskResumption> holds;
    private final LocalDate date;
    private final List<Entry> canonical;
    private final Map<String, TodayPlacement> placements;

    /** Sort once per dashboard so the overview and its hidden entries use the same positions. */
    public TodayQueue(Dashboard dashboard, LocalDate date) {
        this(date, dashboard.tasks, dashboard.flowTaskSheets, dashboard.todayPlacements,
                dashboard.hiddenToday, dashboard.resumptions);
    }

    /** Only entries with active step holds require step details to decide visibility. */
    public TodayQueue(LocalDate date, List<DashboardTask> tasks, List<FlowTaskSheet> sheets,
                      List<TodayPlacement> saved, Set<String> hidden, List<TaskResumption> holds) {
        this.date = date;
        this.hidden = hidden;
        this.holds = holds;
        placements = placementsByKey(saved);
        List<Entry> entries = new ArrayList<>();
        for (DashboardTask task : tasks) if (!task.done) entries.add(new Entry(task));
        for (FlowTaskSheet sheet : sheets) entries.add(new Entry(sheet));
        canonical = ordered(entries, placements, date);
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

    /** Only step-level holds can make a row depend on its open step identities. */
    public static Set<String> heldOccurrences(List<TaskResumption> holds, LocalDate day) {
        Set<String> owners = new HashSet<>();
        for (var hold : holds)
            if (hold.kind() == TodayPlacement.Kind.OCCURRENCE && hold.isHeldOn(day) && !hold.isWholeExecution())
                owners.add(hold.ownerId());
        return owners;
    }

    /** The ordering fields needed by movement commands. Open step IDs are consulted only for held rows. */
    public static class Position {
        public final TodayPlacement.Kind kind;
        public final String id;
        public final TaskSlot originalSlot;
        public TaskSlot slot;
        final LocalDate date;
        final int order;
        private final List<String> openStepIds;

        public Position(TodayPlacement.Kind kind, String id, TaskSlot slot, LocalDate date, int order,
                        List<String> openStepIds) {
            this.kind = kind;
            this.id = id;
            this.originalSlot = slot;
            this.slot = slot;
            this.date = date;
            this.order = order;
            this.openStepIds = openStepIds;
        }

        public String key() { return kind.name() + ":" + id; }
        List<String> openStepIds() { return openStepIds; }
    }

    public static final class Entry extends Position {
        public final DashboardTask task;
        public final FlowTaskSheet sheet;

        private Entry(DashboardTask task) {
            super(task.occurrence == null ? TodayPlacement.Kind.TASK : TodayPlacement.Kind.OCCURRENCE,
                    task.occurrence == null ? task.task.id.value : task.occurrence.id, task.displaySlot,
                    task.occurrence == null ? LocalDate.MAX : task.occurrence.scheduledOn,
                    task.occurrence == null ? Integer.MAX_VALUE : task.occurrence.sortOrder, Collections.emptyList());
            this.task = task;
            this.sheet = null;
        }

        private Entry(FlowTaskSheet sheet) {
            super(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet.placement.id, sheet.placement.slot,
                    sheet.placement.displayOn, sheet.placement.sortOrder, Collections.emptyList());
            this.task = null;
            this.sheet = sheet;
        }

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
            Entry filtered;
            if (sheet != null) {
                List<FlowTaskSheet.Entry> visible = new ArrayList<>(sheet.entries);
                visible.removeIf(step -> held.contains(step.targetId));
                filtered = new Entry(new FlowTaskSheet(sheet.placement, sheet.task, visible, sheet.running));
            } else {
                List<OccurrenceStep> visible = new ArrayList<>(task.steps);
                visible.removeIf(step -> !step.done && held.contains(step.id));
                filtered = new Entry(task.withVisibleSteps(visible));
            }
            filtered.slot = slot;
            return filtered;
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

    public List<Entry> visible() {
        return project(canonical, hidden, holds, date, false, Entry::withoutHeldSteps);
    }

    public List<Entry> hidden() {
        if (hidden.isEmpty()) return Collections.emptyList();
        return project(canonical, hidden, Collections.emptyList(), date, true, Entry::withoutHeldSteps);
    }

    public static Map<String, TodayPlacement> placementsByKey(List<TodayPlacement> values) {
        Map<String, TodayPlacement> placements = new HashMap<>();
        for (TodayPlacement p : values) placements.put(p.key(), p);
        return placements;
    }

    public static List<Position> positions(List<Position> rows, Map<String, TodayPlacement> placements,
                                           Set<String> hidden, List<TaskResumption> resumptions,
                                           LocalDate date, boolean showHidden) {
        return project(ordered(rows, placements, date), hidden, resumptions, date, showHidden, (row, held) -> row);
    }

    /** One transaction-local order; visible movement anchors share its Position instances. */
    public static final class Movement {
        private final List<Position> canonical;
        private final List<Position> visible;

        private Movement(List<Position> canonical, List<Position> visible) {
            this.canonical = canonical;
            this.visible = visible;
        }

        public List<Position> canonical() { return canonical; }
        public List<Position> visible() { return visible; }
    }

    public static Movement movement(List<Position> rows, Map<String, TodayPlacement> placements,
                                    Set<String> hidden, List<TaskResumption> resumptions, LocalDate date) {
        List<Position> canonical = ordered(rows, placements, date);
        return new Movement(canonical, project(canonical, hidden, resumptions, date, false, (row, held) -> row));
    }

    private static <P extends Position> List<P> project(List<P> canonical, Set<String> hidden,
            List<TaskResumption> resumptions, LocalDate date, boolean showHidden,
            java.util.function.BiFunction<P, Set<String>, P> withoutHeldSteps) {
        List<P> result = new ArrayList<>();
        if (showHidden || resumptions.isEmpty()) {
            for (P entry : canonical) if (hidden.contains(entry.key()) == showHidden) result.add(entry);
            return result;
        }
        Map<String, List<TaskResumption>> heldByOwner = new HashMap<>();
        for (TaskResumption row : resumptions) if (row.isHeldOn(date))
            heldByOwner.computeIfAbsent(row.ownerKey(), key -> new ArrayList<>()).add(row);
        for (P entry : canonical) {
            String key = entry.key();
            if (hidden.contains(key)) continue;
            List<TaskResumption> held = heldByOwner.get(key);
            if (held == null) {
                result.add(entry);
                continue;
            }
            if (held.stream().anyMatch(TaskResumption::isWholeExecution)) continue;

            Set<String> open = new HashSet<>(entry.openStepIds());
            Set<String> heldSteps = new HashSet<>();
            boolean deferred = false;
            for (TaskResumption row : held) {
                if (!open.contains(row.stepId())) continue;
                heldSteps.add(row.stepId());
                if (row.isDeferredStepOn(date)) deferred = true;
            }
            if (heldSteps.size() == open.size() && (entry.kind == TodayPlacement.Kind.FLOW_TASK_SHEET || deferred))
                continue;
            result.add(heldSteps.isEmpty() ? entry : withoutHeldSteps.apply(entry, heldSteps));
        }
        return result;
    }

    private static <P extends Position> List<P> ordered(List<P> baseline, Map<String, TodayPlacement> placements,
                                                         LocalDate date) {
        baseline.sort(Comparator.comparing((Position e) -> e.date)
                .thenComparingInt(e -> e.slot.rank).thenComparingInt(e -> e.order)
                .thenComparing(e -> e.kind == TodayPlacement.Kind.FLOW_TASK_SHEET ? "flow-sheet:" + e.id : e.id));
        List<P> result = new ArrayList<>();
        List<P> positioned = new ArrayList<>();
        for (P e : baseline) {
            TodayPlacement p = placements.get(e.key());
            if (p == null) result.add(e);
            else if (!p.displayOn.isAfter(date)) {
                e.slot = p.slot;
                positioned.add(e);
            }
        }
        positioned.sort(Comparator.comparingInt((Position e) -> placements.get(e.key()).position)
                .thenComparing(Position::key));
        // All returns sort after explicit positions. Inserting a return cannot move the
        // end of another section past an existing row. Keep key order within each slot.
        Map<TaskSlot, List<P>> returning = new EnumMap<>(TaskSlot.class);
        for (P e : positioned) {
            int position = placements.get(e.key()).position;
            if (position == Integer.MAX_VALUE)
                returning.computeIfAbsent(e.slot, ignored -> new ArrayList<>()).add(e);
            else result.add(Math.min(position, result.size()), e);
        }
        returning.forEach((slot, rows) -> result.addAll(sectionEnd(result, slot), rows));
        return result;
    }
}

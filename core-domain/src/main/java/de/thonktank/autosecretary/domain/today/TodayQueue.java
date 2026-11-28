package de.thonktank.autosecretary.domain.today;

import de.thonktank.autosecretary.domain.model.*;
import java.time.LocalDate;
import java.util.*;

/** Shared order and visibility for app, widget and movement commands. */
public final class TodayQueue {
    private TodayQueue() { }
    public static final class Entry {
        public final DashboardTask task;
        public final FlowTaskSheet sheet;
        public final TodayPlacement.Kind kind;
        public final String id;
        public final TaskSlot originalSlot;
        public TaskSlot slot;
        private final LocalDate date;
        private final int order;
        private Entry(DashboardTask task, FlowTaskSheet sheet) {
            this.task = task; this.sheet = sheet;
            kind = sheet != null ? TodayPlacement.Kind.FLOW_TASK_SHEET
                    : task.occurrence != null ? TodayPlacement.Kind.OCCURRENCE : TodayPlacement.Kind.TASK;
            id = sheet != null ? sheet.placement.id
                    : task.occurrence != null ? task.occurrence.id : task.task.id.value;
            originalSlot = sheet != null ? sheet.placement.slot : task.displaySlot;
            slot = originalSlot;
            date = sheet != null ? sheet.placement.displayOn
                    : task.occurrence != null ? task.occurrence.scheduledOn : LocalDate.MAX;
            order = sheet != null ? sheet.placement.sortOrder
                    : task.occurrence != null ? task.occurrence.sortOrder : Integer.MAX_VALUE;
        }
        public String key() { return kind.name() + ":" + id; }
    }
    public static int sectionEnd(List<Entry> entries, TaskSlot slot) {
        int insertion = 0;
        int lastInSection = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).slot.rank < slot.rank) insertion = i + 1;
            if (entries.get(i).slot == slot) lastInSection = i;
        }
        return lastInSection < 0 ? insertion : lastInSection + 1;
    }

    public static List<Entry> visible(Dashboard dashboard, LocalDate date) {
        List<Entry> result = ordered(dashboard, date);
        result.removeIf(entry -> dashboard.hiddenToday.contains(entry.key()));
        if (!dashboard.resumptions.isEmpty()) applyResumptions(result, dashboard, date);
        return result;
    }

    private static void applyResumptions(List<Entry> result, Dashboard dashboard, LocalDate date) {
        Map<String, Set<String>> pending = new HashMap<>();
        for (var row : dashboard.resumptions) if (row.pending(date))
            pending.computeIfAbsent(row.kind().name() + ":" + row.ownerId(), k -> new HashSet<>()).add(row.stepId());
        for (var iterator = result.listIterator(); iterator.hasNext();) {
            Entry entry = iterator.next();
            Set<String> steps = pending.get(entry.key());
            if (steps == null) continue;
            if (steps.contains("")) { iterator.remove(); continue; }
            Entry filtered;
            if (entry.sheet != null) {
                FlowTaskSheet sheet = entry.sheet;
                List<FlowTaskSheet.Entry> visible = new ArrayList<>(sheet.entries);
                visible.removeIf(step -> steps.contains(step.targetId));
                if (visible.isEmpty()) { iterator.remove(); continue; }
                filtered = new Entry(null, new FlowTaskSheet(sheet.placement, sheet.task, visible, sheet.running));
            } else {
                DashboardTask task = entry.task;
                List<OccurrenceStep> visible = new ArrayList<>(task.steps);
                boolean removed = visible.removeIf(step -> !step.done && steps.contains(step.id));
                if (!removed) continue;
                boolean pendingTomorrow = dashboard.resumptions.stream().anyMatch(row ->
                        row.kind() == entry.kind && row.ownerId().equals(entry.id) && row.pending(date)
                        && !row.resumeOn().equals(LocalDate.MAX) && task.steps.stream().anyMatch(
                                step -> !step.done && step.id.equals(row.stepId())));
                if (pendingTomorrow && visible.stream().allMatch(step -> step.done)) { iterator.remove(); continue; }
                filtered = new Entry(new DashboardTask(task.task, task.occurrence, visible, task.done,
                        task.stepEarnedXp, task.awardedXp, task.displaySlot, task.backlogCount, task.stepPlannedXp, task.collectedStepXp), null);
            }
            filtered.slot = entry.slot;
            iterator.set(filtered);
        }
    }

    public static List<Entry> hidden(Dashboard dashboard, LocalDate date) {
        if (dashboard.hiddenToday.isEmpty()) return Collections.emptyList();
        List<Entry> result = ordered(dashboard, date);
        result.removeIf(entry -> !dashboard.hiddenToday.contains(entry.key()));
        return result;
    }

    private static List<Entry> ordered(Dashboard dashboard, LocalDate date) {
        List<Entry> baseline = new ArrayList<>();
        for (DashboardTask task : dashboard.tasks) if (!task.done) baseline.add(new Entry(task, null));
        for (FlowTaskSheet sheet : dashboard.flowTaskSheets) baseline.add(new Entry(null, sheet));
        baseline.sort(Comparator.comparing((Entry e) -> e.date)
                .thenComparingInt(e -> e.slot.rank).thenComparingInt(e -> e.order)
                .thenComparing(e -> e.sheet == null ? e.id : "flow-sheet:" + e.id));
        Map<String, TodayPlacement> placements = new HashMap<>();
        for (TodayPlacement p : dashboard.todayPlacements) placements.put(p.key(), p);
        List<Entry> result = new ArrayList<>();
        List<Entry> positioned = new ArrayList<>();
        for (Entry e : baseline) {
            TodayPlacement p = placements.get(e.key());
            if (p == null) result.add(e);
            else if (!p.displayOn.isAfter(date)) {
                e.slot = p.slot;
                positioned.add(e);
            }
        }
        positioned.sort(Comparator.comparingInt((Entry e) -> placements.get(e.key()).position)
                .thenComparing(Entry::key));
        for (Entry e : positioned) {
            int position = placements.get(e.key()).position;
            if (position == Integer.MAX_VALUE) {
                // A deferred item returns at the end of its original section tomorrow.
                position = sectionEnd(result, e.slot);
            }
            result.add(Math.min(position, result.size()), e);
        }
        return result;
    }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.time.LocalDate;
import java.util.List;

/** Serializes a complete visible queue so every item type shares the same ordering rules. */
public final class MoveTodayItem {
    public enum Action { LATER, FIRST, HIDE, RESTORE }
    private final TodayPlacementRepository repository;
    private final LoadDashboard dashboard;
    private final TransactionRunner transactions;
    private final Clock clock;
    public MoveTodayItem(TodayPlacementRepository repository, LoadDashboard dashboard,
                         TransactionRunner transactions, Clock clock) {
        this.repository = repository; this.dashboard = dashboard;
        this.transactions = transactions; this.clock = clock;
    }
    public boolean tomorrow(TodayPlacement.Kind kind, String id, String stepId) {
        if (kind == null || kind == TodayPlacement.Kind.TASK || id == null || id.isEmpty()) return false;
        return transactions.inTransaction(() -> {
            LocalDate day = clock.today();
            TaskResumption deferred = TaskResumption.deferUntil(kind, id, stepId, day.plusDays(1));
            Dashboard snapshot = dashboard.execute(day);
            var executions = new java.util.ArrayList<>(snapshot.tasks);
            executions.addAll(snapshot.additionalExecutions);
            boolean exists = kind == TodayPlacement.Kind.OCCURRENCE
                    ? executions.stream().anyMatch(task -> !task.done && task.occurrence != null
                        && task.occurrence.id.equals(id) && (deferred.isWholeExecution() || task.steps.stream()
                        .anyMatch(step -> !step.done && step.id.equals(deferred.stepId()))))
                    : snapshot.flowTaskSheets.stream().anyMatch(sheet -> sheet.placement.id.equals(id)
                        && (deferred.isWholeExecution() || sheet.entries.stream()
                        .anyMatch(entry -> entry.targetId.equals(deferred.stepId()))));
            if (!exists) return false;
            repository.putResumption(deferred, day);
            return true;
        });
    }

    public boolean drop(String sourceKey, String targetKey, boolean after) {
        return transactions.inTransaction(() -> {
            LocalDate date = clock.today();
            var entries = TodayQueue.visible(dashboard.execute(date), date);
            var source = entries.stream().filter(e -> e.key().equals(sourceKey)).findFirst().orElse(null);
            var target = entries.stream().filter(e -> e.key().equals(targetKey)).findFirst().orElse(null);
            if (source == null || target == null || source == target) return false;
            int previous = entries.indexOf(source);
            entries.remove(previous);
            int next = entries.indexOf(target) + (after ? 1 : 0);
            if (previous == next && source.slot == target.slot) return false;
            source.slot = target.slot;
            entries.add(next, source);
            savePositions(entries, date);
            return true;
        });
    }

    private void savePositions(List<TodayQueue.Entry> entries, LocalDate date) {
        for (int i = 0; i < entries.size(); i++) {
            TodayQueue.Entry e = entries.get(i);
            repository.putTodayPlacement(new TodayPlacement(e.kind, e.id, date, e.slot, i));
        }
    }

    public boolean execute(TodayPlacement.Kind kind, String id, Action action) {
        return transactions.inTransaction(() -> {
            LocalDate date = clock.today();
            Dashboard snapshot = dashboard.execute(date);
            List<TodayQueue.Entry> entries = action == Action.RESTORE
                    ? TodayQueue.hidden(snapshot, date) : TodayQueue.visible(snapshot, date);
            TodayQueue.Entry moving = null;
            for (TodayQueue.Entry e : entries) if (e.kind == kind && e.id.equals(id)) moving = e;
            if (moving == null) return false;
            if (action == Action.HIDE || action == Action.RESTORE) {
                repository.setTodayHidden(kind, id, date, action == Action.HIDE);
                return true;
            }
            if (action == Action.FIRST && entries.get(0) == moving) return true;
            TaskSlot slot = moving.slot;
            if (action == Action.FIRST) {
                moving.slot = entries.get(0).slot;
                entries.remove(moving); entries.add(0, moving);
            } else {
                int last = -1;
                for (int i = 0; i < entries.size(); i++) if (entries.get(i).slot == slot) last = i;
                boolean atEnd = entries.indexOf(moving) == last;
                entries.remove(moving);
                if (atEnd && slot == TaskSlot.LATER) {
                    if (kind == TodayPlacement.Kind.OCCURRENCE)
                        repository.putResumption(TaskResumption.deferUntil(kind, id, null, date.plusDays(1)), date);
                    repository.putTodayPlacement(new TodayPlacement(kind, id, date.plusDays(1),
                            moving.originalSlot, Integer.MAX_VALUE));
                } else {
                    if (atEnd) slot = TaskSlot.values()[slot.ordinal() + 1];
                    moving.slot = slot;
                    entries.add(TodayQueue.sectionEnd(entries, slot), moving);
                }
            }
            savePositions(entries, date);
            return true;
        });
    }
}

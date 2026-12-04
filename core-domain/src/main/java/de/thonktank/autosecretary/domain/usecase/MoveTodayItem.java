package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.repository.TodayMovementReader;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Moves visible queue items and commits their changed positions in one transaction. */
public final class MoveTodayItem {
    public enum Action { LATER, FIRST, HIDE, RESTORE }
    private final TodayPlacementRepository repository;
    private final TodayMovementReader queue;
    private final TransactionRunner transactions;
    private final Clock clock;
    public MoveTodayItem(TodayPlacementRepository repository, TodayMovementReader queue,
                         TransactionRunner transactions, Clock clock) {
        this.repository = repository; this.queue = queue;
        this.transactions = transactions; this.clock = clock;
    }
    public boolean tomorrow(TodayPlacement.Kind kind, String id, String stepId) {
        if (kind == null || kind == TodayPlacement.Kind.TASK || id == null || id.isEmpty()) return false;
        return transactions.inTransaction(() -> {
            LocalDate day = clock.today();
            TaskResumption deferred = TaskResumption.deferUntil(kind, id, stepId, day.plusDays(1));
            if (!queue.canDefer(deferred, day)) return false;
            repository.putResumption(deferred, day);
            return true;
        });
    }

    public boolean drop(String sourceKey, String targetKey, boolean after) {
        return transactions.inTransaction(() -> {
            LocalDate date = clock.today();
            var saved = TodayQueue.placementsByKey(repository.todayPlacements());
            var entries = positions(date, saved, false);
            var source = entries.stream().filter(e -> e.key().equals(sourceKey)).findFirst().orElse(null);
            var target = entries.stream().filter(e -> e.key().equals(targetKey)).findFirst().orElse(null);
            if (source == null || target == null || source == target) return false;
            int previous = entries.indexOf(source);
            entries.remove(previous);
            int next = entries.indexOf(target) + (after ? 1 : 0);
            if (previous == next && source.slot == target.slot) return false;
            source.slot = target.slot;
            entries.add(next, source);
            savePositions(entries, date, saved);
            return true;
        });
    }

    private List<TodayQueue.Position> positions(LocalDate day, Map<String, TodayPlacement> saved, boolean hidden) {
        var hiddenKeys = repository.hiddenToday(day);
        if (hidden && hiddenKeys.isEmpty()) return Collections.emptyList();
        List<TaskResumption> holds = hidden ? Collections.emptyList() : repository.resumptions();
        return TodayQueue.positions(queue.positions(day, holds), saved, hiddenKeys, holds, day, hidden);
    }

    private void savePositions(List<TodayQueue.Position> entries, LocalDate date, Map<String, TodayPlacement> saved) {
        for (int i = 0; i < entries.size(); i++) {
            TodayQueue.Position e = entries.get(i);
            TodayPlacement previous = saved.get(e.key());
            if (previous != null && previous.slot == e.slot && previous.position == i
                    && previous.displayOn.equals(date)) continue;
            repository.putTodayPlacement(new TodayPlacement(e.kind, e.id, date, e.slot, i));
        }
    }

    public boolean execute(TodayPlacement.Kind kind, String id, Action action) {
        return transactions.inTransaction(() -> {
            LocalDate date = clock.today();
            var saved = TodayQueue.placementsByKey(repository.todayPlacements());
            var entries = positions(date, saved, action == Action.RESTORE);
            TodayQueue.Position moving = null;
            for (TodayQueue.Position e : entries) if (e.kind == kind && e.id.equals(id)) moving = e;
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
            savePositions(entries, date, saved);
            return true;
        });
    }
}

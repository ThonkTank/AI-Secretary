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
            var movement = movement(date, saved);
            var entries = movement.visible();
            var source = entries.stream().filter(e -> e.key().equals(sourceKey)).findFirst().orElse(null);
            var target = entries.stream().filter(e -> e.key().equals(targetKey)).findFirst().orElse(null);
            if (source == null || target == null || source == target) return false;
            int previous = entries.indexOf(source);
            entries.remove(previous);
            int next = entries.indexOf(target) + (after ? 1 : 0);
            if (previous == next && source.slot == target.slot) return false;
            source.slot = target.slot;
            var canonical = movement.canonical();
            canonical.remove(source);
            canonical.add(canonical.indexOf(target) + (after ? 1 : 0), source);
            savePositions(canonical, date, saved);
            return true;
        });
    }

    private TodayQueue.Movement movement(LocalDate day, Map<String, TodayPlacement> saved) {
        var hidden = repository.hiddenToday(day);
        var holds = repository.resumptions();
        return TodayQueue.movement(queue.positions(day, holds), saved, hidden, holds, day);
    }

    private List<TodayQueue.Position> hiddenPositions(LocalDate day, Map<String, TodayPlacement> saved) {
        var hidden = repository.hiddenToday(day);
        if (hidden.isEmpty()) return Collections.emptyList();
        return TodayQueue.positions(queue.positions(day, Collections.emptyList()), saved, hidden,
                Collections.emptyList(), day, true);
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
            var movement = action == Action.RESTORE ? null : movement(date, saved);
            var entries = action == Action.RESTORE ? hiddenPositions(date, saved) : movement.visible();
            TodayQueue.Position moving = null;
            for (TodayQueue.Position e : entries) if (e.kind == kind && e.id.equals(id)) moving = e;
            if (moving == null) return false;
            if (action == Action.HIDE || action == Action.RESTORE) {
                repository.setTodayHidden(kind, id, date, action == Action.HIDE);
                return true;
            }
            if (action == Action.FIRST && entries.get(0) == moving) return true;
            var canonical = movement.canonical();
            canonical.remove(moving);
            TaskSlot slot = moving.slot;
            if (action == Action.FIRST) {
                var first = entries.get(0);
                moving.slot = first.slot;
                canonical.add(canonical.indexOf(first), moving);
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
                    int next = TodayQueue.sectionEnd(entries, slot);
                    int insertion;
                    if (next < entries.size()) insertion = canonical.indexOf(entries.get(next));
                    else if (!entries.isEmpty()) insertion = canonical.indexOf(entries.get(next - 1)) + 1;
                    else insertion = TodayQueue.sectionEnd(canonical, slot);
                    canonical.add(insertion, moving);
                }
            }
            savePositions(canonical, date, saved);
            return true;
        });
    }
}

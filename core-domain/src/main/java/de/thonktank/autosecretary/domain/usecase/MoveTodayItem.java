package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.today.TodayMove;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.time.LocalDate;

/** Moves visible queue items and commits their changed positions in one transaction. */
public final class MoveTodayItem {
    public enum Action { LATER, FIRST, HIDE, RESTORE }
    private final TodayPlacementRepository repository;
    private final LoadTodayQueue queue;
    private final TransactionRunner transactions;
    private final Clock clock;
    public MoveTodayItem(TodayPlacementRepository repository, LoadTodayQueue queue,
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
            return apply(TodayMove.drop(queue.movement(date), sourceKey, targetKey, after), date);
        });
    }

    public boolean execute(TodayPlacement.Kind kind, String id, Action action) {
        if (kind == null || id == null) return false;
        return transactions.inTransaction(() -> {
            LocalDate date = clock.today();
            if (action == Action.HIDE || action == Action.RESTORE) {
                boolean hide = action == Action.HIDE;
                var rows = hide ? queue.movement(date).visible() : queue.hidden(date);
                if (rows.stream().noneMatch(row -> row.kind == kind && row.id.equals(id))) return false;
                repository.setTodayHidden(kind, id, date, hide);
                return true;
            }
            var selection = queue.movement(date);
            String key = TodayPlacement.key(kind, id);
            return apply(action == Action.FIRST ? TodayMove.first(selection, key)
                    : TodayMove.later(selection, key), date);
        });
    }

    private boolean apply(TodayMove move, LocalDate date) {
        if (move.resumption != null) repository.putResumption(move.resumption, date);
        if (!move.writes.isEmpty()) repository.putTodayPlacements(move.writes);
        return move.accepted;
    }
}

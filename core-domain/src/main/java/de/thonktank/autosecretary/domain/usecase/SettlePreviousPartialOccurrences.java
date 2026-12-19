package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Idempotently closes and harvests positive work left open across a day boundary. */
public final class SettlePreviousPartialOccurrences {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final DatedCommands commands;
    private final OccurrenceCompletionService completion;

    SettlePreviousPartialOccurrences(CatalogRepository catalog, StepRepository steps,
            TodayRepository today, TransactionRunner transactions,
            DatedCommands commands, OccurrenceCompletionService completion) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.commands = commands;
        this.completion = completion;
    }

    public boolean execute() {
        return commands.run(this::settleInTransaction);
    }

    /** The day preparation writer also owns the subsequent materialization. */
    boolean settleInTransaction(LocalDate day) {
        var candidates = today.settlementCandidates(day);
        if (candidates.isEmpty()) return false;
        List<String> timerOwners = new ArrayList<>();
        Map<String, Occurrence> pending = new LinkedHashMap<>();
        Set<TaskId> taskIds = new HashSet<>();
        for (var candidate : candidates) {
            Occurrence row = candidate.occurrence;
            timerOwners.add(row.id);
            if (candidate.preserved) continue;
            pending.put(row.id, row);
            taskIds.add(row.taskId);
        }
        transactions.trackOccurrences(timerOwners);
        if (pending.isEmpty()) return false;

        Map<TaskId, Task> tasks = new HashMap<>();
        for (Task task : catalog.tasksFor(new ArrayList<>(taskIds))) tasks.put(task.id, task);
        var bookings = RewardBooking.byEffectiveOccurrence(today.rewardBookings(new ArrayList<>(pending.keySet())));

        // Work recorded today belongs to today's backlog. COLLAPSE still settles a
        // last-minute widget write before replacing the old execution.
        Map<String, RewardLedger> eligible = new HashMap<>();
        for (Occurrence row : pending.values()) {
            Task task = tasks.get(row.taskId);
            var ledger = new RewardLedger(bookings.getOrDefault(row.id, Collections.emptyList()));
            if (task != null && task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE
                    && ledger.hasActiveStepBookingOn(day)) continue;
            eligible.put(row.id, ledger);
        }
        if (eligible.isEmpty()) return false;
        var groups = OccurrenceStep.byOccurrence(
                steps.occurrenceStepsFor(new ArrayList<>(eligible.keySet())));
        // Only execution-local inputs are independent. Shared accounts advance in candidate order.
        boolean changed = false;
        for (Occurrence row : pending.values()) {
            RewardLedger ledger = eligible.get(row.id);
            if (ledger == null) continue;
            changed |= completion.settlePrevious(new CompletionSnapshot(row, tasks.get(row.taskId), day,
                    groups.getOrDefault(row.id, Collections.emptyList()), ledger));
        }
        return changed;
    }
}

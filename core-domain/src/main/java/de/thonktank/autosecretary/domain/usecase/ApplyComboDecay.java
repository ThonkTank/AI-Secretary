package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.ComboDecayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BinaryOperator;

/** Books decay only for unresolved genuine schedule dates, never for neutral carry days. */
public final class ApplyComboDecay {
    private final ComboDecayRepository rewards;
    private final TransactionRunner transactions;
    private final ComboPolicySource policies;
    private final Clock clock;

    public ApplyComboDecay(ComboDecayRepository rewards, TransactionRunner transactions,
                    Clock clock) {
        this(rewards, transactions, clock, ComboPolicySource.defaults());
    }

    public ApplyComboDecay(ComboDecayRepository rewards, TransactionRunner transactions,
                    Clock clock,
                    ComboPolicySource policies) {
        this.rewards = rewards;
        this.transactions = transactions;
        this.policies = policies;
        this.clock = clock;
    }

    public boolean execute() {
        return execute(clock.today());
    }

    public boolean execute(LocalDate planningDay) {
        return transactions.inTransaction(() -> {
            ComboPolicy policy = policies.current();
            Map<String, ComboObligation> sources = new LinkedHashMap<>();
            for (var row : rewards.firstOpenObligations(planningDay))
                sources.merge(row.ownerId, row, FIRST_SLOT);
            if (sources.isEmpty()) return false;
            var candidates = plan(sources, policy.trigger, planningDay);
            Map<String, List<ComboDecayPeriod>> pending = new LinkedHashMap<>();
            for (ComboDecayPeriod period : rewards.pendingDecayPeriods(candidates))
                pending.computeIfAbsent(period.ownerId, ignored -> new ArrayList<>()).add(period);
            if (pending.isEmpty()) return false;

            Map<String, ComboProgress> accounts = new HashMap<>();
            if (policy.decayPoints > 0)
                for (ComboProgress account : rewards.combosFor(new ArrayList<>(pending.keySet())))
                    accounts.put(account.ownerId, account);
            pending.forEach((owner, periods) -> evaluate(sources.get(owner),
                    periods, policy, accounts.get(owner)));
            return true;
        });
    }

    private void evaluate(ComboObligation representative, List<ComboDecayPeriod> periods,
                          ComboPolicy policy, ComboProgress current) {
        String ownerId = representative.ownerId;
        for (ComboDecayPeriod period : periods) {
            for (LocalDate eventOn = period.first; ; eventOn = eventOn.plusDays(1)) {
                RewardBooking deduction = null;
                if (current != null) {
                    ComboProgress.Change change = current.change(-policy.decayPoints, eventOn);
                    current = change.progress;
                    if (change.appliedDelta != 0)
                        deduction = deduction(representative, eventOn, change.appliedDelta);
                }
                rewards.recordDecay(ownerId, eventOn, deduction);
                if (eventOn.equals(period.last)) break;
            }
        }
        if (current != null) rewards.updateCombo(current);
    }

    private static final BinaryOperator<ComboObligation> FIRST_SLOT =
            BinaryOperator.minBy(Comparator.comparingInt((ComboObligation row) -> row.slot.rank)
                    .thenComparing(row -> row.id));

    private List<ComboDecayPeriod> plan(Map<String, ComboObligation> sources, ComboDecayTrigger trigger,
                                        LocalDate day) {
        List<ComboDecayPeriod> periods = new ArrayList<>();
        if (trigger == ComboDecayTrigger.DAILY_OVERDUE) {
            for (var source : sources.values())
                periods.add(new ComboDecayPeriod(source.ownerId, source.scheduledOn.plusDays(1), day));
            return periods;
        }

        // Missed dates count the following day. Next-date decay skips the first due date.
        boolean missed = trigger == ComboDecayTrigger.MISSED_OCCURRENCE;
        int offset = missed ? 1 : 0;
        var dates = rewards.openObligationDates(day.minusDays(offset));
        for (String owner : sources.keySet()) {
            List<LocalDate> due = dates.get(owner);
            int start = missed ? 0 : 1;
            while (start < due.size()) {
                int end = start;
                while (end + 1 < due.size() && due.get(end).plusDays(1).equals(due.get(end + 1))) end++;
                periods.add(new ComboDecayPeriod(owner, due.get(start).plusDays(offset), due.get(end).plusDays(offset)));
                start = end + 1;
            }
        }
        return periods;
    }

    private static RewardBooking deduction(ComboObligation source, LocalDate day, int delta) {
        String id = "combo-decay:" + source.ownerId + ':' + day;
        return new RewardBooking(id, id, source.occurrenceId, null, source.ownerId,
                RewardBooking.Kind.COMBO_DECAY, source.kind == ComboProgress.Kind.TASK
                        ? RewardBooking.Target.HEAD : RewardBooking.Target.VESSEL,
                0, delta, day, null);
    }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Books decay only for unresolved genuine schedule dates, never for neutral carry days. */
public final class ApplyComboDecay {
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final ComboPolicySource policies;
    private final Clock clock;

    public ApplyComboDecay(TodayRepository today, TransactionRunner transactions,
                    Clock clock) {
        this(today, transactions, clock, ComboPolicySource.defaults());
    }

    public ApplyComboDecay(TodayRepository today, TransactionRunner transactions,
                    Clock clock,
                    ComboPolicySource policies) {
        this.today = today;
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
            Map<String, List<ComboObligation>> openByOwner = new LinkedHashMap<>();
            for (ComboObligation obligation : today.openComboObligations())
                openByOwner.computeIfAbsent(obligation.ownerId,
                        ignored -> new ArrayList<>()).add(obligation);
            List<ComboDecayPeriod> candidates = new ArrayList<>();
            for (List<ComboObligation> values : openByOwner.values()) {
                values.sort(Comparator.comparing((ComboObligation value) -> value.scheduledOn)
                        .thenComparingInt(value -> value.slot.rank).thenComparing(value -> value.id));
                plan(values, policy.trigger, planningDay, candidates);
            }
            Map<String, List<ComboDecayPeriod>> pending = new LinkedHashMap<>();
            for (ComboDecayPeriod period : today.pendingDecayPeriods(candidates))
                pending.computeIfAbsent(period.ownerId, ignored -> new ArrayList<>()).add(period);
            if (pending.isEmpty()) return false;

            Map<String, ComboProgress> accounts = new HashMap<>();
            if (policy.decayPoints > 0)
                for (ComboProgress account : today.combosFor(new ArrayList<>(pending.keySet())))
                    accounts.put(account.ownerId, account);
            pending.forEach((owner, periods) -> evaluate(openByOwner.get(owner).get(0),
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
                today.recordDecay(ownerId, eventOn, deduction);
                if (eventOn.equals(period.last)) break;
            }
        }
        if (current != null) today.putCombo(current);
    }

    private static void plan(List<ComboObligation> values, ComboDecayTrigger trigger, LocalDate today,
                             List<ComboDecayPeriod> result) {
        ComboObligation earliest = values.get(0);
        if (!earliest.scheduledOn.isBefore(today)) return;
        if (trigger == ComboDecayTrigger.DAILY_OVERDUE) {
            result.add(new ComboDecayPeriod(earliest.ownerId, earliest.scheduledOn.plusDays(1), today));
            return;
        }
        // Multiple slots on the same day share one receipt. Never fill gaps between due dates.
        LocalDate first = null;
        LocalDate last = null;
        for (ComboObligation value : values) {
            LocalDate due = value.scheduledOn;
            LocalDate event;
            if (trigger == ComboDecayTrigger.MISSED_OCCURRENCE) {
                if (!due.isBefore(today)) break;
                event = due.plusDays(1);
            } else {
                if (due.isAfter(today)) break;
                if (due.equals(earliest.scheduledOn)) continue;
                event = due;
            }
            if (event.equals(last)) continue;
            if (last == null || !event.equals(last.plusDays(1))) {
                if (last != null) result.add(new ComboDecayPeriod(earliest.ownerId, first, last));
                first = event;
            }
            last = event;
        }
        if (last != null) result.add(new ComboDecayPeriod(earliest.ownerId, first, last));
    }

    private static RewardBooking deduction(ComboObligation source, LocalDate day, int delta) {
        String id = "combo-decay:" + source.ownerId + ':' + day;
        return new RewardBooking(id, id, source.occurrenceId, null, source.ownerId,
                RewardBooking.Kind.COMBO_DECAY, source.kind == ComboProgress.Kind.TASK
                        ? RewardBooking.Target.HEAD : RewardBooking.Target.VESSEL,
                0, delta, day, null);
    }
}

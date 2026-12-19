package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.RewardPosting;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Posts rewards inside the caller's execution transaction. Callers decide what can complete. */
public final class RewardAccounting {
    enum ResultAction { CONFIRM, CORRECT }
    enum Harvest { STANDARD, PARTIAL, CONDITION, FLOW }

    private final TodayRepository today;
    private final CatalogRepository catalog;
    private final RewardCalculator calculator;
    private final ComboObligationResolver obligations;

    public RewardAccounting(CatalogRepository catalog, TodayRepository today, ComboPolicySource policies) {
        this.catalog = catalog;
        this.today = today;
        calculator = new RewardCalculator(policies);
        obligations = new ComboObligationResolver(today);
    }

    RewardReceipt recordStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                             LocalDate day, ResultAction action) {
        StepAward award = award(occurrence, step, transactionId, today::stepBalance, day, today.combo(step.comboOwnerId));
        // Confirming zero completes attendance. Correcting a result back to zero withdraws it.
        if (award.positive || (action == ResultAction.CONFIRM && step.done))
            obligations.resolve(step.comboOwnerId, catalog.findTask(occurrence.taskId), occurrence, day);
        else obligations.reopen(step.comboOwnerId, occurrence, day);
        return award.receipt;
    }

    /** Each step occurs once, but transferred steps can share an account. Apply gains in step order. */
    List<RewardBooking> confirmCompleted(CompletionSnapshot.Batch before, List<OccurrenceStep> completed,
                                         Supplier<String> transactionIds) {
        List<RewardBooking> bookings = new ArrayList<>();
        if (completed.isEmpty()) return bookings;
        List<String> owners = completed.stream().map(step -> step.comboOwnerId).distinct()
                .collect(Collectors.toList());
        Map<String, ComboProgress> accounts = new HashMap<>();
        for (ComboProgress combo : today.combosFor(owners)) accounts.put(combo.ownerId, combo);
        for (OccurrenceStep step : completed) {
            StepAward award = award(before.occurrence, step, transactionIds.get(),
                    value -> before.ledger.stepBalance(value.id), before.day,
                    accounts.get(step.comboOwnerId));
            accounts.put(step.comboOwnerId, award.account);
            bookings.addAll(award.receipt.bookings);
        }
        obligations.resolve(owners, before.task, before.occurrence, before.day);
        return bookings;
    }

    private static final class StepAward {
        final RewardReceipt receipt;
        final ComboProgress account;
        final boolean positive;

        StepAward(RewardReceipt receipt, ComboProgress account, boolean positive) {
            this.receipt = receipt;
            this.account = account;
            this.positive = positive;
        }
    }

    private StepAward award(Occurrence occurrence, OccurrenceStep step, String transactionId,
                            Function<OccurrenceStep, RewardLedger.StepBalance> balances,
                            LocalDate day, ComboProgress stored) {
        ComboProgress combo = stored == null
                ? ComboProgress.fresh(step.comboOwnerId, occurrence.taskId, ComboProgress.Kind.STEP) : stored;
        var calculated = calculator.step(combo);
        if (step.repetitionProgress == null) {
            var change = combo.change(calculated.requestedComboDelta, day);
            return new StepAward(postStep(occurrence, step, transactionId, day, RewardBooking.Kind.STEP_EARNED,
                    calculated.xp, null, change), change.progress, true);
        }
        var balance = balances.apply(step);
        int currentCombo = balance.combo;
        var reward = RewardPolicy.recordedStep(step, balance, calculated.xp);
        int desiredCombo = reward.totalXp <= 0 ? 0
                : reward.frozen ? currentCombo : calculated.requestedComboDelta;
        int delta = Math.subtractExact(desiredCombo, currentCombo);
        if (reward.deltaXp != 0 || delta != 0) {
            var change = combo.change(delta, day);
            var receipt = postStep(occurrence, step, transactionId, day,
                    reward.frozen ? RewardBooking.Kind.STEP_ADJUSTMENT : RewardBooking.Kind.STEP_EARNED,
                    reward.deltaXp, reward.plannedXp, change);
            return new StepAward(receipt, change.progress, reward.totalXp > 0);
        }
        // A recorded zero still establishes the step account.
        if (stored == null) today.putCombo(combo);
        return new StepAward(RewardReceipt.none(), combo, reward.totalXp > 0);
    }

    void resolveTask(Task task, Occurrence occurrence, LocalDate day) {
        obligations.resolve(ComboProgress.taskOwner(task.id), task, occurrence, day);
    }

    private RewardReceipt postStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                                   LocalDate day, RewardBooking.Kind kind, int xp, Integer plan,
                                   ComboProgress.Change change) {
        return post(new RewardBooking(newId(), transactionId, occurrence.id, step.id, step.comboOwnerId,
                kind, RewardBooking.Target.VESSEL, xp, change.appliedDelta, day, null, plan), change.progress);
    }

    RewardReceipt harvest(Task task, Occurrence occurrence, boolean routine, int collected,
                          String transactionId, LocalDate day, Harvest mode) {
        String owner = ComboProgress.taskOwner(task.id);
        ComboProgress stored = today.combo(owner);
        ComboProgress combo = stored == null ? ComboProgress.fresh(owner, task.id, ComboProgress.Kind.TASK) : stored;
        // Explicit condition closure historically awards the default combo gain.
        RewardCalculator policy = mode == Harvest.CONDITION ? new RewardCalculator() : calculator;
        var reward = policy.harvest(task, occurrence, routine, collected, combo, day);
        var change = combo.change(reward.requestedComboDelta, day);
        if (reward.xp == 0 && change.appliedDelta == 0) {
            if (stored == null) today.putCombo(combo);
            return RewardReceipt.none();
        }
        boolean partial = mode == Harvest.PARTIAL;
        // The graph's stable collection key is also its booking identity on replay.
        String id = mode == Harvest.FLOW ? transactionId : newId();
        RewardReceipt receipt = post(new RewardBooking(id, transactionId, occurrence.id, null, owner,
                partial ? RewardBooking.Kind.PARTIAL_HARVEST : reward.kind, RewardBooking.Target.HEAD,
                reward.xp, change.appliedDelta, day, null, partial ? collected : null), change.progress);
        resolveTask(task, occurrence, day);
        return receipt;
    }

    RewardReceipt reverse(Occurrence occurrence, RewardBooking original, LocalDate day) {
        ComboProgress.Kind kind = original.target == RewardBooking.Target.HEAD
                ? ComboProgress.Kind.TASK : ComboProgress.Kind.STEP;
        ComboProgress current = account(original.ownerId, occurrence, kind);
        RewardReceipt receipt = post(original.reverse(newId(), newId(), day),
                current.undo(original.comboPointDelta, day));
        obligations.reopen(original.ownerId, occurrence, day);
        return receipt;
    }

    private ComboProgress account(String owner, Occurrence occurrence, ComboProgress.Kind kind) {
        ComboProgress current = today.combo(owner);
        return current != null ? current : ComboProgress.fresh(owner, occurrence.taskId, kind);
    }

    private RewardReceipt post(RewardBooking booking, ComboProgress combo) {
        today.postReward(new RewardPosting(booking, combo, today::xp));
        return RewardReceipt.of(booking);
    }

    private static String newId() { return UUID.randomUUID().toString(); }
}

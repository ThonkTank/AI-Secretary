package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.RewardRepository;
import de.thonktank.autosecretary.domain.repository.RewardReader;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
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

    private final RewardRepository rewards;
    private final CatalogRepository catalog;
    private final RewardCalculator calculator;

    public RewardAccounting(CatalogRepository catalog, RewardRepository rewards, ComboPolicySource policies) {
        this.catalog = catalog;
        this.rewards = rewards;
        calculator = new RewardCalculator(policies);
    }

    RewardReader balances() { return rewards; }

    RewardReceipt recordStep(Occurrence occurrence, OccurrenceStep step, String transactionId,
                             LocalDate day, ResultAction action) {
        return inBatch(batch -> {
            StepAward award = batch.award(occurrence, step, transactionId, rewards::stepBalance, day);
            // Confirming zero completes attendance. Correcting a result back to zero withdraws it.
            if (award.positive || (action == ResultAction.CONFIRM && step.done))
                batch.obligations.resolve(step.comboOwnerId, catalog.findTask(occurrence.taskId), occurrence, day);
            else batch.obligations.reopen(step.comboOwnerId, occurrence, day);
            return award.receipt;
        });
    }

    private static final class StepAward {
        final RewardReceipt receipt;
        final boolean positive;

        StepAward(RewardReceipt receipt, boolean positive) {
            this.receipt = receipt;
            this.positive = positive;
        }
    }

    /** All exits, including vessel-only completions and zero awards, settle through this boundary. */
    <T> T inBatch(Function<Batch, T> operation) {
        Batch batch = new Batch();
        T result = operation.apply(batch);
        if (!batch.changes.isEmpty())
            rewards.settle(new RewardSettlement(batch.entries, batch.originals, batch.changes, rewards::xp));
        return result;
    }

    /** Local to one writer. Each award sees all earlier postings, including shared step accounts. */
    final class Batch {
        private final Map<String, ComboProgress> originals = new HashMap<>();
        private final Map<String, ComboProgress> changes = new LinkedHashMap<>();
        private final List<RewardBooking> entries = new ArrayList<>();
        private final ComboObligationResolver obligations = new ComboObligationResolver(rewards);

        private Batch() { }

        RewardReceipt reverse(Occurrence occurrence, RewardBooking original, LocalDate day) {
            ComboProgress.Kind kind = original.target == RewardBooking.Target.HEAD
                    ? ComboProgress.Kind.TASK : ComboProgress.Kind.STEP;
            ComboProgress current = account(original.ownerId, occurrence.taskId, kind);
            RewardReceipt receipt = post(original.reverse(newId(), newId(), day),
                    current.undo(original.comboPointDelta, day));
            obligations.reopen(original.ownerId, occurrence, day);
            return receipt;
        }

        void resolveTask(Task task, Occurrence occurrence, LocalDate day) {
            obligations.resolve(ComboProgress.taskOwner(task.id), task, occurrence, day);
        }

        void prepareSettlement(List<CompletionSnapshot.Before> candidates) {
            var owners = new HashSet<String>();
            List<String> carries = new ArrayList<>();
            for (var before : candidates) {
                boolean mayHarvest = before.ledger.balance.netVesselXp() > 0;
                for (var step : before.steps) if (step.hasPositivePartialResult()) {
                    owners.add(step.comboOwnerId);
                    mayHarvest = true;
                }
                if (!mayHarvest) continue;
                owners.add(ComboProgress.taskOwner(before.occurrence.taskId));
                if (before.occurrence.carriedFromId() != null) carries.add(before.occurrence.id);
            }
            load(owners);
            obligations.load(carries);
        }

        private void load(Collection<String> owners) {
            List<String> missing = new ArrayList<>();
            for (String owner : owners) {
                if (originals.containsKey(owner)) continue;
                // A missing account must still be distinguishable from an owner we never requested.
                originals.put(owner, null);
                missing.add(owner);
            }
            if (!missing.isEmpty())
                for (var combo : rewards.combosFor(missing)) originals.put(combo.ownerId, combo);
        }

        private ComboProgress account(String owner, TaskId task, ComboProgress.Kind kind) {
            if (changes.containsKey(owner)) return changes.get(owner);
            if (!originals.containsKey(owner)) originals.put(owner, rewards.combo(owner));
            var stored = originals.get(owner);
            if (stored != null) return stored;
            // Even a confirmed zero establishes the account without an artificial ledger entry.
            var fresh = ComboProgress.fresh(owner, task, kind);
            changes.put(owner, fresh);
            return fresh;
        }

        private RewardReceipt post(RewardBooking booking, ComboProgress combo) {
            entries.add(booking);
            changes.put(combo.ownerId, combo);
            return RewardReceipt.of(booking);
        }

        /** Each step occurs once, but transferred steps can share an account. Apply gains in step order. */
        List<RewardBooking> confirmCompleted(CompletionSnapshot.Before before, List<OccurrenceStep> completed,
                                             Supplier<String> transactionIds) {
            List<RewardBooking> bookings = new ArrayList<>();
            if (completed.isEmpty()) return bookings;
            List<String> owners = completed.stream().map(step -> step.comboOwnerId).distinct()
                    .collect(Collectors.toList());
            load(owners);
            for (OccurrenceStep step : completed) {
                StepAward award = award(before.occurrence, step, transactionIds.get(),
                        value -> before.ledger.stepBalance(value.id), before.day);
                bookings.addAll(award.receipt.bookings);
            }
            obligations.resolve(owners, before.task, before.occurrence, before.day);
            return bookings;
        }

        private StepAward award(Occurrence occurrence, OccurrenceStep step, String transactionId,
                                Function<OccurrenceStep, RewardLedger.StepBalance> balances,
                                LocalDate day) {
            var combo = account(step.comboOwnerId, occurrence.taskId, ComboProgress.Kind.STEP);
            var calculated = calculator.step(combo);
            if (step.repetitionProgress == null) {
                var change = combo.change(calculated.requestedComboDelta, day);
                return new StepAward(postStep(occurrence, step, transactionId, day, RewardBooking.Kind.STEP_EARNED,
                        calculated.xp, null, change), true);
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
                return new StepAward(receipt, reward.totalXp > 0);
            }
            return new StepAward(RewardReceipt.none(), reward.totalXp > 0);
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
            var combo = account(owner, task.id, ComboProgress.Kind.TASK);
            // Explicit condition closure historically awards the default combo gain.
            RewardCalculator policy = mode == Harvest.CONDITION ? new RewardCalculator() : calculator;
            var reward = policy.harvest(task, occurrence, routine, collected, combo, day);
            var change = combo.change(reward.requestedComboDelta, day);
            if (reward.xp == 0 && change.appliedDelta == 0) return RewardReceipt.none();
            boolean partial = mode == Harvest.PARTIAL;
            // The graph's stable collection key is also its booking identity on replay.
            String id = mode == Harvest.FLOW ? transactionId : newId();
            RewardReceipt receipt = post(new RewardBooking(id, transactionId, occurrence.id, null, owner,
                    partial ? RewardBooking.Kind.PARTIAL_HARVEST : reward.kind, RewardBooking.Target.HEAD,
                    reward.xp, change.appliedDelta, day, null, partial ? collected : null), change.progress);
            resolveTask(task, occurrence, day);
            return receipt;
        }
    }

    private static String newId() { return UUID.randomUUID().toString(); }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.MomentSource;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.time.LocalDate;
import java.util.*;

/** Graph execution and the existing occurrence/reward ledger share one transaction owner. */
public final class GraphFlowRuntime implements FlowProgression {
    public enum Status { CHANGED, UNCHANGED, DURATION_REQUIRED, CAPACITY_UNAVAILABLE, NOT_FOUND }

    @Override public boolean canHarvestOccurrence(Occurrence occurrence) {
        return occurrence.kind != OccurrenceKind.FLOW_STEP;
    }
    private final CatalogRepository catalog;
    private final OccurrenceRepository today;
    private final FlowOfferRepository flows;
    private final CapacityReader capacities;
    private final FlowGraphDefinitionRepository definitions;
    private final FlowGraphRunRepository runs;
    private final TransactionRunner transactions;
    private final DatedCommands commands;
    private final MomentSource moments;
    private final IdGenerator ids;
    private final FlowGraphExecution execution;
    private final FlowOccurrences occurrences;
    private final StepCompletion completion;
    private final RewardAccounting rewards;

    public GraphFlowRuntime(CatalogRepository catalog, ExecutionStepRepository steps, OccurrenceRepository today,
                            FlowOfferRepository flows, CapacityReader capacities, FlowGraphDefinitionRepository definitions,
                            FlowGraphRunRepository runs, TransactionRunner transactions,
                            Clock clock, MomentSource moments, IdGenerator ids, RewardAccounting rewards) {
        this.catalog = catalog; this.today = today; this.flows = flows;
        this.capacities = capacities;
        this.definitions = definitions; this.runs = runs; this.transactions = transactions;
        this.commands = new DatedCommands(transactions, clock); this.moments = moments; this.ids = ids;
        execution = new FlowGraphExecution(ids);
        occurrences = new FlowOccurrences(steps, today, flows, runs, ids);
        this.rewards = rewards;
        completion = new StepCompletion(steps, rewards, new CompletionStateMachine());
    }

    public Result start(String candidateId, Long chosenDelayMillis) {
        return commands.run(day -> {
            FlowCandidate candidate = flows.findFlowCandidate(candidateId);
            if (candidate == null) return Result.missing();
            Task task = catalog.findTask(candidate.taskId);
            if (task == null || task.archived || task.conditionDone) return Result.missing();
            FlowGraphDefinition definition = definitions.find(candidate.taskId);
            if (definition == null || !definition.graph.isRoot(candidate.seedStepId)) return Result.missing();
            FlowGraphRunRecord existing = runs.findBySourceKey(candidate.sourceKey);
            if (existing != null) return new Result(Status.UNCHANGED, existing.run.id, RewardReceipt.none());
            long now = moments.nowEpochMillis();
            FlowGraphRun run = execution.snapshot(definition, candidate.seedStepId);
            var capacity = capacity(run);
            run = execution.settle(run, now, capacity);
            FlowGraphRun.Step start = run.steps.get(run.startStepId);
            if (start.state != FlowGraphRun.State.AVAILABLE)
                return new Result(Status.CAPACITY_UNAVAILABLE, null, RewardReceipt.none());
            if (requiresDuration(start, chosenDelayMillis))
                return new Result(Status.DURATION_REQUIRED, null, RewardReceipt.none());
            start.source.waitAfter.choose(chosenDelayMillis); // Reject invalid input before admission.
            var record = runs.insert(candidate, run, now);
            flows.deleteFlowCandidate(candidate.id);
            // Admission changes only this run's reservations. Other runs' usage is unchanged.
            return perform(record, occurrences.start(record, day, moments.nowEpochMillis()),
                    chosenDelayMillis, day, capacity);
        });
    }

    /** Only a runtime step ID is accepted, never a run ID or a mutable template position. */
    public Result complete(String runtimeStepId, Long chosenDelayMillis) {
        return commands.run(TransactionRunner.Owner.FLOW_STEP, runtimeStepId, day -> {
            var record = runs.findByStepId(runtimeStepId);
            if (record == null) return Result.missing();
            var run = record.run;
            var action = run.steps.get(runtimeStepId);
            if (run.cancelled || run.collected || action.state != FlowGraphRun.State.AVAILABLE)
                return new Result(Status.UNCHANGED, run.id, RewardReceipt.none());
            if (requiresDuration(action, chosenDelayMillis))
                return new Result(Status.DURATION_REQUIRED, run.id, RewardReceipt.none());
            action.source.waitAfter.choose(chosenDelayMillis);
            return perform(record, occurrences.forAction(record, action, day, moments.nowEpochMillis()),
                    chosenDelayMillis, day, capacity(run));
        });
    }

    private Result perform(FlowGraphRunRecord record, FlowOccurrences.Offer offer, Long chosenDelayMillis,
                           LocalDate day, FlowGraphExecution.Capacity capacity) {
        var result = completion.complete(offer.occurrence, offer.step, ids.nextId(), day);
        if (result.completed == null) throw new IllegalStateException("Available flow step did not complete");
        var offers = occurrences.new Reconciliation();
        var receipt = advance(record, offer.occurrence, result.completed, chosenDelayMillis, day, capacity, offers);
        activateReadyInside(day, offers);
        return new Result(Status.CHANGED, record.run.id, receipt);
    }

    @Override public void onStepCompleted(Occurrence occurrence, OccurrenceStep step,
                                          Long chosenDelayMillis, LocalDate day) {
        if (occurrence.kind != OccurrenceKind.FLOW_STEP) return;
        var record = runs.find(occurrence.flowRunId);
        if (record == null) throw new IllegalStateException("Flow occurrence lost its execution");
        advance(record, occurrence, step, chosenDelayMillis, day, capacity(record.run), occurrences.new Reconciliation());
    }

    /** Direct set results and graph commands advance the same frozen step exactly once. */
    private RewardReceipt advance(FlowGraphRunRecord record, Occurrence occurrence, OccurrenceStep step,
                                  Long chosenDelayMillis, LocalDate day, FlowGraphExecution.Capacity capacity,
                                  FlowOccurrences.Reconciliation offers) {
        var run = record.run;
        var action = run.steps.get(step.flowRunStepId);
        if (!run.id.equals(occurrence.flowRunId) || !occurrence.id.equals(step.occurrenceId)
                || action == null || action.state != FlowGraphRun.State.AVAILABLE)
            throw new IllegalStateException("Obsolete flow action cannot complete another step");
        long now = moments.nowEpochMillis();
        var change = execution.complete(run, action.id, chosenDelayMillis,
                earnedTau(run, action.source.id), now, capacity);
        if (change.durationRequired) throw new IllegalArgumentException("Choose this step's waiting time first");
        if (!change.changed) throw new IllegalStateException("Flow action did not advance atomically");
        runs.update(new FlowRunTransition(run, change.run), now);
        rememberDelay(action, change.run.steps.get(action.id).chosenDelayMillis, run.taskId);
        var receipt = finishOccurrence(change, occurrence, day);
        offers.include(record, change.run, now);
        offers.flush(day);
        return receipt;
    }

    public Result collect(String runId) {
        return commands.run(TransactionRunner.Owner.FLOW_RUN, runId, day -> {
            FlowGraphRunRecord record = runs.find(runId);
            if (record == null) return Result.missing();
            FlowGraphExecution.Change change = execution.collect(record.run);
            if (!change.changed) return new Result(Status.UNCHANGED, runId, RewardReceipt.none());
            long now = moments.nowEpochMillis();
            var occurrence = occurrences.forCollection(record, day, now);
            runs.update(new FlowRunTransition(record.run, change.run), now);
            var receipt = finishOccurrence(change, occurrence, day);
            activateReadyInside(day);
            return new Result(Status.CHANGED, runId, receipt);
        });
    }

    public boolean adjustWait(String runId, String waitId, long readyAtEpochMillis) {
        return commands.run(day -> {
            FlowGraphRunRecord record = runs.find(runId);
            if (record == null) return false;
            FlowGraphExecution.Change change = execution.adjustWait(record.run, waitId, readyAtEpochMillis,
                    moments.nowEpochMillis(), capacity(record.run));
            if (!change.changed) return false;
            runs.update(new FlowRunTransition(record.run, change.run), moments.nowEpochMillis());
            activateReadyInside(day);
            return true;
        });
    }

    public boolean activateReady() { return commands.run(this::activateReadyInside); }
    public Long nextReadyAtEpochMillis() { return transactions.inTransaction(runs::nextReadyAtEpochMillis); }

    private boolean activateReadyInside(LocalDate day) {
        return activateReadyInside(day, occurrences.new Reconciliation());
    }

    private boolean activateReadyInside(LocalDate day, FlowOccurrences.Reconciliation offers) {
        // One instant for selection and all passes. Only capacity can unblock another run
        // during settlement, so every resource waiter participates from the start.
        long now = moments.nowEpochMillis();
        List<FlowGraphRunRecord> candidates = runs.activationCandidates(now);
        if (candidates.isEmpty()) return false;
        Map<String, FlowGraphRun> current = new HashMap<>();
        for (var record : candidates) current.put(record.run.id, record.run);
        FlowCapacity capacity = FlowCapacity.load(capacities, runs, current.values());
        boolean changed = false;
        boolean released;
        do {
            released = false;
            for (FlowGraphRunRecord record : candidates) {
                FlowGraphRun before = current.get(record.run.id);
                FlowGraphRun next = execution.settle(before, now, capacity.forRun(before));
                if (next != before) {
                    var transition = new FlowRunTransition(before, next);
                    runs.update(transition, now);
                    capacity.replace(before, next);
                    current.put(next.id, next);
                    changed = true;
                    for (var lease : transition.leases)
                        released |= lease.before.state.consumesCapacity() && !lease.after.state.consumesCapacity();
                }
                offers.include(record, next, now);
            }
            changed |= offers.flush(day);
        } while (released); // A later release may unblock an earlier waiter.
        return changed;
    }

    private FlowGraphExecution.Capacity capacity(FlowGraphRun run) {
        return FlowCapacity.load(capacities, runs, Collections.singletonList(run)).forRun(run);
    }

    private long earnedTau(FlowGraphRun run, String sourceId) {
        long total = rewards.balances().vesselXpForFlowStep(run.id, ComboProgress.stepOwner(sourceId));
        if (total < 0L) throw new IllegalStateException("Flow step reward ledger is negative");
        return total;
    }

    private RewardReceipt finishOccurrence(FlowGraphExecution.Change change, Occurrence occurrence, LocalDate day) {
        var receipt = credit(change, occurrence, day);
        today.updateOccurrenceState(occurrence.complete(day));
        return receipt;
    }

    private RewardReceipt credit(FlowGraphExecution.Change change, Occurrence occurrence, LocalDate day) {
        if (change.paymentKey == null) return RewardReceipt.none();
        RewardBooking prior = rewards.balances().findRewardBooking(change.paymentKey);
        if (prior != null) return RewardReceipt.of(prior);
        if (change.paymentTau == 0L) return RewardReceipt.none();
        Task task = Objects.requireNonNull(catalog.findTask(change.run.taskId));
        return rewards.inBatch(batch -> batch.harvest(task, occurrence, true, Math.toIntExact(change.paymentTau),
                change.paymentKey, day, RewardAccounting.Harvest.FLOW));
    }

    private void rememberDelay(FlowGraphRun.Step step, Long chosen, TaskId taskId) {
        if (step.source.waitAfter.mode != FlowDelayPolicy.Mode.REMEMBER_LAST) return;
        definitions.rememberDelay(taskId, step.source.id, step.source.waitAfter.defaultDelayMillis, chosen);
    }

    private static boolean requiresDuration(FlowGraphRun.Step step, Long delay) {
        return step.source.waitAfter.mode == FlowDelayPolicy.Mode.REMEMBER_LAST && delay == null;
    }

    @Override public boolean canReopenStep(Occurrence occurrence, OccurrenceStep step) {
        return occurrence == null || occurrence.kind != OccurrenceKind.FLOW_STEP;
    }
    @Override public boolean canReopenOccurrence(Occurrence occurrence) {
        return occurrence == null || occurrence.kind != OccurrenceKind.FLOW_STEP;
    }

    public static final class Result {
        public final Status status;
        public final String runId;
        public final RewardReceipt reward;
        Result(Status status, String runId, RewardReceipt reward) {
            this.status = status; this.runId = runId; this.reward = reward;
        }
        static Result missing() { return new Result(Status.NOT_FOUND, null, RewardReceipt.none()); }
    }
}

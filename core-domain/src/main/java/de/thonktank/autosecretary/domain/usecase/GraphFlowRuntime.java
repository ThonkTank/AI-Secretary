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
    private final StepRepository steps;
    private final TodayRepository today;
    private final FlowRepository flows;
    private final FlowGraphDefinitionRepository definitions;
    private final FlowGraphRunRepository runs;
    private final TransactionRunner transactions;
    private final DatedCommands commands;
    private final MomentSource moments;
    private final IdGenerator ids;
    private final FlowGraphExecution execution;
    private final StepSnapshotFactory snapshots;
    private final StepCompletion completion;
    private final RewardAccounting rewards;

    public GraphFlowRuntime(CatalogRepository catalog, StepRepository steps, TodayRepository today,
                            FlowRepository flows, FlowGraphDefinitionRepository definitions,
                            FlowGraphRunRepository runs, TransactionRunner transactions,
                            Clock clock, MomentSource moments, IdGenerator ids, RewardAccounting rewards) {
        this.catalog = catalog; this.steps = steps; this.today = today; this.flows = flows;
        this.definitions = definitions; this.runs = runs; this.transactions = transactions;
        this.commands = new DatedCommands(transactions, clock); this.moments = moments; this.ids = ids;
        execution = new FlowGraphExecution(ids); snapshots = new StepSnapshotFactory(ids);
        this.rewards = rewards;
        completion = new StepCompletion(steps, today, rewards, new CompletionStateMachine());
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
            run = execution.settle(run, now, capacity(run));
            FlowGraphRun.Step start = run.steps.get(run.startStepId);
            if (start.state != FlowGraphRun.State.AVAILABLE)
                return new Result(Status.CAPACITY_UNAVAILABLE, null, RewardReceipt.none());
            if (requiresDuration(start, chosenDelayMillis))
                return new Result(Status.DURATION_REQUIRED, null, RewardReceipt.none());
            start.source.waitAfter.choose(chosenDelayMillis); // Reject invalid input before admission.
            runs.insert(candidate, run, now);
            flows.deleteFlowCandidate(candidate.id);
            ensurePlacement(candidate, day);
            return completeInside(start.id, chosenDelayMillis, day);
        });
    }

    /** Only a runtime step ID is accepted, never a run ID or a mutable template position. */
    public Result complete(String runtimeStepId, Long chosenDelayMillis) {
        return commands.run(TransactionRunner.Owner.FLOW_STEP, runtimeStepId,
                day -> completeInside(runtimeStepId, chosenDelayMillis, day));
    }

    private Result completeInside(String runtimeStepId, Long chosenDelayMillis, LocalDate day) {
        FlowGraphRunRecord record = runs.findByStepId(runtimeStepId);
        if (record == null) return Result.missing();
        FlowGraphRun.Step runtimeStep = record.run.steps.get(runtimeStepId);
        if (record.run.cancelled || record.run.collected || runtimeStep.state != FlowGraphRun.State.AVAILABLE)
            return new Result(Status.UNCHANGED, record.run.id, RewardReceipt.none());
        if (requiresDuration(runtimeStep, chosenDelayMillis))
            return new Result(Status.DURATION_REQUIRED, record.run.id, RewardReceipt.none());
        runtimeStep.source.waitAfter.choose(chosenDelayMillis);
        ensureOffers(record, record.run, moments.nowEpochMillis(), day);
        OccurrenceStep action = steps.openFlowOffers(Collections.singletonList(runtimeStep.id)).get(runtimeStep.id);
        if (action == null) throw new IllegalStateException("Available flow action has no occurrence");
        Occurrence occurrence = today.findOccurrence(action.occurrenceId);
        var result = completion.complete(occurrence, action, ids.nextId(), day);
        if (result.completed == null) throw new IllegalStateException("Available flow step did not complete");
        onStepCompleted(occurrence, result.completed, chosenDelayMillis, day);
        FlowGraphRun after = runs.find(record.run.id).run;
        if (after.steps.get(runtimeStepId).state == FlowGraphRun.State.AVAILABLE)
            throw new IllegalStateException("Flow action did not advance atomically");
        activateReadyInside(day);
        return new Result(Status.CHANGED, after.id, collectionReceipt(after));
    }

    @Override public void onStepCompleted(Occurrence occurrence, OccurrenceStep step,
                                          Long chosenDelayMillis, LocalDate day) {
        if (occurrence.kind != OccurrenceKind.FLOW_STEP) return;
        FlowGraphRunRecord record = runs.find(occurrence.flowRunId);
        if (record == null) throw new IllegalStateException("Flow occurrence lost its execution");
        FlowGraphRun.Step runtimeStep = resolve(record.run, step);
        if (runtimeStep == null || runtimeStep.state != FlowGraphRun.State.AVAILABLE)
            throw new IllegalStateException("Obsolete flow action cannot complete another step");
        long now = moments.nowEpochMillis();
        FlowGraphExecution.Change change = execution.complete(record.run, runtimeStep.id, chosenDelayMillis,
                earnedTau(record.run, runtimeStep.source.id), now, capacity(record.run));
        if (change.durationRequired) throw new IllegalArgumentException("Choose this step's waiting time first");
        runs.update(new FlowRunTransition(record.run, change.run), now);
        rememberDelay(runtimeStep, change.run.steps.get(runtimeStep.id).chosenDelayMillis, record.run.taskId);
        if (change.run.collected) credit(change, occurrence, day);
        today.updateOccurrence(occurrence.complete(day));
        ensureOffers(record, change.run, now, day);
    }

    public Result collect(String runId) {
        return commands.run(TransactionRunner.Owner.FLOW_RUN, runId, day -> {
            FlowGraphRunRecord record = runs.find(runId);
            if (record == null) return Result.missing();
            FlowGraphExecution.Change change = execution.collect(record.run);
            if (!change.changed) return new Result(Status.UNCHANGED, runId, RewardReceipt.none());
            long now = moments.nowEpochMillis();
            // An internal ledger occurrence is not a Today sheet. The projection exposes one
            // explicit collection action while the graph is all-done and still uncollected.
            int sequence = runs.allocateExecutionSequence(runId, now);
            Occurrence occurrence = Occurrence.flowStep(ids.nextId(), record.run.taskId, day,
                    record.slot, sortOrder(record), runId, sequence);
            today.insertOccurrence(occurrence);
            runs.update(new FlowRunTransition(record.run, change.run), now);
            credit(change, occurrence, day);
            today.updateOccurrence(occurrence.complete(day));
            activateReadyInside(day);
            return new Result(Status.CHANGED, runId, collectionReceipt(change.run));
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
        // Settling and creating offers cannot change membership or queue order. Keep the
        // latest state across passes, including capacity released by a later run.
        List<FlowGraphRunRecord> active = runs.active();
        if (active.isEmpty()) return false;
        Map<String, FlowGraphRun> current = new HashMap<>();
        for (var record : active) current.put(record.run.id, record.run);
        FlowCapacity capacity = FlowCapacity.load(flows, runs, current.values());
        boolean changed = false;
        boolean passChanged;
        do {
            passChanged = false;
            List<Offers> offers = new ArrayList<>();
            for (FlowGraphRunRecord record : active) {
                long now = moments.nowEpochMillis();
                FlowGraphRun before = current.get(record.run.id);
                FlowGraphRun next = execution.settle(before, now, capacity.forRun(before));
                if (next != before) {
                    runs.update(new FlowRunTransition(before, next), now);
                    capacity.replace(before, next);
                    current.put(next.id, next);
                    passChanged = true;
                }
                List<FlowGraphRun.Step> available = next.availableSteps();
                if (!available.isEmpty()) offers.add(new Offers(record, available, now));
            }
            if (ensureOffers(offers, day)) passChanged = true;
            changed |= passChanged;
        } while (passChanged); // Monotone settle; a later release can unblock an earlier run.
        return changed;
    }

    private FlowGraphExecution.Capacity capacity(FlowGraphRun run) {
        return FlowCapacity.load(flows, runs, Collections.singletonList(run)).forRun(run);
    }

    private static final class Offers {
        final FlowGraphRunRecord record;
        final List<FlowGraphRun.Step> available;
        final long now;

        Offers(FlowGraphRunRecord record, List<FlowGraphRun.Step> available, long now) {
            this.record = record;
            this.available = available;
            this.now = now;
        }
    }

    private void ensureOffers(FlowGraphRunRecord record, FlowGraphRun run, long now, LocalDate day) {
        ensureOffers(Collections.singletonList(new Offers(record, run.availableSteps(), now)), day);
    }

    /** Reconcile the entire pass by identity, including steps offered again after a wait adjustment. */
    private boolean ensureOffers(List<Offers> pending, LocalDate day) {
        List<String> runtimeIds = new ArrayList<>();
        for (Offers row : pending)
            for (FlowGraphRun.Step action : row.available) runtimeIds.add(action.id);
        if (runtimeIds.isEmpty()) return false;
        Set<String> open = steps.openFlowOfferIds(runtimeIds);
        boolean created = false;
        for (Offers row : pending) {
            FlowGraphRunRecord record = row.record;
            Integer order = null;
            for (FlowGraphRun.Step action : row.available) {
                if (open.contains(action.id)) continue;
                if (order == null) order = sortOrder(record);
                int sequence = runs.allocateExecutionSequence(record.run.id, row.now);
                Occurrence occurrence = Occurrence.flowStep(ids.nextId(), record.run.taskId, day, record.slot,
                        order, record.run.id, sequence);
                today.insertOccurrence(occurrence);
                steps.insertOccurrenceSteps(Collections.singletonList(snapshots.fromFlow(action, occurrence.id, 0)));
                created = true;
            }
        }
        return created;
    }

    private static FlowGraphRun.Step resolve(FlowGraphRun run, OccurrenceStep step) {
        return step.flowRunStepId == null ? null : run.steps.get(step.flowRunStepId);
    }

    private long earnedTau(FlowGraphRun run, String sourceId) {
        long total = today.vesselXpForFlowStep(run.id, ComboProgress.stepOwner(sourceId));
        if (total < 0L) throw new IllegalStateException("Flow step reward ledger is negative");
        return total;
    }

    private RewardReceipt collectionReceipt(FlowGraphRun run) {
        if (!run.collected) return RewardReceipt.none();
        RewardBooking booking = today.findRewardBooking(run.collectionKey());
        return booking == null ? RewardReceipt.none()
                : RewardReceipt.of(booking);
    }

    private void credit(FlowGraphExecution.Change change, Occurrence occurrence, LocalDate day) {
        if (change.paymentKey == null || change.paymentTau == 0L) return;
        if (today.findRewardBooking(change.paymentKey) != null) return;
        Task task = Objects.requireNonNull(catalog.findTask(change.run.taskId));
        rewards.harvest(task, occurrence, true, Math.toIntExact(change.paymentTau),
                change.paymentKey, day, RewardAccounting.Harvest.FLOW);
    }

    private void rememberDelay(FlowGraphRun.Step step, Long chosen, TaskId taskId) {
        if (step.source.waitAfter.mode != FlowDelayPolicy.Mode.REMEMBER_LAST) return;
        definitions.rememberDelay(taskId, step.source.id, step.source.waitAfter.defaultDelayMillis, chosen);
    }

    private int sortOrder(FlowGraphRunRecord record) {
        FlowTaskSheetPlacement placement = flows.findFlowTaskSheetPlacement(record.run.taskId, record.slot);
        return placement == null ? (int) Math.min(Integer.MAX_VALUE, record.queueOrder / 1_000_000_000L) : placement.sortOrder;
    }

    private void ensurePlacement(FlowCandidate candidate, LocalDate day) {
        flows.insertPlacementIfAbsent(new FlowTaskSheetPlacement(
                FlowTaskSheetPlacement.stableId(candidate.taskId, candidate.slot), candidate.taskId, candidate.slot,
                day, (int) Math.min(Integer.MAX_VALUE, candidate.queueOrder / 1_000_000_000L)));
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

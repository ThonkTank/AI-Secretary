package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import java.time.LocalDate;
import java.util.*;

/** A read-only, transactionally consistent projection of the single graph execution model. */
public final class LoadGraphFlowSheets {
    private final ExecutionStepReader steps;
    private final RewardReader rewards;
    private final FlowOfferRepository flows;
    private final CapacityReader capacities;
    private final FlowRunReader runs;

    public LoadGraphFlowSheets(ExecutionStepReader steps, RewardReader rewards, FlowOfferRepository flows, CapacityReader capacities,
                               FlowRunReader runs) {
        this.steps = steps;
        this.rewards = rewards;
        this.capacities = capacities;
        this.flows = flows;
        this.runs = runs;
    }

    /** Resolve offers once, so the dashboard can batch their accounts with ordinary steps. */
    Prepared prepare(LocalDate date, Map<TaskId, Task> tasks) {
        if (tasks.values().stream().noneMatch(task -> task.kind == TaskKind.FLOW))
            return new Prepared(new SheetPlan(date, tasks), Collections.emptyList(), Collections.emptyMap());
        Set<TaskId> sheetTasks = new HashSet<>();
        List<FlowRunSummary> visible = new ArrayList<>();
        List<String> available = new ArrayList<>();
        for (var run : runs.visibleRuns()) {
            Task task = tasks.get(run.taskId);
            if (task == null) continue;
            sheetTasks.add(run.taskId);
            visible.add(run);
            for (var step : run.available) available.add(step.id);
        }
        var plan = plan(date, tasks, sheetTasks);
        return new Prepared(plan, visible, available.isEmpty() ? Collections.emptyMap() : steps.openFlowOffers(available));
    }

    final class Prepared {
        private final SheetPlan plan;
        private final List<FlowRunSummary> running;
        private final Map<String, OccurrenceStep> offers;

        private Prepared(SheetPlan plan, List<FlowRunSummary> running, Map<String, OccurrenceStep> offers) {
            this.plan = plan;
            this.running = running;
            this.offers = offers;
        }

        void addComboOwners(Set<String> comboOwners) {
            for (var run : running) {
                comboOwners.add(ComboProgress.taskOwner(run.taskId));
                // The chain preview includes future steps of the frozen run.
                for (var step : run.steps)
                    comboOwners.add(ComboProgress.stepOwner(step.sourceTemplateId));
            }
            for (Admitted row : plan.candidates) {
                comboOwners.add(ComboProgress.taskOwner(row.task.id));
                comboOwners.add(ComboProgress.stepOwner(row.start.template.id));
            }
            for (OccurrenceStep offer : offers.values()) {
                comboOwners.add(offer.comboOwnerId);
                if (offer.sourceTemplateId != null)
                    comboOwners.add(ComboProgress.stepOwner(offer.sourceTemplateId));
            }
        }

        Result display(Map<String, ComboProgress> combos) {
            return assemble(plan, running, offers, rewards(running, offers, combos));
        }
    }

    FlowAgenda actions(LocalDate date, TodayQueueReader reader) {
        FlowAgenda agenda = new FlowAgenda();
        var tasks = reader.actionableFlows(date);
        if (tasks.isEmpty()) return agenda;
        var rows = reader.flowRows();
        List<String> available = new ArrayList<>();
        Set<TaskId> sheetTasks = new HashSet<>();
        for (var row : rows) {
            if (!tasks.containsKey(row.taskId)) continue;
            if (row.readyAt != null) {
                agenda.includeWait(row.readyAt);
                continue;
            }
            sheetTasks.add(row.taskId);
            if (!row.collection()) available.add(row.stepId);
        }
        Set<String> offers = available.isEmpty() ? Collections.emptySet() : steps.openFlowOfferIds(available);
        var plan = plan(date, tasks, sheetTasks);
        for (var row : rows) {
            Task task = tasks.get(row.taskId);
            if (task == null || row.readyAt != null) continue;
            if (!row.collection() && !offers.contains(row.stepId)) continue;
            agenda.sheet(task, plan.placement(task, row.slot)).add(row);
        }
        for (var row : plan.candidates)
            agenda.sheet(row.task, row.placement).add(row.candidate, row.start.template);
        return agenda;
    }

    /** Both projections admit the same starts and resolve the same stable sheet identity. */
    private SheetPlan plan(LocalDate date, Map<TaskId, Task> tasks, Set<TaskId> sheetTasks) {
        SheetPlan plan = new SheetPlan(date, tasks);
        List<FlowCandidate> candidates = new ArrayList<>();
        Set<String> seeds = new LinkedHashSet<>();
        for (FlowCandidate candidate : flows.flowCandidates()) {
            Task task = tasks.get(candidate.taskId);
            if (task == null || task.kind != TaskKind.FLOW || task.archived || task.conditionDone
                    || candidate.scheduledOn.isAfter(date)) continue;
            candidates.add(candidate);
            seeds.add(candidate.seedStepId);
            sheetTasks.add(task.id);
        }
        if (sheetTasks.isEmpty()) return plan;
        for (var placement : flows.flowTaskSheetPlacementsFor(sheetTasks))
            plan.placements.put(key(placement.taskId, placement.slot), placement);

        var starts = flows.startsFor(seeds);
        if (starts.isEmpty()) return plan;
        Set<String> resourceIds = new HashSet<>();
        for (var start : starts.values()) resourceIds.addAll(start.demand.units().keySet());
        var capacity = FlowCapacity.preview(capacities.capacityResourcesFor(resourceIds), runs);
        // Offers do not reserve capacity. Every slot sees the same occupancy.
        for (FlowCandidate candidate : candidates) {
            FlowStart start = starts.get(candidate.seedStepId);
            if (start == null || !start.template.taskId.equals(candidate.taskId)
                    || !capacity.fits(start.demand, Collections.emptyMap())) continue;
            Task task = tasks.get(candidate.taskId);
            plan.candidates.add(new Admitted(task, plan.placement(task, candidate.slot), candidate, start));
        }
        return plan;
    }

    private Estimates rewards(List<FlowRunSummary> running, Map<String, OccurrenceStep> offers, Map<String, ComboProgress> combos) {
        Map<String, String> owners = new LinkedHashMap<>();
        List<String> finalSteps = new ArrayList<>();
        for (var run : running) {
            if (run.available.size() != 1) continue;
            FlowRunSummary.Step action = run.available.get(0);
            OccurrenceStep offer = offers.get(action.id);
            if (offer != null && collectsImmediately(run, action)) {
                owners.put(run.id, ComboProgress.stepOwner(action.sourceTemplateId));
                finalSteps.add(offer.id);
            }
        }
        Map<String, RewardLedger.StepPreview> previews = finalSteps.isEmpty()
                ? Collections.emptyMap() : rewards.stepPreviews(finalSteps);
        Map<String, Long> balances = owners.isEmpty() ? Collections.emptyMap() : rewards.vesselXpForFlowSteps(owners);
        return new Estimates(combos, balances, previews);
    }

    private static final class Estimates {
        final Map<String, ComboProgress> combos;
        final Map<String, Long> balances;
        final Map<String, RewardLedger.StepPreview> previews;

        Estimates(Map<String, ComboProgress> combos, Map<String, Long> balances,
                  Map<String, RewardLedger.StepPreview> previews) {
            this.combos = combos;
            this.balances = balances;
            this.previews = previews;
        }

        Long action(FlowRunSummary run, FlowRunSummary.Step step, OccurrenceStep offer) {
            Long balance = balances.get(run.id);
            return balance == null ? null : finalTau(run, step, offer, balance, combos.get(offer.comboOwnerId),
                    previews.getOrDefault(offer.id, RewardLedger.StepPreview.EMPTY));
        }

        Long start(Admitted row) {
            if (!row.start.terminal || !noWait(row.start.waitAfter)) return null;
            StepAmount amount = row.start.template.prescription.amount;
            ComboProgress combo = combos.get(ComboProgress.stepOwner(row.start.template.id));
            return (long) RewardPolicy.recordedXp(amount,
                    RepetitionProgress.forAmount(amount, Collections.emptyList(), false), RewardPolicy.stepXp(combo));
        }
    }

    private static Result assemble(SheetPlan plan, List<FlowRunSummary> running,
                                   Map<String, OccurrenceStep> offers, Estimates estimates) {
        Map<String, Builder> sheets = new LinkedHashMap<>();
        for (var run : running) {
            Task task = plan.tasks.get(run.taskId);
            var placement = plan.placement(task, run.slot);
            Builder sheet = sheets.computeIfAbsent(placement.id, id -> new Builder(task, placement));
            sheet.running.add(run);
            for (var step : run.available) {
                OccurrenceStep offer = offers.get(step.id);
                if (offer != null) sheet.entries.add(FlowTaskSheet.Entry.action(
                        run, step, offer, estimates.action(run, step, offer)));
            }
            if (run.collectionAvailable) sheet.entries.add(FlowTaskSheet.Entry.collection(run));
        }
        for (Admitted row : plan.candidates) {
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            Long tau = estimates.start(row);
            sheet.entries.add(FlowTaskSheet.Entry.candidate(row.candidate, row.start.template, row.start.waitAfter, tau));
        }
        List<FlowTaskSheet> visible = new ArrayList<>();
        for (Builder sheet : sheets.values()) if (!sheet.entries.isEmpty()) {
            sheet.entries.sort(Comparator.comparingInt((FlowTaskSheet.Entry entry) ->
                    entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE ? 1 : 0).thenComparingLong(entry -> entry.queueOrder));
            visible.add(new FlowTaskSheet(sheet.placement, sheet.task, sheet.entries, sheet.running));
        }
        return new Result(running, visible);
    }

    private static boolean collectsImmediately(FlowRunSummary run, FlowRunSummary.Step action) {
        return noWait(action.waitAfter) && run.steps.stream()
                .allMatch(step -> step == action || step.state == FlowGraphRun.State.DONE);
    }

    private static boolean noWait(FlowDelayPolicy delay) {
        return delay.mode == FlowDelayPolicy.Mode.FIXED && delay.proposedDelayMillis() == 0;
    }

    private static Long finalTau(FlowRunSummary run, FlowRunSummary.Step action, OccurrenceStep offer,
                                 long balance, ComboProgress combo, RewardLedger.StepPreview preview) {
        int delta = RewardPolicy.stepXp(combo);
        if (offer.repetitionProgress != null)
            delta = RewardPolicy.recordedStep(offer, preview.balance, delta).deltaXp;
        else if (preview.hasActiveOriginal) return null;
        // Only the new booking changes the run-wide owner balance. The snapshot may include part of it.
        long total = Math.addExact(balance, delta);
        return total < 0 ? null : run.uncollectedAfter(action, total);
    }

    private static final class SheetPlan {
        final LocalDate date;
        final Map<TaskId, Task> tasks;
        final Map<String, FlowTaskSheetPlacement> placements = new HashMap<>();
        final List<Admitted> candidates = new ArrayList<>();


        SheetPlan(LocalDate date, Map<TaskId, Task> tasks) {
            this.date = date;
            this.tasks = tasks;
        }

        FlowTaskSheetPlacement placement(Task task, TaskSlot slot) {
            return placements.computeIfAbsent(key(task.id, slot), ignored ->
                    new FlowTaskSheetPlacement(FlowTaskSheetPlacement.stableId(task.id, slot), task.id, slot, date, 0));
        }
    }

    private static final class Admitted {
        final Task task;
        final FlowTaskSheetPlacement placement;
        final FlowCandidate candidate;
        final FlowStart start;

        Admitted(Task task, FlowTaskSheetPlacement placement, FlowCandidate candidate, FlowStart start) {
            this.task = task;
            this.placement = placement;
            this.candidate = candidate;
            this.start = start;
        }
    }

    private static String key(TaskId taskId, TaskSlot slot) { return taskId.value + "|" + slot.name(); }
    private static final class Builder {
        final Task task; final FlowTaskSheetPlacement placement;
        final List<FlowTaskSheet.Entry> entries = new ArrayList<>();
        final List<FlowRunSummary> running = new ArrayList<>();
        Builder(Task task, FlowTaskSheetPlacement placement) { this.task = task; this.placement = placement; }
    }
    public static final class Result {
        public final List<FlowRunSummary> runs;
        public final List<FlowTaskSheet> sheets;
        Result(List<FlowRunSummary> runs, List<FlowTaskSheet> sheets) {
            this.runs = Collections.unmodifiableList(new ArrayList<>(runs));
            this.sheets = Collections.unmodifiableList(new ArrayList<>(sheets));
        }
    }
}

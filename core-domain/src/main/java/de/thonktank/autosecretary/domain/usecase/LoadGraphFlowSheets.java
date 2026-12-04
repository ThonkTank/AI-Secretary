package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

/** A read-only, transactionally consistent projection of the single graph execution model. */
public final class LoadGraphFlowSheets {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final FlowRepository flows;
    private final FlowGraphDefinitionRepository definitions;
    private final FlowGraphRunRepository runs;
    private final TransactionRunner transactions;

    public LoadGraphFlowSheets(CatalogRepository catalog, StepRepository steps, TodayRepository today,
                              FlowRepository flows, FlowGraphDefinitionRepository definitions,
                              FlowGraphRunRepository runs, TransactionRunner transactions) {
        this.catalog = catalog; this.steps = steps; this.today = today; this.flows = flows;
        this.definitions = definitions; this.runs = runs; this.transactions = transactions;
    }

    public Result execute(LocalDate date) {
        return transactions.inTransaction(() -> {
            Map<TaskId, Task> tasks = new HashMap<>();
            for (Task task : catalog.allTasks()) tasks.put(task.id, task);
            return display(work(date, tasks));
        });
    }

    /** Reuses the inventory already loaded by the surrounding dashboard transaction. */
    public Result execute(LocalDate date, Map<TaskId, Task> tasks) {
        return transactions.inTransaction(() -> display(work(date, tasks)));
    }

    /** The caller owns the transaction. Only execution identities are needed for movement and deferral. */
    public List<MovementSheet> movementSheets(LocalDate date, Map<TaskId, Task> activeFlows) {
        Work work = work(date, activeFlows);
        Set<String> offers = work.availableIds.isEmpty() ? Collections.emptySet() : steps.openFlowOfferIds(work.availableIds);
        Map<String, MovementSheet> sheets = new LinkedHashMap<>();
        for (Running row : work.running) {
            List<String> targets = new ArrayList<>();
            row.visitActions(offers, step -> targets.add(step.id), () -> targets.add(row.record.run.id));
            if (!targets.isEmpty()) movementSheet(sheets, row.placement).targetIds.addAll(targets);
        }
        for (Admitted row : work.candidates)
            movementSheet(sheets, row.placement).targetIds.add(row.candidate.id);
        return new ArrayList<>(sheets.values());
    }

    private static MovementSheet movementSheet(Map<String, MovementSheet> sheets, FlowTaskSheetPlacement placement) {
        return sheets.computeIfAbsent(placement.id, id -> new MovementSheet(placement));
    }

    public static final class MovementSheet {
        public final FlowTaskSheetPlacement placement;
        public final List<String> targetIds = new ArrayList<>();

        MovementSheet(FlowTaskSheetPlacement placement) {
            this.placement = placement;
        }
    }

    private Work work(LocalDate date, Map<TaskId, Task> tasks) {
        Work work = new Work();
        if (tasks.values().stream().noneMatch(task -> task.kind == TaskKind.FLOW)) return work;
        Map<String, Integer> totals = new HashMap<>();
        for (CapacityResource resource : flows.capacityResources()) {
            work.resources.put(resource.id, resource); totals.put(resource.id, resource.capacity);
        }
        Map<String, FlowTaskSheetPlacement> placements = new HashMap<>();
        for (FlowTaskSheetPlacement placement : flows.flowTaskSheetPlacements())
            placements.put(key(placement.taskId, placement.slot), placement);
        List<FlowGraphRunRecord> active = runs.active();
        for (FlowGraphRunRecord record : active) {
            FlowGraphRun run = record.run;
            Task task = tasks.get(run.taskId);
            if (task == null || task.archived || task.conditionDone) continue;
            // Candidates, including ones blocked on capacity, are never background runs.
            if (run.steps.values().stream().noneMatch(step -> step.actionAtEpochMillis != null)) continue;
            List<FlowGraphRun.Step> available = run.availableSteps();
            for (var step : available) work.availableIds.add(step.id);
            work.running.add(new Running(task, placement(placements, task, record.slot, date), record, available));
        }
        Map<TaskId, FlowGraphDefinition> definitionsByTask = new HashMap<>();
        Map<TaskId, Map<String, TaskStepTemplate>> templates = new HashMap<>();
        Map<String, Long> used = new HashMap<>();
        for (FlowGraphRunRecord record : active) for (FlowGraphRun.Lease lease : record.run.leases)
            if (lease.state.consumesCapacity()) used.merge(lease.resourceId, (long) lease.units, Math::addExact);
        FlowGraphExecution.Capacity capacity = new FlowGraphExecution.Capacity(totals, used);
        for (FlowCandidate candidate : flows.flowCandidates()) {
            Task task = tasks.get(candidate.taskId);
            if (task == null || task.archived || task.conditionDone || candidate.scheduledOn.isAfter(date)) continue;
            if (!definitionsByTask.containsKey(task.id)) definitionsByTask.put(task.id, definitions.find(task.id));
            FlowGraphDefinition definition = definitionsByTask.get(task.id);
            if (definition == null || !definition.graph.roots().contains(candidate.seedStepId)) continue;
            // The exact admission reducer is also used for availability; this creates no stored claim.
            int[] next = {0};
            FlowGraphExecution execution = new FlowGraphExecution(() -> "preview:" + candidate.id + ":" + next[0]++);
            FlowGraphRun preview = execution.snapshot(definition, candidate.seedStepId);
            preview = execution.settle(preview, 0, capacity);
            if (preview.steps.get(preview.startStepId).state != FlowGraphRun.State.AVAILABLE) continue;
            Map<String, TaskStepTemplate> taskSteps = templates.computeIfAbsent(task.id, ignored -> {
                Map<String, TaskStepTemplate> result = new HashMap<>();
                for (TaskStepTemplate template : steps.templates(task.id)) result.put(template.id, template);
                return result;
            });
            TaskStepTemplate template = taskSteps.get(candidate.seedStepId);
            if (template != null)
                work.candidates.add(new Admitted(task, placement(placements, task, candidate.slot, date),
                        candidate, template, definition.nodes.get(candidate.seedStepId).waitAfter,
                        tauPreview(preview, preview.steps.get(preview.startStepId))));
        }
        return work;
    }

    private Result display(Work work) {
        Map<String, OccurrenceStep> offers = work.availableIds.isEmpty() ? Collections.emptyMap() : steps.openFlowOffers(work.availableIds);
        Map<String, Builder> sheets = new LinkedHashMap<>();
        List<FlowRunSummary> summaries = new ArrayList<>();
        for (Running row : work.running) {
            var run = row.record.run;
            List<FlowRunSummary.Resource> claims = new ArrayList<>();
            for (FlowGraphRun.Lease lease : run.leases) {
                CapacityResource resource = work.resources.get(lease.resourceId);
                claims.add(new FlowRunSummary.Resource(lease, resource == null ? "Entfernte Kapazität" : resource.name));
            }
            FlowRunSummary summary = new FlowRunSummary(row.record, row.task.title, claims);
            summaries.add(summary);
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            sheet.running.add(summary);
            row.visitActions(offers.keySet(),
                    step -> sheet.entries.add(FlowTaskSheet.Entry.action(summary, step, offers.get(step.id), finalTau(tauPreview(run, step)))),
                    () -> sheet.entries.add(FlowTaskSheet.Entry.collection(summary)));
        }
        for (Admitted row : work.candidates) {
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            sheet.entries.add(FlowTaskSheet.Entry.candidate(row.candidate, row.template, row.waitAfter,
                    finalTau(row.tau)));
        }
        List<FlowTaskSheet> visible = new ArrayList<>();
        for (Builder sheet : sheets.values()) if (!sheet.entries.isEmpty()) {
            sheet.entries.sort(Comparator.comparingInt((FlowTaskSheet.Entry entry) ->
                    entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE ? 1 : 0).thenComparingLong(entry -> entry.queueOrder));
            visible.add(new FlowTaskSheet(sheet.placement, sheet.task, sheet.entries, sheet.running));
        }
        return new Result(summaries, visible);
    }

    private static final class TauPreview {
        final String comboOwner;
        final long uncollected;
        final long earned;

        TauPreview(String comboOwner, long uncollected, long earned) {
            this.comboOwner = comboOwner;
            this.uncollected = uncollected;
            this.earned = earned;
        }
    }

    private static TauPreview tauPreview(FlowGraphRun run, FlowGraphRun.Step action) {
        if (action.source.waitAfter.mode != FlowDelayPolicy.Mode.FIXED
                || action.source.waitAfter.proposedDelayMillis() != 0
                || run.steps.values().stream().anyMatch(step -> step != action && step.state != FlowGraphRun.State.DONE)) return null;
        return new TauPreview(ComboProgress.stepOwner(action.source.id), run.uncollectedTau(), action.earnedTau);
    }

    private Long finalTau(TauPreview preview) {
        if (preview == null) return null;
        ComboProgress combo = today.combo(preview.comboOwner);
        return Math.max(0L, Math.addExact(preview.uncollected, RewardPolicy.step(combo).resultXp) - preview.earned);
    }

    private static FlowTaskSheetPlacement placement(Map<String, FlowTaskSheetPlacement> placements,
                                                    Task task, TaskSlot slot, LocalDate date) {
        return placements.computeIfAbsent(key(task.id, slot), ignored ->
                new FlowTaskSheetPlacement(FlowTaskSheetPlacement.stableId(task.id, slot), task.id, slot, date, 0));
    }

    private static final class Work {
        final Map<String, CapacityResource> resources = new HashMap<>();
        final List<String> availableIds = new ArrayList<>();
        final List<Running> running = new ArrayList<>();
        final List<Admitted> candidates = new ArrayList<>();
    }

    private static final class Running {
        final Task task;
        final FlowTaskSheetPlacement placement;
        final FlowGraphRunRecord record;
        final List<FlowGraphRun.Step> available;

        Running(Task task, FlowTaskSheetPlacement placement, FlowGraphRunRecord record, List<FlowGraphRun.Step> available) {
            this.task = task;
            this.placement = placement;
            this.record = record;
            this.available = available;
        }

        void visitActions(Set<String> openOffers, Consumer<FlowGraphRun.Step> action, Runnable collection) {
            for (FlowGraphRun.Step step : available) if (openOffers.contains(step.id)) action.accept(step);
            if (record.run.collectionAvailable()) collection.run();
        }
    }

    private static final class Admitted {
        final Task task;
        final FlowTaskSheetPlacement placement;
        final FlowCandidate candidate;
        final TaskStepTemplate template;
        final FlowDelayPolicy waitAfter;
        final TauPreview tau;

        Admitted(Task task, FlowTaskSheetPlacement placement, FlowCandidate candidate, TaskStepTemplate template,
                 FlowDelayPolicy waitAfter, TauPreview tau) {
            this.task = task;
            this.placement = placement;
            this.candidate = candidate;
            this.template = template;
            this.waitAfter = waitAfter;
            this.tau = tau;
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

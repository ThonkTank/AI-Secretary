package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;

/** A read-only, transactionally consistent projection of the single graph execution model. */
public final class LoadGraphFlowSheets {
    private final StepRepository steps;
    private final DashboardReader today;
    private final FlowRepository flows;
    private final FlowGraphDefinitionRepository definitions;
    private final FlowGraphRunRepository runs;

    public LoadGraphFlowSheets(StepRepository steps, DashboardReader today, FlowRepository flows,
                               FlowGraphDefinitionRepository definitions, FlowGraphRunRepository runs) {
        this.steps = steps;
        this.today = today;
        this.flows = flows;
        this.definitions = definitions;
        this.runs = runs;
    }

    /** Resolve offers once, so the dashboard can batch their accounts with ordinary steps. */
    Prepared prepare(LocalDate date, Map<TaskId, Task> tasks) {
        if (tasks.values().stream().noneMatch(task -> task.kind == TaskKind.FLOW))
            return new Prepared(new SheetPlan(date), Collections.emptyList(), Collections.emptyMap());
        var active = runs.active();
        Set<TaskId> sheetTasks = new HashSet<>();
        Set<String> resourceIds = new HashSet<>();
        List<Running> visible = new ArrayList<>();
        List<String> available = new ArrayList<>();
        for (var record : active) {
            var run = record.run;
            Task task = tasks.get(run.taskId);
            if (!FlowRunSummary.isVisible(run, task)) continue;
            sheetTasks.add(run.taskId);
            for (var lease : run.leases) resourceIds.add(lease.resourceId);
            var row = new Running(task, record);
            visible.add(row);
            for (var step : row.available) available.add(step.id);
        }
        var plan = plan(date, tasks, sheetTasks, resourceIds, resources -> FlowCapacity.preview(resources, active));
        return new Prepared(plan, visible, available.isEmpty() ? Collections.emptyMap() : steps.openFlowOffers(available));
    }

    final class Prepared {
        private final SheetPlan plan;
        private final List<Running> running;
        private final Map<String, OccurrenceStep> offers;

        private Prepared(SheetPlan plan, List<Running> running, Map<String, OccurrenceStep> offers) {
            this.plan = plan;
            this.running = running;
            this.offers = offers;
        }

        void addComboOwners(Set<String> comboOwners) {
            for (Running row : running) {
                // The chain preview includes future steps of the frozen run.
                for (var step : row.record.run.steps.values())
                    comboOwners.add(ComboProgress.stepOwner(step.source.id));
            }
            for (Admitted row : plan.candidates)
                comboOwners.add(ComboProgress.stepOwner(row.start.id));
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
        var plan = plan(date, tasks, sheetTasks, new HashSet<>(),
                resources -> FlowCapacity.preview(resources, runs));
        for (var row : rows) {
            Task task = tasks.get(row.taskId);
            if (task == null || row.readyAt != null) continue;
            if (!row.collection() && !offers.contains(row.stepId)) continue;
            agenda.sheet(task, plan.placement(task, row.slot)).add(row);
        }
        for (var start : plan.candidates)
            agenda.sheet(start.task, start.placement).add(start.candidate, start.template);
        return agenda;
    }

    /** Both projections admit the same starts and resolve the same stable sheet identity. */
    private SheetPlan plan(LocalDate date, Map<TaskId, Task> tasks, Set<TaskId> sheetTasks, Set<String> resourceIds,
                           Function<Collection<CapacityResource>, FlowGraphExecution.Capacity> occupancy) {
        SheetPlan plan = new SheetPlan(date);
        List<FlowCandidate> candidates = new ArrayList<>();
        Set<TaskId> requested = new LinkedHashSet<>();
        for (FlowCandidate candidate : flows.flowCandidates()) {
            Task task = tasks.get(candidate.taskId);
            if (task == null || task.kind != TaskKind.FLOW || task.archived || task.conditionDone
                    || candidate.scheduledOn.isAfter(date)) continue;
            candidates.add(candidate);
            requested.add(task.id);
        }
        sheetTasks.addAll(requested);
        if (sheetTasks.isEmpty()) return plan;
        for (var placement : flows.flowTaskSheetPlacementsFor(sheetTasks))
            plan.placements.put(key(placement.taskId, placement.slot), placement);

        Map<String, TaskStepTemplate> byId = new HashMap<>();
        Map<TaskId, FlowGraphDefinition> definitionsByTask = candidateDefinitions(requested, byId);
        var starts = startDemands(candidates, definitionsByTask);
        for (var demand : starts.values()) resourceIds.addAll(demand.units().keySet());
        for (var resource : flows.capacityResourcesFor(new ArrayList<>(resourceIds)))
            plan.resources.put(resource.id, resource);
        if (starts.isEmpty()) return plan;
        var capacity = occupancy.apply(plan.resources.values());
        // Offers do not reserve capacity. Every slot sees the same occupancy.
        starts.values().removeIf(demand -> !capacity.fits(demand, Collections.emptyMap()));
        for (FlowCandidate candidate : candidates) {
            FlowGraphDefinition definition = definitionsByTask.get(candidate.taskId);
            if (definition == null) continue;
            var start = definition.nodes.get(candidate.seedStepId);
            if (!starts.containsKey(start)) continue;
            Task task = tasks.get(candidate.taskId);
            TaskStepTemplate template = byId.get(candidate.seedStepId);
            boolean collects = definition.graph.successors(start.id).isEmpty() && noWait(start);
            if (template != null)
                plan.candidates.add(new Admitted(task, plan.placement(task, candidate.slot),
                        candidate, template, start, collects));
        }
        return plan;
    }

    private Map<TaskId, FlowGraphDefinition> candidateDefinitions(Set<TaskId> requested,
                                                                  Map<String, TaskStepTemplate> byId) {
        if (requested.isEmpty()) return Collections.emptyMap();
        List<TaskStepTemplate> templates = steps.templatesFor(new ArrayList<>(requested));
        for (TaskStepTemplate template : templates) byId.put(template.id, template);
        Map<TaskId, List<TaskStepTemplate>> byTask = TaskStepTemplate.byTask(templates);
        for (TaskId id : requested) byTask.putIfAbsent(id, Collections.emptyList());
        return definitions.loadDefinitions(byTask);
    }

    /** Only the chosen root is ready in a fresh run. Descendants require its action first. */
    private static Map<FlowGraphDefinition.Node, FlowStepDemand> startDemands(
            List<FlowCandidate> candidates, Map<TaskId, FlowGraphDefinition> definitions) {
        Map<FlowGraphDefinition.Node, FlowStepDemand> starts = new HashMap<>();
        for (var candidate : candidates) {
            var definition = definitions.get(candidate.taskId);
            if (definition != null && definition.graph.isRoot(candidate.seedStepId))
                starts.computeIfAbsent(definition.nodes.get(candidate.seedStepId), ignored -> new FlowStepDemand());
        }
        for (var definition : definitions.values()) {
            for (var lease : definition.leases) {
                var demand = starts.get(definition.nodes.get(lease.acquireStepId));
                if (demand != null) demand.add(lease.resourceId, lease.units);
            }
        }
        return starts;
    }

    private Estimates rewards(List<Running> running, Map<String, OccurrenceStep> offers, Map<String, ComboProgress> combos) {
        Map<String, String> owners = new LinkedHashMap<>();
        List<String> finalSteps = new ArrayList<>();
        for (Running row : running) {
            if (row.available.size() != 1) continue;
            FlowGraphRun.Step action = row.available.get(0);
            OccurrenceStep offer = offers.get(action.id);
            if (offer != null && collectsImmediately(row.record.run, action)) {
                owners.put(row.record.run.id, ComboProgress.stepOwner(action.source.id));
                finalSteps.add(offer.id);
            }
        }
        Map<String, RewardLedger.StepPreview> previews = finalSteps.isEmpty()
                ? Collections.emptyMap() : today.stepPreviews(finalSteps);
        Map<String, Long> balances = owners.isEmpty() ? Collections.emptyMap() : today.vesselXpForFlowSteps(owners);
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

        Long action(FlowGraphRun run, FlowGraphRun.Step step, OccurrenceStep offer) {
            Long balance = balances.get(run.id);
            return balance == null ? null : finalTau(run, step, offer, balance, combos.get(offer.comboOwnerId),
                    previews.getOrDefault(offer.id, RewardLedger.StepPreview.EMPTY));
        }

        Long start(Admitted row) {
            if (!row.collectsOnStart) return null;
            StepAmount amount = row.start.prescription.amount;
            ComboProgress combo = combos.get(ComboProgress.stepOwner(row.start.id));
            return (long) RewardPolicy.recordedXp(amount,
                    RepetitionProgress.forAmount(amount, Collections.emptyList(), false), RewardPolicy.stepXp(combo));
        }
    }

    private static Result assemble(SheetPlan plan, List<Running> running,
                                   Map<String, OccurrenceStep> offers, Estimates estimates) {
        Map<String, Builder> sheets = new LinkedHashMap<>();
        List<FlowRunSummary> summaries = new ArrayList<>();
        for (Running row : running) {
            var run = row.record.run;
            FlowRunSummary summary = FlowRunSummary.from(row.record, row.task, plan.resources);
            summaries.add(summary);
            var placement = plan.placement(row.task, row.record.slot);
            Builder sheet = sheets.computeIfAbsent(placement.id, id -> new Builder(row.task, placement));
            sheet.running.add(summary);
            for (var step : row.available) {
                OccurrenceStep offer = offers.get(step.id);
                if (offer != null) sheet.entries.add(FlowTaskSheet.Entry.action(
                        summary, step, offer, estimates.action(run, step, offer)));
            }
            if (summary.collectionAvailable) sheet.entries.add(FlowTaskSheet.Entry.collection(summary));
        }
        for (Admitted row : plan.candidates) {
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            Long tau = estimates.start(row);
            sheet.entries.add(FlowTaskSheet.Entry.candidate(row.candidate, row.template, row.start.waitAfter, tau));
        }
        List<FlowTaskSheet> visible = new ArrayList<>();
        for (Builder sheet : sheets.values()) if (!sheet.entries.isEmpty()) {
            sheet.entries.sort(Comparator.comparingInt((FlowTaskSheet.Entry entry) ->
                    entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE ? 1 : 0).thenComparingLong(entry -> entry.queueOrder));
            visible.add(new FlowTaskSheet(sheet.placement, sheet.task, sheet.entries, sheet.running));
        }
        return new Result(summaries, visible);
    }

    private static boolean collectsImmediately(FlowGraphRun run, FlowGraphRun.Step action) {
        return noWait(action.source) && run.steps.values().stream()
                .allMatch(step -> step == action || step.state == FlowGraphRun.State.DONE);
    }

    private static boolean noWait(FlowGraphDefinition.Node node) {
        return node.waitAfter.mode == FlowDelayPolicy.Mode.FIXED && node.waitAfter.proposedDelayMillis() == 0;
    }

    private static Long finalTau(FlowGraphRun run, FlowGraphRun.Step action, OccurrenceStep offer,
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
        final Map<String, FlowTaskSheetPlacement> placements = new HashMap<>();
        final Map<String, CapacityResource> resources = new HashMap<>();
        final List<Admitted> candidates = new ArrayList<>();

        SheetPlan(LocalDate date) { this.date = date; }

        FlowTaskSheetPlacement placement(Task task, TaskSlot slot) {
            return placements.computeIfAbsent(key(task.id, slot), ignored ->
                    new FlowTaskSheetPlacement(FlowTaskSheetPlacement.stableId(task.id, slot), task.id, slot, date, 0));
        }
    }

    private static final class Running {
        final Task task;
        final FlowGraphRunRecord record;
        final List<FlowGraphRun.Step> available;

        Running(Task task, FlowGraphRunRecord record) {
            this.task = task;
            this.record = record;
            this.available = record.run.availableSteps();
        }
    }

    private static final class Admitted {
        final Task task;
        final FlowTaskSheetPlacement placement;
        final FlowCandidate candidate;
        final TaskStepTemplate template;
        final FlowGraphDefinition.Node start;
        final boolean collectsOnStart;

        Admitted(Task task, FlowTaskSheetPlacement placement, FlowCandidate candidate, TaskStepTemplate template,
                 FlowGraphDefinition.Node start, boolean collectsOnStart) {
            this.task = task;
            this.placement = placement;
            this.candidate = candidate;
            this.template = template;
            this.start = start;
            this.collectsOnStart = collectsOnStart;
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

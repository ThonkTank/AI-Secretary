package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Consumer;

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
        Work work = work(date, tasks);
        return new Prepared(work, work.availableIds.isEmpty()
                ? Collections.emptyMap() : steps.openFlowOffers(work.availableIds));
    }

    final class Prepared {
        private final Work work;
        private final Map<String, OccurrenceStep> offers;

        private Prepared(Work work, Map<String, OccurrenceStep> offers) {
            this.work = work;
            this.offers = offers;
        }

        void addComboOwners(Set<String> comboOwners) {
            for (Running row : work.running) {
                // The chain preview includes future steps of the frozen run.
                for (var step : row.record.run.steps.values())
                    comboOwners.add(ComboProgress.stepOwner(step.source.id));
            }
            for (Admitted row : work.candidates)
                comboOwners.add(ComboProgress.stepOwner(row.start.id));
            for (OccurrenceStep offer : offers.values()) {
                comboOwners.add(offer.comboOwnerId);
                if (offer.sourceTemplateId != null)
                    comboOwners.add(ComboProgress.stepOwner(offer.sourceTemplateId));
            }
        }

        Result display(Map<String, ComboProgress> combos) {
            return assemble(work, offers, rewards(work, offers, combos));
        }
    }

    /** Resolve execution identities first. Only selected sheets need their offer details. */
    Actions actions(LocalDate date, Map<TaskId, Task> tasks) {
        return new Actions(work(date, tasks));
    }

    final class Actions {
        private final Work work;
        private final Set<String> offers;
        final Map<String, Targets> sheets = new LinkedHashMap<>();

        Actions(Work work) {
            this.work = work;
            offers = work.availableIds.isEmpty() ? Collections.emptySet() : steps.openFlowOfferIds(work.availableIds);
            for (Running row : work.running)
                row.visitActions(offers, step -> add(row.task, row.placement, step.id),
                        () -> add(row.task, row.placement, row.record.run.id));
            for (Admitted row : work.candidates) add(row.task, row.placement, row.candidate.id);
        }

        private void add(Task task, FlowTaskSheetPlacement placement, String id) {
            sheets.computeIfAbsent(placement.id, ignored -> new Targets(task, placement)).ids.add(id);
        }

        Long nextDeadline() {
            Long next = null;
            for (Running row : work.running) {
                Long deadline = row.record.run.nextReadyAt();
                if (deadline != null && (next == null || deadline < next)) next = deadline;
            }
            return next;
        }

        Map<String, FlowTaskSheet> details(Map<String, Set<String>> heldBySheet) {
            if (heldBySheet.isEmpty()) return Collections.emptyMap();
            Work subset = new Work(work.resources);
            for (Running row : work.running) if (heldBySheet.containsKey(row.placement.id)) {
                subset.running.add(row);
                var held = heldBySheet.get(row.placement.id);
                for (var step : row.available)
                    if (offers.contains(step.id) && !held.contains(step.id)) subset.availableIds.add(step.id);
            }
            for (Admitted row : work.candidates)
                if (heldBySheet.containsKey(row.placement.id)) subset.candidates.add(row);
            Map<String, OccurrenceStep> details = subset.availableIds.isEmpty()
                    ? Collections.emptyMap() : steps.openFlowOffers(subset.availableIds);
            Map<String, FlowTaskSheet> result = new HashMap<>();
            for (var sheet : assemble(subset, details, null).sheets) result.put(sheet.placement.id, sheet);
            return result;
        }
    }

    static final class Targets {
        final FlowTaskSheetPlacement placement;
        final Task task;
        final List<String> ids = new ArrayList<>();

        Targets(Task task, FlowTaskSheetPlacement placement) {
            this.task = task;
            this.placement = placement;
        }
    }

    private Work work(LocalDate date, Map<TaskId, Task> tasks) {
        Work work = new Work(new HashMap<>());
        if (tasks.values().stream().noneMatch(task -> task.kind == TaskKind.FLOW)) return work;
        List<FlowCandidate> candidates = new ArrayList<>();
        Set<TaskId> requested = new LinkedHashSet<>();
        for (FlowCandidate candidate : flows.flowCandidates()) {
            Task task = tasks.get(candidate.taskId);
            if (task == null || task.kind != TaskKind.FLOW || task.archived || task.conditionDone
                    || candidate.scheduledOn.isAfter(date)) continue;
            candidates.add(candidate);
            requested.add(task.id);
        }
        List<FlowGraphRunRecord> active = runs.active();
        Set<TaskId> sheetTasks = new HashSet<>(requested);
        Set<String> resourceIds = new HashSet<>();
        List<FlowGraphRunRecord> visible = new ArrayList<>();
        for (var record : active) {
            var run = record.run;
            if (!FlowRunSummary.isVisible(run, tasks.get(run.taskId))) continue;
            visible.add(record);
            sheetTasks.add(run.taskId);
            for (var lease : run.leases) resourceIds.add(lease.resourceId);
        }
        if (sheetTasks.isEmpty()) return work;
        Map<String, FlowTaskSheetPlacement> placements = new HashMap<>();
        for (var placement : flows.flowTaskSheetPlacementsFor(sheetTasks))
            placements.put(key(placement.taskId, placement.slot), placement);
        for (var record : visible) {
            FlowGraphRun run = record.run;
            Task task = tasks.get(run.taskId);
            List<FlowGraphRun.Step> available = run.availableSteps();
            for (var step : available) work.availableIds.add(step.id);
            work.running.add(new Running(task, placement(placements, task, record.slot, date), record, available));
        }

        Map<String, TaskStepTemplate> byId = new HashMap<>();
        Map<TaskId, FlowGraphDefinition> definitionsByTask = candidateDefinitions(requested, byId);
        var starts = startDemands(candidates, definitionsByTask);
        for (var demand : starts.values()) resourceIds.addAll(demand.units().keySet());
        for (var resource : flows.capacityResourcesFor(new ArrayList<>(resourceIds)))
            work.resources.put(resource.id, resource);
        if (starts.isEmpty()) return work;
        var capacity = FlowCapacity.preview(work.resources.values(), active);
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
                work.candidates.add(new Admitted(task, placement(placements, task, candidate.slot, date),
                        candidate, template, start, collects));
        }
        return work;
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

    private Estimates rewards(Work work, Map<String, OccurrenceStep> offers, Map<String, ComboProgress> combos) {
        Map<String, String> owners = new LinkedHashMap<>();
        List<String> finalSteps = new ArrayList<>();
        for (Running row : work.running) {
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

    private static Result assemble(Work work, Map<String, OccurrenceStep> offers, Estimates estimates) {
        Map<String, Builder> sheets = new LinkedHashMap<>();
        List<FlowRunSummary> summaries = new ArrayList<>();
        for (Running row : work.running) {
            var run = row.record.run;
            FlowRunSummary summary = FlowRunSummary.from(row.record, row.task, work.resources);
            summaries.add(summary);
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            sheet.running.add(summary);
            row.visitActions(offers.keySet(),
                    step -> {
                        OccurrenceStep offer = offers.get(step.id);
                        Long tau = estimates == null ? null : estimates.action(run, step, offer);
                        sheet.entries.add(FlowTaskSheet.Entry.action(summary, step, offer, tau));
                    },
                    () -> sheet.entries.add(FlowTaskSheet.Entry.collection(summary)));
        }
        for (Admitted row : work.candidates) {
            Builder sheet = sheets.computeIfAbsent(row.placement.id, id -> new Builder(row.task, row.placement));
            Long tau = estimates == null ? null : estimates.start(row);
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

    private static FlowTaskSheetPlacement placement(Map<String, FlowTaskSheetPlacement> placements,
                                                    Task task, TaskSlot slot, LocalDate date) {
        return placements.computeIfAbsent(key(task.id, slot), ignored ->
                new FlowTaskSheetPlacement(FlowTaskSheetPlacement.stableId(task.id, slot), task.id, slot, date, 0));
    }

    private static final class Work {
        final Map<String, CapacityResource> resources;
        final List<String> availableIds = new ArrayList<>();
        final List<Running> running = new ArrayList<>();
        final List<Admitted> candidates = new ArrayList<>();

        Work(Map<String, CapacityResource> resources) { this.resources = resources; }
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

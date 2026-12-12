package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.MomentSource;
import de.thonktank.autosecretary.SystemMomentSource;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Transactional orchestration for the current calendar plan.
 *
 * Calendar planning, stale-work rollover and occurrence creation are deliberately delegated
 * to separate components. This class owns only the transaction boundary and task-level order.
 */
public final class MaterializeDueOccurrences {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TodayPlacementRepository placements;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final IdGenerator ids;
    private final MomentSource moments;
    private final FlowRepository flows;
    private final de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository graphs;
    private final de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository graphRuns;
    private final DueDatePlanner planner = new DueDatePlanner();

    public MaterializeDueOccurrences(CatalogRepository catalog, StepRepository steps,
                              TodayRepository today, TodayPlacementRepository placements, FlowRepository flows,
                              TransactionRunner transactions, Clock clock, IdGenerator ids) {
        this(catalog, steps, today, placements, flows, transactions, clock,
                new SystemMomentSource(), ids);
    }

    public MaterializeDueOccurrences(CatalogRepository catalog, StepRepository steps,
                              TodayRepository today, TodayPlacementRepository placements, FlowRepository flows,
                              TransactionRunner transactions, Clock clock,
                              MomentSource moments, IdGenerator ids) {
        this(catalog, steps, today, placements, flows, transactions, clock, moments, ids, null, null);
    }

    public MaterializeDueOccurrences(CatalogRepository catalog, StepRepository steps,
                              TodayRepository today, TodayPlacementRepository placements, FlowRepository flows,
                              TransactionRunner transactions, Clock clock,
                              MomentSource moments, IdGenerator ids,
                              de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository graphs,
                              de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository graphRuns) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.placements = placements;
        this.transactions = transactions;
        this.clock = clock;
        this.moments = moments;
        this.ids = ids;
        this.flows = flows;
        this.graphs = graphs;
        this.graphRuns = graphRuns;
    }

    public enum PreparationResult {
        DAY_CHANGED, DAY_CHANGED_AFTER_SETTLEMENT, UNCHANGED, CHANGED;

        public boolean dayChanged() {
            return this == DAY_CHANGED || this == DAY_CHANGED_AFTER_SETTLEMENT;
        }

        public boolean changed() {
            return this == CHANGED || this == DAY_CHANGED_AFTER_SETTLEMENT;
        }
    }

    /** Standalone planning for isolated domain callers. */
    public boolean execute() {
        return transactions.inTransaction(() -> materialize(clock.today()));
    }

    /**
     * Settle and plan under one writer so progress cannot be booked between them.
     * The composed settlement uses the same transaction runner (including timer tracking).
     * A changed day must be retried before any planning for that new day.
     */
    public PreparationResult executePrepared(LocalDate preparedDay,
                                             SettlePreviousPartialOccurrences settlement) {
        return transactions.inTransaction(() -> {
            if (!preparedDay.equals(clock.today())) return PreparationResult.DAY_CHANGED;
            boolean settled = settlement != null && settlement.execute(preparedDay);
            if (!preparedDay.equals(clock.today()))
                return settled ? PreparationResult.DAY_CHANGED_AFTER_SETTLEMENT
                        : PreparationResult.DAY_CHANGED;
            boolean materialized = materialize(preparedDay);
            return settled || materialized ? PreparationResult.CHANGED : PreparationResult.UNCHANGED;
        });
    }

    private boolean materialize(LocalDate currentDate) {
        List<Task> active = catalog.activeTasks();
        List<TaskId> taskIds = new ArrayList<>();
        for (Task task : active) taskIds.add(task.id);
        Map<TaskId, List<TaskStepTemplate>> templates = groupTemplates(
                steps.templatesFor(taskIds));
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntriesFor(taskIds));
        Map<String, Integer> scheduleRanks = scheduleRanks(schedule.entries());
        List<Occurrence> planningRows = today.planningOccurrences(currentDate);
        Map<TaskId, List<Occurrence>> occurrences = groupOccurrences(planningRows);
        boolean hasAccumulatingTasks = active.stream().anyMatch(task ->
                task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE);
        List<Occurrence> pending = hasAccumulatingTasks
                ? today.pendingAccumulatedCarries(currentDate) : Collections.emptyList();
        Map<TaskId, List<Occurrence>> carries = groupOccurrences(pending);
        Set<String> occurrenceIds = new java.util.LinkedHashSet<>();
        for (Occurrence occurrence : pending) occurrenceIds.add(occurrence.id);
        for (Task task : active) {
            if (task.kind != de.thonktank.autosecretary.domain.model.TaskKind.FLOW
                    && task.missedOccurrenceMode == MissedOccurrenceMode.COLLAPSE)
                OccurrenceCarryForward.addStepSources(
                        occurrences.getOrDefault(task.id, Collections.emptyList()), currentDate, occurrenceIds);
        }
        Map<String, List<OccurrenceStep>> stepsByOccurrence = groupSteps(
                steps.occurrenceStepsFor(new ArrayList<>(occurrenceIds)));
        Map<TaskSlot, Integer> globalNextOrders = nextOrders(planningRows);
        Set<String> resumableOccurrences = Collections.emptySet();
        if (planningRows.stream().anyMatch(row -> row.state == OccurrenceState.OPEN
                && row.scheduledOn.isBefore(currentDate))) {
            transactions.trackExecution(TransactionRunner.Owner.ROLLOVER, currentDate.toString());
            resumableOccurrences = TaskResumption.occurrencesToPreserve(placements.resumptions());
        }
        boolean changed = false;
        for (Task task : active)
            changed |= prepareTask(task, currentDate,
                    occurrences.getOrDefault(task.id, Collections.emptyList()),
                    carries.getOrDefault(task.id, Collections.emptyList()),
                    templates.getOrDefault(task.id, Collections.emptyList()),
                    globalNextOrders, stepsByOccurrence, schedule, scheduleRanks, resumableOccurrences);
        placements.pruneTodayPlacements();
        return changed;
    }

    private boolean prepareTask(Task task, LocalDate today, List<Occurrence> history,
                                List<Occurrence> pendingCarries, List<TaskStepTemplate> templates,
                                Map<TaskSlot, Integer> globalNextOrders,
                                Map<String, List<OccurrenceStep>> stepsByOccurrence,
                                TaskSchedule schedule,
                                Map<String, Integer> scheduleRanks, Set<String> resumableOccurrences) {
        DueDatePlanner.Plan planned = planner.throughToday(
                task, schedule, today, history, templates);
        if (task.kind == de.thonktank.autosecretary.domain.model.TaskKind.FLOW) {
            if (graphs == null || graphRuns == null) throw new IllegalStateException("Graph repositories are required for flows");
            boolean changed = materializeGraphCandidates(task, planned, scheduleRanks, today);
            if (planned.nextDueChanged || planned.materializedCount > 0) {
                catalog.updateTask(task.afterPlanning(planned.nextDue, planned.materializedCount));
                changed = true;
            }
            // Graph runs own progress, waits and completion. No ordinary occurrence or rollover
            // is created, including single-step flows and days with no due start.
            return changed;
        }
        boolean changed = false;
        boolean hasOpen;
        if (task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE) {
            AccumulatingOccurrenceAssembler assembler =
                    new AccumulatingOccurrenceAssembler(steps, this.today, ids);
            AccumulatingOccurrenceAssembler.Result assembled =
                    assembler.assemble(task, planned, globalNextOrders, scheduleRanks);
            boolean carried = assembler.carryEndedOccurrences(pendingCarries, stepsByOccurrence);
            changed |= assembled.changed || carried;
            changed |= materializeAccumulatedObligations(task, planned, assembled.byDue);
            hasOpen = hasOpen(history) || assembled.changed || carried;
        } else {
            OccurrenceCarryForward.Result carry = new OccurrenceCarryForward()
                    .collect(this.today, today, history, stepsByOccurrence, resumableOccurrences);
            changed |= carry.changed;
            OccurrenceAssembler.Result assembled = new OccurrenceAssembler(steps, this.today, ids).assemble(
                    task, today, history, globalNextOrders, carry, planned, schedule, scheduleRanks,
                    stepsByOccurrence);
            changed |= assembled.changed;
            changed |= materializeObligations(task, planned, assembled.activeBySlot);
            hasOpen = !carry.open.isEmpty() || !assembled.activeBySlot.isEmpty();
        }

        if (planned.nextDueChanged || planned.materializedCount > 0) {
            catalog.updateTask(task.afterPlanning(planned.nextDue, planned.materializedCount));
            changed = true;
        } else if (task.recurrence == Recurrence.ONCE && !hasOpen && history.stream().noneMatch(value ->
                value.state == OccurrenceState.ENDED_FOR_TODAY && today.equals(value.completedOn))) {
            transactions.trackExecution(TransactionRunner.Owner.TASK, task.id.value);
            catalog.updateTask(task.withOccurrenceState(true, null, task.lastScheduledOn,
                    task.lastCompletedOn, task.hasCompletedOccurrence));
            changed = true;
        }
        return changed;
    }

    private boolean materializeGraphCandidates(Task task, DueDatePlanner.Plan planned,
                                                Map<String, Integer> scheduleRanks, LocalDate planningDay) {
        de.thonktank.autosecretary.domain.model.FlowGraphDefinition definition = graphs.find(task.id);
        if (definition == null) throw new IllegalStateException("Explicit flow has no definition");
        boolean changed = false;
        for (DueDatePlanner.PlannedDue due : planned.dues) for (TaskStepTemplate template : due.templates) {
            if (!definition.graph.roots().contains(template.id)) continue;
            String sourceKey = "flow:" + task.id.value + ':' + template.id + ':'
                    + due.scheduledOn + ':' + due.slot.storageCode;
            if (flows.findFlowCandidateBySourceKey(sourceKey) != null || graphRuns.findBySourceKey(sourceKey) != null) continue;
            long rank = scheduleRanks.getOrDefault(task.id.value + '|' + due.slot.name(), 0);
            long queueOrder = rank * 1_000_000_000L + due.scheduledOn.toEpochDay() * 1_000L + template.position;
            if (flows.insertFlowCandidate(new FlowCandidate(ids.nextId(), task.id, template.id, sourceKey,
                    due.scheduledOn, due.slot, queueOrder, moments.nowEpochMillis()))) {
                changed = true;
                if (flows.findFlowTaskSheetPlacement(task.id, due.slot) == null)
                    flows.putFlowTaskSheetPlacement(new FlowTaskSheetPlacement(
                            FlowTaskSheetPlacement.stableId(task.id, due.slot), task.id, due.slot,
                            planningDay, (int) Math.max(0, Math.min(Integer.MAX_VALUE, rank))));
            }
        }
        return changed;
    }

    private static void addPlannedTemplates(Map<TaskSlot, List<TaskStepTemplate>> bySlot,
                                            TaskSlot slot,
                                            List<TaskStepTemplate> templates) {
        if (templates.isEmpty()) {
            if (!bySlot.containsKey(slot)) bySlot.put(slot, null);
            return;
        }
        List<TaskStepTemplate> selected = bySlot.get(slot);
        if (selected == null) {
            selected = new ArrayList<>();
            bySlot.put(slot, selected);
        }
        for (TaskStepTemplate template : templates) {
            boolean present = false;
            for (TaskStepTemplate existing : selected)
                if (existing.id.equals(template.id)) {
                    present = true;
                    break;
                }
            if (!present) selected.add(template);
        }
    }

    private boolean materializeAccumulatedObligations(Task task, DueDatePlanner.Plan planned,
                                                       Map<String, Occurrence> byDue) {
        if (planned.dues.isEmpty()) return false;
        List<ComboObligation> writes = new ArrayList<>();
        for (DueDatePlanner.PlannedDue due : planned.dues) {
            Occurrence occurrence = byDue.get(
                    AccumulatingOccurrenceAssembler.key(due.scheduledOn, due.slot));
            if (occurrence == null) continue;
            writes.add(ComboObligation.open(ComboProgress.taskOwner(task.id), task.id,
                    ComboProgress.Kind.TASK, due.slot, due.scheduledOn, occurrence.id));
            for (TaskStepTemplate template : due.templates)
                writes.add(ComboObligation.open(ComboProgress.stepOwner(template.id), task.id,
                        ComboProgress.Kind.STEP, due.slot, due.scheduledOn, occurrence.id));
        }
        today.insertComboObligations(writes);
        return !writes.isEmpty();
    }

    private static boolean hasOpen(List<Occurrence> history) {
        for (Occurrence value : history) if (value.state == OccurrenceState.OPEN) return true;
        return false;
    }

    private boolean materializeObligations(Task task, DueDatePlanner.Plan planned,
                                           Map<TaskSlot, Occurrence> openBySlot) {
        if (planned.dues.isEmpty()) return false;
        List<ComboObligation> writes = new ArrayList<>();
        for (DueDatePlanner.PlannedDue due : planned.dues) {
            Occurrence occurrence = openBySlot.get(due.slot);
            if (occurrence == null) continue;
            writes.add(ComboObligation.open(ComboProgress.taskOwner(task.id), task.id,
                    ComboProgress.Kind.TASK, due.slot, due.scheduledOn, occurrence.id));
            for (TaskStepTemplate template : due.templates)
                writes.add(ComboObligation.open(ComboProgress.stepOwner(template.id), task.id,
                        ComboProgress.Kind.STEP, due.slot, due.scheduledOn, occurrence.id));
        }
        today.insertComboObligations(writes);
        return !writes.isEmpty();
    }

    private static Map<TaskSlot, Integer> nextOrders(List<Occurrence> values) {
        Map<TaskSlot, Integer> result = new HashMap<>();
        for (Occurrence value : values) if (value.state == de.thonktank.autosecretary.domain.model.OccurrenceState.OPEN)
            result.put(value.slot, Math.max(result.getOrDefault(value.slot, 0), value.sortOrder));
        return result;
    }

    private static Map<TaskId, List<Occurrence>> groupOccurrences(List<Occurrence> values) {
        Map<TaskId, List<Occurrence>> result = new HashMap<>();
        for (Occurrence value : values)
            result.computeIfAbsent(value.taskId, ignored -> new ArrayList<>()).add(value);
        return result;
    }

    private static Map<String, List<OccurrenceStep>> groupSteps(List<OccurrenceStep> values) {
        Map<String, List<OccurrenceStep>> result = new HashMap<>();
        for (OccurrenceStep value : values)
            result.computeIfAbsent(value.occurrenceId, ignored -> new ArrayList<>()).add(value);
        return result;
    }

    private static Map<TaskId, List<TaskStepTemplate>> groupTemplates(
            List<TaskStepTemplate> values) {
        Map<TaskId, List<TaskStepTemplate>> result = new HashMap<>();
        for (TaskStepTemplate value : values)
            result.computeIfAbsent(value.taskId, ignored -> new ArrayList<>()).add(value);
        return result;
    }

    private static Map<String, Integer> scheduleRanks(List<TaskScheduleEntry> values) {
        List<TaskScheduleEntry> ordered = new ArrayList<>(values);
        ordered.sort(java.util.Comparator
                .comparingInt((TaskScheduleEntry value) -> value.slot.rank)
                .thenComparingLong(value -> value.displayOrder).thenComparing(value -> value.id));
        Map<String, Integer> result = new HashMap<>();
        Map<TaskSlot, Integer> next = new HashMap<>();
        for (TaskScheduleEntry value : ordered) {
            int rank = next.getOrDefault(value.slot, 0) + 1;
            next.put(value.slot, rank);
            result.put(value.taskId.value + '|' + value.slot.name(), rank);
        }
        return result;
    }
}

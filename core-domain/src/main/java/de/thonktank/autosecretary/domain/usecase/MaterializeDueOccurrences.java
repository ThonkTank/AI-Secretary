package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.MomentSource;
import de.thonktank.autosecretary.SystemMomentSource;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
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
    private final FlowGraphDefinitionRepository graphs;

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
        this(catalog, steps, today, placements, flows, transactions, clock, moments, ids, null);
    }

    public MaterializeDueOccurrences(CatalogRepository catalog, StepRepository steps,
                              TodayRepository today, TodayPlacementRepository placements, FlowRepository flows,
                              TransactionRunner transactions, Clock clock,
                              MomentSource moments, IdGenerator ids,
                              FlowGraphDefinitionRepository graphs) {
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
            boolean settled = settlement != null && settlement.settleInTransaction(preparedDay);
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
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntriesFor(taskIds));
        List<Occurrence> planningRows = today.planningOccurrences(currentDate);
        Map<TaskId, List<Occurrence>> occurrences = groupOccurrences(planningRows);
        List<DueDatePlanner.Plan> plans = DueDatePlanner.throughToday(
                active, schedule, currentDate, occurrences, steps::templatesFor);
        boolean hasAccumulatingTasks = active.stream().anyMatch(task ->
                task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE);
        List<Occurrence> pending = hasAccumulatingTasks
                ? today.pendingAccumulatedCarries(currentDate) : Collections.emptyList();
        Map<TaskId, List<Occurrence>> carries = groupOccurrences(pending);
        Set<String> held = Collections.emptySet();
        if (planningRows.stream().anyMatch(row -> row.state == OccurrenceState.OPEN
                && row.scheduledOn.isBefore(currentDate))) {
            transactions.trackExecution(TransactionRunner.Owner.ROLLOVER, currentDate.toString());
            held = placements.preservedOccurrenceIds();
        }
        Map<TaskId, OccurrenceRollover> rollovers = new HashMap<>();
        List<String> carry = new ArrayList<>();
        List<String> append = new ArrayList<>();
        for (var plan : plans) {
            if (plan.task.kind == TaskKind.FLOW) continue;
            TaskId id = plan.task.id;
            var rollover = new OccurrenceRollover(plan, currentDate,
                    occurrences.getOrDefault(id, Collections.emptyList()),
                    carries.getOrDefault(id, Collections.emptyList()), held);
            rollover.requestSteps(carry, append);
            rollovers.put(id, rollover);
        }
        var planner = new OccurrencePlanner(currentDate, schedule, planningRows,
                steps.carrySources(carry), steps.retainedStepOrders(append), ids);
        FlowCandidatePlan candidates = new FlowCandidatePlan(plans, graphs, flows);
        boolean changed = false;
        for (var plan : plans) {
            Task task = plan.task;
            if (task.kind == TaskKind.FLOW)
                changed |= candidates.insert(task.id, schedule, currentDate, flows, ids, moments);
            else
                changed |= planner.plan(rollovers.get(task.id), writes -> apply(task, writes));
            if (plan.nextDueChanged || plan.count() > 0) {
                catalog.updateTask(task.afterPlanning(plan.nextDue, plan.count()));
                changed = true;
            }
        }
        placements.pruneTodayPlacements();
        return changed;
    }

    private void apply(Task task, OccurrencePlanner.Changes writes) {
        for (Occurrence row : writes.missed) today.updateOccurrence(row);
        if (!writes.created.isEmpty()) today.insertOccurrences(writes.created);
        if (!writes.steps.isEmpty()) steps.insertOccurrenceSteps(writes.steps);
        if (!writes.obligations.isEmpty()) today.insertComboObligations(writes.obligations);
        if (writes.archive) {
            transactions.trackExecution(TransactionRunner.Owner.TASK, task.id.value);
            catalog.updateTask(task.withOccurrenceState(true, null, task.lastScheduledOn,
                    task.lastCompletedOn, task.hasCompletedOccurrence));
        }
    }

    private static Map<TaskId, List<Occurrence>> groupOccurrences(List<Occurrence> values) {
        Map<TaskId, List<Occurrence>> result = new HashMap<>();
        for (Occurrence value : values)
            result.computeIfAbsent(value.taskId, ignored -> new ArrayList<>()).add(value);
        return result;
    }
}

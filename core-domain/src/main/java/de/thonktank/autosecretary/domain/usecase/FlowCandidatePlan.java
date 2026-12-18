package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.MomentSource;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;

import java.time.LocalDate;
import java.util.*;

/** Read all due starts together, then write in the original task, date, slot and step order. */
final class FlowCandidatePlan {
    private final Map<TaskId, DueDatePlanner.Plan> plans = new HashMap<>();
    private final Map<TaskId, List<Start>> starts = new HashMap<>();
    private final Set<String> existing = new HashSet<>();

    FlowCandidatePlan(List<Task> active, TaskSchedule schedule, LocalDate day,
                      Map<TaskId, List<Occurrence>> history, Map<TaskId, List<TaskStepTemplate>> templates,
                      DueDatePlanner planner, FlowGraphDefinitionRepository graphs, FlowRepository flows) {
        Map<TaskId, List<TaskStepTemplate>> requested = new LinkedHashMap<>();
        for (Task task : active) {
            if (task.kind != TaskKind.FLOW) continue;
            if (graphs == null) throw new IllegalStateException("Graph repository is required for flows");
            List<TaskStepTemplate> steps = templates.getOrDefault(task.id, Collections.emptyList());
            DueDatePlanner.Plan plan = planner.throughToday(task, schedule, day,
                    history.getOrDefault(task.id, Collections.emptyList()), steps);
            plans.put(task.id, plan);
            if (!plan.dues.isEmpty()) requested.put(task.id, steps);
        }
        if (requested.isEmpty()) return;
        Map<TaskId, FlowGraphDefinition> definitions = graphs.loadDefinitions(requested);
        List<String> keys = new ArrayList<>();
        for (TaskId id : requested.keySet()) {
            FlowGraphDefinition definition = Objects.requireNonNull(definitions.get(id), "Missing flow definition");
            for (DueDatePlanner.PlannedDue due : plans.get(id).dues) {
                for (TaskStepTemplate step : due.templates) {
                    if (!definition.graph.isRoot(step.id)) continue;
                    String key = "flow:" + id.value + ':' + step.id + ':' + due.scheduledOn + ':' + due.slot.storageCode;
                    starts.computeIfAbsent(id, ignored -> new ArrayList<>()).add(new Start(due, step, key));
                    keys.add(key);
                }
            }
        }
        existing.addAll(flows.existingFlowSources(keys));
    }

    DueDatePlanner.Plan plan(TaskId id) { return plans.get(id); }

    boolean insert(TaskId id, TaskSchedule schedule, LocalDate day, FlowRepository flows,
                   IdGenerator ids, MomentSource moments) {
        boolean changed = false;
        Set<TaskSlot> placed = EnumSet.noneOf(TaskSlot.class);
        for (Start start : starts.getOrDefault(id, Collections.emptyList())) {
            if (existing.contains(start.key)) continue;
            TaskSlot slot = start.due.slot;
            int rank = schedule.ranks(slot).getOrDefault(id, 0);
            long order = rank * 1_000_000_000L + start.due.scheduledOn.toEpochDay() * 1_000L + start.step.position;
            if (!flows.insertFlowCandidate(new FlowCandidate(ids.nextId(), id, start.step.id, start.key,
                    start.due.scheduledOn, slot, order, moments.nowEpochMillis()))) continue;
            existing.add(start.key);
            changed = true;
            if (placed.add(slot))
                flows.insertPlacementIfAbsent(new FlowTaskSheetPlacement(
                        FlowTaskSheetPlacement.stableId(id, slot), id, slot, day, rank));
        }
        return changed;
    }

    private static final class Start {
        final DueDatePlanner.PlannedDue due;
        final TaskStepTemplate step;
        final String key;

        Start(DueDatePlanner.PlannedDue due, TaskStepTemplate step, String key) {
            this.due = due;
            this.step = step;
            this.key = key;
        }
    }
}

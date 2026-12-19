package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.MomentSource;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;

import java.time.LocalDate;
import java.util.*;

/** One pending start per task, root and slot. The oldest unused source wins in calendar order. */
final class FlowCandidatePlan {
    private final Map<TaskId, List<Start>> starts = new HashMap<>();

    FlowCandidatePlan(List<DueDatePlanner.Plan> plans,
                      FlowGraphDefinitionRepository graphs, FlowRepository flows) {
        Map<TaskId, List<TaskStepTemplate>> requested = new LinkedHashMap<>();
        for (DueDatePlanner.Plan plan : plans) {
            if (plan.task.kind != TaskKind.FLOW) continue;
            if (graphs == null) throw new IllegalStateException("Graph repository is required for flows");
            if (plan.count() > 0) requested.put(plan.task.id, plan.templates);
        }
        if (requested.isEmpty()) return;
        Map<TaskId, FlowGraphDefinition> definitions = graphs.loadDefinitions(requested);
        var pending = new ArrayList<Start>();
        Map<TaskSlot, Set<String>> selected = new EnumMap<>(TaskSlot.class);
        for (DueDatePlanner.Plan plan : plans) {
            TaskId id = plan.task.id;
            if (!requested.containsKey(id)) continue;
            var graph = Objects.requireNonNull(definitions.get(id), "Missing flow definition").graph;
            plan.forEachDue(due -> {
                Set<String> roots = selected.computeIfAbsent(due.slot, ignored -> new HashSet<>());
                for (var step : due.templates) {
                    if (!graph.isRoot(step.id) || roots.contains(step.id)) continue;
                    String key = "flow:" + id.value + ':' + step.id + ':' + due.scheduledOn + ':' + due.slot.storageCode;
                    pending.add(new Start(step, due.scheduledOn, due.slot, key));
                    if (pending.size() >= 512) resolve(pending, selected, flows);
                }
            });
        }
        if (!pending.isEmpty()) resolve(pending, selected, flows);
    }

    private void resolve(List<Start> pending, Map<TaskSlot, Set<String>> selected, FlowRepository flows) {
        List<String> keys = new ArrayList<>(pending.size());
        for (var start : pending) keys.add(start.key);
        Set<String> existing = flows.existingFlowSources(keys);
        for (var start : pending)
            if (!existing.contains(start.key) && selected.get(start.slot).add(start.step.id))
                starts.computeIfAbsent(start.step.taskId, ignored -> new ArrayList<>()).add(start);
        pending.clear();
    }

    boolean insert(TaskId id, TaskSchedule schedule, LocalDate day, FlowRepository flows,
                   IdGenerator ids, MomentSource moments) {
        Set<TaskSlot> placed = EnumSet.noneOf(TaskSlot.class);
        for (Start start : starts.getOrDefault(id, Collections.emptyList())) {
            TaskSlot slot = start.slot;
            int rank = schedule.ranks(slot).getOrDefault(id, 0);
            long order = rank * 1_000_000_000L + start.date.toEpochDay() * 1_000L + start.step.position;
            if (!flows.insertFlowCandidate(new FlowCandidate(ids.nextId(), id, start.step.id, start.key,
                    start.date, slot, order, moments.nowEpochMillis()))) continue;
            if (placed.add(slot))
                flows.insertPlacementIfAbsent(new FlowTaskSheetPlacement(
                        FlowTaskSheetPlacement.stableId(id, slot), id, slot, day, rank));
        }
        return !placed.isEmpty();
    }

    private static final class Start {
        final TaskStepTemplate step;
        final LocalDate date;
        final TaskSlot slot;
        final String key;

        Start(TaskStepTemplate step, LocalDate date, TaskSlot slot, String key) {
            this.step = step;
            this.date = date;
            this.slot = slot;
            this.key = key;
        }
    }
}

package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.StepTemplateReader;

import java.util.*;

/** One live definition per task. The editor and runtime own the surrounding transaction. */
public final class RoomFlowGraphDefinitionRepository implements FlowGraphDefinitionRepository {
    private final AppDatabase database;
    private final StepTemplateReader steps;
    private final FlowEntityMapper mapper = new FlowEntityMapper();

    public RoomFlowGraphDefinitionRepository(AppDatabase database, StepTemplateReader steps) {
        this.database = database;
        this.steps = steps;
    }

    private FlowDefinitionDao dao() {
        if (!database.inTransaction())
            throw new IllegalStateException("Graph definitions require a consistent Room transaction");
        return database.flowDefinitions();
    }

    @Override public FlowGraphDefinition find(TaskId taskId) {
        return dao().isFlow(taskId.value) ? loadDefinition(taskId, steps.templates(taskId)) : null;
    }

    @Override public FlowGraphDefinition loadDefinition(TaskId taskId, List<TaskStepTemplate> templates) {
        var dao = dao();
        Map<String, FlowDelayPolicy> waits = new HashMap<>();
        for (var row : dao.waits(taskId.value)) waits.put(row.stepId, mapper.toDomain(row));
        List<FlowTileGraph.Link> links = new ArrayList<>();
        for (var row : dao.edges(taskId.value))
            links.add(new FlowTileGraph.Link(row.sourceStepId, row.targetStepId));
        List<FlowGraphDefinition.Lease> leases = new ArrayList<>();
        for (var row : dao.leases(taskId.value))
            leases.add(new FlowGraphDefinition.Lease(row.id, row.resourceId, row.acquireStepId,
                    row.releaseStepId, row.units, row.releaseAfterWait));
        List<String> ids = new ArrayList<>();
        List<FlowGraphDefinition.Node> nodes = new ArrayList<>();
        for (TaskStepTemplate step : templates) {
            ids.add(step.id);
            nodes.add(new FlowGraphDefinition.Node(step.id, step.text, step.prescription, step.note,
                    Objects.requireNonNull(waits.get(step.id), "Missing flow step wait")));
        }
        return new FlowGraphDefinition(taskId, new FlowTileGraph(ids, links), nodes, leases);
    }

    @Override public void rememberDelay(TaskId taskId, String stepId, long expectedDefault, Long chosen) {
        dao().rememberDelay(taskId.value, stepId, expectedDefault, chosen);
    }

    @Override public void save(FlowGraphDefinition previous, FlowGraphDefinition definition) {
        var dao = dao();
        if (previous != null && !previous.taskId.equals(definition.taskId))
            throw new IllegalArgumentException("Cannot edit another flow");
        if (!new HashSet<>(dao.templateIds(definition.taskId.value)).equals(definition.nodes.keySet()))
            throw new IllegalArgumentException("Definition does not own exactly these task steps");
        if (previous == null) dao.markFlow(definition.taskId.value);
        saveWaits(dao, previous, definition);
        saveEdges(dao, previous, definition);
        saveLeases(dao, previous, definition);
    }

    // TaskTemplates has already deleted removed steps. Their waits and every edge or
    // lease touching them are gone by FK cascade, even if a lease ID is reused.
    private void saveWaits(FlowDefinitionDao dao, FlowGraphDefinition previous, FlowGraphDefinition next) {
        List<FlowStepWaitEntity> added = new ArrayList<>(), changed = new ArrayList<>();
        for (var node : next.nodes.values()) {
            var old = previous == null ? null : previous.nodes.get(node.id);
            if (old == null) added.add(mapper.waitRow(node));
            else if (!old.waitAfter.equals(node.waitAfter)) changed.add(mapper.waitRow(node));
        }
        if (!added.isEmpty()) dao.insertWaits(added);
        if (!changed.isEmpty()) checkCount(dao.updateWaits(changed), changed.size());
    }

    private void saveEdges(FlowDefinitionDao dao, FlowGraphDefinition previous, FlowGraphDefinition next) {
        Set<FlowTileGraph.Link> remaining = new LinkedHashSet<>();
        if (previous != null) for (var edge : previous.graph.links)
            if (next.nodes.containsKey(edge.source) && next.nodes.containsKey(edge.target)) remaining.add(edge);
        List<FlowDefinitionEdgeEntity> added = new ArrayList<>(), removed = new ArrayList<>();
        for (var edge : next.graph.links)
            if (!remaining.remove(edge)) added.add(mapper.toEntity(edge));
        for (var edge : remaining) removed.add(mapper.toEntity(edge));
        if (!removed.isEmpty()) checkCount(dao.deleteEdges(removed), removed.size());
        if (!added.isEmpty()) dao.insertEdges(added);
    }

    private void saveLeases(FlowDefinitionDao dao, FlowGraphDefinition previous, FlowGraphDefinition next) {
        Map<String, FlowGraphDefinition.Lease> remaining = new LinkedHashMap<>();
        if (previous != null) for (var lease : previous.leases)
            if (next.nodes.containsKey(lease.acquireStepId) && next.nodes.containsKey(lease.releaseStepId))
                remaining.put(lease.id, lease);
        List<StepResourceLeaseEntity> added = new ArrayList<>(), changed = new ArrayList<>(), removed = new ArrayList<>();
        for (var lease : next.leases) {
            var old = remaining.remove(lease.id);
            if (old == null) added.add(mapper.toEntity(next.taskId, lease));
            else if (!old.equals(lease)) changed.add(mapper.toEntity(next.taskId, lease));
        }
        for (var old : remaining.values()) removed.add(mapper.toEntity(next.taskId, old));
        if (!removed.isEmpty()) checkCount(dao.deleteLeases(removed), removed.size());
        if (!added.isEmpty()) dao.insertLeases(added);
        if (!changed.isEmpty()) checkCount(dao.updateLeases(changed), changed.size());
    }

    private static void checkCount(int actual, int expected) {
        if (actual != expected) throw new IllegalStateException("Incomplete flow definition change");
    }

    @Override public TaskId findSaveResult(String requestKey) {
        String id = dao().saveResult(requestKey);
        return id == null ? null : TaskId.of(id);
    }

    @Override public void recordSaveResult(String requestKey, TaskId taskId) {
        var receipt = new FlowEditorSaveEntity();
        receipt.requestKey = requestKey;
        receipt.taskId = taskId.value;
        dao().recordSave(receipt);
    }
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import java.time.LocalDate;
import java.util.*;

/** One save boundary for the dedicated editor. Never edits or cancels an existing execution. */
public final class SaveFlowGraph {
    private final CatalogRepository tasks;
    private final StepTemplateRepository steps;
    private final FlowRepository resources;
    private final FlowGraphDefinitionRepository graphs;
    private final TaskDefinitions taskWriter;
    private final IdGenerator ids;

    public SaveFlowGraph(CatalogRepository tasks, StepTemplateRepository steps, FlowRepository resources,
                        FlowGraphDefinitionRepository graphs,
                        TaskDefinitions taskWriter, IdGenerator ids) {
        this.tasks = tasks; this.steps = steps; this.resources = resources; this.graphs = graphs;
        this.taskWriter = taskWriter; this.ids = ids;
    }

    public TaskId execute(FlowGraphEdit edit) {
        return execute(edit, UUID.randomUUID().toString());
    }

    /** Reuse the same key and immutable input when recovering an interrupted save attempt. */
    public TaskId execute(FlowGraphEdit edit, String requestKey) {
        if (requestKey == null || requestKey.trim().isEmpty()) throw new IllegalArgumentException("Save request identity is missing");
        return taskWriter.onCurrentDay(day -> {
            TaskId existing = graphs.findSaveResult(requestKey);
            if (existing != null) return existing;
            TaskId saved = save(edit, day);
            graphs.recordSaveResult(requestKey, saved);
            return saved;
        });
    }

    private TaskId save(FlowGraphEdit edit, LocalDate day) {
        Task oldTask = edit.taskId == null ? null : tasks.findTask(edit.taskId);
        if (edit.taskId != null && oldTask == null)
            throw new IllegalArgumentException("Ablauf existiert nicht mehr");
        List<TaskStepTemplate> existing = oldTask == null ? Collections.emptyList() : steps.templates(oldTask.id);
        FlowGraphDefinition previous = oldTask == null || oldTask.kind != TaskKind.FLOW
                ? null : graphs.loadDefinition(oldTask.id, existing);
        Set<String> retainedLeaseIds = new HashSet<>();
        if (previous != null) for (FlowGraphDefinition.Lease lease : previous.leases) retainedLeaseIds.add(lease.id);
        Map<String, TaskStepTemplate> oldSteps = new HashMap<>();
        for (TaskStepTemplate step : existing) oldSteps.put(step.id, step);
        List<TaskStepDefinition> definitions = new ArrayList<>();
        for (int i = 0; i < edit.steps.size(); i++) {
            TaskStepDefinition request = edit.steps.get(i);
            String key = edit.graph.stepIds.get(i);
            TaskStepTemplate old = oldSteps.get(request.id);
            if (request.id != null && old == null)
                throw new FlowGraphEditProblem("step", key, "Schritt existiert nicht mehr: " + request.text);
            // Creation needs stable identities before handing the definition to TaskDefinitions.
            String id = oldTask == null ? ids.nextId() : request.id;
            boolean start = edit.graph.isRoot(key);
            // The small step dialog does not edit prescriptions or notes.
            // Retain live values that may have changed while this editor was open.
            definitions.add(new TaskStepDefinition(id, i, request.text,
                    start ? request.weekdayMask : 0, start ? request.intervalDays : 0,
                    old == null ? request.prescription : old.prescription,
                    old == null ? request.note : old.note,
                    start ? StepActivationKind.SCHEDULED : StepActivationKind.FOLLOW_UP));
        }
        TaskId taskId;
        if (oldTask == null) {
            taskId = taskWriter.createInsideTransaction(new TaskDefinition(edit.name, null, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                    null, null, null, null, "", definitions), day);
        } else {
            taskId = oldTask.id;
            if (!oldTask.title.equals(edit.name)) tasks.renameTask(taskId, edit.name);
            definitions = TaskTemplates.edit(steps, taskId, existing, definitions, ids);
        }
        Set<String> usedResources = new HashSet<>();
        for (FlowGraphEdit.Binding binding : edit.bindings) usedResources.add(binding.lease.resourceKey);
        Map<String, CapacityResource> resolved = persistResources(edit.resources, usedResources);
        Map<String, String> stepIds = new LinkedHashMap<>();
        List<FlowGraphDefinition.Node> nodes = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            TaskStepDefinition definition = definitions.get(i);
            String key = edit.graph.stepIds.get(i);
            stepIds.put(key, definition.id);
            FlowDelayPolicy requested = edit.waits.get(key);
            FlowGraphDefinition.Node live = previous == null ? null : previous.nodes.get(definition.id);
            // The editor owns mode and default. Only execution remembers the last chosen duration.
            FlowDelayPolicy wait = live != null && live.waitAfter.mode == requested.mode
                    && live.waitAfter.defaultDelayMillis == requested.defaultDelayMillis
                    ? live.waitAfter : new FlowDelayPolicy(requested.mode, requested.defaultDelayMillis, null);
            nodes.add(new FlowGraphDefinition.Node(definition.id, definition.text, definition.prescription,
                    definition.note, wait));
        }
        List<FlowTileGraph.Link> links = new ArrayList<>();
        for (FlowTileGraph.Link link : edit.graph.links)
            links.add(new FlowTileGraph.Link(stepIds.get(link.source), stepIds.get(link.target)));
        List<FlowGraphDefinition.Lease> leases = new ArrayList<>();
        Map<String, FlowStepDemand> acquired = new HashMap<>();
        for (FlowGraphEdit.Binding binding : edit.bindings) {
            FlowGraphEdit.Lease lease = binding.lease;
            if (lease.persistedId != null && !retainedLeaseIds.contains(lease.persistedId))
                throw new FlowGraphEditProblem("lease", lease.key, "Kapazitätszuordnung existiert nicht mehr");
            CapacityResource resource = resolved.get(lease.resourceKey);
            String acquireId = stepIds.get(lease.acquireStepId);
            long total = acquired.computeIfAbsent(acquireId, ignored -> new FlowStepDemand())
                    .add(resource.id, lease.units);
            if (total > resource.capacity)
                throw new FlowGraphEditProblem("lease", lease.key, "Die Zuordnungen dieses Schritts überschreiten die Kapazität");
            leases.add(new FlowGraphDefinition.Lease(lease.persistedId == null ? ids.nextId() : lease.persistedId,
                    resource.id, acquireId, stepIds.get(lease.releaseStepId), lease.units, binding.releaseAfterWait));
        }
        var graph = new FlowTileGraph(new ArrayList<>(stepIds.values()), links);
        graphs.save(previous, new FlowGraphDefinition(taskId, graph, nodes, leases));
        return taskId;
    }

    private Map<String, CapacityResource> persistResources(List<FlowGraphEdit.Resource> drafts, Set<String> used) {
        if (drafts.isEmpty()) return Collections.emptyMap();
        Map<String, CapacityResource> existing = new LinkedHashMap<>();
        for (CapacityResource resource : resources.capacityResources()) existing.put(resource.id, resource);
        Map<String, CapacityResource> before = new LinkedHashMap<>(existing);
        Map<String, CapacityResource> resolved = new HashMap<>();
        List<CapacityResource> writes = new ArrayList<>();
        for (FlowGraphEdit.Resource draft : drafts) {
            String id = draft.persistedId == null ? ids.nextId() : draft.persistedId;
            if (draft.persistedId != null && !existing.containsKey(id)) {
                if (!draft.changed && !used.contains(draft.key)) continue;
                throw new FlowGraphEditProblem("resource", draft.key, "Kapazität existiert nicht mehr: " + draft.name);
            }
            if (draft.persistedId == null || draft.changed) {
                CapacityResource changed = new CapacityResource(id, draft.name, draft.capacity);
                existing.put(id, changed);
                if (!changed.equals(before.get(id))) writes.add(changed);
            }
            resolved.put(draft.key, existing.get(id));
        }
        Set<String> names = new HashSet<>();
        for (CapacityResource resource : existing.values()) if (!names.add(resource.normalizedName)) {
            String key = null;
            for (FlowGraphEdit.Resource draft : drafts)
                if ((draft.changed || draft.persistedId == null)
                        && CapacityResource.normalizeName(draft.name).equals(resource.normalizedName)) key = draft.key;
            throw new FlowGraphEditProblem("resource", key, "Kapazitätsname existiert bereits: " + resource.name);
        }
        // SQLite checks the shared unique-name index per row. Release changed names inside
        // this same transaction before writing final names, so exchanging two names works too.
        Set<String> occupied = new HashSet<>(names);
        for (CapacityResource resource : before.values()) occupied.add(resource.normalizedName);
        for (CapacityResource changed : writes) {
            CapacityResource old = before.get(changed.id);
            if (old != null && !old.normalizedName.equals(changed.normalizedName)) {
                String temporary;
                do { temporary = "flow-edit-" + UUID.randomUUID(); }
                while (!occupied.add(CapacityResource.normalizeName(temporary)));
                resources.putCapacityResource(new CapacityResource(old.id, temporary, old.capacity));
            }
        }
        for (CapacityResource changed : writes) resources.putCapacityResource(changed);
        return resolved;
    }
}

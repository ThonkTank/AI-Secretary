package de.thonktank.autosecretary.domain.model;

import java.util.*;

/** Immutable editor-owned values from the original coherent read, retained across session recovery. */
public final class FlowGraphBaseline {
    /** Versioned, length-prefixed semantic values; this is an equality token, not a graph to execute. */
    public final String definition;
    public final Map<String, CapacityResource> resources;

    public FlowGraphBaseline(String definition, List<CapacityResource> resources) {
        this.definition = definition;
        Map<String, CapacityResource> indexed = new LinkedHashMap<>();
        for (var resource : resources)
            if (indexed.put(resource.id, resource) != null)
                throw new IllegalArgumentException("Duplicate baseline resource");
        this.resources = Collections.unmodifiableMap(indexed);
    }

    public static FlowGraphBaseline capture(Task task, List<TaskStepTemplate> steps,
            FlowGraphDefinition graph, List<CapacityResource> resources) {
        return new FlowGraphBaseline(task == null ? null : definition(task, steps, graph), resources);
    }

    public static String definition(Task task, List<TaskStepTemplate> steps, FlowGraphDefinition definition) {
        if (definition == null) {
            Values values = new Values();
            values.add("task-edit-1", task.id.value, task.kind, task.title, steps.size());
            for (var step : steps)
                values.add(step.id, step.text, step.weekdayMask, step.intervalDays, step.activationKind);
            return values.toString();
        }
        Map<String, TaskStepTemplate> indexed = new HashMap<>();
        for (var step : steps) indexed.put(step.id, step);
        Values values = new Values();
        values.add("flow-edit-1", task.id.value, task.title);
        values.add(definition.graph.stepIds.size());
        for (String id : definition.graph.stepIds) {
            var step = indexed.get(id);
            var wait = definition.nodes.get(id).waitAfter;
            values.add(id, step.text, step.weekdayMask, step.intervalDays,
                    step.activationKind, wait.mode, wait.defaultDelayMillis);
        }
        links(values, definition.graph.links);
        List<String> leases = new ArrayList<>();
        for (var lease : definition.leases) {
            Values entry = new Values();
            entry.add(lease.id, lease.resourceId, lease.acquireStepId, lease.releaseStepId,
                    lease.units, lease.releaseAfterWait);
            leases.add(entry.toString());
        }
        values.sorted(leases);
        return values.toString();
    }

    /** Null when a new identity would have to be allocated, so replay uses its receipt instead. */
    public static String desired(FlowGraphEdit edit) {
        if (edit.taskId == null) return null;
        Values values = new Values();
        values.add("flow-edit-1", edit.taskId.value, edit.name);
        values.add(edit.steps.size());
        Map<String, String> ids = new HashMap<>();
        for (int i = 0; i < edit.steps.size(); i++) {
            var step = edit.steps.get(i);
            if (step.id == null) return null;
            String key = edit.graph.stepIds.get(i);
            ids.put(key, step.id);
            var wait = edit.waits.get(key);
            boolean root = edit.graph.isRoot(key);
            values.add(step.id, step.text, root ? step.weekdayMask : 0, root ? step.intervalDays : 0,
                    root ? StepActivationKind.SCHEDULED : StepActivationKind.FOLLOW_UP,
                    wait.mode, wait.defaultDelayMillis);
        }
        List<FlowTileGraph.Link> links = new ArrayList<>();
        for (var link : edit.graph.links) links.add(new FlowTileGraph.Link(ids.get(link.source), ids.get(link.target)));
        links(values, links);
        Map<String, String> resources = new HashMap<>();
        for (var resource : edit.resources) resources.put(resource.key, resource.persistedId);
        List<String> leases = new ArrayList<>();
        for (var binding : edit.bindings) {
            var lease = binding.lease;
            String resource = resources.get(lease.resourceKey);
            if (lease.persistedId == null || resource == null) return null;
            Values entry = new Values();
            entry.add(lease.persistedId, resource, ids.get(lease.acquireStepId), ids.get(lease.releaseStepId),
                    lease.units, binding.releaseAfterWait);
            leases.add(entry.toString());
        }
        values.sorted(leases);
        return values.toString();
    }

    private static void links(Values values, List<FlowTileGraph.Link> graphLinks) {
        List<String> links = new ArrayList<>();
        for (var link : graphLinks) {
            Values entry = new Values();
            entry.add(link.source, link.target);
            links.add(entry.toString());
        }
        values.sorted(links);
    }

    @Override public boolean equals(Object other) {
        return other instanceof FlowGraphBaseline baseline && Objects.equals(definition, baseline.definition)
                && resources.equals(baseline.resources);
    }

    @Override public int hashCode() { return Objects.hash(definition, resources); }

    private static final class Values {
        private final StringBuilder text = new StringBuilder();
        void add(Object... values) {
            for (Object value : values) {
                String field = Objects.requireNonNull(value).toString();
                text.append(field.length()).append(':').append(field);
            }
        }
        void sorted(List<String> values) {
            Collections.sort(values);
            add(values.size());
            for (String value : values) add(value);
        }
        @Override public String toString() { return text.toString(); }
    }
}

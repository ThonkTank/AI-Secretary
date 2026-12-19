package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import java.util.*;

/** Loads one coherent editor revision, including the shared capacity catalog. */
public final class LoadFlowGraph {
    private final CatalogRepository tasks;
    private final StepTemplateReader steps;
    private final CapacityCatalog resources;
    private final FlowGraphDefinitionRepository graphs;
    private final TransactionRunner transactions;

    public LoadFlowGraph(CatalogRepository tasks, StepTemplateReader steps, CapacityCatalog resources,
                         FlowGraphDefinitionRepository graphs, TransactionRunner transactions) {
        this.tasks = tasks; this.steps = steps; this.resources = resources;
        this.graphs = graphs; this.transactions = transactions;
    }

    public Setup execute(TaskId id) {
        return transactions.inTransaction(() -> {
            if (id == null) return new Setup(null, Collections.emptyList(), null, resources.capacityResources());
            Task task = tasks.findTask(id);
            if (task == null || task.kind != TaskKind.FLOW) throw new IllegalArgumentException("Ablauf existiert nicht mehr");
            List<TaskStepTemplate> templates = steps.templates(id);
            return new Setup(task, templates, graphs.loadDefinition(id, templates), resources.capacityResources());
        });
    }

    public static final class Setup {
        public final Task task;
        public final List<TaskStepTemplate> steps;
        public final FlowGraphDefinition definition;
        public final List<CapacityResource> resources;

        private Setup(Task task, List<TaskStepTemplate> steps, FlowGraphDefinition definition, List<CapacityResource> resources) {
            this.task = task;
            this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
            this.definition = definition;
            this.resources = Collections.unmodifiableList(new ArrayList<>(resources));
        }
    }
}

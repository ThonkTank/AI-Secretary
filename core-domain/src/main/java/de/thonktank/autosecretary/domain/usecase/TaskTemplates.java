package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Writes reusable steps inside the definition transaction. Existing executions own their snapshots. */
final class TaskTemplates {
    private TaskTemplates() {}

    static void insert(StepTemplateRepository steps, TaskId owner, List<TaskStepDefinition> definitions, IdGenerator ids) {
        List<TaskStepTemplate> additions = new ArrayList<>(definitions.size());
        for (var step : definitions) additions.add(template(owner, identify(step, ids)));
        if (!additions.isEmpty()) steps.insertTemplates(additions);
    }

    /** Returns the final identities in draft order for edges, waits and resource bindings. */
    static List<TaskStepDefinition> edit(StepTemplateRepository steps, TaskId owner, List<TaskStepTemplate> existing,
                                         List<TaskStepDefinition> draft, IdGenerator ids) {
        Map<String, TaskStepTemplate> remaining = new LinkedHashMap<>();
        for (var step : existing) remaining.put(step.id, step);
        List<TaskStepDefinition> resolved = new ArrayList<>(draft.size());
        List<TaskStepTemplate> additions = new ArrayList<>();
        List<TaskStepTemplate> updates = new ArrayList<>();
        for (var request : draft) {
            var step = identify(request, ids);
            resolved.add(step);
            if (request.id == null) {
                additions.add(template(owner, step));
            } else {
                var old = remaining.remove(step.id);
                if (old == null)
                    throw new IllegalArgumentException("Schrittvorlage existiert nicht mehr: " + step.id);
                if (!old.definition().equals(step)) updates.add(template(owner, step));
            }
        }
        // Insert first so a colliding new ID cannot replace even a template removed by this edit.
        if (!additions.isEmpty()) steps.insertTemplates(additions);
        if (!updates.isEmpty()) steps.updateTemplates(updates);
        if (!remaining.isEmpty()) steps.deleteTemplates(new ArrayList<>(remaining.keySet()));
        return resolved;
    }

    private static TaskStepDefinition identify(TaskStepDefinition step, IdGenerator ids) {
        return step.id == null ? step.withIdentity(ids.nextId(), step.position) : step;
    }

    private static TaskStepTemplate template(TaskId owner, TaskStepDefinition step) {
        return new TaskStepTemplate(step.id, owner, step.position, step.text, step.weekdayMask,
                step.intervalDays, step.prescription, step.note, step.activationKind);
    }
}

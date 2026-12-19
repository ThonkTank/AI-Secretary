package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import java.util.List;

/** Reusable definitions in position order, independent of running executions. */
public interface StepTemplateReader {
    List<TaskStepTemplate> templates(TaskId taskId);
    List<TaskStepTemplate> allTemplates();
    List<TaskStepTemplate> templatesFor(List<TaskId> taskIds);
}

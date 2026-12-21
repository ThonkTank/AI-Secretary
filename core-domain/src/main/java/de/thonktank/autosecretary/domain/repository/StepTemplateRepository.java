package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import java.util.List;

/** Definition changes in the caller’s transaction. */
public interface StepTemplateRepository extends StepTemplateReader {
    void insertTemplates(List<TaskStepTemplate> steps);
    void updateTemplates(List<TaskStepTemplate> steps);
    /** Caller owns the transaction spanning all SQLite batches. */
    void deleteTemplates(List<String> ids);
    int nextTemplatePosition(TaskId taskId);
    void compactTemplatePositions(TaskId taskId);
}

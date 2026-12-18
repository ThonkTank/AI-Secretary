package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.FlowGraphDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Graph definitions and the explicit flow type, independent from running snapshots. */
public interface FlowGraphDefinitionRepository {
    boolean isFlowTask(TaskId taskId);
    FlowGraphDefinition find(TaskId taskId);
    /** Complete ordered templates of known FLOW tasks read in the same transaction. */
    Map<TaskId, FlowGraphDefinition> loadDefinitions(Map<TaskId, List<TaskStepTemplate>> templates);
    default FlowGraphDefinition loadDefinition(TaskId id, List<TaskStepTemplate> templates) {
        return loadDefinitions(Collections.singletonMap(id, templates)).get(id);
    }
    void rememberDelay(TaskId taskId, String stepId, long expectedDefault, Long chosen);
    /** Marks even a one-node definition as FLOW; caller includes task/steps/resources in its transaction. */
    void replace(FlowGraphDefinition definition);
    /** Durable result for one editor save attempt, including process death after commit. */
    TaskId findSaveResult(String requestKey);
    void recordSaveResult(String requestKey, TaskId taskId);
}

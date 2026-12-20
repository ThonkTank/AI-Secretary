package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.FlowGraphDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import java.util.List;

/** Graph definitions and the explicit flow type, independent from running snapshots. */
public interface FlowGraphDefinitionRepository {
    FlowGraphDefinition find(TaskId taskId);
    /** Complete ordered templates of one FLOW task read in the same transaction. */
    FlowGraphDefinition loadDefinition(TaskId id, List<TaskStepTemplate> templates);
    void rememberDelay(TaskId taskId, String stepId, long expectedDefault, Long chosen);
    /** Compare with the live definition read before editing templates in this transaction.
     * A null predecessor establishes a FLOW, including a single node without edges. */
    void save(FlowGraphDefinition previous, FlowGraphDefinition definition);
    /** Durable result for one editor save attempt, including process death after commit. */
    TaskId findSaveResult(String requestKey);
    void recordSaveResult(String requestKey, TaskId taskId);
}

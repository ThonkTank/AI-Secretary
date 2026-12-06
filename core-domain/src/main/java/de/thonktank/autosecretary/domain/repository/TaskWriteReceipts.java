package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import java.util.List;

/** Successful task/step writes and their ordered task-creation results, retained after deletion. */
public interface TaskWriteReceipts {
    enum Scope { EDITOR_CREATE, EDITOR_UPDATE, AGENT_PROPOSAL, TODAY_STEP_ADD }

    /** Null means no commit. An empty result represents a committed write without created task IDs. */
    List<TaskId> find(Scope scope, String requestId);
    void record(Scope scope, String requestId, List<TaskId> created);
}

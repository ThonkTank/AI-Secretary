package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.TaskId;
import java.util.List;

/** Successful task writes and their ordered creation results, retained after deletion. */
public interface TaskWriteReceipts {
    enum Scope { EDITOR_CREATE, EDITOR_UPDATE, AGENT_PROPOSAL }

    /** Null means no commit. An empty result represents a committed write without creations. */
    List<TaskId> find(Scope scope, String requestId);
    void record(Scope scope, String requestId, List<TaskId> created);
}

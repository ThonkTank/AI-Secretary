package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.Task;

/** Only the archive, condition status and completion history belong to settlement and undo. */
public interface CompletionCatalog extends TaskReader {
    void updateCompletion(Task task);
}

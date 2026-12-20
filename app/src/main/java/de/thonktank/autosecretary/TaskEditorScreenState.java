package de.thonktank.autosecretary;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.PendingRequests;

import java.util.List;

/** Atomic editor state: the complete draft/navigation model and ordered host work. */
public final class TaskEditorScreenState {
    public final EditorUiState content;
    public final PendingRequests<TaskEditorRequest> requests;
    /** Transient input identity, independent from the persisted Bundle format. */
    public final long inputGeneration;

    public TaskEditorScreenState(EditorUiState content,
                                 List<TaskEditorRequest> requests) {
        this(content, requests, 0L);
    }

    public TaskEditorScreenState(EditorUiState content,
                                 List<TaskEditorRequest> requests, long inputGeneration) {
        if (content == null || requests == null)
            throw new IllegalArgumentException("Complete editor screen state is required");
        this.content = content;
        this.requests = PendingRequests.copyOf(requests);
        this.inputGeneration = inputGeneration;
    }

    TaskEditorScreenState withContent(EditorUiState value, long generation) {
        return new TaskEditorScreenState(value, requests, generation);
    }

    @Nullable public TaskEditorRequest firstRequest() {
        return requests.first();
    }

    TaskEditorScreenState withRequests(PendingRequests<TaskEditorRequest> value) {
        return requests == value ? this : new TaskEditorScreenState(content, value, inputGeneration);
    }
}

package de.thonktank.autosecretary;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.PendingRequests;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory;

import java.util.List;

/** Atomic editor state: the complete draft/navigation model and ordered host work. */
public final class TaskEditorScreenState {
    public final EditorUiState content;
    public final PendingRequests<TaskEditorRequest> requests;
    /** Transient input identity, independent from the persisted Bundle format. */
    public final long inputGeneration;
    @Nullable public final TaskCalendar calendar;
    @Nullable public final LoadTaskHistory.History history;
    public final boolean canUndo;

    public TaskEditorScreenState(EditorUiState content,
                                 List<TaskEditorRequest> requests) {
        this(content, requests, 0L);
    }

    public TaskEditorScreenState(EditorUiState content,
                                 List<TaskEditorRequest> requests, long inputGeneration) {
        this(content, requests, inputGeneration, null, null, false);
    }

    public TaskEditorScreenState(EditorUiState content, List<TaskEditorRequest> requests, long inputGeneration,
                                 TaskCalendar calendar, LoadTaskHistory.History history, boolean canUndo) {
        if (content == null || requests == null)
            throw new IllegalArgumentException("Complete editor screen state is required");
        this.content = content;
        this.requests = PendingRequests.copyOf(requests);
        this.inputGeneration = inputGeneration;
        this.calendar = calendar;
        this.history = history;
        this.canUndo = canUndo;
    }

    TaskEditorScreenState withContent(EditorUiState value, long generation) {
        return new TaskEditorScreenState(value, requests, generation);
    }

    TaskEditorScreenState edited(EditorUiState value, long generation, boolean undo) {
        if (generation != inputGeneration || !value.open) return withContent(value, generation);
        return new TaskEditorScreenState(value, requests, generation, calendar, history, undo);
    }

    @Nullable public TaskEditorRequest firstRequest() {
        return requests.first();
    }

    TaskEditorScreenState withRequests(PendingRequests<TaskEditorRequest> value) {
        return requests == value ? this : new TaskEditorScreenState(content, value, inputGeneration,
                calendar, history, canUndo);
    }
}

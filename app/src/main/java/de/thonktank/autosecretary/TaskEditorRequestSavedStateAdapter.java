package de.thonktank.autosecretary;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.presentation.SavedRequests;

/** Explicit Bundle boundary for pending editor host requests. */
final class TaskEditorRequestSavedStateAdapter extends SavedRequests<TaskEditorRequest> {
    private static final String MESSAGE = "message";

    TaskEditorRequestSavedStateAdapter(SavedStateHandle state) {
        super(state, "editor_requests", "editor_request_sequence", "task-editor:");
    }

    @Override protected void write(Bundle item, TaskEditorRequest request) {
        item.putString(MESSAGE, request.message);
        item.putString("flowTaskId", request.flowTaskId);
        item.putBoolean("notice", request.notice);
    }

    @Override protected TaskEditorRequest read(String id, Bundle item) {
        return new TaskEditorRequest(id, item.getString(MESSAGE),
                item.getString("flowTaskId"), item.getBoolean("notice"));
    }
}

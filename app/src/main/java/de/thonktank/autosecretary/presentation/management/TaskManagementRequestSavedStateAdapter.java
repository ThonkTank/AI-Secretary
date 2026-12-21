package de.thonktank.autosecretary.presentation.management;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.presentation.SavedRequests;

/** Explicit Bundle boundary for pending management host requests. */
final class TaskManagementRequestSavedStateAdapter extends SavedRequests<TaskManagementRequest> {
    private static final String KIND = "kind";
    private static final String MESSAGE = "message";
    private static final String TASK_ID = "task_id";
    private static final String TITLE = "title";

    TaskManagementRequestSavedStateAdapter(SavedStateHandle state) {
        super(state, "all_tasks_requests", "all_tasks_request_sequence", "all-tasks:");
    }

    @Override protected void write(Bundle item, TaskManagementRequest request) {
        item.putString(KIND, request.kind.name());
        item.putString(MESSAGE, request.message);
        item.putString(TASK_ID, request.taskId == null ? null : request.taskId.value);
        item.putString(TITLE, request.title);
    }

    @Override protected TaskManagementRequest read(String id, Bundle item) {
        return TaskManagementRequest.restore(id,
                TaskManagementRequest.Kind.valueOf(item.getString(KIND)),
                item.getString(MESSAGE), item.getString(TASK_ID),
                item.getString(TITLE));
    }
}

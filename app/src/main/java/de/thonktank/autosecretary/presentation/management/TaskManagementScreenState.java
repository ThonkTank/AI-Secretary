package de.thonktank.autosecretary.presentation.management;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.PendingRequests;

import java.util.List;

/** Atomic management-screen state: render model and ordered confirmable host work. */
public final class TaskManagementScreenState {
    public final TaskManagementUiState content;
    public final PendingRequests<TaskManagementRequest> requests;

    public TaskManagementScreenState(TaskManagementUiState content, List<TaskManagementRequest> requests) {
        if (content == null || requests == null)
            throw new IllegalArgumentException("Complete screen state is required");
        this.content = content;
        this.requests = PendingRequests.copyOf(requests);
    }

    public TaskManagementScreenState withContent(TaskManagementUiState value) {
        return new TaskManagementScreenState(value, requests);
    }

    @Nullable public TaskManagementRequest firstRequest() {
        return requests.first();
    }

    TaskManagementScreenState withRequests(PendingRequests<TaskManagementRequest> value) {
        return requests == value ? this : new TaskManagementScreenState(content, value);
    }
}

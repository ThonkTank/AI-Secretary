package de.thonktank.autosecretary.presentation.management;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Atomic management-screen state: render model and ordered confirmable host work. */
public final class TaskManagementScreenState {
    public final TaskManagementUiState content;
    /** Initial catalog read has not yet published a result or failure. */
    public final boolean catalogLoading;
    public final List<TaskManagementRequest> requests;

    public TaskManagementScreenState(TaskManagementUiState content, List<TaskManagementRequest> requests) {
        this(content, requests, false);
    }

    private TaskManagementScreenState(TaskManagementUiState content, List<TaskManagementRequest> requests,
                                      boolean catalogLoading) {
        if (content == null || requests == null)
            throw new IllegalArgumentException("Complete screen state is required");
        this.content = content;
        this.catalogLoading = catalogLoading;
        this.requests = Collections.unmodifiableList(new ArrayList<>(requests));
    }

    public TaskManagementScreenState withContent(TaskManagementUiState value) {
        return new TaskManagementScreenState(value, requests, catalogLoading);
    }

    public TaskManagementScreenState withCatalogLoading(boolean value) {
        return value == catalogLoading ? this : new TaskManagementScreenState(content, requests, value);
    }

    public TaskManagementScreenState enqueue(TaskManagementRequest value) {
        for (TaskManagementRequest request : requests) if (request.sameWorkAs(value)) return this;
        ArrayList<TaskManagementRequest> next = new ArrayList<>(requests);
        next.add(value);
        return new TaskManagementScreenState(content, next, catalogLoading);
    }

    public TaskManagementScreenState acknowledge(String id) {
        ArrayList<TaskManagementRequest> next = new ArrayList<>(requests.size());
        for (TaskManagementRequest request : requests) if (!request.id.equals(id)) next.add(request);
        if (next.size() == requests.size()) return this;
        return new TaskManagementScreenState(content, next, catalogLoading);
    }

    @Nullable public TaskManagementRequest request(String id) {
        for (TaskManagementRequest request : requests) if (request.id.equals(id)) return request;
        return null;
    }

    @Nullable public TaskManagementRequest firstRequest() {
        return requests.isEmpty() ? null : requests.get(0);
    }
}

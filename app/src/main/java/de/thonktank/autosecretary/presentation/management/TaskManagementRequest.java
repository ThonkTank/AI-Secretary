package de.thonktank.autosecretary.presentation.management;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.HostRequest;

import de.thonktank.autosecretary.domain.model.TaskId;
import java.util.Objects;

/** Confirmable host work carried in screen state instead of a consumable event. */
public final class TaskManagementRequest extends HostRequest<TaskManagementRequest> {
    public enum Kind { ERROR, INFO, CONFIRM_DELETE }

    public final Kind kind;
    @Nullable public final String message;
    @Nullable public final TaskId taskId;
    @Nullable public final String title;

    private TaskManagementRequest(String id, Kind kind, @Nullable String message,
                            @Nullable TaskId taskId, @Nullable String title) {
        super(id);
        if (kind == null)
            throw new IllegalArgumentException("Request identity and kind are required");
        this.kind = kind;
        this.message = message;
        this.taskId = taskId;
        this.title = title;
    }

    static TaskManagementRequest message(String id, Kind kind, String message) {
        if (kind != Kind.ERROR && kind != Kind.INFO)
            throw new IllegalArgumentException("A message request needs a message kind");
        return new TaskManagementRequest(id, kind, required(message), null, null);
    }

    static TaskManagementRequest confirmDelete(String id, TaskId taskId, String title) {
        return new TaskManagementRequest(id, Kind.CONFIRM_DELETE, null, required(taskId),
                required(title));
    }

    static TaskManagementRequest restore(String id, Kind kind, @Nullable String message,
                                   @Nullable String taskId, @Nullable String title) {
        if (kind == Kind.ERROR || kind == Kind.INFO) return message(id, kind, message);
        TaskId restoredTask = TaskId.of(taskId);
        if (kind == Kind.CONFIRM_DELETE) return confirmDelete(id, restoredTask, title);
        throw new IllegalArgumentException("Unsupported request kind " + kind);
    }

    @Override public boolean sameWorkAs(TaskManagementRequest other) {
        return other != null && kind == other.kind && Objects.equals(message, other.message)
                && Objects.equals(taskId, other.taskId) && Objects.equals(title, other.title);
    }

    private static <T> T required(T value) {
        if (value == null) throw new IllegalArgumentException("Request value is required");
        return value;
    }
}

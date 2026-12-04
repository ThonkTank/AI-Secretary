package de.thonktank.autosecretary.presentation.management;

import android.os.Bundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Explicit Bundle boundary for pending management host requests. */
final class TaskManagementRequestSavedStateAdapter {
    private static final String ITEMS = "items";
    private static final String ID = "id";
    private static final String KIND = "kind";
    private static final String MESSAGE = "message";
    private static final String TASK_ID = "task_id";
    private static final String TITLE = "title";
    Bundle encode(List<TaskManagementRequest> requests) {
        Bundle result = new Bundle();
        ArrayList<Bundle> items = new ArrayList<>(requests.size());
        for (TaskManagementRequest request : requests) {
            Bundle item = new Bundle();
            item.putString(ID, request.id);
            item.putString(KIND, request.kind.name());
            item.putString(MESSAGE, request.message);
            item.putString(TASK_ID, request.taskId == null ? null : request.taskId.value);
            item.putString(TITLE, request.title);
            items.add(item);
        }
        result.putParcelableArrayList(ITEMS, items);
        return result;
    }

    @SuppressWarnings("deprecation")
    List<TaskManagementRequest> decode(Bundle saved) {
        if (saved == null) return Collections.emptyList();
        ArrayList<Bundle> items = saved.getParcelableArrayList(ITEMS);
        if (items == null || items.isEmpty()) return Collections.emptyList();
        ArrayList<TaskManagementRequest> result = new ArrayList<>(items.size());
        for (Bundle item : items) {
            if (item == null) continue;
            try {
                result.add(TaskManagementRequest.restore(item.getString(ID),
                        TaskManagementRequest.Kind.valueOf(item.getString(KIND)),
                        item.getString(MESSAGE), item.getString(TASK_ID),
                        item.getString(TITLE)));
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // A malformed old/process snapshot must not prevent the screen from opening.
            }
        }
        return result;
    }
}

package de.thonktank.autosecretary.presentation.management;

import android.os.Bundle;
import de.thonktank.autosecretary.presentation.tasklist.TaskListSavedControls;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;

/** The management checkpoint owns its display mode and expanded catalog cards. */
public final class TaskManagementSavedStateAdapter {
    public Bundle encode(TaskManagementPresentationState presentation) {
        Bundle value = new Bundle();
        value.putString("mode", presentation.mode.name());
        value.putStringArrayList("expanded_cards", new ArrayList<>(presentation.expandedCardKeys));
        return value;
    }

    public TaskManagementPresentationState decode(Bundle value) {
        if (value == null) return TaskManagementPresentationState.defaults();
        ArrayList<String> expanded = value.getStringArrayList("expanded_cards");
        TaskManagementUiState.Mode mode;
        try {
            mode = TaskManagementUiState.Mode.valueOf(value.getString("mode", "LIST"));
        } catch (IllegalArgumentException | NullPointerException ignored) {
            mode = TaskManagementUiState.Mode.LIST;
        }
        return new TaskManagementPresentationState(TaskListSavedControls.filter(value), mode,
                expanded == null ? Collections.emptySet() : new LinkedHashSet<>(expanded),
                TaskListSavedControls.order(value));
    }
}

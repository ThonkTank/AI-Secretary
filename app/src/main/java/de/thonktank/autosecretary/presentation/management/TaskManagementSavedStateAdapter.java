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
        value.putInt("sort_weekday", presentation.sortWeekday);
        value.putStringArrayList("expanded_cards", new ArrayList<>(presentation.expandedCardKeys));
        return value;
    }

    public TaskManagementPresentationState decode(Bundle value) {
        return decode(value, null);
    }

    /** The new local key (including zero) wins over both historical checkpoints. */
    public TaskManagementPresentationState decode(Bundle value, Integer sharedLegacyWeekday) {
        if (value == null) value = new Bundle();
        Integer legacy = sharedLegacyWeekday != null ? sharedLegacyWeekday
                : TaskListSavedControls.legacyWeekday(value);
        int weekday = value.containsKey("sort_weekday") ? value.getInt("sort_weekday")
                : legacy == null ? 0 : legacy;
        ArrayList<String> expanded = value.getStringArrayList("expanded_cards");
        TaskManagementUiState.Mode mode;
        try {
            mode = TaskManagementUiState.Mode.valueOf(value.getString("mode", "LIST"));
        } catch (IllegalArgumentException | NullPointerException ignored) {
            mode = TaskManagementUiState.Mode.LIST;
        }
        return new TaskManagementPresentationState(TaskListSavedControls.filter(value), mode,
                expanded == null ? Collections.emptySet() : new LinkedHashSet<>(expanded),
                TaskListSavedControls.order(value), weekday);
    }
}

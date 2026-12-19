package de.thonktank.autosecretary.presentation.tasklist;

import android.os.Bundle;
import androidx.annotation.Nullable;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;

/** Also reads the filter fields formerly stored alongside the management mode and expanded cards. */
public final class TaskListSavedControls {
    public static Bundle encode(TaskListFilter filter, @Nullable Boolean priorityOrder) {
        Bundle value = new Bundle();
        if (priorityOrder != null) value.putBoolean("priorityOrder", priorityOrder);
        value.putString("query", filter.query);
        value.putString("status", filter.status.name());
        ArrayList<String> slots = new ArrayList<>();
        for (TaskSlot slot : filter.slots) slots.add(slot.name());
        value.putStringArrayList("slots", slots);
        ArrayList<String> recurrences = new ArrayList<>();
        for (Recurrence recurrence : filter.recurrences) recurrences.add(recurrence.name());
        value.putStringArrayList("recurrences", recurrences);
        return value;
    }

    public static TaskListFilter filter(@Nullable Bundle value) {
        if (value == null) return TaskListFilter.defaults();
        Set<TaskSlot> slots = decodeEnums(TaskSlot.class, value.getStringArrayList("slots"));
        Set<Recurrence> recurrences = decodeEnums(
                Recurrence.class, value.getStringArrayList("recurrences"));
        return new TaskListFilter(value.getString("query", ""),
                enumValue(TaskListFilter.Status.class, value.getString("status"),
                        TaskListFilter.Status.ACTIVE), slots, recurrences);
    }

    /** Read only the historical shared weekday before rewriting the shared checkpoint. */
    @Nullable public static Integer legacyWeekday(@Nullable Bundle value) {
        return value != null && value.containsKey("weekday") ? value.getInt("weekday") : null;
    }

    @Nullable public static Boolean order(@Nullable Bundle value) {
        return value != null && value.containsKey("priorityOrder") ? value.getBoolean("priorityOrder") : null;
    }

    private static <T extends Enum<T>> Set<T> decodeEnums(Class<T> type,
                                                           ArrayList<String> stored) {
        Set<T> result = EnumSet.noneOf(type);
        if (stored == null) return result;
        for (String value : stored) {
            T decoded = enumValue(type, value, null);
            if (decoded != null) result.add(decoded);
        }
        return result;
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, String value, T fallback) {
        if (value == null) return fallback;
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException ignored) { return fallback; }
    }

    private TaskListSavedControls() {}
}

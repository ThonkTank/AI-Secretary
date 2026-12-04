package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import de.thonktank.autosecretary.presentation.tasklist.TaskListSavedControls;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TaskManagementSavedStateAdapterTest {
    private final TaskManagementSavedStateAdapter adapter = new TaskManagementSavedStateAdapter();

    @Test public void roundTripPreservesOnlyPresentationState() {
        String cardKey = TaskListCatalog.cardKey("task", TaskSlot.EVENING);
        TaskListFilter filter = new TaskListFilter("Gym", TaskListFilter.Status.ALL,
                EnumSet.of(TaskSlot.MORNING, TaskSlot.EVENING),
                EnumSet.of(Recurrence.DAILY, Recurrence.WEEKDAYS), 4);
        TaskManagementPresentationState expected = new TaskManagementPresentationState(filter,
                TaskManagementUiState.Mode.LIST, Collections.singleton(cardKey));

        Bundle encoded = adapter.encode(expected);
        TaskManagementPresentationState restored = adapter.decode(encoded);

        assertEquals(expected.mode, restored.mode);
        assertEquals(expected.expandedCardKeys, restored.expandedCardKeys);
        assertEquals(filter, TaskListSavedControls.filter(TaskListSavedControls.encode(filter, null)));
        assertEquals(new HashSet<>(Arrays.asList("mode", "expanded_cards")),
                encoded.keySet());
        assertFalse(encoded.containsKey("expanded"));
        assertFalse(encoded.containsKey("dropdown"));
        assertFalse(encoded.containsKey("drag"));
    }

    @Test public void explicitDayOrderSurvivesRecreation() {
        TaskManagementPresentationState state = TaskManagementPresentationState.defaults().withPriorityOrder(false);
        assertEquals(Boolean.FALSE, TaskListSavedControls.order(TaskListSavedControls.encode(state.filter, state.priorityOrder)));
        assertEquals(null, adapter.decode(new Bundle()).priorityOrder);
    }

    @Test public void legacyTaskExpansionKeyIsDeliberatelyIgnored() {
        Bundle legacy = new Bundle();
        legacy.putStringArrayList("expanded", new ArrayList<>(Collections.singleton("task")));
        legacy.putBoolean("filters_expanded", false);

        TaskManagementPresentationState restored = adapter.decode(legacy);

        assertTrue(restored.expandedCardKeys.isEmpty());
        assertEquals(TaskManagementUiState.Mode.LIST, restored.mode);
    }

    @Test public void sortModeNormalizesRestoredStatusToActive() {
        Bundle stored = new Bundle();
        stored.putString("status", TaskListFilter.Status.ARCHIVED.name());
        stored.putString("mode", TaskManagementUiState.Mode.SORT.name());

        TaskManagementPresentationState restored = adapter.decode(stored);

        assertEquals(TaskListFilter.Status.ACTIVE, restored.filter.status);
        assertEquals(TaskManagementUiState.Mode.SORT, restored.mode);
    }
}

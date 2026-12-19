package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;

import de.thonktank.autosecretary.domain.model.TaskSlot;

import org.junit.Test;

import java.time.LocalTime;

public final class TaskEditorDefaultSlotTest {
    @Test public void onceUsesOneSelectablePlacementWithoutRecurringMask() {
        var state = EditorUiState.create(TaskSlot.MORNING);
        var today = java.time.LocalDate.of(2026, 12, 19);
        state = de.thonktank.autosecretary.editor.TaskEditorStateReducer.reduce(state,
                TaskEditorAction.recurrence(de.thonktank.autosecretary.domain.model.Recurrence.ONCE), today).state;
        state = de.thonktank.autosecretary.editor.TaskEditorStateReducer.reduce(state,
                TaskEditorAction.toggleTime(de.thonktank.autosecretary.domain.model.TimeOfDay.EVENING), today).state;
        assertEquals(TaskSlot.EVENING, state.draft.slot);
        assertEquals(0, state.draft.timeOfDayMask);
    }

    @Test public void newEditorChoosesAContextualDaySlot() {
        assertEquals(TaskSlot.MORNING, TaskEditorViewModel.defaultSlot(LocalTime.of(7, 30)));
        assertEquals(TaskSlot.MIDDAY, TaskEditorViewModel.defaultSlot(LocalTime.of(12, 0)));
        assertEquals(TaskSlot.EVENING, TaskEditorViewModel.defaultSlot(LocalTime.of(18, 0)));
        assertEquals(TaskSlot.LATER, TaskEditorViewModel.defaultSlot(LocalTime.of(22, 0)));
    }

    @Test public void contextualDaySlotChangesAtExactBoundaries() {
        assertEquals(TaskSlot.MORNING, TaskEditorViewModel.defaultSlot(LocalTime.MIDNIGHT));
        assertEquals(TaskSlot.MORNING, TaskEditorViewModel.defaultSlot(LocalTime.of(10, 59, 59)));
        assertEquals(TaskSlot.MIDDAY, TaskEditorViewModel.defaultSlot(LocalTime.of(11, 0)));
        assertEquals(TaskSlot.MIDDAY, TaskEditorViewModel.defaultSlot(LocalTime.of(16, 59, 59)));
        assertEquals(TaskSlot.EVENING, TaskEditorViewModel.defaultSlot(LocalTime.of(17, 0)));
        assertEquals(TaskSlot.EVENING, TaskEditorViewModel.defaultSlot(LocalTime.of(20, 59, 59)));
        assertEquals(TaskSlot.LATER, TaskEditorViewModel.defaultSlot(LocalTime.of(21, 0)));
        assertEquals(TaskSlot.LATER, TaskEditorViewModel.defaultSlot(LocalTime.MAX));
    }
}

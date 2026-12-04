package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import de.thonktank.autosecretary.*;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;

public final class TaskManagementUiStateTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 17);

    @Test public void presentationOwnsModeAndExpansionByValue() {
        String cardKey = TaskListCatalog.cardKey("gym", TaskSlot.MORNING);
        TaskManagementPresentationState first = TaskManagementPresentationState.defaults()
                .withFilter(TaskListFilter.defaults().withQuery("Gym"))
                .toggleExpanded(cardKey);
        TaskManagementPresentationState same = new TaskManagementPresentationState(
                TaskListFilter.defaults().withQuery("Gym"), TaskManagementUiState.Mode.LIST,
                Collections.singleton(cardKey));

        assertEquals(first, same);
        assertEquals(first.hashCode(), same.hashCode());
        assertFalse(first.expandedCardKeys.isEmpty());
    }

    @Test public void searchAndFiltersInspectTaskAndNestedStepText() {
        TaskCatalog catalog = catalog();
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog)
                .withQuery("kniebeugen");

        assertEquals(2, state.tasks.size());
        assertEquals("gym", state.tasks.get(0).task.id.value);
        assertEquals(TaskSlot.MORNING, state.tasks.get(0).slot);
        assertEquals(TaskSlot.EVENING, state.tasks.get(1).slot);
        assertTrue(state.tasks.stream().allMatch(value -> value.searchExpanded));

        state = state.withQuery("").withSlots(EnumSet.of(TaskSlot.EVENING))
                .withRecurrences(EnumSet.of(Recurrence.DAILY));
        assertEquals(1, state.tasks.size());
        assertEquals("gym", state.tasks.get(0).task.id.value);
    }

    @Test public void scheduleRepeatsMultiTimeTasksAndAppliesAbstractWeekdayRules() {
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog())
                .withMode(TaskManagementUiState.Mode.SORT);

        assertEquals(3, state.schedule.size());
        assertEquals(TaskSlot.MORNING, state.schedule.get(0).slot);
        assertEquals(TaskSlot.EVENING, state.schedule.get(2).slot);

        state = state.withWeekday(2);
        assertEquals(2, state.schedule.size());
        assertTrue(state.schedule.stream().allMatch(value -> value.taskId.equals("gym")));

        state = state.withWeekday(1);
        assertEquals(3, state.schedule.size());
    }

    @Test public void archiveIsHiddenByDefaultAndReadablyFilterable() {
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog());
        assertEquals(3, state.tasks.size());
        state = state.withStatus(TaskListFilter.Status.ARCHIVED);
        assertEquals(1, state.tasks.size());
        assertTrue(state.tasks.get(0).archived);
        assertTrue(state.schedule.isEmpty());
    }

    @Test public void placementCardsExpandIndependentlyAndCountAgainstStatusPool() {
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog());

        assertEquals(3, state.taskPoolSize);
        assertEquals(3, state.tasks.size());
        state = state.toggleExpanded(TaskListCatalog.cardKey("gym", TaskSlot.EVENING));

        assertTrue(state.tasks.stream().filter(value -> value.task.id.value.equals("gym"))
                .anyMatch(value -> value.slot == TaskSlot.EVENING && value.expanded));
        assertTrue(state.tasks.stream().filter(value -> value.task.id.value.equals("gym"))
                .anyMatch(value -> value.slot == TaskSlot.MORNING && !value.expanded));
    }

    @Test public void searchDoesNotInspectTaskOrStepNotes() {
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog())
                .withQuery("Training");
        assertTrue(state.tasks.isEmpty());

        state = TaskManagementUiState.empty().withCatalog(catalog()).withQuery("tief");
        assertTrue(state.tasks.isEmpty());
    }

    @Test public void filterAxesUseOrInternallyAndAndAcrossStatusSearchAndAxes() {
        TaskManagementUiState state = TaskManagementUiState.empty().withCatalog(catalog())
                .withStatus(TaskListFilter.Status.ALL)
                .withSlots(EnumSet.of(TaskSlot.MORNING, TaskSlot.MIDDAY))
                .withRecurrences(EnumSet.of(Recurrence.DAILY, Recurrence.WEEKDAYS));

        assertEquals(2, state.tasks.size());
        assertTrue(state.tasks.stream().anyMatch(value -> value.task.id.value.equals("gym")
                && value.slot == TaskSlot.MORNING));
        assertTrue(state.tasks.stream().anyMatch(value -> value.task.id.value.equals("weekday")
                && value.slot == TaskSlot.MIDDAY));

        state = state.withQuery("kniebeugen");
        assertEquals(1, state.tasks.size());
        assertEquals("gym", state.tasks.get(0).task.id.value);

        state = TaskManagementUiState.empty().withCatalog(catalog())
                .withStatus(TaskListFilter.Status.ARCHIVED)
                .withSlots(EnumSet.of(TaskSlot.LATER))
                .withRecurrences(EnumSet.of(Recurrence.ONCE))
                .withQuery("alt");
        assertEquals(1, state.tasks.size());
        assertEquals("archive", state.tasks.get(0).task.id.value);
    }

    private static TaskCatalog catalog() {
        Task gym = Task.restore(TaskId.of("gym"), "Gym", Recurrence.DAILY, 1, 0,
                false, "", false, false, MONDAY, null, null, MONDAY, 1_024, false, 45,
                de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "Training");
        Task weekday = Task.restore(TaskId.of("weekday"), "Büro", Recurrence.WEEKDAYS,
                1, 1, false, "", false, false, MONDAY, null, null, MONDAY, 2_048,
                false, null,
                de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "");
        Task archived = Task.restore(TaskId.of("archive"), "Alt", Recurrence.ONCE,
                1, 0, false, "", false, true, null, MONDAY, MONDAY, null, 3_072,
                true, null,
                de.thonktank.autosecretary.domain.model.TaskBoundKind.FOREVER,
                null, null, null, null, "");
        return new TaskCatalog(Arrays.asList(
                new TaskCatalog.Item(gym, Collections.singletonList(
                        de.thonktank.autosecretary.testing.StepTestFixtures.template("s1", gym.id, 0, "Kniebeugen", 0,
                                StepAmount.none(), "tief")), Arrays.asList(
                        new TaskScheduleEntry("gm", gym.id, TaskSlot.MORNING, 1_024),
                        new TaskScheduleEntry("ge", gym.id, TaskSlot.EVENING, 1_024))),
                new TaskCatalog.Item(weekday, Collections.emptyList(), Collections.singletonList(
                        new TaskScheduleEntry("wm", weekday.id, TaskSlot.MIDDAY, 1_024))),
                new TaskCatalog.Item(archived, Collections.emptyList(), Collections.singletonList(
                        new TaskScheduleEntry("al", archived.id, TaskSlot.LATER, 1_024)))));
    }

}

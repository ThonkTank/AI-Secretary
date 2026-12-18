package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;

import org.junit.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class DomainModelTest {
    @Test public void taskAndDefinitionValidateTheTrimmedTitleWithoutTruncating() {
        String limit = "x".repeat(118) + "🚀";
        TaskDefinition definition = TaskDefinition.basic(" " + limit + " ", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of());
        assertEquals(limit, definition.title);
        Task task = Task.create(TaskId.of("title"), definition, LocalDate.of(2026, 8, 15), 1L);
        assertEquals(limit, task.edit(" " + limit + " ", 1L).title);
        for (String invalid : Arrays.asList(null, "   ", limit + "x")) {
            assertThrows(IllegalArgumentException.class, () -> TaskDefinition.basic(
                    invalid, TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of()));
            assertThrows(IllegalArgumentException.class, () -> task.edit(invalid, 1L));
        }
    }

    @Test public void slotsHaveTheEstablishedDayOrder() {
        assertEquals(0, TaskSlot.MORNING.rank);
        assertEquals(1, TaskSlot.MIDDAY.rank);
        assertEquals(2, TaskSlot.EVENING.rank);
        assertEquals(3, TaskSlot.LATER.rank);
    }

    @Test public void taskScheduleRejectsDuplicateIdsAndTaskSlotPlacements() {
        TaskId first = TaskId.of("first");
        TaskId second = TaskId.of("second");
        TaskScheduleEntry morning = new TaskScheduleEntry(
                "placement", first, TaskSlot.MORNING, 1_024L);

        assertThrows(IllegalArgumentException.class, () -> new TaskSchedule(Arrays.asList(
                morning,
                new TaskScheduleEntry("placement", second, TaskSlot.MIDDAY, 1_024L))));
        assertThrows(IllegalArgumentException.class, () -> new TaskSchedule(Arrays.asList(
                morning,
                new TaskScheduleEntry("other", first, TaskSlot.MORNING, 2_048L))));
    }

    @Test public void scheduleRanksBreakTiesByEntryIdAndRestartForEachSlot() {
        TaskId first = TaskId.of("first");
        TaskId second = TaskId.of("second");
        TaskSchedule schedule = new TaskSchedule(List.of(
                new TaskScheduleEntry("b", first, TaskSlot.MORNING, 42),
                new TaskScheduleEntry("a", second, TaskSlot.MORNING, 42),
                new TaskScheduleEntry("c", first, TaskSlot.EVENING, 42)));

        assertEquals(java.util.Map.of(second, 1, first, 2), schedule.ranks(TaskSlot.MORNING));
        assertEquals(java.util.Map.of(first, 1), schedule.ranks(TaskSlot.EVENING));
        assertThrows(UnsupportedOperationException.class, () -> schedule.ranks(TaskSlot.MORNING).clear());
    }

    @Test public void taskScheduleOwnsPrimaryPlacementAndDeterministicMoveOrdering() {
        TaskId first = TaskId.of("first");
        TaskId second = TaskId.of("second");
        TaskSchedule schedule = new TaskSchedule(Arrays.asList(
                new TaskScheduleEntry("first-evening", first, TaskSlot.EVENING, 9_999L),
                new TaskScheduleEntry("second-morning", second, TaskSlot.MORNING, 9_999L),
                new TaskScheduleEntry("first-morning", first, TaskSlot.MORNING, 8_888L)));

        assertEquals("first-morning", schedule.primary(first).id);
        TaskSchedule.Mutation moved = schedule.move(
                "first-evening", TaskSlot.EVENING, null);
        assertEquals(Arrays.asList(1_024L), moved.schedule.placements(first).stream()
                .filter(value -> value.slot == TaskSlot.EVENING)
                .map(value -> value.displayOrder).collect(java.util.stream.Collectors.toList()));

        TaskSchedule.Mutation reordered = schedule.move(
                "second-morning", TaskSlot.MORNING, "first-morning");
        List<TaskScheduleEntry> morning = new java.util.ArrayList<>();
        for (TaskScheduleEntry entry : reordered.schedule.entries())
            if (entry.slot == TaskSlot.MORNING) morning.add(entry);
        assertEquals(Arrays.asList("second-morning", "first-morning"), morning.stream()
                .map(value -> value.id).collect(java.util.stream.Collectors.toList()));
        assertEquals(Arrays.asList(1_024L, 2_048L), morning.stream()
                .map(value -> value.displayOrder).collect(java.util.stream.Collectors.toList()));
    }

    @Test public void taskSlotsUseOnlyStableStorageCodes() {
        assertEquals(TaskSlot.MORNING, TaskSlot.fromStorage("MORNING"));
        assertThrows(IllegalArgumentException.class, () -> TaskSlot.fromStorage("Morgen"));
        assertThrows(IllegalArgumentException.class, () -> TaskSlot.fromStorage("unbekannt"));
        assertEquals("MIDDAY", TaskSlot.MIDDAY.storageCode);
    }

    @Test public void invalidDomainCombinationsAreRejectedAtCreation() {
        assertThrows(IllegalArgumentException.class, () -> Task.restore(
                TaskId.of("weekday"), "Routine", Recurrence.WEEKDAYS, 1, 0, false, "",
                false, false, LocalDate.of(2026, 8, 15), null, null,
                LocalDate.of(2026, 8, 15), 1_001_000L, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, ""));
        assertThrows(IllegalArgumentException.class, () -> Task.restore(
                TaskId.of("ongoing"), "Praktikum", Recurrence.ONCE, 1, 0, true, "",
                false, false, LocalDate.of(2026, 8, 15), null, null,
                LocalDate.of(2026, 8, 15), 4_001_000L, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, ""));
    }

    @Test public void repetitionProgressAcceptsZeroForSetsAndSingleValues() {
        OccurrenceStep sets = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence("sets", "occ", 0, "Kniebeugen", false,
                StepAmount.setsReps(2, 12), "", java.util.Collections.emptyList());
        OccurrenceStep first = sets.recordRepetitionResult(0);
        OccurrenceStep second = first.recordRepetitionResult(999);
        OccurrenceStep single = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence("single", "occ", 1, "Liegestütze", false,
                StepAmount.repetitions(12), "", java.util.Collections.emptyList())
                .recordRepetitionResult(0);

        assertEquals(java.util.Arrays.asList(0, 999),
                second.repetitionProgress.repetitions());
        assertEquals(true, second.done);
        assertEquals(java.util.Collections.singletonList(0),
                single.repetitionProgress.repetitions());
        assertEquals(true, single.done);
        assertThrows(IllegalArgumentException.class, () -> first.recordRepetitionResult(1000));
    }

    @Test public void legacyRepetitionValuesAboveTheNewInputLimitRemainReadable() {
        OccurrenceStep legacy = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence("legacy", "occ", 0, "Beinpresse", false,
                StepAmount.setsReps(2, 12), "", Arrays.asList(1_200));

        assertEquals(Arrays.asList(1_200), legacy.repetitionProgress.repetitions());
    }

    @Test public void definitionRejectsInvalidTypedAmounts() {
        assertThrows(IllegalArgumentException.class, () -> new TaskDefinition("", null, TaskSlot.MORNING,
                Recurrence.ONCE, 2, 0, 0, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.emptyList()));
        assertThrows(IllegalArgumentException.class, () -> new TaskDefinition("Routine", null, TaskSlot.MORNING,
                Recurrence.WEEKDAYS, 2, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.emptyList()));
        TaskStepDefinition none = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Schritt", 0,
                StepAmount.none(), "Notiz");
        assertEquals(StepAmount.none(), none.prescription.amount);
        assertThrows(IllegalArgumentException.class, () -> de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "Schritt", 0, StepAmount.setsReps(0, 12), ""));
    }
}

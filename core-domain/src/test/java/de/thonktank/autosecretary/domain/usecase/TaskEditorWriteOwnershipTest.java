package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.TaskWriteReceipts;
import de.thonktank.autosecretary.testing.InMemoryExecutionRepository;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TaskEditorWriteOwnershipTest {
    private final InMemoryExecutionRepository data = new InMemoryExecutionRepository();
    private LocalDate day = LocalDate.of(2026, 12, 4);
    private final Clock clock = new Clock() {
        public LocalDate today() { return day; }
        public LocalTime time() { return LocalTime.NOON; }
    };
    private int sequence;
    private final IdGenerator ids = () -> "id-" + ++sequence;
    private final TaskDefinitions definitions = data.definitions(clock, ids);
    private final SaveTaskConfiguration save = new SaveTaskConfiguration(definitions,
            new TaskWriteReceipts() {
                private final Map<String, List<TaskId>> commits = new HashMap<>();
                public List<TaskId> find(Scope scope, String id) { return commits.get(scope.name() + id); }
                public void record(Scope scope, String id, List<TaskId> created) { commits.put(scope.name() + id, created); }
            });
    private final MaterializeDueOccurrences plan = new MaterializeDueOccurrences(data, data.steps,
            data.today, data.placements, data.flows, data.transactions, clock, ids);

    @Test public void targetedCatalogOrdersItsOwnRowsEvenWhenTheReaderReturnsAnImmutableSnapshot() {
        var first = definitions.create(bounded("A", 2));
        var second = definitions.create(bounded("B", 3));
        var catalog = new LoadTaskCatalog(data, data.stepTemplates, data.transactions);
        var selected = catalog.forIds(List.of(second, first));
        assertEquals(List.of(first, second), selected.items.stream().map(item -> item.task.id).toList());
    }

    @Test public void renamePreservesAnotherAuthorsAddedStepAndConsumedDateEvenAfterReplay() {
        TaskId id = definitions.create(bounded("Alt", 3));
        TaskDefinition base = read(id);
        TaskDefinition titleEdit = edit(base, "Neu", base.note, base.remainingCount, base.steps);
        var added = new ArrayList<>(base.steps);
        added.add(step(null, added.size(), "B"));
        definitions.update(id, edit(base, base.title, base.note, base.remainingCount, added));
        String secondId = read(id).steps.get(1).id;
        plan.execute();

        save.updateOnce("editor", id, base, titleEdit);
        assertEquals("Neu", read(id).title);
        assertEquals(Integer.valueOf(2), read(id).remainingCount);
        assertEquals(secondId, read(id).steps.get(1).id);
        data.deleteTask(id);
        save.updateOnce("editor", id, base, titleEdit);
        assertNull(data.findTask(id));
    }

    @Test public void overlappingEditsOfferBothChoicesAndDetectChangesDuringTheDecision() {
        TaskId id = definitions.create(bounded("Alt", 3));
        TaskDefinition base = read(id);
        TaskDefinition mine = edit(base, "Mein Titel", "Meine Notiz", 3, base.steps);
        definitions.update(id, edit(base, "Erste Änderung", "", 3, base.steps));
        TaskEditConflict first = assertThrows(TaskEditConflict.class, () -> save.updateOnce("edit", id, base, mine));
        assertEquals(Set.of(TaskEditConflict.Field.TITLE), first.fields);
        assertEquals("", read(id).note);
        assertFalse(save.alreadyUpdated("edit"));
        assertEquals("Meine Notiz", first.keepCurrent.note);

        definitions.update(id, edit(base, "Zweite Änderung", "", 3, base.steps));
        TaskEditConflict second = assertThrows(TaskEditConflict.class,
                () -> save.updateOnce("edit", id, first.current, first.keepDraft));
        assertEquals("Zweite Änderung", second.current.title);
        save.updateOnce("edit", id, second.current, second.keepCurrent);
        assertEquals("Zweite Änderung", read(id).title);
        assertEquals("Meine Notiz", read(id).note);
        assertTrue(save.alreadyUpdated("edit"));
    }

    @Test public void explicitlyRestoringADeletedTemplateCreatesANewIdentityAndPreservesExecution() {
        TaskId id = definitions.create(bounded("Aufgabe", 3));
        plan.execute();
        TaskDefinition base = read(id);
        String oldId = base.steps.get(0).id;
        String occurrenceId = data.today.openOccurrence(id).id;
        String executionId = data.steps.occurrenceSteps(occurrenceId).get(0).id;
        TaskDefinition mine = edit(base, base.title, "", 2, List.of(step(oldId, 0, "Neu")));
        definitions.update(id, edit(base, base.title, "", 2, List.of()));
        TaskEditConflict conflict = assertThrows(TaskEditConflict.class,
                () -> save.updateOnce("edit", id, base, mine));
        assertEquals(Set.of(TaskEditConflict.Field.STEPS), conflict.fields);
        assertTrue(read(id).steps.isEmpty());
        save.updateOnce("edit", id, conflict.current, conflict.keepDraft);
        assertNotEquals(oldId, read(id).steps.get(0).id);
        assertEquals("Neu", read(id).steps.get(0).text);
        assertEquals(executionId, data.steps.occurrenceSteps(occurrenceId).get(0).id);
    }

    @Test public void concurrentConsumptionRequiresAChoiceBeforeAnExplicitNewLimit() {
        TaskId id = definitions.create(bounded("Alt", 3));
        TaskDefinition base = read(id);
        TaskDefinition mine = edit(base, "Neu", "", 5, base.steps);
        plan.execute();
        TaskEditConflict conflict = assertThrows(TaskEditConflict.class,
                () -> save.updateOnce("edit", id, base, mine));
        assertEquals(Set.of(TaskEditConflict.Field.SCHEDULE), conflict.fields);
        assertEquals("Alt", read(id).title);
        assertEquals(Integer.valueOf(2), conflict.keepCurrent.remainingCount);
        save.updateOnce("edit", id, conflict.current, conflict.keepDraft);
        assertEquals(Integer.valueOf(5), read(id).remainingCount);
        assertEquals("Neu", read(id).title);
    }

    @Test public void exhaustionIsReadableAndRenamingDoesNotRestartTheSchedule() {
        TaskId id = definitions.create(bounded("Alt", 1));
        plan.execute();
        String occurrenceId = data.today.openOccurrence(id).id;
        TaskDefinition exhausted = read(id);
        var inventory = new LoadTaskCatalog(data, data.stepTemplates, data.transactions).execute();
        assertEquals(Integer.valueOf(0), AgentTaskSnapshot.from(inventory).get(0).definition.remainingCount);
        assertThrows(IllegalArgumentException.class, () -> definitions.create(exhausted));
        assertThrows(IllegalArgumentException.class, () -> AgentTaskOperation.create(exhausted));
        save.updateOnce("name", id, exhausted, edit(exhausted, "Neu", "", 0, exhausted.steps));
        plan.execute();
        assertNull(data.findTask(id).calendar.nextDueOn);
        assertEquals(occurrenceId, data.today.openOccurrence(id).id);

        day = day.plusDays(1); // The next two-day interval starts tomorrow.
        TaskDefinition live = read(id);
        save.updateOnce("extend", id, live, edit(live, live.title, "", 2, live.steps));
        assertEquals(day.plusDays(1), data.findTask(id).calendar.nextDueOn);
        plan.execute();
        assertEquals(Integer.valueOf(2), read(id).remainingCount);
        day = day.plusDays(1);
        plan.execute();
        plan.execute();
        assertEquals(Integer.valueOf(1), read(id).remainingCount);
    }

    @Test public void choicesPreserveStepCadencesWhenAnEditRacesWithSwitchingToOnce() {
        TaskId id = definitions.create(bounded("Alt", 3));
        TaskDefinition base = read(id);
        TaskStepDefinition old = base.steps.get(0);
        TaskStepDefinition cadence = new TaskStepDefinition(old.id, 0, old.text, 0, 3,
                old.prescription, old.note, old.activationKind);
        TaskDefinition mine = edit(base, "Neuer Titel", "", 4, List.of(cadence));
        definitions.update(id, new TaskDefinition("Alt", null, TaskSlot.MORNING, Recurrence.ONCE, 1, 0, 0,
                TaskBoundKind.FOREVER, null, null, null, null, "", List.of(old)));
        TaskEditConflict conflict = assertThrows(TaskEditConflict.class,
                () -> save.updateOnce("schedule", id, base, mine));
        assertEquals(Set.of(TaskEditConflict.Field.SCHEDULE, TaskEditConflict.Field.STEPS), conflict.fields);
        assertThrows(IllegalArgumentException.class, () -> TaskDefinitionMerge.resolve(
                conflict.keepDraft, conflict.keepCurrent, Set.of(TaskEditConflict.Field.STEPS)));
        TaskDefinition combined = TaskDefinitionMerge.resolve(conflict.keepDraft, conflict.keepCurrent,
                Set.of(TaskEditConflict.Field.SCHEDULE));
        assertEquals(Recurrence.INTERVAL, combined.recurrence);
        assertEquals(0, combined.steps.get(0).intervalDays);
        assertEquals(3, conflict.keepDraft.steps.get(0).intervalDays);
        assertEquals(0, conflict.keepCurrent.steps.get(0).intervalDays);
        assertEquals("Neuer Titel", conflict.keepCurrent.title);
    }

    @Test public void extensionUsesTheLastActualIntervalAfterChangingCadence() {
        TaskId id = definitions.create(bounded("Alt", 2));
        plan.execute();
        LocalDate anchor = day;
        day = anchor.plusDays(1);
        TaskDefinition base = read(id);
        TaskDefinition changedCadence = new TaskDefinition(base.title, null, TaskSlot.MORNING, Recurrence.INTERVAL,
                3, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 1, null, "", base.steps);
        save.updateOnce("cadence", id, base, changedCadence);
        plan.execute();
        assertNull(data.findTask(id).calendar.nextDueOn);
        TaskDefinition exhausted = read(id);
        assertEquals(day, data.today.lastPlannedOn(List.of(id)).get(id));
        save.updateOnce("new-limit", id, exhausted, edit(exhausted, exhausted.title, "", 2, exhausted.steps));
        assertEquals(day.plusDays(3), data.findTask(id).calendar.nextDueOn);
        assertEquals(anchor, data.findTask(id).calendar.cadenceAnchorOn);
    }

    private TaskDefinition read(TaskId id) {
        return new LoadTaskCatalog(data, data.stepTemplates, data.transactions).find(id).definition();
    }

    private static TaskDefinition bounded(String title, int count) {
        return new TaskDefinition(title, null, TaskSlot.MORNING, Recurrence.INTERVAL, 2, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, count, null,
                "", List.of(step(null, 0, "A")));
    }

    private static TaskStepDefinition step(String id, int position, String text) {
        return new TaskStepDefinition(id, position, text, 0, 0, StepPrescription.forAmount(StepAmount.none()),
                "", StepActivationKind.SCHEDULED);
    }

    private static TaskDefinition edit(TaskDefinition base, String title, String note, int count,
                                       List<TaskStepDefinition> steps) {
        return new TaskDefinition(title, base.estimatedMinutes, base.fallbackSlot, base.recurrence,
                base.intervalDays, base.weekdayMask, base.timeOfDayMask, base.boundKind, base.boundUntilOn,
                base.boundWeeks, count, base.deadlineOn, note, base.missedOccurrenceMode, steps);
    }
}

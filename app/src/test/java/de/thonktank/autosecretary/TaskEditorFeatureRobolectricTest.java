package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TaskEditorFeatureRobolectricTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 17);
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private SequenceIds ids;
    private MutableClock clock;

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        ids = new SequenceIds();
        clock = new MutableClock(TODAY);
    }

    @After public void tearDown() { database.close(); }

    @Test public void editingStepsWritesOnlyTheChangedAddedAndRemovedTemplates() {
        var definitions = repository.definitions(clock, ids);
        TaskId id = definitions.create(TaskDefinition.basic("Liste", TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, List.of("Bleibt", "Alt", "Entfällt")));
        var before = repository.stepTemplates.templates(id);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER unchanged BEFORE UPDATE ON task_steps WHEN OLD.position=0 "
                + "BEGIN SELECT RAISE(ABORT, 'unexpected template write'); END");
        var changed = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                before.get(1).id, 1, "Neu", 0, StepAmount.repetitions(5), "Notiz");
        var added = before.get(2).definition().withIdentity(null, 2);
        definitions.update(id, definition("Liste", Recurrence.DAILY, 0, TaskBoundKind.FOREVER, null,
                        List.of(before.get(0).definition(), changed, added)));
        var after = repository.stepTemplates.templates(id);
        assertEquals(3, after.size());
        assertEquals(before.get(0).definition(), after.get(0).definition());
        assertEquals(changed, after.get(1).definition());
        assertFalse(before.get(2).id.equals(after.get(2).id));
        assertEquals(added.withIdentity(after.get(2).id, 2), after.get(2).definition());
    }

    @Test public void multipleTimesMaterializeDistinctIdempotentOccurrencesAndRespectCount() {
        TaskDefinition definition = new TaskDefinition("Katze", 15, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.N_TIMES, null, null, 3, null, "", Collections.emptyList());
        repository.definitions(clock, ids).create(definition);
        MaterializeDueOccurrences materialize = new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids);
        materialize.execute(); materialize.execute();

        List<Occurrence> firstRound = repository.today.openOccurrences();
        assertEquals(2, firstRound.size());
        assertEquals(TaskSlot.MORNING, firstRound.get(0).slot);
        assertEquals(TaskSlot.EVENING, firstRound.get(1).slot);
        assertEquals(Integer.valueOf(1), repository.catalog.allTasks().get(0).calendar.remainingCount);
        assertEquals(2, repository.dashboard().execute(TODAY).tasks.size());

        Occurrence morning = repository.findOccurrence(repository.catalog.allTasks().get(0).id,
                TODAY, TaskSlot.MORNING);
        var complete = repository.execution(clock).occurrences;
        complete.completeOccurrence(morning.id);
        materialize.execute();
        assertEquals(morning.id, repository.findOccurrence(repository.catalog.allTasks().get(0).id,
                TODAY, TaskSlot.MORNING).id);
        assertEquals(1, database.occurrences().occurrencesByState("OPEN").size());
        assertEquals(1, repository.today.completedOccurrences(TODAY).size());
        complete.completeOccurrence(firstRound.get(1).id);
        var closed = repository.dashboard().execute(TODAY);
        assertTrue(closed.tasks.isEmpty());
        assertEquals(List.of(morning.id, firstRound.get(1).id),
                closed.history.stream().map(row -> row.occurrence.id).toList());
        assertEquals(25, repository.rewards.xp());
        assertEquals(TODAY.plusDays(1), repository.catalog.allTasks().get(0).calendar.nextDueOn);
    }

    @Test public void templateUpdateKeepsIdentityAndDoesNotMutateOpenSnapshot() {
        TaskStepDefinition original = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Alt", 0,
                StepAmount.setsReps(3, 12), "23 kg");
        TaskDefinition definition = definition("Training", Recurrence.DAILY, 0,
                TaskBoundKind.FOREVER, null, Collections.singletonList(original));
        var definitions = repository.definitions(clock, ids);
        definitions.create(definition);
        Task task = repository.catalog.allTasks().get(0);
        String stableId = repository.stepTemplates.templates(task.id).get(0).id;
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);

        TaskStepDefinition edited = de.thonktank.autosecretary.testing.StepTestFixtures.definition(stableId, 0, "Neu", 0,
                StepAmount.setsReps(4, 10), "25 kg");
        definitions.update(task.id,
                definition("Training neu", Recurrence.DAILY, 0, TaskBoundKind.FOREVER,
                        null, Collections.singletonList(edited)));

        TaskStepTemplate template = repository.stepTemplates.templates(task.id).get(0);
        OccurrenceStep snapshot = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertEquals(stableId, template.id);
        assertEquals(stableId, snapshot.sourceTemplateId);
        assertEquals("Neu", template.text);
        assertEquals("Alt", snapshot.text);
        assertEquals(3, ((StepAmount.SetsReps) snapshot.prescription.amount).sets);
        assertEquals("23 kg", snapshot.note);
    }

    @Test public void stepIntervalsStayAnchoredToTheFirstDueCalendarDay() {
        TaskStepDefinition always = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Immer", 0,
                StepAmount.none(), "");
        TaskStepDefinition everyOtherDay = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 1, "Intervall", 0, 2,
                StepAmount.none(), "");
        repository.definitions(clock, ids).create(definition(
                "Pflege", Recurrence.DAILY, 0, TaskBoundKind.FOREVER, null,
                Arrays.asList(always, everyOtherDay)));
        MaterializeDueOccurrences materialize = new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids);

        materialize.execute();
        assertEquals(2, repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).size());
        closeOpenOccurrence();

        clock.date = TODAY.plusDays(1);
        materialize.execute();
        assertEquals(1, repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).size());
        assertEquals("Immer", repository.steps.occurrenceSteps(
                repository.today.openOccurrences().get(0).id).get(0).text);
        closeOpenOccurrence();

        clock.date = TODAY.plusDays(2);
        materialize.execute();
        assertEquals(2, repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).size());
    }

    @Test public void cadenceAnchorSurvivesHistoryDeletionReloadAndDefinitionEdit() {
        TaskStepDefinition always = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Immer", 0,
                StepAmount.none(), "");
        TaskStepDefinition interval = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 1, "Intervall", 0, 2,
                StepAmount.none(), "");
        TaskDefinition original = definition("Pflege", Recurrence.DAILY, 0,
                TaskBoundKind.FOREVER, null, Arrays.asList(always, interval));
        repository.definitions(clock, ids).create(original);
        Task task = repository.catalog.allTasks().get(0);
        assertEquals(TODAY, task.calendar.cadenceAnchorOn);

        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        closeOpenOccurrence();
        database.getOpenHelper().getWritableDatabase().execSQL(
                "DELETE FROM occurrences WHERE taskId='" + task.id.value + "'");

        List<TaskStepTemplate> templates = repository.stepTemplates.templates(task.id);
        TaskDefinition edited = definition("Pflege bearbeitet", Recurrence.DAILY, 0,
                TaskBoundKind.FOREVER, null, Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(templates.get(0).id, 0, "Immer", 0,
                        StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(templates.get(1).id, 1, "Intervall", 0, 2,
                        StepAmount.none(), "")));
        repository.definitions(clock, ids).update(task.id, edited);
        repository = new RoomRepositoryFixture(database);
        assertEquals(TODAY, repository.catalog.findTask(task.id).calendar.cadenceAnchorOn);

        clock.date = TODAY.plusDays(1);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        assertEquals(1, repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).size());
        closeOpenOccurrence();
        clock.date = TODAY.plusDays(2);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        assertEquals(2, repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).size());
    }

    @Test public void activeStepIntervalWithoutPersistedAnchorFailsFast() {
        TaskId id = TaskId.of("missing-anchor");
        repository.catalog.insertTask(Task.restore(id, "Beschädigt", Recurrence.DAILY, 1, 0,
                false, "", false, false, TODAY, null, null, null, 1_024L, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, ""));
        repository.stepTemplates.insertTemplates(Collections.singletonList(de.thonktank.autosecretary.testing.StepTestFixtures.template(
                "interval", id, 0, "Intervall", 0, 2, StepAmount.none(), "")));
        repository.catalog.insertScheduleEntries(Collections.singletonList(new TaskScheduleEntry(
                "schedule", id, TaskSlot.MORNING, 1_024L)));

        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute());
        assertTrue(failure.getMessage().contains("missing-anchor"));
    }

    @Test public void changingIntervalLengthRecalculatesCursorButPreservesAnchor() {
        TaskDefinition everyThreeDays = new TaskDefinition("Intervall", null, TaskSlot.MORNING,
                Recurrence.INTERVAL, 3, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.emptyList());
        repository.definitions(clock, ids).create(everyThreeDays);
        Task task = repository.catalog.allTasks().get(0);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        assertEquals(TODAY.plusDays(3), repository.catalog.findTask(task.id).calendar.nextDueOn);

        clock.date = TODAY.plusDays(1);
        TaskDefinition everyFiveDays = new TaskDefinition("Intervall", null, TaskSlot.MORNING,
                Recurrence.INTERVAL, 5, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", Collections.emptyList());
        repository.definitions(clock, ids).update(task.id, everyFiveDays);

        Task updated = repository.catalog.findTask(task.id);
        assertEquals(TODAY.plusDays(1), updated.calendar.nextDueOn);
        assertEquals(TODAY, updated.calendar.cadenceAnchorOn);
    }

    private void closeOpenOccurrence() {
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        repository.execution(clock).occurrences.completeRemainingSteps(occurrence.id);
        repository.execution(clock).occurrences.completeOccurrence(occurrence.id);
    }

    @Test public void repetitionResultsSurviveReloadAndCorrectionsAdjustRewards() {
        int monday = 1;
        TaskStepDefinition mondayStep = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Beinpresse", monday,
                StepAmount.setsReps(3, 12), "23 kg, Sitz 5");
        repository.definitions(clock, ids).create(new TaskDefinition(
                "Training", 45, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null,
                "", Collections.singletonList(mondayStep)));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        var execution = repository.execution(clock);
        execution.steps.recordRepetitionResult(step.id, 10);
        execution.steps.recordRepetitionResult(step.id, 11);

        OccurrenceStep restored = new RoomRepositoryFixture(database).steps.findOccurrenceStep(step.id);
        assertEquals(Arrays.asList(10, 11), restored.repetitionProgress.repetitions());
        assertFalse(restored.done);
        assertEquals(-2, execution.steps.correctRepetitionResult(step.id, 0, 0).xp);
        assertEquals(Arrays.asList(0, 11),
                repository.steps.findOccurrenceStep(step.id).repetitionProgress.repetitions());
        assertThrows(IllegalArgumentException.class,
                () -> execution.steps.correctRepetitionResult(step.id, 0, 1_000));
        assertEquals(3, execution.steps.recordRepetitionResult(step.id, 12).xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(2, repository.rewards.combo(step.comboOwnerId).points);

        assertEquals(2, execution.steps.correctRepetitionResult(step.id, 0, 9).xp);
        OccurrenceStep editedDone = repository.steps.findOccurrenceStep(step.id);
        assertTrue(editedDone.done);
        assertEquals(Arrays.asList(9, 11, 12),
                editedDone.repetitionProgress.repetitions());
        assertEquals(9, vesselXp(occurrence.id));

        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(2, repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void detailedSetResultsReloadAndCorrectAsOneValue() {
        TaskStepDefinition exercise = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "Rudern", 0, StepAmount.setsReps(2, 12), "");
        repository.definitions(clock, ids).create(definition(
                "Training", Recurrence.DAILY, 0, TaskBoundKind.FOREVER, null,
                Collections.singletonList(exercise)));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        OccurrenceStep step = repository.steps.occurrenceSteps(
                repository.today.openOccurrences().get(0).id).get(0);
        ApplicationUseCaseComposition app = new ApplicationUseCaseComposition(
                database, clock, ids, ComboPolicySource.defaults());
        SetResult first = new SetResult(12);
        SetResult second = new SetResult(11);

        app.today.steps.recordSetResult(step.id, first);
        app.today.steps.recordSetResult(step.id, second);
        OccurrenceStep restored = new RoomRepositoryFixture(database).steps.findOccurrenceStep(step.id);

        assertEquals(Arrays.asList(first, second), restored.repetitionProgress.results);
        assertEquals(Arrays.asList(12, 11), restored.repetitionProgress.repetitions());
        SetResult corrected = new SetResult(10);
        app.today.steps.correctSetResult(step.id, 1, corrected);
        assertEquals(Arrays.asList(first, corrected), new RoomRepositoryFixture(database).steps
                .findOccurrenceStep(step.id).repetitionProgress.results);
    }

    private int vesselXp(String occurrenceId) {
        return repository.rewards.rewardBookings(occurrenceId).stream()
                .filter(value -> value.target
                        == de.thonktank.autosecretary.domain.model.RewardBooking.Target.VESSEL)
                .mapToInt(value -> value.xpDelta).sum();
    }

    @Test public void completeRemainingFillsMissingPlansAndNextStartsEmpty() {
        TaskStepDefinition exercise = de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Kniebeugen", 0,
                StepAmount.setsReps(3, 15), "");
        repository.definitions(clock, ids).create(definition(
                "Training", Recurrence.DAILY, 0, TaskBoundKind.FOREVER, null,
                Collections.singletonList(exercise)));
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        OccurrenceStep step = repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).get(0);
        repository.execution(clock).steps.recordRepetitionResult(step.id, 13);
        repository.execution(clock).occurrences.completeRemainingSteps(step.occurrenceId);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(Arrays.asList(13, 15, 15), repository.steps.findOccurrenceStep(step.id)
                .repetitionProgress.repetitions());
        assertEquals(de.thonktank.autosecretary.domain.model.RepetitionProgress.Completion
                        .RESULTS_COMPLETE,
                repository.steps.findOccurrenceStep(step.id).repetitionProgress.completion);

        repository.execution(clock).occurrences.completeOccurrence(step.occurrenceId);
        clock.date = TODAY.plusDays(1);
        new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids).execute();
        OccurrenceStep next = repository.steps.occurrenceSteps(repository.today.openOccurrences().get(0).id).get(0);
        assertTrue(next.repetitionProgress.repetitions().isEmpty());
        assertFalse(next.done);
    }

    private static TaskDefinition definition(String title, Recurrence recurrence, int weekdays,
                                             TaskBoundKind bound, LocalDate until,
                                             List<TaskStepDefinition> steps) {
        return new TaskDefinition(title, null, TaskSlot.MORNING, recurrence, 2, weekdays,
                recurrence == Recurrence.ONCE ? 0 : TimeOfDay.MORNING.bit, bound, until,
                bound == TaskBoundKind.FOR_WEEKS ? 2 : null,
                bound == TaskBoundKind.N_TIMES ? 2 : null, null, "", steps);
    }

    private static final class SequenceIds implements IdGenerator {
        private int value;
        @Override public String nextId() { return "feature-" + ++value; }
    }

    private static final class MutableClock implements Clock {
        private LocalDate date;
        private MutableClock(LocalDate date) { this.date = date; }
        @Override public LocalDate today() { return date; }
        @Override public LocalTime time() { return LocalTime.of(9, 40); }
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.steps.StepMoveRequest;
import de.thonktank.autosecretary.domain.steps.StepTransferResult;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.timer.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class TaskWritePathTest {
    private final LocalDate day = LocalDate.of(2026, 11, 30);
    private final Context context = ApplicationProvider.getApplicationContext();
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private int sequence;
    private boolean rejectAlarmCancellation;
    private long millis = 100_000;
    private final List<String> cancelled = new ArrayList<>();

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        app = new ApplicationUseCaseComposition(database, new Clock() {
            public LocalDate today() { return day; }
            public LocalTime time() { return LocalTime.NOON; }
        }, () -> "write-" + ++sequence, ComboPolicySource.defaults());
    }

    @After public void close() { database.close(); }

    @Test public void renameThroughEditorAndAgentPreservesOngoingCondition() {
        TaskId id = TaskId.of("condition");
        repository.catalog.insertTask(Task.restore(id, "Alt", Recurrence.DAILY, 1, 0,
                true, "Abnahme erfolgt", false, false, day, null, null, day, 1024L,
                false, null, TaskBoundKind.FOREVER, null, null, null, null, ""));
        repository.catalog.putScheduleEntries(List.of(new TaskScheduleEntry("morning", id, TaskSlot.MORNING, 1024)));
        TaskDefinition opened = app.catalog.loadAgentTaskCatalog.execute(List.of(id)).get(0).definition;
        app.catalog.saveTaskConfiguration.updateOnce("editor", id, opened, definition("Editor"));
        assertEquals("Abnahme erfolgt", app.catalog.loadTaskDetails.execute(id).condition);
        var snapshot = app.catalog.loadAgentTaskCatalog.execute(List.of(id)).get(0);
        var proposal = new AgentTaskChangeSet("proposal", "Umbenennen", List.of(
                AgentTaskOperation.update(id, snapshot.fingerprint, definition("Agent"))));
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        Task stored = repository.catalog.findTask(id);
        assertTrue(stored.ongoing);
        assertEquals("Abnahme erfolgt", stored.conditionText);
        assertEquals("Agent", stored.title);
        app.today.closeOngoing.execute(id);
        assertTrue(repository.catalog.findTask(id).conditionDone);
    }

    @Test public void agentCreateCannotTakeAnExistingStepTemplate() {
        TaskId source = app.catalog.create.execute(definition("Quelle"));
        var existing = app.catalog.loadAgentTaskCatalog.execute(List.of(source)).get(0);
        var proposal = new AgentTaskChangeSet("copy", "Kopie", List.of(AgentTaskOperation.create(existing.definition)));
        assertEquals(AgentTaskChangeResult.Status.REJECTED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        assertEquals(1, repository.catalog.allTasks().size());
        assertEquals(source, repository.steps.findTemplate(existing.definition.steps.get(0).id).taskId);
        assertThrows(IllegalArgumentException.class, () -> new TaskDefinition("Doppelt", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, 1, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(existing.definition.steps.get(0),
                        existing.definition.steps.get(0).withIdentity(existing.definition.steps.get(0).id, 1))));
    }

    @Test public void opaqueRepetitionArchiveSurvivesStepEditTransferAndToggle() {
        String stepId = openStep();
        String archive = " 07,?;älter ";
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE occurrence_steps SET actualRepetitions=? WHERE id=?", new Object[]{archive, stepId});
        var original = app.today.editStep.load(stepId).definition();
        var edited = new TaskStepDefinition(original.id, original.position, "Neu", original.weekdayMask,
                original.intervalDays, original.prescription, "Notiz", original.activationKind);
        app.today.editStep.save(stepId, original, edited);
        assertEquals("Neu", database.steps().occurrenceStep(stepId).text);
        TaskId target = app.catalog.create.execute(definition("Ziel"));
        app.today.materializeDue.execute();
        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED, app.catalog.moveTaskStep.execute(
                new StepMoveRequest(TaskStepId.of(original.id), target, Optional.empty())));
        assertEquals(repository.today.openOccurrence(target).id, database.steps().occurrenceStep(stepId).occurrenceId);
        new StepToggleCommand(app.today.toggleStep, timers()).execute(stepId, null);
        assertTrue(database.steps().occurrenceStep(stepId).done);
        assertEquals(archive, database.steps().occurrenceStep(stepId).legacyActualRepetitions);
        assertTrue(database.steps().repetitionResults(stepId).isEmpty());
    }

    @Test public void duplicateStepOrTaskInsertionPreservesArchivedPayloadAndStructuredResults() {
        String stepId = openStep();
        var original = app.today.editStep.load(stepId).definition();
        app.today.editStep.save(stepId, original, new TaskStepDefinition(original.id, original.position,
                original.text, original.weekdayMask, original.intervalDays,
                StepPrescription.forAmount(StepAmount.setsReps(2, 8)), original.note, original.activationKind));
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE occurrence_steps SET actualRepetitions=? WHERE id=?", new Object[]{"original", stepId});
        app.today.recordSetResult.execute(stepId, new SetResult(6));
        assertEquals("original", database.steps().occurrenceStep(stepId).legacyActualRepetitions);
        var existing = repository.steps.findOccurrenceStep(stepId);
        assertThrows(android.database.sqlite.SQLiteConstraintException.class,
                () -> repository.steps.insertOccurrenceSteps(List.of(existing)));
        Task parent = repository.catalog.findTask(repository.today.findOccurrence(existing.occurrenceId).taskId);
        assertThrows(android.database.sqlite.SQLiteConstraintException.class, () -> repository.catalog.insertTask(parent));
        assertEquals("original", database.steps().occurrenceStep(stepId).legacyActualRepetitions);
        assertEquals(List.of(6), repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
    }

    @Test public void coldWidgetToggleClearsBothStoredTimersAndCancelsTheirAlarms() {
        String stepId = openStep();
        TimerManager first = timers();
        first.start(stepId, "Schritt", TimerSession.Kind.REST, 20);
        first.start(stepId, "Schritt", TimerSession.Kind.DURATION, 30);
        List<String> scheduled = database.timers().forStep(stepId).stream().map(row -> row.id).toList();
        assertEquals(2, scheduled.size());
        TimerManager cold = timers();
        assertTrue(cold.snapshot().sessions.isEmpty());
        new TaskActionHandler(app.today, cold).handle(new Intent(TaskActionReceiver.TOGGLE_STEP)
                .putExtra(TaskActionReceiver.EXTRA_STEP_ID, stepId));
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(database.timers().forStep(stepId).isEmpty());
        assertTrue(cancelled.containsAll(scheduled));
        cold.start(stepId, "Veralteter Auftrag", TimerSession.Kind.DURATION, 10);
        assertTrue(database.timers().forStep(stepId).isEmpty());
    }

    @Test public void unsupportedTogglePreservesTimerOfAQuantitativeStep() {
        var step = new TaskStepDefinition(null, 0, "Sätze", 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "", StepActivationKind.SCHEDULED);
        var task = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, 1,
                TaskBoundKind.FOREVER, null, null, null, null, "", List.of(step));
        var id = app.catalog.create.execute(task);
        app.today.materializeDue.execute();
        String stepId = repository.steps.occurrenceSteps(repository.today.openOccurrence(id).id).get(0).id;
        TimerManager timers = timers();
        timers.start(stepId, "Satzpause", TimerSession.Kind.REST, 20);
        assertTrue(new StepToggleCommand(app.today.toggleStep, timers).execute(stepId, null).bookings.isEmpty());
        assertEquals(1, database.timers().forStep(stepId).size());
        assertTrue(cancelled.isEmpty());
    }

    @Test public void failedPlatformCancellationKeepsCommittedToggleSuccessful() {
        String stepId = openStep();
        TimerManager timers = timers();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        TimerSession obsolete = timers.snapshot().forStep(stepId);
        rejectAlarmCancellation = true;
        assertFalse(new StepToggleCommand(app.today.toggleStep, timers).execute(stepId, null).bookings.isEmpty());
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(database.timers().forStep(stepId).isEmpty());
        millis += 10_000;
        timers.finishIfDue(obsolete.id, obsolete.targetEpochMillis, null);
        assertNull(timers.snapshot().forStep(stepId));
    }

    @Test public void failedTimerDeleteRollsBackStepAndRewardAndRetainsAlarm() {
        String stepId = openStep();
        TimerManager timers = timers();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_timer_delete BEFORE DELETE ON timer_sessions "
                        + "BEGIN SELECT RAISE(ABORT,'test failure'); END");
        assertThrows(RuntimeException.class, () -> new StepToggleCommand(app.today.toggleStep, timers).execute(stepId, null));
        var stored = repository.steps.findOccurrenceStep(stepId);
        assertFalse(stored.done);
        assertTrue(repository.today.rewardBookings(stored.occurrenceId).isEmpty());
        assertEquals(1, database.timers().forStep(stepId).size());
        assertTrue(cancelled.isEmpty());
    }

    @Test public void lateAlarmCannotFinishPausedResumedOrReplacementSessions() {
        String stepId = openStep();
        TimerManager timers = timers();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        TimerSession first = timers.snapshot().forStep(stepId);
        timers.pause(first.id);
        millis += 10_000;
        timers.finishIfDue(first.id, first.targetEpochMillis, null);
        assertEquals("PAUSED", database.timers().find(first.id).state);
        timers.resume(first.id);
        TimerSession resumed = timers.snapshot().forStep(stepId);
        timers.finishIfDue(resumed.id, resumed.targetEpochMillis, null);
        assertEquals("RUNNING", database.timers().find(resumed.id).state);
        millis += 10_000;
        timers.finishIfDue(first.id, first.targetEpochMillis, null);
        assertEquals("RUNNING", database.timers().find(resumed.id).state);
        timers.reset(first.id);
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 1);
        TimerSession replacement = timers.snapshot().forStep(stepId);
        assertNotEquals(first.id, replacement.id);
        millis += 1_000;
        timers.finishIfDue(first.id, first.targetEpochMillis, null);
        assertEquals("RUNNING", database.timers().find(replacement.id).state);
        timers.finishIfDue(replacement.id, replacement.targetEpochMillis, null);
        timers.observeCompletion(replacement.id);
        timers.finishIfDue(replacement.id, replacement.targetEpochMillis, null);
        assertEquals("FINISHED", database.timers().find(replacement.id).state);
        assertTrue(database.timers().find(replacement.id).completionObserved);
    }

    private String openStep() {
        TaskId id = app.catalog.create.execute(definition("Test"));
        app.today.materializeDue.execute();
        return repository.steps.occurrenceSteps(repository.today.openOccurrence(id).id).get(0).id;
    }

    private static TaskDefinition definition(String title) {
        return TaskDefinition.basic(title, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Schritt"));
    }

    private TimerManager timers() {
        TimerScheduler scheduler = new TimerScheduler() {
            public boolean schedule(TimerSession session) { return true; }
            public void cancel(TimerSession session) {
                if (rejectAlarmCancellation) throw new SecurityException("injected alarm failure");
                cancelled.add(session.id);
            }
            public boolean exactAlarmsAvailable() { return true; }
        };
        TimerClock clock = new TimerClock() {
            public long elapsedRealtime() { return millis; }
            public long epochMillis() { return millis + 5_000; }
        };
        return new TimerManager(new RoomTimerSessionStore(database), scheduler,
                new TimerNotificationPublisher(context), clock, Runnable::run, new AndroidAppLogger());
    }
}

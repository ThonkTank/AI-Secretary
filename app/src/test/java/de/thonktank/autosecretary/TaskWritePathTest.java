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
@Config(sdk = 35)
public final class TaskWritePathTest {
    private LocalDate day = LocalDate.of(2026, 11, 30);
    private final Context context = ApplicationProvider.getApplicationContext();
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private TimerManager timers;
    private int sequence;
    private boolean rejectAlarmCancellation;
    private long millis = 100_000;
    private final List<String> cancelled = new ArrayList<>();

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        timers = timers();
        app = composition(timers);
    }

    private ApplicationUseCaseComposition composition(TimerManager owner) {
        return new ApplicationUseCaseComposition(database, new Clock() {
            public LocalDate today() { return day; }
            public LocalTime time() { return LocalTime.NOON; }
        }, new SystemMomentSource(), () -> "write-" + ++sequence, ComboPolicySource.defaults(), owner);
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
        app.today.toggleStep.execute(stepId, null);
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
        var coldApp = composition(cold);
        new TaskActionHandler(coldApp.today, coldApp.currentDay(() -> { })::prepare).handle(new Intent(TaskActionReceiver.TOGGLE_STEP)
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
        timers.start(stepId, "Satzpause", TimerSession.Kind.REST, 20);
        assertTrue(app.today.toggleStep.execute(stepId, null).bookings.isEmpty());
        assertEquals(1, database.timers().forStep(stepId).size());
        assertTrue(cancelled.isEmpty());
    }

    @Test public void openingQuantitativeStepFromWidgetDoesNotWriteResultsRewardsOrTimers() {
        var step = new TaskStepDefinition(null, 0, "Sätze", 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "", StepActivationKind.SCHEDULED);
        var task = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, 1,
                TaskBoundKind.FOREVER, null, null, null, null, "", List.of(step));
        var id = app.catalog.create.execute(task);
        app.today.materializeDue.execute();
        String occurrenceId = repository.today.openOccurrence(id).id;
        String stepId = repository.steps.occurrenceSteps(occurrenceId).get(0).id;
        app.today.recordSetResult.execute(stepId, new SetResult(6));
        timers.start(stepId, "Satzpause", TimerSession.Kind.REST, 20);
        var before = repository.today.rewardBookings(occurrenceId);
        TimerManager cold = timers();
        assertTrue(cold.snapshot().sessions.isEmpty());
        var mapped = new de.thonktank.autosecretary.widget.WidgetDashboardMapper(
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(context))
                .map(composition(cold).today.loadDashboard.execute(day), day);
        var model = new de.thonktank.autosecretary.widget.WidgetPresenter(context).present(
                new de.thonktank.autosecretary.widget.WidgetPresenter.CycleData(mapped,
                        new de.thonktank.autosecretary.calendar.CalendarResult.PermissionMissing(),
                        DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO)), WidgetSizeClassifier.Size.WIDE);
        var applied = new WidgetRemoteViewsFactory(context, new WidgetForestCache()).create(model)
                .apply(context, new android.widget.FrameLayout(context));
        org.robolectric.shadows.ShadowApplication shadow =
                org.robolectric.shadow.api.Shadow.extract(context);
        applied.findViewById(R.id.widget_step_dot_1).performClick();
        Intent launched = shadow.getNextStartedActivity();
        assertNotNull(launched);
        assertEquals(MainActivity.class.getName(), launched.getComponent().getClassName());
        assertFalse(shadow.getBroadcastIntents().stream().anyMatch(
                intent -> TaskActionReceiver.TOGGLE_STEP.equals(intent.getAction())));
        var stored = repository.steps.findOccurrenceStep(stepId);
        assertFalse(stored.done);
        assertEquals(List.of(6), stored.repetitionProgress.repetitions());
        assertEquals(before.size(), repository.today.rewardBookings(occurrenceId).size());
        assertEquals(1, database.timers().forStep(stepId).size());
        assertTrue(cancelled.isEmpty());
    }

    @Test public void failedPlatformCancellationKeepsCommittedToggleSuccessful() {
        String stepId = openStep();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        TimerSession obsolete = timers.snapshot().forStep(stepId);
        rejectAlarmCancellation = true;
        assertFalse(app.today.toggleStep.execute(stepId, null).bookings.isEmpty());
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(database.timers().forStep(stepId).isEmpty());
        millis += 10_000;
        timers.finishIfDue(obsolete.id, obsolete.targetEpochMillis, null);
        assertNull(timers.snapshot().forStep(stepId));
    }

    @Test public void failedTimerDeleteRollsBackStepAndRewardAndRetainsAlarm() {
        String stepId = openStep();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_timer_delete BEFORE DELETE ON timer_sessions "
                        + "BEGIN SELECT RAISE(ABORT,'test failure'); END");
        assertThrows(RuntimeException.class, () -> app.today.toggleStep.execute(stepId, null));
        var stored = repository.steps.findOccurrenceStep(stepId);
        assertFalse(stored.done);
        assertTrue(repository.today.rewardBookings(stored.occurrenceId).isEmpty());
        assertEquals(1, database.timers().forStep(stepId).size());
        assertTrue(cancelled.isEmpty());
    }

    @Test public void lateAlarmCannotFinishPausedResumedOrReplacementSessions() {
        String stepId = openStep();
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

    @Test public void visibleWidgetCompletionRemovesDurationAndRejectsLateAlarm() {
        var step = new TaskStepDefinition(null, 0, "Dehnen", 0, 0,
            StepPrescription.forAmount(StepAmount.duration(30)), "", StepActivationKind.SCHEDULED);
        var task = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, 1,
            TaskBoundKind.FOREVER, null, null, null, null, "", List.of(step));
        var taskId = app.catalog.create.execute(task);
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(taskId);
        String stepId = repository.steps.occurrenceSteps(occurrence.id).get(0).id;
        timers.start(stepId, "Dehnen", TimerSession.Kind.DURATION, 30);
        String timerId = database.timers().forStep(stepId).get(0).id;
        var data = new de.thonktank.autosecretary.widget.WidgetPresenter.CycleData(
            new de.thonktank.autosecretary.widget.WidgetDashboardMapper(
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(context))
                .map(app.today.loadDashboard.execute(day), day),
            new de.thonktank.autosecretary.calendar.CalendarResult.Success(List.of()),
            DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT));
        var ui = new de.thonktank.autosecretary.widget.WidgetPresenter(context)
            .present(data, WidgetSizeClassifier.Size.WIDE);
        assertEquals(de.thonktank.autosecretary.widget.WidgetUiModel.PrimaryAction.COMPLETE_OCCURRENCE, ui.primaryAction);
        assertEquals(occurrence.id, ui.primaryActionId);
        var applied = new WidgetRemoteViewsFactory(context, new WidgetForestCache()).create(ui)
            .apply(context, new android.widget.FrameLayout(context));
        var action = applied.<android.widget.TextView>findViewById(R.id.widget_action);
        assertEquals(android.view.View.VISIBLE, applied.findViewById(R.id.widget_action_target).getVisibility());
        assertEquals(context.getString(R.string.action_complete_rest), action.getText().toString());
        new TaskActionHandler(app.today, app.currentDay(() -> { })::prepare).handle(new Intent(TaskActionReceiver.COMPLETE)
            .putExtra(TaskActionReceiver.EXTRA_OCCURRENCE_ID, ui.primaryActionId));
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertNull(database.timers().find(timerId));
        assertTrue(cancelled.contains(timerId));
        millis += 30_000;
        timers.finishIfDue(timerId, null, null);
        assertNull(database.timers().find(timerId));
    }

    @Test public void quantitativeProgressKeepsTimerUntilFinalSetAndRepeatCannotRebook() {
        var occurrence = training();
        String step = repository.steps.occurrenceSteps(occurrence.id).get(0).id;
        String timer = startTimer(step);
        app.today.recordSetResult.execute(step, new SetResult(5));
        assertNotNull(database.timers().find(timer));
        app.today.correctSetResult.execute(step, 0, new SetResult(6));
        assertNotNull(database.timers().find(timer));
        app.today.recordSetResult.execute(step, new SetResult(8));
        assertNull(database.timers().find(timer));
        int bookings = repository.today.rewardBookings(occurrence.id).size();
        app.today.recordSetResult.execute(step, new SetResult(8));
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(List.of(timer), cancelled);
    }

    @Test public void balanceFromYesterdayRollsBackEveryStepAndTimerOnFailure() {
        var occurrence = training();
        var rows = repository.steps.occurrenceSteps(occurrence.id);
        String quantitative = rows.get(0).id;
        String other = rows.get(1).id;
        app.today.recordSetResult.execute(quantitative, new SetResult(4));
        String firstTimer = startTimer(quantitative);
        String otherTimer = startTimer(other);
        int before = repository.today.rewardBookings(occurrence.id).size();
        day = day.plusDays(1);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_harvest BEFORE INSERT ON reward_bookings WHEN NEW.target='HEAD' "
                        + "BEGIN SELECT RAISE(ABORT,'no harvest'); END");
        assertThrows(RuntimeException.class, () -> app.today.settlePreviousPartialOccurrences.execute());
        assertFalse(repository.steps.findOccurrenceStep(quantitative).done);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(before, repository.today.rewardBookings(occurrence.id).size());
        assertNotNull(database.timers().find(firstTimer));
        assertNotNull(database.timers().find(otherTimer));
        assertTrue(cancelled.isEmpty());
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_harvest");
        assertTrue(app.today.settlePreviousPartialOccurrences.execute());
        assertNull(database.timers().find(firstTimer));
        assertNull(database.timers().find(otherTimer));
        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        assertEquals(2, cancelled.size());
    }

    @Test public void completeRemainingAndEndDayKeepOnlyTheDeferredExecution() {
        var occurrence = training();
        var rows = repository.steps.occurrenceSteps(occurrence.id);
        String deferred = rows.get(0).id;
        String current = rows.get(1).id;
        String deferredTimer = startTimer(deferred);
        String currentTimer = startTimer(current);
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, deferred));
        assertFalse(app.today.completeRemainingSteps.execute(occurrence.id).bookings.isEmpty());
        assertNull(database.timers().find(currentTimer));
        assertNotNull(database.timers().find(deferredTimer));
        app.today.harvest.endForToday(occurrence.id, day);
        day = day.plusDays(1);
        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        app.today.materializeDue.execute();
        assertNotNull(database.timers().find(deferredTimer));
        app.today.finishStepForToday.execute(deferred);
        assertNull(database.timers().find(deferredTimer));
    }

    @Test public void endDaySkipsOneStepWhileAnotherKeepsItsTimerForTomorrow() {
        var occurrence = training();
        var rows = repository.steps.occurrenceSteps(occurrence.id);
        String deferred = rows.get(0).id;
        String skipped = rows.get(1).id;
        String deferredTimer = startTimer(deferred);
        String skippedTimer = startTimer(skipped);
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, deferred));
        app.today.harvest.endForToday(occurrence.id, day);
        assertNull(database.timers().find(skippedTimer));
        assertNotNull(database.timers().find(deferredTimer));
        timers.start(skipped, "Alter Auftrag", TimerSession.Kind.REST, 2);
        assertNull(timers.snapshot().forStep(skipped));
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
    }

    @Test public void coldRecoveryAndDirectAlarmRejectLegacyOrphansWithoutNotification() {
        for (boolean recoverFirst : List.of(false, true)) {
            String step = openStep();
            String timer = startTimer(step);
            database.getOpenHelper().getWritableDatabase().execSQL(
                    "UPDATE occurrence_steps SET done=1 WHERE id=?", new Object[]{step});
            millis += 31_000;
            TimerManager cold = timers();
            if (recoverFirst) cold.reconcile();
            cold.finishIfDue(timer, null, null);
            assertNull(database.timers().find(timer));
            assertNull(cold.snapshot().forStep(step));
            assertTrue(cancelled.contains(timer));
            assertEquals(0, context.getSystemService(android.app.NotificationManager.class)
                    .getActiveNotifications().length);
        }
    }

    @Test public void conditionClosureRemovesTimersEvenWhenOnlyTheOwnerCloses() {
        String step = openStep();
        String timer = startTimer(step);
        var occurrence = repository.today.findOccurrence(repository.steps.findOccurrenceStep(step).occurrenceId);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE tasks SET ongoing=1, conditionText='Freigabe' WHERE id=?",
                new Object[]{occurrence.taskId.value});
        app.today.closeOngoing.execute(occurrence.taskId);
        assertNull(database.timers().find(timer));
        assertTrue(repository.catalog.findTask(occurrence.taskId).conditionDone);
        assertTrue(cancelled.contains(timer));
    }

    @Test public void multiTaskAgentDeleteClearsTimersOnlyWhenTheConversationCommits() {
        var conversation = new de.thonktank.autosecretary.agent.RoomAgentConversationStore(database, app.transactions);
        List<TaskId> ids = new ArrayList<>();
        List<String> sessions = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String step = openStep();
            ids.add(repository.today.findOccurrence(repository.steps.findOccurrenceStep(step).occurrenceId).taskId);
            sessions.add(startTimer(step));
        }
        var operations = app.catalog.loadAgentTaskCatalog.execute(ids).stream()
                .map(task -> AgentTaskOperation.delete(task.id, task.fingerprint)).toList();
        var proposal = new AgentTaskChangeSet("deletions", "Beide entfernen", operations);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_receipt BEFORE INSERT ON task_write_receipts "
                + "BEGIN SELECT RAISE(ABORT,'receipt unavailable'); END");
        assertThrows(RuntimeException.class, () -> conversation.transact(
                () -> app.catalog.applyAgentTaskChangeSet.execute(proposal)));
        sql.execSQL("DROP TRIGGER reject_receipt");
        assertThrows(IllegalStateException.class, () -> conversation.transact(() -> {
            assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
            assertTrue(cancelled.isEmpty());
            throw new IllegalStateException("conversation write failed");
        }));
        for (TaskId id : ids) assertNotNull(repository.catalog.findTask(id));
        for (String id : sessions) assertNotNull(database.timers().find(id));
        assertTrue(cancelled.isEmpty());
        assertEquals(AgentTaskChangeResult.Status.APPLIED,
                conversation.transact(() -> app.catalog.applyAgentTaskChangeSet.execute(proposal)).status);
        for (TaskId id : ids) assertNull(repository.catalog.findTask(id));
        for (String id : sessions) assertNull(database.timers().find(id));
        assertTrue(cancelled.containsAll(sessions));
        assertEquals(2, cancelled.size());
        app.catalog.applyAgentTaskChangeSet.execute(proposal);
        assertEquals(2, cancelled.size());
    }

    @Test public void dayRolloverRetiresDurationOnMissedSourceAndPreservesCurrentStep() {
        String previousStep = openStep();
        String timer = startTimer(previousStep);
        day = day.plusDays(1);
        app.today.materializeDue.execute();
        assertNull(database.timers().find(timer));
        assertTrue(cancelled.contains(timer));
        var old = repository.today.findOccurrence(repository.steps.findOccurrenceStep(previousStep).occurrenceId);
        assertEquals(OccurrenceState.MISSED, old.state);
        String currentStep = repository.steps.occurrenceSteps(repository.today.openOccurrence(old.taskId).id).get(0).id;
        assertNotEquals(previousStep, currentStep);
        assertNotNull(database.timers().find(startTimer(currentStep)));
    }

    @Test public void currentDayPreparationRetiresOldTimerBeforeWakeAndKeepsNewTimer() {
        String previousStep = openStep();
        String previousTimer = startTimer(previousStep);
        String previousId = repository.steps.findOccurrenceStep(previousStep).occurrenceId;
        var previous = repository.today.findOccurrence(previousId);
        day = day.plusDays(1);
        var wakes = new java.util.concurrent.atomic.AtomicInteger();
        var preparation = app.currentDay(() -> {
            assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence(previousId).state);
            assertNull(database.timers().find(previousTimer));
            assertEquals(1L, cancelled.stream().filter(previousTimer::equals).count());
            wakes.incrementAndGet();
        });

        assertEquals(day, preparation.prepareDate());
        assertEquals(1, wakes.get());
        String currentStep = repository.steps.occurrenceSteps(
                repository.today.openOccurrence(previous.taskId).id).get(0).id;
        assertNotEquals(previousStep, currentStep);
        String currentTimer = startTimer(currentStep);
        assertEquals(day, preparation.readCurrent().date());
        assertEquals(2, wakes.get());
        assertNotNull(database.timers().find(currentTimer));
        assertFalse(cancelled.contains(currentTimer));
    }

    private Occurrence training() {
        var quantitative = new TaskStepDefinition(null, 0, "Sätze", 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "", StepActivationKind.SCHEDULED);
        var simple = definition("Pause").steps.get(0).withIdentity(null, 1);
        TaskId id = app.catalog.create.execute(new TaskDefinition("Training", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, 1, TaskBoundKind.FOREVER, null, null, null, null, "",
                List.of(quantitative, simple)));
        app.today.materializeDue.execute();
        return repository.today.openOccurrence(id);
    }

    private String startTimer(String stepId) {
        timers.start(stepId, "Timer", TimerSession.Kind.DURATION, 30);
        return timers.snapshot().forStep(stepId).id;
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

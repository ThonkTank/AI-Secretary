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
import de.thonktank.autosecretary.presentation.today.FocusStepRowUiModel;
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.ui.today.FocusStepRowView;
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
    private boolean rejectScheduling;
    private boolean inexact;
    private boolean rejectCapabilityCheck;
    private long millis = 100_000;
    private final List<String> cancelled = new ArrayList<>();

    private final List<String> timerReads = new ArrayList<>();
    private Thread measuredThread;

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (Thread.currentThread() == measuredThread && sql.startsWith("SELECT")
                            && (sql.contains("timer_sessions") || sql.contains("occurrence_steps")))
                        timerReads.add(sql);
                }, Runnable::run).build();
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
        assertEquals("Abnahme erfolgt", app.catalog.loadTaskCatalog.find(id).task.conditionText);
        var snapshot = app.catalog.loadAgentTaskCatalog.execute(List.of(id)).get(0);
        var proposal = new AgentTaskChangeSet("proposal", "Umbenennen", List.of(
                AgentTaskOperation.update(id, snapshot.fingerprint, definition("Agent"))));
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        Task stored = repository.catalog.findTask(id);
        assertTrue(stored.ongoing);
        assertEquals("Abnahme erfolgt", stored.conditionText);
        assertEquals("Agent", stored.title);
        app.today.occurrences.closeCondition(id);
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
        assertEquals(StepTransferResult.DEFINITION_AND_TODAY_MOVED, app.catalog.transferTaskSteps.execute(
                new StepMoveRequest(TaskStepId.of(original.id), target, Optional.empty())));
        assertEquals(repository.today.openOccurrence(target).id, database.steps().occurrenceStep(stepId).occurrenceId);
        app.today.steps.toggleStep(stepId, null);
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
        app.today.steps.recordSetResult(stepId, new SetResult(6));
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
        assertTrue(app.today.steps.toggleStep(stepId, null).bookings.isEmpty());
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
        app.today.steps.recordSetResult(stepId, new SetResult(6));
        timers.start(stepId, "Satzpause", TimerSession.Kind.REST, 20);
        var before = repository.today.rewardBookings(occurrenceId);
        var beforeTimer = new RoomTimerSessionStore(database).forStep(stepId).get(0);
        TimerManager cold = timers();
        assertTrue(cold.snapshot().sessions.isEmpty());
        var mapped = new de.thonktank.autosecretary.widget.WidgetDashboardMapper(
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(context))
                .map(composition(cold).today.loadDashboard.focus(day));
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
        assertEquals(before.stream().map(row -> row.id).toList(),
                repository.today.rewardBookings(occurrenceId).stream().map(row -> row.id).toList());
        assertEquals(List.of(beforeTimer), new RoomTimerSessionStore(database).forStep(stepId));
        assertTrue(cancelled.isEmpty());

        // A launcher can still hold an old PendingIntent after an update.
        var coldApp = composition(cold);
        new TaskActionHandler(coldApp.today, coldApp.currentDay(() -> { })::prepare)
                .handle(new Intent(TaskActionReceiver.TOGGLE_STEP)
                        .putExtra(TaskActionReceiver.EXTRA_STEP_ID, stepId));
        stored = repository.steps.findOccurrenceStep(stepId);
        assertFalse(stored.done);
        assertEquals(List.of(6), stored.repetitionProgress.repetitions());
        assertEquals(before.stream().map(row -> row.id).toList(),
                repository.today.rewardBookings(occurrenceId).stream().map(row -> row.id).toList());
        assertEquals(before.stream().mapToInt(row -> row.xpDelta).sum(),
                repository.today.rewardBookings(occurrenceId).stream().mapToInt(row -> row.xpDelta).sum());
        assertEquals(List.of(beforeTimer), new RoomTimerSessionStore(database).forStep(stepId));
        assertTrue(cancelled.isEmpty());
    }

    @Test public void durationStepWidgetToggleStillCompletesAndCancelsItsTimerOnce() {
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

        TimerManager cold = timers();
        var coldApp = composition(cold);
        var mapped = new de.thonktank.autosecretary.widget.WidgetDashboardMapper(
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(context))
                .map(coldApp.today.loadDashboard.focus(day));
        assertFalse(mapped.focus.steps.get(0).requiresApp);
        var ui = new de.thonktank.autosecretary.widget.WidgetPresenter(context).present(
                new de.thonktank.autosecretary.widget.WidgetPresenter.CycleData(mapped,
                        new de.thonktank.autosecretary.calendar.CalendarResult.PermissionMissing(),
                        DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO)), WidgetSizeClassifier.Size.WIDE);
        var applied = new WidgetRemoteViewsFactory(context, new WidgetForestCache()).create(ui)
                .apply(context, new android.widget.FrameLayout(context));
        org.robolectric.shadows.ShadowApplication shadow =
                org.robolectric.shadow.api.Shadow.extract(context);
        applied.findViewById(R.id.widget_step_dot_1).performClick();
        assertNull(shadow.getNextStartedActivity());
        var broadcast = shadow.getBroadcastIntents().stream()
                .filter(intent -> TaskActionReceiver.TOGGLE_STEP.equals(intent.getAction()))
                .reduce((first, last) -> last).orElseThrow();
        assertEquals(stepId, broadcast.getStringExtra(TaskActionReceiver.EXTRA_STEP_ID));
        new TaskActionHandler(coldApp.today, coldApp.currentDay(() -> { })::prepare).handle(broadcast);
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertNull(database.timers().find(timerId));
        assertEquals(1, java.util.Collections.frequency(cancelled, timerId));
    }

    @Test public void failedPlatformCancellationKeepsCommittedToggleSuccessful() {
        String stepId = openStep();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        TimerSession obsolete = timers.snapshot().forStep(stepId);
        rejectAlarmCancellation = true;
        assertFalse(app.today.steps.toggleStep(stepId, null).bookings.isEmpty());
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(database.timers().forStep(stepId).isEmpty());
        millis += 10_000;
        timers.finishIfDue(obsolete.id, obsolete.targetEpochMillis, null);
        assertNull(timers.snapshot().forStep(stepId));
    }

    @Test public void acceptedInexactAlarmIsNotRetriedOnForegroundRefresh() {
        inexact = true;
        String id = startTimer(openStep());
        timers.refreshCapabilities();
        assertEquals(List.of(id), scheduled);
    }

    @Test public void rejectedScheduleKeepsCountdownLiveAndRetriesOnlyWhileRunning() {
        String step = openStep();
        rejectScheduling = true;
        String id = startTimer(step);
        TimerSession started = timers.snapshot().forStep(step);
        assertEquals(started, new RoomTimerSessionStore(database).find(id));
        assertFalse(timers.snapshot().recoveryPending(started));
        millis += 5_000;
        assertEquals(25_000, started.remainingAt(millis));
        rejectScheduling = false;
        timers.refreshCapabilities();
        timers.refreshCapabilities();
        assertEquals(List.of(id), scheduled);
        assertEquals(started, timers.snapshot().forStep(step));

        timers.pause(id);
        rejectScheduling = true;
        timers.resume(id);
        millis += 25_000;
        timers.finishIfDue(id, null, null);
        rejectScheduling = false;
        timers.refreshCapabilities();
        assertEquals(TimerSession.State.FINISHED, timers.snapshot().forStep(step).state);
        assertEquals(List.of(id), scheduled);
        assertFalse(repository.steps.findOccurrenceStep(step).done);
    }

    @Test public void recoveryReadsAllTimersAndTheirOwnersOnceIncludingObsoleteRows() {
        String running = startTimer(openStep());
        String paused = startTimer(openStep());
        timers.pause(paused);
        String obsoleteStep = openStep();
        String obsolete = startTimer(obsoleteStep);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE occurrence_steps SET done=1 WHERE id=?", new Object[]{obsoleteStep});
        scheduled.clear();
        cancelled.clear();
        TimerManager cold = timers();
        measuredThread = Thread.currentThread();
        try {
            cold.reconcile();
        } finally {
            measuredThread = null;
        }
        assertEquals(timerReads.toString(), 1, timerReads.size());
        assertEquals(List.of(running), scheduled);
        assertEquals(List.of(obsolete), cancelled);
        assertNull(database.timers().find(obsolete));
        assertEquals("PAUSED", database.timers().find(paused).state);
        assertEquals(new RoomTimerSessionStore(database).all(), cold.snapshot().sessions);
    }

    @Test public void recoveryRollsBackTheWholeSetBeforeChangingCacheOrAlarms() {
        startTimer(openStep());
        startTimer(openStep());
        var before = timers.snapshot().sessions;
        var store = new RoomTimerSessionStore(database);
        assertEquals(before, store.all());
        scheduled.clear();
        boot = 8;
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_second_rebase BEFORE INSERT ON timer_sessions "
                + "WHEN NEW.id = '" + before.get(1).id + "' "
                + "BEGIN SELECT RAISE(ABORT,'test failure'); END");
        var completions = new ArrayList<Boolean>();
        timers.reconcile(() -> completions.add(true));
        assertEquals(List.of(true), completions);
        assertEquals(before, store.all());
        assertEquals(before, timers.snapshot().sessions);
        assertTrue(scheduled.isEmpty());
        assertTrue(cancelled.isEmpty());

        sql.execSQL("DROP TRIGGER reject_second_rebase");
        timers.reconcile();
        assertEquals(store.all(), timers.snapshot().sessions);
        for (TimerSession session : store.all()) assertEquals(boot, session.bootCount);
        assertEquals(List.of(before.get(0).id, before.get(1).id), scheduled);
    }

    @Test public void schedulingFailureCannotInterruptRecoveryOfOtherTimers() {
        String first = startTimer(openStep());
        String second = startTimer(openStep());
        scheduled.clear();
        rejectScheduling = true;
        TimerManager cold = timers();
        cold.reconcile();
        assertEquals(2, cold.snapshot().sessions.size());
        rejectCapabilityCheck = true;
        assertFalse(cold.snapshot().exactAlarmsAvailable);
        rejectCapabilityCheck = false;
        rejectScheduling = false;
        cold.reset(first);
        cold.refreshCapabilities();
        assertEquals(List.of(second), scheduled);
        assertEquals(1, cold.snapshot().sessions.size());
    }

    @Test public void rejectedAlarmCancellationDoesNotSuppressExpiryNotificationOrPause() {
        org.robolectric.shadow.api.Shadow.<org.robolectric.shadows.ShadowApplication>extract(context.getApplicationContext())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        var notices = context.getSystemService(android.app.NotificationManager.class);
        String step = openStep();
        String id = startTimer(step);
        rejectAlarmCancellation = true;
        timers.pause(id);
        assertEquals(TimerSession.State.PAUSED, timers.snapshot().forStep(step).state);
        timers.resume(id);
        TimerSession resumed = timers.snapshot().forStep(step);
        millis = resumed.targetElapsedRealtime;
        timers.finishIfDue(id, resumed.targetEpochMillis, null);
        assertEquals("FINISHED", database.timers().find(id).state);
        assertEquals(1, notices.getActiveNotifications().length);
        notices.cancel(resumed.notificationId);
        timers.finishIfDue(id, resumed.targetEpochMillis, null);
        assertEquals(0, notices.getActiveNotifications().length);
    }

    @Test public void failedTimerDeleteRollsBackStepAndRewardAndRetainsAlarm() {
        String stepId = openStep();
        timers.start(stepId, "Schritt", TimerSession.Kind.DURATION, 10);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_timer_delete BEFORE DELETE ON timer_sessions "
                        + "BEGIN SELECT RAISE(ABORT,'test failure'); END");
        assertThrows(RuntimeException.class, () -> app.today.steps.toggleStep(stepId, null));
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
                .map(app.today.loadDashboard.focus(day)),
            new de.thonktank.autosecretary.calendar.CalendarResult.Success(List.of()),
            DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT),
            day.atTime(LocalTime.NOON).toInstant(java.time.ZoneOffset.UTC));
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
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(5)).restStarted);
        assertNotNull(database.timers().find(timer));
        TimerSession rest = new RoomTimerSessionStore(database).forStep(step).stream()
                .filter(TimerSession::activeRest).findFirst().orElseThrow();
        app.today.steps.correctSetResult(step, 0, new SetResult(6));
        assertNotNull(database.timers().find(timer));
        assertFalse(app.today.steps.recordSetResult(step, new SetResult(8)).changed());
        timers.reset(rest.id);
        app.today.steps.recordSetResult(step, new SetResult(8));
        assertNull(database.timers().find(timer));
        int bookings = repository.today.rewardBookings(occurrence.id).size();
        app.today.steps.recordSetResult(step, new SetResult(8));
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(List.of(rest.id, timer), cancelled);
    }

    @Test public void settlementReconcilesStaleTimerEvenWithoutBookingsOrSetResults() {
        String step = openStep();
        String timer = startTimer(step);
        database.steps().updateExecutionProgress(step, true);
        day = day.plusDays(1);

        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        assertNull(database.timers().find(timer));
        assertEquals(List.of(timer), cancelled);
    }

    @Test public void balanceFromYesterdayRollsBackEveryStepAndTimerOnFailure() {
        var occurrence = training();
        var rows = repository.steps.occurrenceSteps(occurrence.id);
        String quantitative = rows.get(0).id;
        String other = rows.get(1).id;
        app.today.steps.recordSetResult(quantitative, new SetResult(4));
        String rest = new RoomTimerSessionStore(database).forStep(quantitative).stream()
                .filter(TimerSession::activeRest).findFirst().orElseThrow().id;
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
        assertNotNull(database.timers().find(rest));
        assertTrue(cancelled.isEmpty());
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_harvest");
        assertTrue(app.today.settlePreviousPartialOccurrences.execute());
        assertNull(database.timers().find(firstTimer));
        assertNull(database.timers().find(otherTimer));
        assertNull(database.timers().find(rest));
        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        assertEquals(3, cancelled.size());
    }

    @Test public void completeRemainingAndEndDayKeepOnlyTheDeferredExecution() {
        var occurrence = training();
        var rows = repository.steps.occurrenceSteps(occurrence.id);
        String deferred = rows.get(0).id;
        String current = rows.get(1).id;
        String deferredTimer = startTimer(deferred);
        String currentTimer = startTimer(current);
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, deferred));
        assertFalse(app.today.occurrences.completeRemainingSteps(occurrence.id).bookings.isEmpty());
        assertNull(database.timers().find(currentTimer));
        assertNotNull(database.timers().find(deferredTimer));
        app.today.occurrences.endForToday(occurrence.id, day);
        day = day.plusDays(1);
        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        app.today.materializeDue.execute();
        assertNotNull(database.timers().find(deferredTimer));
        app.today.steps.finishStepForToday(deferred);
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
        app.today.occurrences.endForToday(occurrence.id, day);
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
        app.today.occurrences.closeCondition(occurrence.taskId);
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
        return timers.snapshot().sessions.stream()
                .filter(session -> session.stepId.equals(stepId) && session.kind == TimerSession.Kind.DURATION)
                .findFirst().orElseThrow().id;
    }

    private String openStep() {
        TaskId id = app.catalog.create.execute(definition("Test"));
        app.today.materializeDue.execute();
        return repository.steps.occurrenceSteps(repository.today.openOccurrence(id).id).get(0).id;
    }

    private static TaskDefinition definition(String title) {
        return TaskDefinition.basic(title, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Schritt"));
    }

    private long wallShift;
    private Integer boot = 7;

    @Test public void forwardWallJumpDoesNotFinishSameBootCountdown() {
        reopenWithWallShift(120_000L);
    }

    @Test public void backwardWallJumpDoesNotExtendSameBootCountdown() {
        reopenWithWallShift(-120_000L);
    }

    private void reopenWithWallShift(long shift) {
        String name = "timer-" + java.util.UUID.randomUUID();
        database.close();
        try {
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            repository = new RoomRepositoryFixture(database);
            timers = timers();
            app = composition(timers);
            String step = openStep();
            timers.start(step, "Timer", TimerSession.Kind.DURATION, 60);
            TimerSession started = timers.snapshot().forStep(step);
            database.close();
            millis += 10_000;
            wallShift = shift;
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            TimerManager restarted = timers();
            database.getOpenHelper().getWritableDatabase().execSQL(
                    "CREATE TRIGGER no_rewrite BEFORE INSERT ON timer_sessions "
                            + "BEGIN SELECT RAISE(ABORT,'unexpected timer rewrite'); END");
            restarted.reconcile();
            restarted.reconcile();
            TimerSession recovered = restarted.snapshot().forStep(step);
            assertEquals(50_000, recovered.remainingAt(millis));
            assertEquals(started, recovered);
            assertEquals(started, new RoomTimerSessionStore(database).find(started.id));
            assertTrue(cancelled.isEmpty());
        } finally {
            database.close();
            context.deleteDatabase(name);
        }
    }

    @Test public void coldAlarmRebasesOnceAndOnlyFinishesAtTheNewElapsedDeadline() {
        String step = openStep();
        String id = startTimer(step);
        var store = new RoomTimerSessionStore(database);
        TimerSession first = store.find(id);
        assertEquals(Integer.valueOf(7), first.bootCount);
        boot = 8;
        millis = 2_000;
        wallShift = 108_000; // epoch 115000, twenty seconds left
        TimerManager cold = timers();
        cold.finishIfDue(id, first.targetEpochMillis - 1, null);
        assertEquals(first, store.find(id));
        cold.finishIfDue(id, first.targetEpochMillis, null);
        TimerSession rebased = store.find(id);
        assertEquals(Integer.valueOf(8), rebased.bootCount);
        assertEquals(22_000, rebased.targetElapsedRealtime);
        assertEquals(first.targetEpochMillis, rebased.targetEpochMillis);
        assertEquals(List.of(id, id), scheduled);
        assertTrue(cancelled.isEmpty());
        wallShift += 120_000;
        cold.reconcile();
        assertEquals(rebased, store.find(id));
        millis = 22_000;
        cold.finishIfDue(id, first.targetEpochMillis, null);
        cold.finishIfDue(id, first.targetEpochMillis, null);
        assertEquals(TimerSession.State.FINISHED, store.find(id).state);
        assertEquals(List.of(id), cancelled);
    }

    @Test public void delayedAdoptionRechecksThePersistedDeadlineAndFinishesOnce() {
        String step = openStep();
        var store = new RoomTimerSessionStore(database);
        TimerSession created = store.inTransaction(() -> timers.sessionStarter()
                .start(store, step, "Pause", TimerSession.Kind.REST, 30).created());
        boot = 8;
        millis = 2_000;
        wallShift = 108_000;
        timers.executionCommitted(List.of(), List.of(created));
        assertEquals(22_000, timers.snapshot().forStep(step).targetElapsedRealtime);
        assertEquals(List.of(created.id), scheduled);
        assertTrue(cancelled.isEmpty());
        millis = 22_000;
        timers.executionCommitted(List.of(), List.of(created));
        assertEquals(TimerSession.State.FINISHED, store.find(created.id).state);
        timers.observeCompletion(created.id);
        timers.executionCommitted(List.of(), List.of(created));
        assertTrue(store.find(created.id).completionObserved);
        assertEquals(List.of(created.id), cancelled);
    }

    @Test public void coldPauseUsesNewBootAndDuePauseFinishesInsteadOfFreezingAtZero() {
        String step = openStep();
        String id = startTimer(step);
        boot = 8;
        millis = 1_000;
        wallShift = 109_000;
        TimerManager cold = timers();
        cold.pause(id);
        var store = new RoomTimerSessionStore(database);
        assertEquals(TimerSession.State.PAUSED, store.find(id).state);
        assertEquals(20_000, store.find(id).remainingMillis);
        boot = 9;
        cold.resume(id);
        assertEquals(Integer.valueOf(9), store.find(id).bootCount);
        millis += 20_000;
        cold.pause(id);
        assertEquals(TimerSession.State.FINISHED, store.find(id).state);
    }

    @Test public void unresolvedRestKeepsItsSkipAndBlocksInputAlongsideDuration() {
        var occurrence = training();
        String step = repository.steps.occurrenceSteps(occurrence.id).get(0).id;
        String duration = startTimer(step);
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(5)).restStarted);
        var store = new RoomTimerSessionStore(database);
        TimerSession rest = store.forStep(step).stream().filter(TimerSession::activeRest).findFirst().orElseThrow();
        TimerSession other = store.find(duration);
        int bookings = repository.today.rewardBookings(occurrence.id).size();
        boot = null;
        millis += 120_000;
        TimerManager cold = timers();
        cold.reconcile();
        var snapshot = cold.snapshot();
        assertTrue(snapshot.restBlocks(step));
        assertEquals(rest, snapshot.forStep(step));
        assertTrue(snapshot.recoveryPending(rest));
        assertTrue(snapshot.recoveryPending(other));
        assertFalse(composition(cold).today.steps.recordSetResult(step, new SetResult(8)).changed());
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(rest, store.find(rest.id));
        assertEquals(2, scheduled.size());
        assertTrue(cancelled.isEmpty());

        var model = FocusStepRowUiModel.expanded(FocusTaskFixtures.step(step, "Sätze")
                .amount("2 × 8").repetition(RepetitionProgressUiModel.sets(2, 8, List.of(5))).build());
        var row = new FocusStepRowView(context);
        var events = new TodayActionRecorder();
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        row.bind(model, palette, RepetitionInputState.idle(), snapshot, events);
        assertFalse(row.rewardAnchor().isClickable());
        assertNotNull(visibleText(row, context.getString(R.string.timer_recovery_pending)));
        assertNull(visibleText(row, context.getString(R.string.timer_pause)));
        assertNull(visibleText(row, "0:00"));
        assertTrue(visibleText(row, context.getString(R.string.timer_skip_rest)).performClick());
        var skip = events.lastToday(TodayAction.Kind.RESET_TIMER);
        assertEquals(rest.id, skip.id);
        cold.reset(skip.id);
        assertNull(store.find(rest.id));
        assertEquals(other, store.find(duration));
        assertEquals(List.of(rest.id), cancelled);
        assertFalse(cold.snapshot().restBlocks(step));
        assertFalse(cold.snapshot().recoveryPending(rest));
        assertTrue(snapshot.recoveryPending(rest));
        assertTrue(snapshot.restBlocks(step));
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        row.bind(model, palette, RepetitionInputState.idle(), cold.snapshot(), events);
        assertTrue(row.rewardAnchor().isClickable());
        assertNull(visibleText(row, context.getString(R.string.timer_skip_rest)));
        assertTrue(visibleText(row, context.getString(R.string.timer_reset)).performClick());
        assertEquals(duration, events.lastToday(TodayAction.Kind.RESET_TIMER).id);
    }

    private static android.view.View visibleText(android.view.View view, String text) {
        if (view.getVisibility() != android.view.View.VISIBLE) return null;
        if (view instanceof android.widget.TextView label && text.contentEquals(label.getText())) return view;
        if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var found = visibleText(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test public void refreshRestoresSameBootRestOnceAndOnlyRealExpiryNotifies() {
        org.robolectric.shadow.api.Shadow.<org.robolectric.shadows.ShadowApplication>extract(context.getApplicationContext())
                .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        var notices = context.getSystemService(android.app.NotificationManager.class);
        String step = repository.steps.occurrenceSteps(training().id).get(0).id;
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(5)).restStarted);
        var store = new RoomTimerSessionStore(database);
        TimerSession rest = store.forStep(step).get(0);
        scheduled.clear();
        boot = null;
        wallShift = 120_000;
        TimerManager cold = timers();
        cold.reconcile();
        cold.finishIfDue(rest.id, rest.targetEpochMillis + 1, null);
        assertTrue(cold.snapshot().recoveryPending(rest));
        cold.refreshCapabilities();
        assertTrue(cold.snapshot().restBlocks(step));
        assertEquals(rest, store.find(rest.id));
        assertTrue(scheduled.isEmpty());
        assertEquals(0, notices.getActiveNotifications().length);
        boot = 7;
        cold.refreshCapabilities();
        cold.refreshCapabilities();
        assertEquals(List.of(rest.id), scheduled);
        assertEquals(rest, cold.snapshot().forStep(step));
        assertFalse(cold.snapshot().recoveryPending(rest));
        assertEquals(0, notices.getActiveNotifications().length);
        millis = rest.targetElapsedRealtime;
        cold.finishIfDue(rest.id, rest.targetEpochMillis, null);
        assertFalse(cold.snapshot().restBlocks(step));
        assertEquals(List.of(rest.id), cancelled);
        assertEquals(TimerSession.State.FINISHED, store.find(rest.id).state);
        assertEquals(1, notices.getActiveNotifications().length);
        assertEquals(rest.notificationId, notices.getActiveNotifications()[0].getId());
        notices.cancel(rest.notificationId);
        cold.finishIfDue(rest.id, rest.targetEpochMillis, null);
        assertEquals(0, notices.getActiveNotifications().length);
    }

    @Test public void unavailableBootDefersRecoveryAndRollsBackRequiredRest() {
        var occurrence = training();
        String step = repository.steps.occurrenceSteps(occurrence.id).get(0).id;
        String id = startTimer(step);
        var store = new RoomTimerSessionStore(database);
        TimerSession before = store.find(id);
        int bookings = repository.today.rewardBookings(occurrence.id).size();
        boot = null;
        millis += 31_000;
        TimerManager cold = timers();
        cold.finishIfDue(id, before.targetEpochMillis, null);
        assertTrue(cold.snapshot().recoveryPending(before));
        assertEquals(before, store.find(id));
        cold = timers();
        cold.executionCommitted(List.of(), List.of(before));
        assertTrue(cold.snapshot().recoveryPending(before));
        cold = timers();
        cold.pause(id);
        assertEquals(before, cold.snapshot().forStep(step));
        assertTrue(cold.snapshot().recoveryPending(before));
        assertEquals(before, store.find(id));
        assertTrue(cancelled.isEmpty());
        assertThrows(IllegalStateException.class,
                () -> app.today.steps.recordSetResult(step, new SetResult(5)));
        assertTrue(database.steps().repetitionResults(step).isEmpty());
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(List.of(before), store.forStep(step));
        boot = 8;
        cold.reconcile();
        assertEquals(TimerSession.State.FINISHED, store.find(id).state);
        assertEquals(List.of(id), cancelled);
    }

    @Test public void overdueRestStillBlocksUntilRegularFinishWithParallelDuration() {
        var occurrence = training();
        String step = repository.steps.occurrenceSteps(occurrence.id).get(0).id;
        String duration = startTimer(step);
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(5)).restStarted);
        var store = new RoomTimerSessionStore(database);
        TimerSession rest = store.forStep(step).stream().filter(TimerSession::activeRest).findFirst().orElseThrow();
        int bookings = repository.today.rewardBookings(occurrence.id).size();
        millis = rest.targetElapsedRealtime + 1;
        assertFalse(app.today.steps.recordSetResult(step, new SetResult(8)).changed());
        assertEquals(bookings, repository.today.rewardBookings(occurrence.id).size());
        assertEquals(2, scheduled.size());
        assertEquals(rest, store.find(rest.id));
        timers.finishIfDue(rest.id, rest.targetEpochMillis, null);
        assertEquals(TimerSession.State.RUNNING, store.find(duration).state);
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(8)).changed());
        assertEquals(List.of(5, 8), repository.steps.findOccurrenceStep(step).repetitionProgress.repetitions());
    }

    private final List<String> scheduled = new ArrayList<>();

    private TimerManager timers() {
        TimerScheduler scheduler = new TimerScheduler() {
            public boolean schedule(TimerSession session) {
                if (rejectScheduling) throw new IllegalStateException("injected alarm failure");
                scheduled.add(session.id);
                return !inexact;
            }
            public void cancel(TimerSession session) {
                if (rejectAlarmCancellation) throw new SecurityException("injected alarm failure");
                cancelled.add(session.id);
            }
            public boolean exactAlarmsAvailable() {
                if (rejectCapabilityCheck) throw new SecurityException("injected capability failure");
                return true;
            }
        };
        TimerClock clock = new TimerClock() {
            public Integer bootCount() { return boot; }
            public long elapsedRealtime() { return millis; }
            public long epochMillis() { return millis + 5_000 + wallShift; }
        };
        return new TimerManager(new RoomTimerSessionStore(database), scheduler,
                new TimerNotificationPublisher(context), clock, Runnable::run, new AndroidAppLogger());
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.Cursor;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.arch.core.executor.testing.InstantTaskExecutorRule;
import androidx.lifecycle.SavedStateHandle;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.calendar.*;
import de.thonktank.autosecretary.data.observable.*;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.*;
import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.presentation.shell.AppShellScreenState;
import de.thonktank.autosecretary.presentation.today.*;
import de.thonktank.autosecretary.testing.StepTestFixtures;
import de.thonktank.autosecretary.timer.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import java.time.*;
import java.util.*;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Actual renderer -> ViewModel -> use cases -> file-backed Room.
 * Touch geometry is covered by TodayInteractionInstrumentationTest. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TodayActionIntegrationRobolectricTest {
    @Rule public final InstantTaskExecutorRule instantExecutors = new InstantTaskExecutorRule();
    private static final String DATABASE = "today-action-integration";
    private LocalDate day = LocalDate.of(2026, 9, 12);
    private final Clock clock = new Clock() {
        public LocalDate today() { return day; }
        public LocalTime time() { return LocalTime.NOON; }
    };
    private RuntimeException expectedCapabilityFailure;
    private int capabilityFailureLogs;
    private RuntimeException expectedSchedulerFailure;
    private int schedulerFailureLogs;
    private final AppLogger logger = new AppLogger() {
        public void info(String tag, String message) { }
        public void error(String tag, String message, Throwable error) {
            if (expectedCapabilityFailure != null && error == expectedCapabilityFailure
                    && "TaskTimers".equals(tag) && "Could not check exact alarms".equals(message)) {
                capabilityFailureLogs++;
                return;
            }
            if (expectedSchedulerFailure != null && error == expectedSchedulerFailure
                    && "TaskTimers".equals(tag) && "Could not schedule timer alarm".equals(message)) {
                schedulerFailureLogs++;
                return;
            }
            throw new AssertionError(tag + ": " + message, error);
        }
    };
    private Context context;
    private AppDatabase database;
    private ApplicationUseCaseComposition useCases;
    private RoomRepositoryFixture repository;
    private TodayViewModel viewModel;
    private PresentationInvalidationSource invalidations;
    private DashboardRenderer renderer;
    private LinearLayout content;
    private int sequence;

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        context.deleteDatabase(DATABASE);
        context.deleteSharedPreferences("forest_ui");
        openDatabase();
    }

    @After public void tearDown() {
        closeDatabase();
        context.deleteDatabase(DATABASE);
        context.deleteSharedPreferences("forest_ui");
    }

    @Test public void delayedCompletionTargetsItsOccurrenceAfterTheUserChangesFocus() {
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        var timers = new TimerManager(new RoomTimerSessionStore(database), new AndroidTimerScheduler(context),
                new TimerNotificationPublisher(context), new AndroidTimerClock(context), Runnable::run, logger);
        useCases = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "integration-" + ++sequence, ComboPolicySource.defaults(), timers);
        var step = StepTestFixtures.definition(null, 0, "Dehnen", 0, 0,
                StepAmount.duration(60), "", StepActivationKind.SCHEDULED);
        var first = useCases.catalog.definitions.create(definition("Erster", TaskSlot.MORNING, List.of(step)));
        var second = useCases.catalog.definitions.create(definition("Zweiter", TaskSlot.MIDDAY, List.of(step)));
        mount(timers);
        title("Erster");
        var firstRun = repository.today.openOccurrence(first);
        var action = new TodayAction.CompleteRemaining(firstRun.id);
        String firstStep = repository.steps.occurrenceSteps(firstRun.id).get(0).id;
        String secondStep = repository.steps.occurrenceSteps(repository.today.openOccurrence(second).id).get(0).id;
        timers.start(firstStep, "Erster", TimerSession.Kind.DURATION, 60);
        timers.start(secondStep, "Zweiter", TimerSession.Kind.DURATION, 60);
        title("Zweiter");
        assertEquals("Zweiter", viewModel.state().getValue().today().focus.title());
        viewModel.dispatch(action);
        assertTrue(repository.steps.findOccurrenceStep(firstStep).done);
        assertFalse(repository.steps.findOccurrenceStep(secondStep).done);
        assertNull(timers.snapshot().forStep(firstStep));
        assertEquals(1, database.timers().forStep(secondStep).size());
        assertNotNull(timers.snapshot().forStep(secondStep));
    }

    @Test public void recordingCommitsRestWithProgressButCorrectionAndAdvanceDoNot() {
        List<String> scheduled = new ArrayList<>();
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                assertNotNull(database.timers().find(session.id));
                assertEquals(List.of(13),
                        repository.steps.findOccurrenceStep(session.stepId).repetitionProgress.repetitions());
                scheduled.add(session.id);
                return true;
            }
            @Override public void cancel(TimerSession session) { }
            @Override public boolean exactAlarmsAvailable() { return true; }
        };
        android.provider.Settings.Global.putInt(context.getContentResolver(),
                android.provider.Settings.Global.BOOT_COUNT, 7);
        var timers = new TimerManager(new RoomTimerSessionStore(database), scheduler,
                new TimerNotificationPublisher(context), new AndroidTimerClock(context), Runnable::run, logger);
        useCases = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "integration-" + ++sequence, ComboPolicySource.defaults(), timers);
        var step = StepTestFixtures.definition(null, 0, "Kniebeugen", 0, 0,
                StepAmount.setsReps(3, 12), RestTimerPolicy.custom(30), "");
        var task = useCases.catalog.definitions.create(definition("Training", TaskSlot.MORNING, List.of(step)));
        mount(timers);
        title("Training");
        String stepId = repository.steps.occurrenceSteps(repository.today.openOccurrence(task).id).get(0).id;

        viewModel.dispatch(new TodayAction.AdjustRepetition(stepId, 1));
        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));

        TimerSession rest = timers.snapshot().forStep(stepId);
        assertNotNull(rest);
        assertEquals(TimerSession.Kind.REST, rest.kind);
        assertEquals(30, rest.totalSeconds);
        assertEquals(List.of(rest.id), scheduled);
        assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        RewardEffect reward = viewModel.state().getValue().rewards.first();
        assertNotNull(reward);
        assertEquals(new RewardAnchorKey(RewardAnchorKey.Kind.STEP, stepId), reward.source);

        try {
            timers.reset(rest.id);
            ShadowLooper.idleMainLooper();
            database.getInvalidationTracker().refreshVersionsSync();
            viewModel.dispatch(new TodayAction.EditRepetition(stepId, 0));
            viewModel.dispatch(new TodayAction.AdjustRepetition(stepId, 1));
            viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));
            assertEquals(List.of(14),
                    repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
            assertNull(timers.snapshot().forStep(stepId));

            viewModel.dispatch(new TodayAction.AdvanceStep(stepId));
            assertEquals(List.of(14, 12),
                    repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
            assertNull(timers.snapshot().forStep(stepId));
            assertEquals(List.of(rest.id), scheduled);
            assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        } finally {
            TimerSession remaining = timers.snapshot().forStep(stepId);
            if (remaining != null) timers.reset(remaining.id);
            ShadowLooper.idleMainLooper();
        }
    }

    @Test public void recordedSetBlocksAnotherWriteBeforeTimerExecutorRuns() {
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> scheduled = new ArrayList<>();
        TimerManager timers = queuedRestManager(timerQueue::addLast, scheduled);
        String stepId = mountRestTraining(timers);
        viewModel.dispatch(new TodayAction.AdjustRepetition(stepId, 1));
        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));
        assertEquals(List.of(13),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        assertTrue(scheduled.isEmpty());

        Map<String, List<String>> afterFirst = domainSnapshot();
        var second = useCases.today.steps.recordSetResult(stepId, new SetResult(12));
        assertFalse("Persisted rest must reject even a direct command before platform work", second.changed());
        assertEquals(afterFirst, domainSnapshot());
        List<TimerSession> persisted = new RoomTimerSessionStore(database).forStep(stepId);
        assertEquals(1, persisted.size());
        assertEquals(TimerSession.Kind.REST, persisted.get(0).kind);
        assertEquals(TimerSession.State.RUNNING, persisted.get(0).state);
        assertEquals(30, persisted.get(0).totalSeconds);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertEquals(List.of(persisted.get(0).id), scheduled);
        assertEquals(persisted.get(0).id, timers.snapshot().forStep(stepId).id);
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordRepetitionResult(stepId, 12).status);
        assertEquals(afterFirst, domainSnapshot());

        timers.reset(persisted.get(0).id);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertTrue(useCases.today.steps.recordRepetitionResult(stepId, 12).changed());
        assertEquals(List.of(13, 12),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        Map<String, List<String>> afterSecond = domainSnapshot();
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordSetResult(stepId, new SetResult(12)).status);
        assertEquals(afterSecond, domainSnapshot());
        List<TimerSession> nextRest = new RoomTimerSessionStore(database).forStep(stepId);
        assertEquals(1, nextRest.size());
        assertNotEquals(persisted.get(0).id, nextRest.get(0).id);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertEquals(List.of(persisted.get(0).id, nextRest.get(0).id), scheduled);
    }

    @Test public void recordedSetRestCanBeReconstructedWithoutExecutingOldTimerQueue() {
        Deque<Runnable> abandonedQueue = new ArrayDeque<>();
        List<String> oldAlarms = new ArrayList<>();
        String stepId = mountRestTraining(queuedRestManager(abandonedQueue::addLast, oldAlarms));
        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));
        assertEquals(List.of(12),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        assertTrue(oldAlarms.isEmpty());
        List<TimerSession> before = new RoomTimerSessionStore(database).forStep(stepId);
        Map<String, List<String>> afterFirst = domainSnapshot();

        closeDatabase();
        abandonedQueue.clear();
        openDatabase();
        List<String> recoveredAlarms = new ArrayList<>();
        TimerManager recovered = queuedRestManager(Runnable::run, recoveredAlarms);
        useCases = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "integration-" + ++sequence, ComboPolicySource.defaults(), recovered);
        List<TimerSession> reopened = new RoomTimerSessionStore(database).forStep(stepId);
        assertEquals("Required rest must survive reopening without platform work", 1, reopened.size());
        assertEquals(1, before.size());
        assertEquals(before.get(0).id, reopened.get(0).id);
        assertFalse(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
        recovered.reconcile();
        assertEquals(List.of(reopened.get(0).id), recoveredAlarms);
        assertEquals(reopened.get(0).id, recovered.snapshot().forStep(stepId).id);
        assertFalse(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
        assertEquals(afterFirst, domainSnapshot());
    }

    @Test public void permissionQueryFailureAfterCommitDoesNotRejectRecordedSet() {
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> scheduled = new ArrayList<>();
        String[] target = {null};
        expectedCapabilityFailure = new IllegalStateException("test capability failure");
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                scheduled.add(session.id);
                return true;
            }
            @Override public void cancel(TimerSession session) { }
            @Override public boolean exactAlarmsAvailable() {
                if (target[0] != null && capabilityFailureLogs == 0
                        && !database.timers().forStep(target[0]).isEmpty())
                    throw expectedCapabilityFailure;
                return true;
            }
        };
        TimerManager timers = queuedRestManager(timerQueue::addLast, scheduler);
        String stepId = mountRestTraining(timers);
        target[0] = stepId;
        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));

        assertEquals(1, capabilityFailureLogs);
        assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        assertTrue(viewModel.state().getValue().requests.isEmpty());
        RewardEffect reward = viewModel.state().getValue().rewards.first();
        assertNotNull(reward);
        assertEquals(new RewardAnchorKey(RewardAnchorKey.Kind.STEP, stepId), reward.source);
        assertEquals(List.of(12),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        Map<String, List<String>> committed = domainSnapshot();
        var store = new RoomTimerSessionStore(database);
        List<TimerSession> rest = store.forStep(stepId);
        assertEquals(1, rest.size());
        assertEquals(TimerSession.Kind.REST, rest.get(0).kind);
        assertTrue(scheduled.isEmpty());
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordSetResult(stepId, new SetResult(12)).status);
        assertEquals(committed, domainSnapshot());
        assertEquals(rest, store.forStep(stepId));

        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertEquals(List.of(rest.get(0).id), scheduled);
        assertEquals(rest.get(0).id, timers.snapshot().forStep(stepId).id);
    }

    @Test public void expiredPersistedRestBlocksUntilFinishThenBooksOneSetAndOnePause() {
        List<String> scheduled = new ArrayList<>();
        long[] elapsed = {100_000};
        TimerClock controlled = new TimerClock() {
            public Integer bootCount() { return 7; }
            public long elapsedRealtime() { return elapsed[0]; }
            public long epochMillis() { return 1_800_000_000_000L + elapsed[0]; }
        };
        TimerScheduler alarms = new TimerScheduler() {
            public boolean schedule(TimerSession timer) { return scheduled.add(timer.id); }
            public void cancel(TimerSession timer) { }
            public boolean exactAlarmsAvailable() { return true; }
        };
        var store = new RoomTimerSessionStore(database);
        TimerManager owner = new TimerManager(store, alarms, new TimerNotificationPublisher(context),
                controlled, Runnable::run, logger);
        String step = mountRestTraining(owner);
        assertTrue(useCases.today.steps.recordSetResult(step, new SetResult(12)).restStarted);
        TimerSession first = store.forStep(step).get(0);
        elapsed[0] += 31_000;
        var before = domainSnapshot();
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordSetResult(step, new SetResult(10)).status);
        assertEquals(before, domainSnapshot());
        assertEquals(List.of(first.id), scheduled);
        owner.finishIfDue(first.id, first.targetEpochMillis, null);
        assertTrue(useCases.today.steps.recordSetResult(step, new SetResult(10)).restStarted);
        assertEquals(List.of(12, 10), repository.steps.findOccurrenceStep(step).repetitionProgress.repetitions());
        assertEquals(1, store.forStep(step).size());
        TimerSession next = store.forStep(step).get(0);
        assertNotEquals(first.id, next.id);
        assertEquals(List.of(first.id, next.id), scheduled);
        assertTrue(next.activeRest());
    }

    @Test public void failedRestReplacementRollsBackSetAndPreservesObservedSession() {
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> scheduled = new ArrayList<>();
        List<String> cancelled = new ArrayList<>();
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                scheduled.add(session.id);
                return true;
            }
            @Override public void cancel(TimerSession session) { cancelled.add(session.id); }
            @Override public boolean exactAlarmsAvailable() { return true; }
        };
        long[] elapsed = {100_000L};
        TimerClock timerClock = new TimerClock() {
            public Integer bootCount() { return 7; }
            @Override public long elapsedRealtime() { return elapsed[0]; }
            @Override public long epochMillis() { return 1_800_000_000_000L + elapsed[0]; }
        };
        var store = new RoomTimerSessionStore(database);
        var timers = new TimerManager(store, scheduler, new TimerNotificationPublisher(context),
                timerClock, timerQueue::addLast, logger);
        String stepId = mountRestTraining(timers);
        assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        TimerSession first = store.forStep(stepId).get(0);
        assertEquals(List.of(first.id), scheduled);

        timers.pause(first.id);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        Map<String, List<String>> afterFirst = domainSnapshot();
        TimerSession paused = store.find(first.id);
        assertEquals(TimerSession.State.PAUSED, paused.state);
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordRepetitionResult(stepId, 12).status);
        assertEquals(afterFirst, domainSnapshot());
        assertEquals(paused, store.find(first.id));

        timers.resume(first.id);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        elapsed[0] += 30_000L;
        timers.finishIfDue(first.id, null, null);
        timers.observeCompletion(first.id);
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        TimerSession finished = store.find(first.id);
        assertEquals(TimerSession.State.FINISHED, finished.state);
        assertTrue(finished.completionObserved);
        assertEquals(finished, timers.snapshot().forStep(stepId));
        Map<String, List<String>> before = domainSnapshot();
        scheduled.clear();
        cancelled.clear();

        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_rest_insert BEFORE INSERT ON timer_sessions "
                + "WHEN NEW.kind='REST' BEGIN SELECT RAISE(ABORT,'test rest failure'); END");
        try {
            assertThrows(RuntimeException.class,
                    () -> useCases.today.steps.recordSetResult(stepId, new SetResult(13)));
            assertEquals(before, domainSnapshot());
            assertEquals(List.of(finished), store.forStep(stepId));
            assertEquals(finished, timers.snapshot().forStep(stepId));
            assertTrue(timerQueue.isEmpty());
            assertTrue(scheduled.isEmpty());
            assertTrue(cancelled.isEmpty());
        } finally {
            sql.execSQL("DROP TRIGGER reject_rest_insert");
        }

        assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(13)).changed());
        assertEquals(List.of(12, 13),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        List<TimerSession> replacement = store.forStep(stepId);
        assertEquals(1, replacement.size());
        assertNotEquals(first.id, replacement.get(0).id);
        assertEquals(TimerSession.State.RUNNING, replacement.get(0).state);
        assertEquals(List.of(first.id), cancelled);
        assertTrue(scheduled.isEmpty());
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertEquals(List.of(replacement.get(0).id), scheduled);
        assertEquals(replacement.get(0), timers.snapshot().forStep(stepId));
    }

    @Test public void failedPlatformAdoptionDoesNotUndoSetAndCanBeReconstructed() {
        org.robolectric.shadows.ShadowApplication application =
                org.robolectric.shadow.api.Shadow.extract(context);
        application.denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> attempted = new ArrayList<>();
        expectedSchedulerFailure = new IllegalStateException("test alarm failure");
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                attempted.add(session.id);
                throw expectedSchedulerFailure;
            }
            @Override public void cancel(TimerSession session) { }
            @Override public boolean exactAlarmsAvailable() { return true; }
        };
        TimerManager timers = queuedRestManager(timerQueue::addLast, scheduler);
        String stepId = mountRestTraining(timers);
        viewModel.dispatch(new TodayAction.SubmitRepetition(stepId));
        assertEquals(List.of(12),
                repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
        assertTrue(viewModel.state().getValue().runningActions.isEmpty());
        assertEquals(1, viewModel.state().getValue().requests.size());
        assertEquals(TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS,
                viewModel.state().getValue().firstRequest().kind);
        assertNotNull(viewModel.state().getValue().rewards.first());
        var store = new RoomTimerSessionStore(database);
        List<TimerSession> rest = store.forStep(stepId);
        assertEquals(1, rest.size());
        Map<String, List<String>> committed = domainSnapshot();

        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertEquals(1, schedulerFailureLogs);
        assertEquals(rest.get(0), timers.snapshot().forStep(stepId));
        assertFalse(timers.snapshot().recoveryPending(rest.get(0)));
        assertEquals(List.of(rest.get(0).id), attempted);
        assertEquals(rest, store.forStep(stepId));
        assertEquals(de.thonktank.autosecretary.domain.today.StepExecutionResult.Status.REST_ACTIVE,
                useCases.today.steps.recordSetResult(stepId, new SetResult(12)).status);
        assertEquals(committed, domainSnapshot());

        List<String> recoveredAlarms = new ArrayList<>();
        TimerManager recovered = queuedRestManager(Runnable::run, recoveredAlarms);
        recovered.reconcile();
        assertEquals(List.of(rest.get(0).id), recoveredAlarms);
        assertEquals(rest.get(0).id, recovered.snapshot().forStep(stepId).id);
        assertEquals(committed, domainSnapshot());
    }

    @Test public void completingOwnerBeforeQueuedAdoptionDoesNotReviveRest() {
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> scheduled = new ArrayList<>();
        TimerManager timers = queuedRestManager(timerQueue::addLast, scheduled);
        String stepId = mountRestTraining(timers);
        var store = new RoomTimerSessionStore(database);
        assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
        assertEquals(1, store.forStep(stepId).size());
        assertFalse(timerQueue.isEmpty());

        useCases.today.steps.finishStepForToday(stepId);
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(store.forStep(stepId).isEmpty());
        Map<String, List<String>> completed = domainSnapshot();
        while (!timerQueue.isEmpty()) timerQueue.removeFirst().run();
        assertTrue(scheduled.isEmpty());
        assertNull(timers.snapshot().forStep(stepId));
        assertTrue(store.forStep(stepId).isEmpty());
        assertEquals(completed, domainSnapshot());
    }

    @Test public void nestedSetAndOwnerCompletionDoNotPublishUncommittedRest() {
        Deque<Runnable> timerQueue = new ArrayDeque<>();
        List<String> scheduled = new ArrayList<>();
        TimerManager timers = queuedRestManager(timerQueue::addLast, scheduled);
        String stepId = mountRestTraining(timers);
        var store = new RoomTimerSessionStore(database);
        Map<String, List<String>> before = domainSnapshot();

        assertThrows(IllegalStateException.class, () -> useCases.transactions.inTransaction(() -> {
            assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
            assertEquals(1, store.forStep(stepId).size());
            assertTrue(timerQueue.isEmpty());
            throw new IllegalStateException("test outer rollback");
        }));
        assertEquals(before, domainSnapshot());
        assertTrue(store.forStep(stepId).isEmpty());
        assertTrue(timerQueue.isEmpty());

        useCases.transactions.inTransaction(() -> {
            assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
            assertEquals(1, store.forStep(stepId).size());
            assertTrue(timerQueue.isEmpty());
            useCases.today.steps.finishStepForToday(stepId);
            return null;
        });
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);
        assertTrue(store.forStep(stepId).isEmpty());
        assertTrue(timerQueue.isEmpty());
        assertTrue(scheduled.isEmpty());
        assertNull(timers.snapshot().forStep(stepId));
    }

    @Test public void concurrentDurationSchedulingDoesNotHoldUpInheritedRestCommit() throws Exception {
        var timerExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();
        var writer = java.util.concurrent.Executors.newSingleThreadExecutor();
        var schedulingDuration = new java.util.concurrent.CountDownLatch(1);
        var releaseDuration = new java.util.concurrent.CountDownLatch(1);
        List<String> scheduled = new java.util.concurrent.CopyOnWriteArrayList<>();
        var defaultSeconds = new java.util.concurrent.atomic.AtomicInteger(25);
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                if (session.kind == TimerSession.Kind.DURATION) {
                    schedulingDuration.countDown();
                    try {
                        if (!releaseDuration.await(30, TimeUnit.SECONDS))
                            throw new AssertionError("Duration scheduling was not released");
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(error);
                    }
                }
                scheduled.add(session.id);
                return true;
            }
            @Override public void cancel(TimerSession session) { }
            @Override public boolean exactAlarmsAvailable() { return true; }
        };
        try {
            TimerManager timers = queuedRestManager(timerExecutor, scheduler);
            useCases = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                    () -> "integration-" + ++sequence, ComboPolicySource.defaults(), timers, defaultSeconds::get);
            var step = StepTestFixtures.definition(null, 0, "Training", 0, 0,
                    StepAmount.setsReps(3, 12), RestTimerPolicy.inherit(), "");
            var task = useCases.catalog.definitions.create(definition("Training", TaskSlot.MORNING, List.of(step)));
            useCases.today.materializeDue.execute();
            String stepId = repository.steps.occurrenceSteps(repository.today.openOccurrence(task).id).get(0).id;
            var store = new RoomTimerSessionStore(database);
            timers.start(stepId, "Training", TimerSession.Kind.DURATION, 60);
            assertTrue("Timer worker must hold its monitor", schedulingDuration.await(10, TimeUnit.SECONDS));

            // The timer worker is still inside the platform scheduler with its monitor held.
            // A direct set command must commit without needing that monitor or the timer queue.
            assertTrue(writer.submit(() -> useCases.today.steps.recordSetResult(stepId, new SetResult(12)))
                    .get(10, TimeUnit.SECONDS).changed());
            assertEquals(List.of(12), repository.steps.findOccurrenceStep(stepId).repetitionProgress.repetitions());
            List<TimerSession> sessions = store.forStep(stepId);
            assertEquals(2, sessions.size());
            TimerSession duration = sessions.stream().filter(s -> s.kind == TimerSession.Kind.DURATION)
                    .findFirst().orElseThrow();
            TimerSession rest = sessions.stream().filter(s -> s.kind == TimerSession.Kind.REST)
                    .findFirst().orElseThrow();
            assertEquals(25, rest.totalSeconds);
            Map<String, List<String>> committed = domainSnapshot();
            assertFalse(writer.submit(() -> useCases.today.steps.recordRepetitionResult(stepId, 12))
                    .get(10, TimeUnit.SECONDS).changed());
            assertEquals(committed, domainSnapshot());
            assertTrue(scheduled.isEmpty());

            releaseDuration.countDown();
            timerExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
            assertEquals(List.of(duration.id, rest.id), scheduled);
            timers.reset(rest.id);
            timerExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
            defaultSeconds.set(45);
            assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
            timerExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
            TimerSession next = store.forStep(stepId).stream().filter(s -> s.kind == TimerSession.Kind.REST)
                    .findFirst().orElseThrow();
            assertNotEquals(rest.id, next.id);
            assertEquals(45, next.totalSeconds);
            assertEquals(duration, store.find(duration.id));
            timers.reset(next.id);
            timerExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
            assertTrue(useCases.today.steps.recordSetResult(stepId, new SetResult(12)).changed());
            timerExecutor.submit(() -> { }).get(10, TimeUnit.SECONDS);
            assertTrue(repository.steps.findOccurrenceStep(stepId).done);
            assertTrue(store.forStep(stepId).isEmpty());
            assertEquals(List.of(duration.id, rest.id, next.id), scheduled);
        } finally {
            releaseDuration.countDown();
            writer.shutdownNow();
            timerExecutor.shutdownNow();
            assertTrue(writer.awaitTermination(15, TimeUnit.SECONDS));
            assertTrue(timerExecutor.awaitTermination(15, TimeUnit.SECONDS));
        }
    }

    private TimerManager queuedRestManager(java.util.concurrent.Executor serial, List<String> scheduled) {
        TimerScheduler scheduler = new TimerScheduler() {
            @Override public boolean schedule(TimerSession session) {
                scheduled.add(session.id);
                return true;
            }
            @Override public void cancel(TimerSession session) { }
            @Override public boolean exactAlarmsAvailable() { return true; }
        };
        return queuedRestManager(serial, scheduler);
    }

    private TimerManager queuedRestManager(java.util.concurrent.Executor serial, TimerScheduler scheduler) {
        TimerClock timerClock = new TimerClock() {
            public Integer bootCount() { return 7; }
            @Override public long elapsedRealtime() { return 100_000L; }
            @Override public long epochMillis() { return 1_800_000_000_000L; }
        };
        return new TimerManager(new RoomTimerSessionStore(database), scheduler,
                new TimerNotificationPublisher(context), timerClock, serial, logger);
    }

    private String mountRestTraining(TimerManager timers) {
        useCases = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "integration-" + ++sequence, ComboPolicySource.defaults(), timers);
        var step = StepTestFixtures.definition(null, 0, "Kniebeugen", 0, 0,
                StepAmount.setsReps(3, 12), RestTimerPolicy.custom(30), "");
        var task = useCases.catalog.definitions.create(definition("Training", TaskSlot.MORNING, List.of(step)));
        mount(timers);
        title("Training");
        return repository.steps.occurrenceSteps(repository.today.openOccurrence(task).id).get(0).id;
    }

    @Test public void sharedListControlsAndSelectionUseLoadedRowsWithoutRoomReads() throws Exception {
        closeDatabase();
        RoomTrace sql = RoomTrace.allThreads();
        openDatabase(sql);
        add("Frühstück", TaskSlot.MORNING);
        add("Abendessen", TaskSlot.EVENING);
        mount();
        var catalog = useCases.catalog;
        sql.clear();
        var management = new TaskManagementViewModel(catalog.loadTaskCatalog, catalog.definitions,
                catalog.moveScheduleEntry, catalog.transferTaskSteps, new AndroidUiTextProvider(context),
                new SavedStateHandle(), new DirectExecutor(), invalidations, Runnable::run,
                destination -> { }, viewModel.taskList);
        var projections = new ArrayList<String>();
        try (var subscription = PresentationTrace.subscribe(event -> {
            if (event.owner.equals("task-list") && event.kind.equals("projected"))
                projections.add(event.detail);
        })) {
            // Positive controls for both probes. All workers run inline in this fixture.
            assertFalse(management.state().getValue().catalogLoading);
            assertEquals(sql.readSql().toString(), 3, sql.reads().size());
            var shell = new AppShellScreenState(NavigationDestination.TASK_LIST,
                    DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT));
            Runnable draw = () -> renderer.render(shell, viewModel.state().getValue(),
                    management.state().getValue().content, null);
            draw.run();
            assertEquals(List.of("rows=2"), projections);
            var open = viewModel.state().getValue().today().openTasks;
            var first = open.get(0);
            var second = open.get(1);
            assertEquals("Abendessen", second.row.title);
            assertNotNull(renderer.taskHeader(first.key()));
            sql.clear();
            projections.clear();

            viewModel.dispatch(new TodayAction.SelectTask(second.row.actionTarget.item));
            draw.run();
            assertEquals(second.key(), viewModel.state().getValue().today().focus.actionTarget.item.key());
            assertTrue(projections.isEmpty());

            management.dispatch(TaskManagementAction.queryChanged("abend"));
            draw.run();
            assertNull(renderer.taskHeader(first.key()));
            assertNotNull(renderer.taskHeader(second.key()));
            assertEquals(List.of("rows=1"), projections);

            viewModel.dispatch(new TodayAction.ChooseScope(TaskListScope.ALL));
            draw.run();
            var all = viewModel.state().getValue().today();
            assertEquals(TaskListScope.ALL, all.scope);
            assertEquals(second.key(), all.focus.actionTarget.item.key());
            assertNull(renderer.taskHeader(first.key()));
            assertEquals(List.of("rows=1", "rows=1"), projections);

            viewModel.taskList.setControls(TaskListFilter.defaults(), false);
            draw.run();
            var controls = management.state().getValue().content;
            assertEquals("", controls.query);
            assertEquals(Boolean.FALSE, controls.presentation.priorityOrder);
            assertNotNull(renderer.taskHeader(first.key()));
            assertEquals(List.of("rows=1", "rows=1", "rows=2"), projections);

            projections.clear();
            viewModel.dispatch(new TodayAction.ShowOverview());
            draw.run();
            assertNull(viewModel.state().getValue().today().focus);
            assertTrue(projections.isEmpty());
            assertEquals(List.of(), sql.readSql());
        } finally {
            management.onCleared();
        }
    }

    @Test public void openingDetailLeavesQueueIntactAcrossDatabaseReopen() {
        add("A", TaskSlot.MORNING);
        add("B", TaskSlot.MIDDAY);
        add("C", TaskSlot.EVENING);
        mount();
        assertOrder("A", "B", "C");
        Map<String, List<String>> untouched = domainSnapshot();

        title("C");

        assertEquals("C", viewModel.state().getValue().today().focus.title());
        assertOrder("A", "B", "C");
        assertEquals(untouched, domainSnapshot());
        reopen();
        assertNull(viewModel.state().getValue().today().focus);
        assertOrder("A", "B", "C");
        assertEquals(untouched, domainSnapshot());
    }

    @Test public void laterThroughRendererMovesToSectionEndAndUsesTheNewFocus() {
        add("A", TaskSlot.MORNING);
        add("B", TaskSlot.MORNING);
        add("C", TaskSlot.MIDDAY);
        mount();
        Map<String, List<String>> untouched = domainSnapshot();

        title("A");
        later();
        assertOrder("B", "A", "C");
        title("B");
        later();
        assertOrder("A", "B", "C");
        assertEquals(TaskSlot.MORNING, queue().get(0).slot);
        assertEquals(TaskSlot.MORNING, queue().get(1).slot);
        assertEquals(untouched, domainSnapshot());
    }

    @Test public void sectionEndFocusMovesBehindExistingNextSectionAndPersists() {
        add("A", TaskSlot.MORNING);
        add("B", TaskSlot.MIDDAY);
        mount();
        Map<String, List<String>> untouched = domainSnapshot();
        title("A");
        later();
        assertOrder("B", "A");
        assertEquals(TaskSlot.MIDDAY, queue().get(1).slot);
        reopen();
        assertOrder("B", "A");
        assertEquals(TaskSlot.MIDDAY, queue().get(1).slot);
        assertEquals(untouched, domainSnapshot());
    }

    @Test public void singleFocusLaterTraversesEmptySectionsAndPersistsHiddenState() {
        add("Allein", TaskSlot.MORNING);
        mount();
        Map<String, List<String>> untouched = domainSnapshot();
        title("Allein");
        for (TaskSlot expected : Arrays.asList(TaskSlot.MIDDAY, TaskSlot.EVENING, TaskSlot.LATER)) {
            later();
            assertEquals(expected, queue().get(0).slot);
            assertEquals("Allein", viewModel.state().getValue().today().focus.title());
        }
        later();
        assertTrue(queue().isEmpty());
        assertNull(viewModel.state().getValue().today().focus);
        reopen();
        assertTrue(queue().isEmpty());
        assertNull(viewModel.state().getValue().today().focus);
        assertEquals(untouched, domainSnapshot());
    }

    @Test public void mixedFlowAndTaskSteeringPreservesHistoryCandidatesResourcesAndRewards() {
        TaskId completed = add("Verlauf", TaskSlot.MORNING);
        useCases.today.materializeDue.execute();
        String occurrence = repository.today.openOccurrences().stream()
                .filter(item -> item.taskId.equals(completed)).findFirst().orElseThrow().id;
        useCases.today.occurrences.completeOccurrence(occurrence);
        add("Aufgabe", TaskSlot.MORNING);
        List<TaskStepDefinition> steps = Arrays.asList(
                StepTestFixtures.definition("start", 0, "Waschen", 0, 0,
                        StepAmount.duration(60), "", StepActivationKind.SCHEDULED),
                StepTestFixtures.definition("end", 1, "Aufhängen", 0, 0,
                        StepAmount.none(), "", StepActivationKind.FOLLOW_UP));
        TaskId flow = useCases.catalog.definitions.create(definition("Wäsche", TaskSlot.MORNING, steps));
        useCases.flows.saveGraph.execute(new FlowGraphEdit(flow, "Wäsche",
                new FlowTileGraph(Arrays.asList("start", "end"),
                        Collections.singletonList(new FlowTileGraph.Link("start", "end"))),
                steps, new LinkedHashMap<>(Map.of("start", FlowDelayPolicy.fixed(60_000), "end", FlowDelayPolicy.fixed(0))),
                Collections.singletonList(new FlowGraphEdit.Resource("washer", null, "Maschine", 1, true)),
                Collections.singletonList(new FlowGraphEdit.Binding(new FlowGraphEdit.Lease(
                        "lease", null, "washer", "start", "end", 1), false))));
        mount();
        assertOrder("Aufgabe", "Wäsche");
        Map<String, List<String>> untouched = domainSnapshot();
        assertFalse(untouched.get("flow_candidates").isEmpty());
        assertFalse(untouched.get("capacity_resources").isEmpty());
        assertFalse(untouched.get("reward_bookings").isEmpty());
        assertEquals(1, viewModel.state().getValue().today().completedToday.size());

        title("Wäsche");
        assertOrder("Aufgabe", "Wäsche");
        viewModel.dispatch(new TodayAction.ShowOverview());
        render();
        hide("Wäsche");
        assertOrder("Aufgabe");
        reopen();
        assertOrder("Aufgabe");
        restore("Wäsche");
        assertOrder("Aufgabe", "Wäsche");
        assertEquals(untouched, domainSnapshot());
        assertEquals(1, viewModel.state().getValue().today().completedToday.size());
    }

    @Test public void hideSurvivesReopenAndExpiresOnNextDayWithoutChangingTheTask() {
        add("A", TaskSlot.MORNING);
        add("B", TaskSlot.EVENING);
        mount();
        Map<String, List<String>> unchanged = domainSnapshot();
        hide("A");
        assertOrder("B");
        reopen();
        assertOrder("B");
        java.time.LocalDate tomorrow = clock.today().plusDays(1);
        assertEquals(2, TodayQueue.visible(useCases.today.loadDashboard.execute(tomorrow), tomorrow).size());
        restore("A");
        assertOrder("A", "B");
        assertEquals(unchanged, domainSnapshot());
    }

    @Test public void aLongTaskKeepsOpenStepsAndASeparateCollapsedDoneGroup() {
        List<TaskStepDefinition> steps = new ArrayList<>();
        for (int i = 1; i <= 14; i++)
            steps.add(StepTestFixtures.definition(null, i - 1, "Schritt " + i, 0, 0,
                    StepAmount.none(), "", StepActivationKind.SCHEDULED));
        TaskId id = useCases.catalog.definitions.create(definition("Lange Aufgabe", TaskSlot.MORNING, steps));
        useCases.today.materializeDue.execute();
        String occurrence = repository.today.openOccurrences().stream()
                .filter(item -> item.taskId.equals(id)).findFirst().orElseThrow().id;
        List<de.thonktank.autosecretary.domain.model.OccurrenceStep> current =
                repository.steps.occurrenceSteps(occurrence);
        for (int i = 0; i < 5; i++) useCases.today.steps.toggleStep(current.get(i).id);
        mount();
        title("Lange Aufgabe");
        assertEquals(9, viewModel.state().getValue().feature.focus.rows.size());
        assertTrue(viewModel.state().getValue().feature.focus.rows.get(0).expanded());
        content.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertNotNull(find(content, view -> view instanceof TextView
                && "Schritt 14".contentEquals(((TextView) view).getText())));
        assertNull(find(content, view -> view instanceof TextView
                && ((TextView) view).getText().toString().endsWith("Schritt 1")));
        View done = find(content, view -> view instanceof TextView
                && "Erledigt (5)".contentEquals(((TextView) view).getText()));
        assertNotNull(done);
        assertTrue(done.performClick());
        assertNotNull(find(content, view -> view instanceof TextView
                && ((TextView) view).getText().toString().endsWith("Schritt 1")));
    }

    @Test public void quickAddAndReorderKeepTemplateAndExecutionOrderIndependent() {
        TaskId task = add("Aufgabe", TaskSlot.MORNING);
        mount();
        title("Aufgabe");
        String occurrence = viewModel.state().getValue().today().focus.itemId();
        View addButton = find(content, view -> view.getId() == R.id.today_add_step);
        assertNotNull(addButton);
        assertEquals("+ Schritt", ((TextView) addButton).getText().toString());
        for (String title : Arrays.asList("Erster", "Zweiter", "Dritter")) {
            createStep(occurrence, title);
            render();
        }
        var steps = repository.steps.occurrenceSteps(occurrence);
        assertEquals(Arrays.asList("Erster", "Zweiter", "Dritter"),
                steps.stream().map(step -> step.text).collect(java.util.stream.Collectors.toList()));
        List<String> canonical = steps.stream().map(step -> step.id)
                .collect(java.util.stream.Collectors.toList());
        String moving = steps.get(2).id;
        viewModel.dispatch(new TodayAction.BeginReorder(moving, canonical));
        viewModel.dispatch(new TodayAction.PreviewReorder(moving,
                Arrays.asList(moving, steps.get(0).id, steps.get(1).id)));
        viewModel.dispatch(new TodayAction.DropReorder(moving, steps.get(0).id));
        render();
        reopen();
        assertEquals(Arrays.asList("Dritter", "Erster", "Zweiter"),
                repository.steps.occurrenceSteps(occurrence).stream()
                        .map(step -> step.text).collect(java.util.stream.Collectors.toList()));
        assertEquals(Arrays.asList("Erster", "Zweiter", "Dritter"),
                repository.stepTemplates.templates(task).stream()
                        .map(step -> step.text).collect(java.util.stream.Collectors.toList()));
    }

    @Test public void removingUntouchedStepDeletesTemplateAndSelectedExecutionOnly() {
        TaskId task = add("Aufgabe", TaskSlot.MORNING);
        mount();
        title("Aufgabe");
        String occurrence = viewModel.state().getValue().today().focus.itemId();
        createStep(occurrence, "Entfernen");
        createStep(occurrence, "Behalten");
        render();
        var rows = repository.steps.occurrenceSteps(occurrence);
        String removed = rows.get(0).id;
        String retained = rows.get(1).id;
        viewModel.dispatch(new TodayAction.RemoveTodayStep(removed));
        render();
        reopen();
        assertNull(repository.steps.findOccurrenceStep(removed));
        assertEquals(retained, repository.steps.occurrenceSteps(occurrence).get(0).id);
        assertEquals(1, repository.stepTemplates.templates(task).size());
        assertEquals("Behalten", repository.stepTemplates.templates(task).get(0).text);
        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.UNAVAILABLE,
                useCases.today.removeTodayStep.execute(removed));
    }

    @Test public void removingFirstTemplateKeepsBothIndependentOrdersDenseAfterReopen() {
        verifyDenseRemoval(0);
    }

    @Test public void removingMiddleTemplateKeepsBothIndependentOrdersDenseAfterReopen() {
        verifyDenseRemoval(1);
    }

    @Test public void removingLastTemplateKeepsBothIndependentOrdersDenseAfterReopen() {
        verifyDenseRemoval(2);
    }

    private void verifyDenseRemoval(int removedIndex) {
        var definition = new TaskDefinition("Zwei Termine", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "", List.of(
                        StepTestFixtures.definition(null, 0, "A", 0, 0,
                                StepAmount.none(), "", StepActivationKind.SCHEDULED),
                        StepTestFixtures.definition(null, 1, "B", 0, 0,
                                StepAmount.none(), "", StepActivationKind.SCHEDULED),
                        StepTestFixtures.definition(null, 2, "C", 0, 0,
                                StepAmount.none(), "", StepActivationKind.SCHEDULED)));
        TaskId task = useCases.catalog.definitions.create(definition);
        useCases.today.materializeDue.execute();
        var target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var other = repository.today.openOccurrence(task, TaskSlot.EVENING);
        assertNotNull(target);
        assertNotNull(other);
        mount();
        var rows = repository.steps.occurrenceSteps(target.id);
        var templates = repository.stepTemplates.templates(task);
        var otherBefore = repository.steps.occurrenceSteps(other.id);
        assertEquals(3, otherBefore.size());
        var removed = rows.get(removedIndex);
        String moving = rows.get(2).id;
        List<String> reordered = List.of(moving, rows.get(0).id, rows.get(1).id);
        viewModel.dispatch(new TodayAction.BeginReorder(moving,
                rows.stream().map(row -> row.id).collect(java.util.stream.Collectors.toList())));
        viewModel.dispatch(new TodayAction.PreviewReorder(moving, reordered));
        viewModel.dispatch(new TodayAction.DropReorder(moving, rows.get(0).id));
        render();
        assertEquals(reordered, repository.steps.occurrenceSteps(target.id).stream()
                .map(row -> row.id).collect(java.util.stream.Collectors.toList()));

        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.REMOVED,
                useCases.today.removeTodayStep.execute(removed.id));
        reopen();
        var remainingTemplates = repository.stepTemplates.templates(task);
        var remainingRows = repository.steps.occurrenceSteps(target.id);
        assertNull(repository.steps.findOccurrenceStep(removed.id));
        assertNull(repository.findTemplate(removed.sourceTemplateId));
        assertEquals(templates.stream().filter(row -> !row.id.equals(removed.sourceTemplateId))
                        .map(row -> row.id).collect(java.util.stream.Collectors.toList()),
                remainingTemplates.stream().map(row -> row.id).collect(java.util.stream.Collectors.toList()));
        assertEquals(reordered.stream().filter(id -> !id.equals(removed.id))
                        .collect(java.util.stream.Collectors.toList()),
                remainingRows.stream().map(row -> row.id).collect(java.util.stream.Collectors.toList()));
        var otherAfter = repository.steps.occurrenceSteps(other.id);
        assertEquals(otherBefore.size(), otherAfter.size());
        for (int j = 0; j < otherBefore.size(); j++) {
            assertEquals(otherBefore.get(j).id, otherAfter.get(j).id);
            assertEquals(otherBefore.get(j).position, otherAfter.get(j).position);
            assertEquals(otherBefore.get(j).done, otherAfter.get(j).done);
        }
        assertEquals(List.of(0, 1), remainingTemplates.stream().map(row -> row.position)
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(List.of(0, 1), remainingRows.stream().map(row -> row.position)
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.UNAVAILABLE,
                useCases.today.removeTodayStep.execute(removed.id));
    }

    @Test public void renameAndTransferAfterRemovingFirstStepUseThePersistedDefinition() throws Exception {
        TaskId task = useCases.catalog.definitions.create(new TaskDefinition("Zwei Termine", 15,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "Notiz", List.of(
                        StepTestFixtures.definition(null, 0, "A", 0, 0,
                                StepAmount.none(), "", StepActivationKind.SCHEDULED),
                        StepTestFixtures.definition(null, 1, "B", 0, 0,
                                StepAmount.repetitions(5), "B-Notiz", StepActivationKind.SCHEDULED),
                        StepTestFixtures.definition(null, 2, "C", 0, 0,
                                StepAmount.none(), "C-Notiz", StepActivationKind.SCHEDULED))));
        useCases.today.materializeDue.execute();
        var target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        var other = repository.today.openOccurrence(task, TaskSlot.EVENING);
        var initial = repository.stepTemplates.templates(task);
        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.REMOVED,
                useCases.today.removeTodayStep.execute(repository.steps.occurrenceSteps(target.id).get(0).id));
        reopen();
        var before = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0);
        assertEquals(List.of(initial.get(1).id, initial.get(2).id),
                before.definition.steps.stream().map(step -> step.id).toList());
        assertEquals(TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit, before.definition.timeOfDayMask);
        var placements = repository.catalog.scheduleEntries(task).stream().map(row -> row.id).toList();

        // Both metadata-only write paths must preserve the complete surviving definition.
        var sqlite = database.getOpenHelper().getWritableDatabase();
        for (String table : List.of("task_steps", "task_schedule_entries"))
            for (String operation : List.of("INSERT", "UPDATE", "DELETE"))
                sqlite.execSQL("CREATE TRIGGER reject_" + table + "_" + operation + " BEFORE " + operation
                        + " ON " + table + " BEGIN SELECT RAISE(ABORT,'unexpected write'); END");
        TaskDefinition live = before.definition;
        var editorDraft = new TaskDefinition("Editor-Titel", live.estimatedMinutes, live.fallbackSlot,
                live.recurrence, live.intervalDays, live.weekdayMask, live.timeOfDayMask, live.boundKind,
                live.boundUntilOn, live.boundWeeks, live.remainingCount, live.deadlineOn, live.note,
                live.missedOccurrenceMode, live.steps);
        useCases.catalog.saveTaskConfiguration.updateOnce("rename-after-remove", task, live, editorDraft);
        assertEquals("Editor-Titel", repository.catalog.findTask(task).title);
        var opened = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0);
        assertEquals(live.steps, opened.definition.steps);

        var codec = new de.thonktank.autosecretary.agent.AgentJsonCodec();
        var proposal = new AgentTaskChangeSet("rename-agent", "Umbenennen", List.of(
                AgentTaskOperation.update(task, opened.fingerprint, opened.definition)));
        var payload = new org.json.JSONObject(codec.proposal(proposal));
        payload.getJSONArray("operations").getJSONObject(0).getJSONObject("definition").put("title", "Agent-Titel");
        var confirmed = codec.proposal(payload.toString());
        assertEquals(opened.fingerprint, useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0).fingerprint);
        assertEquals(AgentTaskChangeResult.Status.APPLIED,
                useCases.catalog.applyAgentTaskChangeSet.execute(confirmed).status);
        var after = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0);
        assertEquals("Agent-Titel", after.definition.title);
        assertEquals(live.steps, after.definition.steps);
        assertEquals(live.note, after.definition.note);
        assertEquals(live.estimatedMinutes, after.definition.estimatedMinutes);
        assertEquals(live.timeOfDayMask, after.definition.timeOfDayMask);
        assertEquals(placements, repository.catalog.scheduleEntries(task).stream().map(row -> row.id).toList());
        assertEquals(3, repository.steps.occurrenceSteps(other.id).size());
        for (String table : List.of("task_steps", "task_schedule_entries"))
            for (String operation : List.of("INSERT", "UPDATE", "DELETE"))
                sqlite.execSQL("DROP TRIGGER reject_" + table + "_" + operation);

        var move = useCases.catalog.transferTaskSteps;
        var result = move.execute(new de.thonktank.autosecretary.domain.steps.StepMoveRequest(
                TaskStepId.of(initial.get(2).id), task, Optional.of(TaskStepId.of(initial.get(1).id))));
        assertEquals(de.thonktank.autosecretary.domain.steps.StepTransferResult.DEFINITION_AND_TODAY_MOVED, result);
        assertEquals(List.of(initial.get(2).id, initial.get(1).id),
                repository.stepTemplates.templates(task).stream().map(row -> row.id).toList());
    }

    @Test public void removalRollsBackBothOrdersWhenSnapshotPositionWriteFails() {
        TaskId task = useCases.catalog.definitions.create(TaskDefinition.basic("Rollback",
                TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of("A", "B", "C")));
        useCases.today.materializeDue.execute();
        var target = repository.today.openOccurrence(task);
        var templates = repository.stepTemplates.templates(task);
        var rows = repository.steps.occurrenceSteps(target.id);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER reject_snapshot_position BEFORE UPDATE OF position ON occurrence_steps "
                        + "BEGIN SELECT RAISE(ABORT,'position write rejected'); END");
        assertThrows(RuntimeException.class, () -> useCases.today.removeTodayStep.execute(rows.get(0).id));
        reopen();
        assertEquals(templates.stream().map(row -> row.id).toList(),
                repository.stepTemplates.templates(task).stream().map(row -> row.id).toList());
        assertEquals(rows.stream().map(row -> row.id).toList(),
                repository.steps.occurrenceSteps(target.id).stream().map(row -> row.id).toList());
        assertEquals(List.of(0, 1, 2), repository.stepTemplates.templates(task).stream().map(row -> row.position).toList());
        assertEquals(List.of(0, 1, 2), repository.steps.occurrenceSteps(target.id).stream().map(row -> row.position).toList());
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_snapshot_position");
        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.REMOVED,
                useCases.today.removeTodayStep.execute(rows.get(0).id));
    }

    @Test public void removingStartedStepPreservesResultsAndTemplate() {
        var step = StepTestFixtures.definition(null, 0, "Training", 0, 0,
                StepAmount.none(), "", StepActivationKind.SCHEDULED);
        var other = StepTestFixtures.definition(null, 1, "Nächster", 0, 0,
                StepAmount.none(), "", StepActivationKind.SCHEDULED);
        var task = useCases.catalog.definitions.create(definition("Routine", TaskSlot.MORNING, List.of(step, other)));
        mount();
        title("Routine");
        String occurrence = viewModel.state().getValue().today().focus.itemId();
        String id = repository.steps.occurrenceSteps(occurrence).get(0).id;
        viewModel.dispatch(new TodayAction.ToggleStep(id));
        render();
        var before = repository.steps.findOccurrenceStep(id);
        assertTrue(before.done);
        assertEquals(de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.PROTECTED,
                useCases.today.removeTodayStep.execute(id));
        assertTrue(repository.steps.findOccurrenceStep(id).done);
        assertEquals(2, repository.stepTemplates.templates(task).size());
    }

    @Test public void morningHarvestUndoLeavesEveningQueueIntact() {
        verifyIndependentSlotUndo(TaskSlot.MORNING, TaskSlot.EVENING, MissedOccurrenceMode.COLLAPSE);
    }

    @Test public void eveningHarvestUndoLeavesMorningQueueIntactInAccumulate() {
        verifyIndependentSlotUndo(TaskSlot.EVENING, TaskSlot.MORNING, MissedOccurrenceMode.ACCUMULATE);
    }

    private void verifyIndependentSlotUndo(TaskSlot harvestedSlot, TaskSlot otherSlot,
                                           MissedOccurrenceMode mode) {
        var definition = new TaskDefinition("Zwei Termine", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "", mode, List.of(
                        StepTestFixtures.definition(null, 0, "Schritt", 0, 0,
                                StepAmount.none(), "", StepActivationKind.SCHEDULED)));
        TaskId task = useCases.catalog.definitions.create(definition);
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, harvestedSlot);
        Occurrence other = repository.today.openOccurrence(task, otherSlot);
        assertNotNull(target);
        assertNotNull(other);
        String targetStep = repository.steps.occurrenceSteps(target.id).get(0).id;
        String otherStep = repository.steps.occurrenceSteps(other.id).get(0).id;
        useCases.today.steps.toggleStep(targetStep);
        int xpBeforeHarvest = repository.rewards.xp();
        String owner = ComboProgress.taskOwner(task);
        RewardReceipt harvest = useCases.today.occurrences.harvestOccurrence(target.id);
        assertTrue(harvest.xp > 0);
        RewardBooking original = harvest.bookings.get(0);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
        assertEquals(xpBeforeHarvest + harvest.xp, repository.rewards.xp());
        int comboAfterHarvest = repository.rewards.combo(owner).points;
        LocalDate cursor = repository.catalog.findTask(task).calendar.nextDueOn;
        var targetObligations = repository.resolvedComboObligations(
                owner, harvestedSlot, target.id, day);
        var otherObligations = repository.openComboObligations(owner, otherSlot);
        assertEquals(1, targetObligations.size());
        assertEquals(1, otherObligations.size());

        // Recreate both Room and the actual history-action owner before undo.
        reopen();
        var history = viewModel.state().getValue().today().completedToday.stream()
                .filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertTrue(history.undoAvailable);
        viewModel.dispatch(new TodayAction.UndoOccurrence(history.occurrenceId));
        render();

        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(target.id).state);
        assertEquals(target.id, repository.today.openOccurrence(task, harvestedSlot).id);
        assertTrue(repository.steps.findOccurrenceStep(targetStep).done);
        assertEquals(xpBeforeHarvest, repository.rewards.xp());
        assertEquals(comboAfterHarvest - original.comboPointDelta, repository.rewards.combo(owner).points);
        var reversals = repository.rewards.rewardBookings(target.id).stream()
                .filter(row -> original.id.equals(row.reversesBookingId)).toList();
        assertEquals(1, reversals.size());
        assertEquals(-original.xpDelta, reversals.get(0).xpDelta);
        assertEquals(-original.comboPointDelta, reversals.get(0).comboPointDelta);
        assertEquals(original.xpDelta, repository.rewards.findRewardBooking(original.id).xpDelta);
        assertEquals(targetObligations.get(0).id,
                repository.openComboObligations(owner, harvestedSlot).get(0).id);
        assertEquals(otherObligations.get(0).id,
                repository.openComboObligations(owner, otherSlot).get(0).id);
        assertEquals(other.id, repository.today.openOccurrence(task, otherSlot).id);
        assertEquals(other.sortOrder, repository.today.findOccurrence(other.id).sortOrder);
        assertEquals(other.scheduledOn, repository.today.findOccurrence(other.id).scheduledOn);
        assertFalse(repository.steps.findOccurrenceStep(otherStep).done);
        assertTrue(repository.rewards.rewardBookings(other.id).isEmpty());
        assertEquals(cursor, repository.catalog.findTask(task).calendar.nextDueOn);

        reopen();
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(target.id).state);
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(xpBeforeHarvest, repository.rewards.xp());
        assertEquals(1L, repository.rewards.rewardBookings(target.id).stream()
                .filter(row -> original.id.equals(row.reversesBookingId)).count());
        RewardReceipt again = useCases.today.occurrences.harvestOccurrence(target.id);
        assertTrue(again.xp > 0);
        assertNotEquals(original.transactionId, again.transactionId);
        assertEquals(xpBeforeHarvest + again.xp, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
        assertEquals(other.id, repository.today.openOccurrence(task, otherSlot).id);

        // A stale history command from yesterday must not reverse the new harvest.
        day = day.plusDays(1);
        var beforeLateUndo = domainSnapshot();
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(beforeLateUndo, domainSnapshot());
    }

    @Test public void zeroResultUndoReopensOnlyItsSlotWithoutCreatingBookings() {
        TaskId task = useCases.catalog.definitions.create(new TaskDefinition("Nullergebnis", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.COLLAPSE, List.of(
                        StepTestFixtures.definition(null, 0, "Wiederholungen", 0, 0,
                                StepAmount.repetitions(10), "", StepActivationKind.SCHEDULED))));
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        Occurrence other = repository.today.openOccurrence(task, TaskSlot.EVENING);
        String step = repository.steps.occurrenceSteps(target.id).get(0).id;
        assertEquals(0, useCases.today.steps.recordRepetitionResult(step, 0).xp);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
        assertTrue(repository.rewards.rewardBookings(target.id).isEmpty());
        int xp = repository.rewards.xp();
        reopen();
        var history = viewModel.state().getValue().today().completedToday.stream()
                .filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertTrue(history.undoAvailable);
        viewModel.dispatch(new TodayAction.UndoOccurrence(history.occurrenceId));
        render();
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(target.id).state);
        assertEquals(List.of(0), repository.steps.findOccurrenceStep(step).repetitionProgress.repetitions());
        assertTrue(repository.rewards.rewardBookings(target.id).isEmpty());
        assertEquals(xp, repository.rewards.xp());
        assertEquals(other.id, repository.today.openOccurrence(task, TaskSlot.EVENING).id);
        assertEquals(other.sortOrder, repository.today.findOccurrence(other.id).sortOrder);
        var after = domainSnapshot();
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(after, domainSnapshot());
    }

    @Test public void sameSlotBacklogBlocksUndoEvenWhenHidden() {
        TaskId task = useCases.catalog.definitions.create(new TaskDefinition("Rückstand", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of()));
        useCases.today.materializeDue.execute();
        day = day.plusDays(1);
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        RewardReceipt harvested = useCases.today.occurrences.harvestOccurrence(target.id);
        assertTrue(harvested.xp > 0);
        Occurrence conflict = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotNull(conflict);
        assertNotEquals(target.id, conflict.id);

        reopen();
        var history = viewModel.state().getValue().today().completedToday.stream()
                .filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertFalse(history.undoAvailable);
        var conflictTarget = viewModel.state().getValue().today().openTasks.stream()
                .filter(row -> row.row.actionTarget.item.id.equals(conflict.id))
                .findFirst().orElseThrow().row.actionTarget;
        viewModel.dispatch(new TodayAction.HideTask(conflictTarget.item));
        render();
        assertFalse(viewModel.state().getValue().today().completedToday.stream()
                .filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow().undoAvailable);
        var before = domainSnapshot();
        String owner = ComboProgress.taskOwner(task);
        int points = repository.rewards.combo(owner).points;
        var obligations = repository.resolvedComboObligations(owner, target.slot, target.id, day);
        // A stale caller can still issue the command; the transaction must not write.
        viewModel.dispatch(new TodayAction.UndoOccurrence(target.id));
        render();
        assertEquals(before, domainSnapshot());
        assertEquals(points, repository.rewards.combo(owner).points);
        assertEquals(obligations.stream().map(row -> row.id).toList(),
                repository.resolvedComboObligations(owner, target.slot, target.id, day)
                        .stream().map(row -> row.id).toList());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
    }

    @Test public void defensiveCollapseConflictBlocksHistoryUndo() {
        TaskId task = useCases.catalog.definitions.create(new TaskDefinition("COLLAPSE-Konflikt", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.COLLAPSE, List.of()));
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertTrue(useCases.today.occurrences.harvestOccurrence(target.id).xp > 0);
        // Defensive legacy/corrupt snapshot, not a state produced by regular COLLAPSE planning.
        Occurrence conflict = new Occurrence("defensive-collapse-open", task, day.plusDays(1),
                TaskSlot.MORNING, OccurrenceState.OPEN, 0, null);
        repository.today.insertOccurrence(conflict);
        assertEquals(conflict.id, repository.today.openOccurrence(task, TaskSlot.MORNING).id);
        var mapper = DashboardTexts.projection(new AndroidUiTextProvider(context));
        var history = mapper.mapOverview(useCases.today.loadDashboard.execute(day), day).completedToday
                .stream().filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertFalse(history.undoAvailable);
        var before = domainSnapshot();
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(before, domainSnapshot());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
    }

    @Test public void conditionUndoRetainsTaskWideConflictGuard() {
        TaskId task = add("Vorhaben", TaskSlot.MORNING);
        // Restore a legacy ongoing task. The current editor cannot change these fields.
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE tasks SET ongoing=1, conditionText='Bedingung erfüllt' WHERE id=?", new Object[]{task.value});
        assertNull(repository.today.openOccurrence(task));
        RewardReceipt closed = useCases.today.occurrences.closeCondition(task);
        assertTrue(closed.xp > 0);
        Occurrence target = repository.occurrences(task).get(0);
        assertEquals(OccurrenceKind.CONDITION, target.kind);
        assertTrue(repository.catalog.findTask(task).conditionDone);
        // Explicit persisted conflict in a different slot; the condition is task-wide.
        Occurrence conflict = new Occurrence("defensive-condition-open", task, day,
                TaskSlot.EVENING, OccurrenceState.OPEN, 0, null);
        repository.today.insertOccurrence(conflict);
        assertNotNull(repository.today.findOccurrence(conflict.id));
        var mapper = DashboardTexts.projection(new AndroidUiTextProvider(context));
        var history = mapper.mapOverview(useCases.today.loadDashboard.execute(day), day).completedToday
                .stream().filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertFalse(history.undoAvailable);
        var before = domainSnapshot();
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(before, domainSnapshot());
        database.occurrences().deleteOccurrence(conflict.id);
        assertTrue(mapper.mapOverview(useCases.today.loadDashboard.execute(day), day).completedToday
                .stream().filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow()
                .undoAvailable);
        assertEquals(-closed.xp, useCases.today.occurrences.undoOccurrence(target.id).xp);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(target.id).state);
        assertFalse(repository.catalog.findTask(task).conditionDone);
        assertFalse(repository.catalog.findTask(task).archived);
    }

    @Test public void flowOccurrenceUndoRemainsOwnedByFlowRuntime() {
        TaskId task = add("Flow-Schutz", TaskSlot.MORNING);
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        RewardReceipt harvested = useCases.today.occurrences.harvestOccurrence(target.id);
        assertTrue(harvested.xp > 0);
        // Defensive persisted FLOW_STEP fixture with a reversible original booking.
        // Regular graph execution has its own lifecycle and does not create this harvest.
        Occurrence flow = Occurrence.flowStep(target.id, task, day, target.slot,
                target.sortOrder, "defensive-flow-run", 1).complete(day);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE occurrences SET kind='FLOW_STEP', sourceKey=?, flowRunId=?, flowExecutionSequence=? WHERE id=?",
                new Object[]{flow.sourceKey, flow.flowRunId, flow.flowExecutionSequence, flow.id});
        assertEquals(OccurrenceKind.FLOW_STEP, repository.today.findOccurrence(target.id).kind);
        assertNull(repository.today.openOccurrence(task, target.slot));
        var mapper = DashboardTexts.projection(new AndroidUiTextProvider(context));
        assertFalse(mapper.mapOverview(useCases.today.loadDashboard.execute(day), day).completedToday
                .stream().anyMatch(row -> target.id.equals(row.occurrenceId)));
        var before = domainSnapshot();
        useCases.today.occurrences.undoOccurrence(target.id);
        assertEquals(before, domainSnapshot());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(target.id).state);
    }

    @Test public void confirmedDayEndRemainsInHistoryAfterDatabaseReopen() {
        TaskId id = add("Anrufen", TaskSlot.MORNING);
        mount();
        var target = viewModel.state().getValue().today().openTasks.get(0).row.actionTarget;
        viewModel.dispatch(new TodayAction.RequestEndDay(target));
        TodayRequest request = viewModel.state().getValue().firstRequest();
        assertEquals(TodayRequest.Kind.CONFIRM_END_DAY, request.kind);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest(request.id));
        render();
        assertOrder("Anrufen");

        viewModel.dispatch(new TodayAction.RequestEndDay(target));
        request = viewModel.state().getValue().firstRequest();
        viewModel.dispatch(new TodayAction.ConfirmEndDay(request.id));
        viewModel.dispatch(new TodayAction.ConfirmEndDay(request.id));
        render();
        assertOrder();
        var completed = viewModel.state().getValue().today().completedToday.get(0);
        assertTrue(completed.endedForToday);
        assertEquals(0, completed.awardedXp);
        reopen();
        assertOrder();
        var history = viewModel.state().getValue().today().completedToday.get(0);
        assertTrue(history.endedForToday);
        assertTrue(history.undoAvailable);
        viewModel.dispatch(new TodayAction.UndoOccurrence(history.occurrenceId));
        render();
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(history.occurrenceId).state);
        assertTrue(repository.rewards.rewardBookings(history.occurrenceId).isEmpty());
        assertOrder("Anrufen");
    }

    @Test public void accumulatingDayEndCanBeUndoneDespiteSameSlotBacklog() {
        TaskId task = useCases.catalog.definitions.create(new TaskDefinition("Tagesende mit Rückstand", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of()));
        useCases.today.materializeDue.execute();
        day = day.plusDays(1);
        useCases.today.materializeDue.execute();
        Occurrence target = repository.today.openOccurrence(task, TaskSlot.MORNING);
        int xp = repository.rewards.xp();
        assertEquals(0, useCases.today.occurrences.endForToday(target.id, day).xp);
        assertEquals(OccurrenceState.ENDED_FOR_TODAY, repository.today.findOccurrence(target.id).state);
        Occurrence backlog = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotNull(backlog);
        assertNotEquals(target.id, backlog.id);
        reopen();
        var history = viewModel.state().getValue().today().completedToday.stream()
                .filter(row -> row.occurrenceId.equals(target.id)).findFirst().orElseThrow();
        assertTrue(history.endedForToday);
        assertTrue(history.undoAvailable);
        viewModel.dispatch(new TodayAction.UndoOccurrence(history.occurrenceId));
        render();
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(target.id).state);
        assertEquals(target.id, repository.today.openOccurrence(task, TaskSlot.MORNING).id);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(backlog.id).state);
        assertEquals(backlog.sortOrder, repository.today.findOccurrence(backlog.id).sortOrder);
        assertTrue(repository.rewards.rewardBookings(target.id).isEmpty());
        assertEquals(xp, repository.rewards.xp());
    }

    @Test public void accumulatingSlotStaysClosedUntilTomorrowAndCarriesRemainingWorkOnce() {
        List<TaskStepDefinition> steps = List.of(
                StepTestFixtures.definition(null, 0, "Erledigt", 0, 0, StepAmount.none(),
                        "", StepActivationKind.SCHEDULED),
                StepTestFixtures.definition(null, 1, "Offen", 0, 0, StepAmount.none(),
                        "", StepActivationKind.SCHEDULED));
        LocalDate firstDay = day;
        TaskId id = useCases.catalog.definitions.create(new TaskDefinition("Rückstand", null,
                TaskSlot.MORNING, Recurrence.INTERVAL, 1, 0, TimeOfDay.MORNING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, steps));
        useCases.today.materializeDue.execute();
        day = day.plusDays(1);
        mount();
        var target = viewModel.state().getValue().today().openTasks.get(0).row.actionTarget;
        var current = repository.steps.occurrenceSteps(target.item.id);
        useCases.today.steps.toggleStep(current.get(0).id);

        viewModel.dispatch(new TodayAction.RequestEndDay(target));
        viewModel.dispatch(new TodayAction.ConfirmEndDay(viewModel.state().getValue().firstRequest().id));
        render();
        assertOrder();
        day = day.plusDays(1);
        reopen();
        useCases.today.materializeDue.execute();
        assertOrder("Rückstand");
        Occurrence next = repository.today.earliestOpenOccurrence(id);
        assertEquals(firstDay, next.scheduledOn);
        assertEquals(List.of("Offen"), repository.steps.occurrenceSteps(next.id).stream()
                .map(step -> step.text).collect(java.util.stream.Collectors.toList()));
        assertEquals(3, repository.occurrences(id).stream()
                .filter(value -> value.state == OccurrenceState.OPEN).count());
    }

    @Test public void closeConfirmationForwardsTheSelectedTaskAndAcknowledgesOnlyItsRequest() {
        TaskId task = add("Tagesabschluss", TaskSlot.EVENING);
        mount();
        viewModel.dispatch(new TodayAction.RequestClose(task.value, "Tagesabschluss"));
        TodayRequest request = viewModel.state().getValue().firstRequest();
        assertNotNull(request);
        assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, request.kind);
        assertEquals(task.value, request.taskId);
        assertEquals("Tagesabschluss", request.title);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest("other-request"));
        assertEquals(request.id, viewModel.state().getValue().firstRequest().id);
        viewModel.dispatch(new TodayAction.AcknowledgeRequest(request.id));
        assertNull(viewModel.state().getValue().firstRequest());
    }

    private TaskId add(String title, TaskSlot slot) {
        return useCases.catalog.definitions.create(definition(title, slot, Collections.emptyList()));
    }

    private void createStep(String occurrence, String title) {
        View addButton = find(content, view -> view.getId() == R.id.today_add_step);
        assertNotNull(addButton);
        assertTrue(addButton.performClick());
        ShadowLooper.idleMainLooper();
        StepCreateDraft draft = (StepCreateDraft) viewModel.state().getValue().stepDialog;
        assertNotNull(draft);
        assertEquals(occurrence, draft.occurrenceId);
        assertFalse(draft.showCadence());
        viewModel.changeStepEdit(draft.id, draft.step.id,
                de.thonktank.autosecretary.editor.EditorStepChange.title(title));
        viewModel.saveStepDialog();
        ShadowLooper.idleMainLooper();
        assertNull(viewModel.state().getValue().stepDialog);
    }
    private TaskDefinition definition(String title, TaskSlot slot, List<TaskStepDefinition> steps) {
        return new TaskDefinition(title, null, slot, Recurrence.ONCE, 1, 0, 0,
                TaskBoundKind.FOREVER, null, null, null, null, "", steps);
    }
    private void openDatabase() { openDatabase(null); }
    private void openDatabase(RoomTrace trace) {
        var builder = Room.databaseBuilder(context, AppDatabase.class, DATABASE).allowMainThreadQueries()
                .setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run);
        if (trace != null) builder.setQueryCallback(trace, Runnable::run);
        database = builder.build();
        repository = new RoomRepositoryFixture(database);
        useCases = new ApplicationUseCaseComposition(database, clock, () -> "integration-" + (++sequence),
                ComboPolicySource.defaults());
    }
    private void closeDatabase() {
        if (viewModel != null) { viewModel.onCleared(); viewModel = null; }
        if (invalidations != null) { invalidations.close(); invalidations = null; }
        if (database != null) database.close();
    }
    private void reopen() { closeDatabase(); openDatabase(); mount(); }
    private void mount() { mount(null); }

    private void mount(TimerManager timers) {
        CalendarDataSource calendar = new CalendarDataSource() {
            public CalendarResult loadToday() { return new CalendarResult.Success(Collections.emptyList()); }
            public Subscription observeChanges(Runnable observer) { return () -> { }; }
        };
        UiPreferences preferences = new UiPreferences(context, logger);
        invalidations = new PresentationInvalidationSource(new DatabaseInvalidationSource(database),
                new CalendarInvalidationSource(calendar), new PreferenceInvalidationSource(preferences),
                TestClockSignals.utc(clock, observer -> () -> { }), Runnable::run);
        AndroidUiTextProvider texts = new AndroidUiTextProvider(context);
        DashboardPresenter presenter = new DashboardPresenter(useCases.today.loadDashboard,
                DashboardTexts.projection(texts), useCases.currentDay(() -> { }));
        viewModel = new TodayViewModel(useCases.today, useCases.catalog, presenter,
                calendar, preferences, clock, logger, texts, invalidations, timers, destination -> { }, new SavedStateHandle(),
                new DirectExecutor(), Runnable::run);
        ScrollView scroll = new ScrollView(context);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        renderer = new DashboardRenderer(context, scroll, content, viewModel::dispatch,
                action -> fail("Unexpected options action"), "test", new RewardAnchorRegistry(),
                action -> fail("Unexpected all-tasks action"), (filter, order) -> { });
        render();
    }
    private void render() {
        database.getInvalidationTracker().refreshVersionsSync();
        assertFalse(viewModel.state().getValue().loading);
        assertTrue(viewModel.state().getValue().requests.toString(), viewModel.state().getValue().requests.isEmpty());
        renderer.render(new AppShellScreenState(NavigationDestination.TASK_LIST,
                DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT)), viewModel.state().getValue(), null, null);
    }
    private void title(String title) {
        if (viewModel.state().getValue().today().focus != null) {
            viewModel.dispatch(new TodayAction.ShowOverview());
            render();
        }
        String label = context.getString(R.string.today_open_task, title);
        View target = find(content, view -> view.getContentDescription() != null
                && view.getContentDescription().toString().startsWith(label));
        assertNotNull("Missing accessible title: " + title, target);
        UiStyle style = new UiStyle(context);
        target.measure(View.MeasureSpec.makeMeasureSpec(style.dp(280), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        assertTrue(target.getMeasuredHeight() >= style.dp(48));
        assertTrue(target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        render();
    }
    private void hide(String title) {
        // Seed an item hidden by the previous UI so restoration stays covered.
        var target = viewModel.state().getValue().today().openTasks.stream()
                .filter(item -> item.row.title.equals(title)).findFirst().orElseThrow();
        viewModel.dispatch(new TodayAction.HideTask(target.row.actionTarget.item));
        render();
    }
    private void restore(String title) {
        View toggle = find(content, view -> view instanceof TextView
                && context.getString(R.string.today_hidden_group, 1)
                .contentEquals(((TextView) view).getText()));
        assertNotNull(toggle);
        assertTrue(toggle.performClick());
        clickDescription(context.getString(R.string.today_restore_task, title));
    }
    private void clickDescription(String description) {
        View action = find(content, view -> description.contentEquals(
                view.getContentDescription() == null ? "" : view.getContentDescription()));
        assertNotNull(description, action);
        assertTrue(action.performClick());
        render();
    }
    private void later() {
        View target = find(content, view -> view instanceof TextView && context.getString(R.string.journal_later)
                .contentEquals(((TextView) view).getText()));
        assertNotNull("Missing Later action", target);
        assertTrue(target.performClick());
        render();
    }
    private View find(View view, Predicate<View> match) {
        if (view.getVisibility() != View.VISIBLE) return null;
        if (match.test(view)) return view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            View result = find(((ViewGroup) view).getChildAt(i), match);
            if (result != null) return result;
        }
        return null;
    }
    private List<TodayQueue.Entry> queue() {
        return TodayQueue.visible(useCases.today.loadDashboard.execute(clock.today()), clock.today());
    }
    private void assertOrder(String... titles) {
        List<String> actual = new ArrayList<>();
        TodayUiModel today = viewModel.state().getValue().today();
        today.openTasks.forEach(item -> actual.add(item.row.title));
        assertEquals(Arrays.asList(titles), actual);
    }
    private Map<String, List<String>> domainSnapshot() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (String table : Arrays.asList("tasks", "task_steps", "occurrences", "occurrence_steps", "stats",
                "reward_bookings", "flow_candidates", "capacity_resources", "step_flow_runs", "flow_run_steps",
                "flow_run_resources")) {
            List<String> rows = new ArrayList<>();
            try (Cursor cursor = database.getOpenHelper().getReadableDatabase().query("SELECT * FROM " + table)) {
                while (cursor.moveToNext()) {
                    List<String> columns = new ArrayList<>();
                    for (int i = 0; i < cursor.getColumnCount(); i++) columns.add(cursor.getColumnName(i)
                            + "=" + cursor.getType(i) + ":" + cursor.getString(i));
                    rows.add(columns.toString());
                }
            }
            Collections.sort(rows);
            result.put(table, rows);
        }
        return result;
    }
    private static final class DirectExecutor extends AbstractExecutorService {
        private boolean shutdown;
        public void shutdown() { shutdown = true; }
        public List<Runnable> shutdownNow() { shutdown = true; return Collections.emptyList(); }
        public boolean isShutdown() { return shutdown; }
        public boolean isTerminated() { return shutdown; }
        public boolean awaitTermination(long timeout, TimeUnit unit) { return shutdown; }
        public void execute(Runnable action) { if (shutdown) throw new IllegalStateException(); action.run(); }
    }
}

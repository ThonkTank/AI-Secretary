package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.data.local.DatabaseFactory;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.testing.StepTestFixtures;
import de.thonktank.autosecretary.timer.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = Application.class)
public final class DatabaseReopenRoomTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final String name = "reopen-" + UUID.randomUUID();
    private final AndroidAppLogger logger = new AndroidAppLogger();
    private final Clock clock = new Clock() {
        public LocalDate today() { return LocalDate.of(2026, 9, 12); }
        public LocalTime time() { return LocalTime.NOON; }
    };
    private AppDatabase database;
    private TimerManager timers;
    private UiPreferences preferences;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;

    private void open(Executor serial) {
        database = DatabaseFactory.builder(context, name).allowMainThreadQueries()
                .setQueryExecutor(Runnable::run).setTransactionExecutor(Runnable::run).build();
        database.getOpenHelper().getWritableDatabase();
        repository = new RoomRepositoryFixture(database);
        preferences = new UiPreferences(context, logger);
        TimerClock timerClock = new TimerClock() {
            public Integer bootCount() { return 7; }
            public long elapsedRealtime() { return 100_000L; }
            public long epochMillis() { return 1_800_000_000_000L; }
        };
        timers = new TimerManager(new RoomTimerSessionStore(database), new AndroidTimerScheduler(context),
                new TimerNotificationPublisher(context), timerClock, serial, logger);
        app = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> UUID.randomUUID().toString(), preferences, timers, preferences::restTimerDefaultSeconds);
    }

    @After public void cleanup() {
        if (database != null) database.close();
        context.deleteDatabase(name);
        context.deleteSharedPreferences("forest_ui");
    }

    @Test public void diagnosisRejectsRoomBeforeOpeningTheFile() {
        var type = DiagnosticBootstrap.class;
        boolean started = ReflectionHelpers.getStaticField(type, "normalStartup");
        boolean diagnosing = DiagnosticBootstrap.isDiagnosing();
        try {
            ReflectionHelpers.setStaticField(type, "normalStartup", false);
            assertEquals(1, DiagnosticBootstrap.enterForDiagnosis(1));
            assertFalse(DiagnosticBootstrap.beginNormalStartup());
            assertThrows(IllegalStateException.class, () -> DatabaseFactory.builder(context, name));
            assertFalse(context.getDatabasePath(name).exists());
        } finally {
            ReflectionHelpers.setStaticField(type, "diagnosing", diagnosing);
            ReflectionHelpers.setStaticField(type, "normalStartup", started);
        }
    }

    @Test public void reopeningReportsArchiveWithoutPlanningAndKeepsInheritedDeadline() {
        var abandoned = new ArrayDeque<Runnable>();
        open(abandoned::addLast);
        preferences.setRestTimerDefaultSeconds(25);
        var training = StepTestFixtures.definition(null, 0, "Training", 0, 0,
                StepAmount.setsReps(3, 12), RestTimerPolicy.inherit(), "");
        TaskId task = app.catalog.definitions.create(new TaskDefinition("Training", null,
                TaskSlot.MORNING, Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(training)));
        app.today.materializeDue.execute();
        String step = repository.steps.occurrenceSteps(repository.today.openOccurrence(task).id).get(0).id;
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(12)).restStarted);
        TimerSession first = new RoomTimerSessionStore(database).forStep(step).get(0);
        assertEquals(125_000L, first.targetElapsedRealtime);
        assertEquals(Integer.valueOf(7), first.bootCount);
        TaskId due = app.catalog.definitions.create(TaskDefinition.basic("Fällig", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Start")));
        assertNull(repository.today.openOccurrence(due));
        database.getOpenHelper().getWritableDatabase().execSQL(
                "INSERT INTO migration_recovery(sourceSchema,sourceTable,sourceId,reason,payload) "
                        + "VALUES (24,'flow_run_steps','id','reason','private')");
        database.close();
        abandoned.clear();

        int previous = ShadowLog.getLogsForTag("MigrationRecovery").size();
        open(Runnable::run);
        var report = ShadowLog.getLogsForTag("MigrationRecovery");
        assertEquals(previous + 1, report.size());
        assertEquals("Committed recovery: schema=24 table=flow_run_steps archivedRows=1", report.get(previous).msg);
        assertNull(repository.today.openOccurrence(due));
        assertEquals(25, preferences.restTimerDefaultSeconds());
        preferences.setRestTimerDefaultSeconds(45);
        timers.reconcile();
        assertEquals(first, timers.snapshot().forStep(step));
        assertTrue(timers.snapshot().restBlocks(step));
        assertEquals(StepExecutionResult.Status.REST_ACTIVE,
                app.today.steps.recordSetResult(step, new SetResult(12)).status);
        var store = new RoomTimerSessionStore(database);
        assertEquals(List.of(first), store.forStep(step));
        timers.reset(first.id);
        assertTrue(app.today.steps.recordSetResult(step, new SetResult(12)).restStarted);
        TimerSession second = store.forStep(step).get(0);
        assertNotEquals(first.id, second.id);
        assertEquals(145_000L, second.targetElapsedRealtime);
        assertNull(repository.today.openOccurrence(due));
        app.today.materializeDue.execute();
        assertNotNull(repository.today.openOccurrence(due));
    }
}

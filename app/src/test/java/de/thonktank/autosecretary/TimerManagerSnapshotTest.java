package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.timer.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = android.app.Application.class)
public final class TimerManagerSnapshotTest {
    @Rule public final ExecutionDatabase db = new ExecutionDatabase();
    private int sequence;
    private long millis = 100_000;
    private Integer boot = 7;
    private int attempts;

    private String openStep() {
        var app = db.app(new Clock() {
            public LocalDate today() { return LocalDate.of(2026, 11, 30); }
            public LocalTime time() { return LocalTime.NOON; }
        }, () -> "timer-" + ++sequence);
        var task = app.catalog.definitions.create(TaskDefinition.basic("Training", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Sätze")));
        app.today.materializeDue.execute();
        return db.repository.steps.occurrenceSteps(db.repository.today.openOccurrence(task).id).get(0).id;
    }

    private TimerManager manager(RoomTimerSessionStore store, boolean rejectAlarm) {
        TimerClock clock = new TimerClock() {
            public Integer bootCount() { return boot; }
            public long elapsedRealtime() { return millis; }
            public long epochMillis() { return millis + 5_000; }
        };
        TimerScheduler alarms = new TimerScheduler() {
            public boolean schedule(TimerSession timer) {
                attempts++;
                if (rejectAlarm) throw new IllegalStateException("injected alarm failure");
                return true;
            }
            public void cancel(TimerSession timer) { }
            public boolean exactAlarmsAvailable() { return true; }
        };
        return new TimerManager(store, alarms,
                new TimerNotificationPublisher(ApplicationProvider.getApplicationContext()),
                clock, Runnable::run, new AndroidAppLogger());
    }

    @Test public void recoveryChangesResetTargetWhileRestStillBlocks() {
        String step = openStep();
        var store = new RoomTimerSessionStore(db.database);
        var timers = manager(store, false);
        var rest = new TimerSession("rest", step, "Pause", TimerSession.Kind.REST,
                TimerSession.State.RUNNING, 30, 30_000, 130_000, 135_000, 102, false, 7);
        var duration = new TimerSession("duration", step, "Dauer", TimerSession.Kind.DURATION,
                TimerSession.State.RUNNING, 60, 60_000, 160_000, 165_000, 101, false, 7);
        store.put(rest);
        store.put(duration);
        boot = null;
        timers.executionCommitted(List.of(), List.of(rest, duration));
        var waiting = timers.snapshot();
        assertEquals(List.of(duration, rest), waiting.sessions);
        assertThrows(UnsupportedOperationException.class, () -> waiting.sessions.clear());
        assertTrue(waiting.restBlocks(step));
        assertEquals(rest, waiting.forStep(step));

        boot = 8;
        timers.refreshCapabilities();
        var recovered = timers.snapshot();
        assertFalse(recovered.recoveryPending(rest));
        assertEquals(Integer.valueOf(8), store.find(rest.id).bootCount);
        assertEquals(duration.id, recovered.forStep(step).id);
        assertTrue(recovered.restBlocks(step));
        timers.reset(duration.id);
        assertEquals(rest.id, timers.snapshot().forStep(step).id);
        timers.reset(rest.id);
        assertFalse(timers.snapshot().restBlocks(step));
        assertTrue(waiting.recoveryPending(rest));
        assertEquals(rest, waiting.forStep(step));
        assertEquals(duration.id, recovered.forStep(step).id);
    }

    @Test public void rejectedAlarmStillFinishesOnForegroundTick() {
        String step = openStep();
        var store = new RoomTimerSessionStore(db.database);
        var timers = manager(store, true);
        var updates = new ArrayList<TimerManager.Snapshot>();
        timers.addListener(updates::add);
        timers.start(step, "Timer", TimerSession.Kind.DURATION, 1);
        ShadowLooper.idleMainLooper();
        assertEquals(1, attempts);
        var running = updates.get(updates.size() - 1).forStep(step);
        assertEquals(TimerSession.State.RUNNING, running.state);
        assertEquals(running, store.find(running.id));
        millis = running.targetElapsedRealtime;
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        var finished = store.find(running.id);
        assertEquals(TimerSession.State.FINISHED, finished.state);
        assertEquals(finished, updates.get(updates.size() - 1).forStep(step));
        assertFalse(db.repository.steps.findOccurrenceStep(step).done);
    }
}

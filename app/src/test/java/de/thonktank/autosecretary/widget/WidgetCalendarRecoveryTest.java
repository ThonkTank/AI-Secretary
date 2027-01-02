package de.thonktank.autosecretary.widget;

import static de.thonktank.autosecretary.presentation.observable.DayRefresh.refreshWidgetDashboard;
import static de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause.*;
import static de.thonktank.autosecretary.WidgetSizeClassifier.Size.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Context;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.CalendarRepository;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.RecordingCalendarProvider;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.calendar.CalendarPolicy;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WidgetCalendarRecoveryTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 15);
    private ZoneId zone = ZoneId.of("Europe/Berlin");
    private LocalTime time = LocalTime.of(9, 0);

    @Test public void widgetAloneRecoversAndSharesOneObservedSnapshotAcrossSizesAndTicks() {
        Context context = ApplicationProvider.getApplicationContext();
        var provider = RecordingCalendarProvider.install(context);
        provider.returnNull = true;
        var texts = new AndroidUiTextProvider(context);
        var calendar = new CalendarRepository(context, new Clock() {
            @Override public LocalDate today() { return DAY; }
            @Override public LocalTime time() { return time; }
        }, () -> zone, () -> CalendarPolicy.ALL_VISIBLE, new AppLogger() {
            @Override public void info(String tag, String message) { }
            @Override public void error(String tag, String message, Throwable error) { }
        }, texts);
        var reads = new AtomicInteger();
        var reader = new WidgetContentReader(() -> DAY, day -> {
            reads.incrementAndGet();
            return de.thonktank.autosecretary.AgendaReference.focus(dashboard(), day);
        }, calendar::loadToday, new WidgetDashboardMapper(texts));
        var presenter = new WidgetPresenter(context);
        var palette = DayPalette.at(time, DayPalette.Mode.AUTO);
        reader.prepare(refreshWidgetDashboard(INITIAL), DAY, now().toEpochMilli());
        assertEquals(context.getString(R.string.calendar_provider_unavailable),
                presenter.present(reader.loadPrepared(palette, now()), TALL).calendar.title);
        assertEquals(1, provider.queries);
        provider.returnNull = false;
        provider.add("Früh", DAY.atTime(9, 5).atZone(zone).toInstant().toEpochMilli(), false);
        provider.add("Mittag", DAY.atTime(12, 0).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli(), false);
        for (int tick = 1; tick <= 11; tick++) {
            time = time.plusMinutes(1);
            for (var cause : List.of(CLOCK, WIDGET_HOST, DISPLAY_PREFERENCES)) {
                reader.prepare(refreshWidgetDashboard(cause), DAY, now().toEpochMilli());
                var data = reader.loadPrepared(palette, now());
                assertEquals(tick <= 5 ? "Früh" : "Mittag", presenter.present(data, TALL).calendar.title);
                assertEquals(tick <= 5 ? "09:05" : "13:00", presenter.present(data, LARGE).calendar.time);
                assertNull(presenter.present(data, SMALL).calendar);
                assertNull(presenter.present(data, WIDE).calendar);
            }
        }
        assertEquals(2, provider.queries);
        zone = ZoneId.of("UTC");
        reader.prepare(refreshWidgetDashboard(WIDGET_HOST), DAY, now().toEpochMilli());
        assertEquals("12:00", presenter.present(reader.loadPrepared(palette, now()), TALL).calendar.time);
        assertEquals(3, provider.queries);
        assertEquals(1, reads.get());
    }

    private Instant now() {
        return DAY.atTime(time).atZone(zone).toInstant();
    }

    private Dashboard dashboard() {
        Task task = Task.restore(TaskId.of("task"), "Aufgabe", Recurrence.DAILY, 1, 0,
                false, "", false, false, DAY, null, null, DAY, 1, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
        var occurrence = new Occurrence("today", task.id, DAY, TaskSlot.MORNING,
                OccurrenceState.OPEN, 0, null);
        return new Dashboard(0, List.of(new DashboardTask(task, occurrence, List.of())));
    }
}

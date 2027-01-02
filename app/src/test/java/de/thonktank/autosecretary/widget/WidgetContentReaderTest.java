package de.thonktank.autosecretary.widget;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static de.thonktank.autosecretary.presentation.observable.DayRefresh.refreshWidgetDashboard;
import static de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause.*;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.FlowChainFixtures;
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public final class WidgetContentReaderTest {
    @Test public void pendingClockCycleReadsTheDayActuallyPrepared() {
        LocalDate yesterday = LocalDate.of(2026, 8, 21);
        var actualDay = new AtomicReference<>(yesterday);
        var readDay = new AtomicReference<LocalDate>();
        var reader = new WidgetContentReader(() -> actualDay.updateAndGet(day -> day.plusDays(1)),
                date -> {
                    readDay.set(date);
                    return new TodayAgenda.Focus(date, null, null, null);
                }, () -> new CalendarResult.Success(List.of()),
                new WidgetDashboardMapper((id, args) -> ""));
        // The clock signal was captured before midnight; preparation crosses the boundary.
        // No subsequent invalidation has arrived yet.
        Instant beforeMidnight = Instant.parse("2026-08-21T23:59:59Z");
        reader.prepare(refreshWidgetDashboard(INITIAL), yesterday, beforeMidnight.toEpochMilli());
        reader.loadPrepared(DayPalette.at(LocalTime.of(23, 59), DayPalette.Mode.AUTO), beforeMidnight);
        assertEquals(actualDay.get(), readDay.get());
    }

    @Test public void clockSizeAndAppearanceReuseDashboardAndCheckCalendarOncePerCycle() {
        var preparations = new AtomicInteger();
        var reads = new AtomicInteger();
        var calendars = new AtomicInteger();
        var wait = FlowChainFixtures.run("run", "Start", FlowChainUiModel.Mode.COUNTDOWN, 20L);
        LocalDate day = LocalDate.of(2026, 8, 21);
        var actualDay = new AtomicReference<>(day);
        var reader = new WidgetContentReader(() -> { preparations.incrementAndGet(); return actualDay.get(); },
                date -> new TodayAgenda.Focus(date, null, null, reads.incrementAndGet() == 1
                        ? wait.readyAtEpochMillis : null), () -> {
                    calendars.incrementAndGet();
                    return new CalendarResult.Success(List.of());
                }, new WidgetDashboardMapper((id, args) -> ""));
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        reader.prepare(refreshWidgetDashboard(INITIAL), day, 0L);
        reader.loadPrepared(palette, Instant.ofEpochMilli(0));
        for (int tick = 1; tick <= 10; tick++) {
            for (var cause : List.of(CLOCK, WIDGET_HOST, DISPLAY_PREFERENCES)) {
                reader.prepare(refreshWidgetDashboard(cause), day, tick);
                reader.loadPrepared(palette, Instant.ofEpochMilli(tick));
            }
        }
        assertEquals(1, preparations.get());
        assertEquals(1, reads.get());
        assertEquals(31, calendars.get());
        reader.prepare(refreshWidgetDashboard(CLOCK), day, 20L);
        reader.loadPrepared(palette, Instant.ofEpochMilli(20));
        assertEquals(2, preparations.get());
        assertEquals(2, reads.get());
        reader.prepare(refreshWidgetDashboard(DATABASE), day, 21L);
        // A host event supersedes the pending read, but cannot undo its invalidation.
        reader.prepare(refreshWidgetDashboard(WIDGET_HOST), day, 22L);
        reader.loadPrepared(palette, Instant.ofEpochMilli(22));
        assertEquals(3, reads.get());
        reader.prepare(refreshWidgetDashboard(CALENDAR), day, 23L);
        reader.loadPrepared(palette, Instant.ofEpochMilli(23));
        assertEquals(3, preparations.get());
        assertEquals(3, reads.get());
        assertEquals(34, calendars.get());
        actualDay.set(day.plusDays(1));
        reader.prepare(refreshWidgetDashboard(CLOCK), day.plusDays(1), 24L);
        reader.loadPrepared(palette, Instant.ofEpochMilli(24));
        assertEquals(4, preparations.get());
        assertEquals(4, reads.get());
        assertEquals(35, calendars.get());
    }
    @Test public void thrownCalendarReadBecomesAVisibleStatusSnapshot() {
        LocalDate day = LocalDate.of(2026, 8, 21);
        var reader = new WidgetContentReader(() -> day,
                date -> new TodayAgenda.Focus(date, null, null, null),
                () -> { throw new IllegalStateException("provider failed"); },
                new WidgetDashboardMapper((id, args) -> ""),
                "Kalender konnte nicht geladen werden");
        reader.prepare(refreshWidgetDashboard(INITIAL), day, 0L);

        var data = reader.loadPrepared(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO),
                Instant.ofEpochMilli(0));
        assertTrue(data.calendar.displayEvents().get(0).status);
        assertEquals("Kalender konnte nicht geladen werden",
                data.calendar.displayEvents().get(0).title);
    }
}

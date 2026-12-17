package de.thonktank.autosecretary.widget;

import static org.junit.Assert.assertEquals;
import static de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause.*;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.FlowChainFixtures;
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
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
                    return new Dashboard(0, List.of(), Map.of(), List.of());
                }, () -> new CalendarResult.Success(List.of()),
                new WidgetDashboardMapper((id, args) -> ""));
        // The clock signal was captured before midnight; preparation crosses the boundary.
        // No subsequent invalidation has arrived yet.
        reader.prepare(INITIAL, yesterday, 0L);
        reader.loadPrepared(DayPalette.at(LocalTime.MIDNIGHT, DayPalette.Mode.AUTO));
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
                date -> new Dashboard(0, List.of(), Map.of(), reads.incrementAndGet() == 1
                        ? List.of(wait) : List.of()), () -> {
                    calendars.incrementAndGet();
                    return new CalendarResult.Success(List.of());
                }, new WidgetDashboardMapper((id, args) -> ""));
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        reader.prepare(INITIAL, day, 0L);
        reader.loadPrepared(palette);
        for (int tick = 1; tick <= 10; tick++) {
            for (var cause : List.of(CLOCK, WIDGET_HOST, DISPLAY_PREFERENCES)) {
                reader.prepare(cause, day, tick);
                reader.loadPrepared(palette);
            }
        }
        assertEquals(1, preparations.get());
        assertEquals(1, reads.get());
        assertEquals(31, calendars.get());
        reader.prepare(CLOCK, day, 20L);
        reader.loadPrepared(palette);
        assertEquals(2, preparations.get());
        assertEquals(2, reads.get());
        reader.prepare(DATABASE, day, 21L);
        // A host event supersedes the pending read, but cannot undo its invalidation.
        reader.prepare(WIDGET_HOST, day, 22L);
        reader.loadPrepared(palette);
        assertEquals(3, reads.get());
        reader.prepare(CALENDAR, day, 23L);
        reader.loadPrepared(palette);
        assertEquals(3, preparations.get());
        assertEquals(3, reads.get());
        assertEquals(34, calendars.get());
        actualDay.set(day.plusDays(1));
        reader.prepare(CLOCK, day.plusDays(1), 24L);
        reader.loadPrepared(palette);
        assertEquals(4, preparations.get());
        assertEquals(4, reads.get());
        assertEquals(35, calendars.get());
    }
}

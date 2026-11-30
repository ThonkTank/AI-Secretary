package de.thonktank.autosecretary.widget;

import static org.junit.Assert.assertEquals;
import static de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause.*;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.domain.model.StepFlowRunState;
import de.thonktank.autosecretary.domain.model.TaskId;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public final class WidgetContentReaderTest {
    @Test public void clockSizeAndAppearanceReuseContentsUntilDeadlineDayOrDataChanges() {
        var preparations = new AtomicInteger();
        var reads = new AtomicInteger();
        var calendars = new AtomicInteger();
        var wait = new FlowRunSummary("run", TaskId.of("flow"), "Ablauf", "seed", "Start",
                "step", "Warten", StepFlowRunState.WAITING_TIME, 20L, null, 0, 0, 1,
                null, List.of(), null);
        var reader = new WidgetContentReader(preparations::incrementAndGet,
                day -> new Dashboard(0, List.of(), Map.of(), reads.incrementAndGet() == 1
                        ? List.of(wait) : List.of()), () -> {
                    calendars.incrementAndGet();
                    return new CalendarResult.Success(List.of());
                }, new WidgetDashboardMapper((id, args) -> ""));
        LocalDate day = LocalDate.of(2026, 8, 21);
        var palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);
        reader.prepare(INITIAL, day, 0L);
        reader.load(day, palette);
        for (int tick = 1; tick <= 10; tick++) {
            for (var cause : List.of(CLOCK, WIDGET_HOST, DISPLAY_PREFERENCES)) {
                reader.prepare(cause, day, tick);
                reader.load(day, palette);
            }
        }
        assertEquals(1, preparations.get());
        assertEquals(1, reads.get());
        assertEquals(1, calendars.get());
        reader.prepare(CLOCK, day, 20L);
        reader.load(day, palette);
        assertEquals(2, preparations.get());
        assertEquals(2, reads.get());
        reader.prepare(DATABASE, day, 21L);
        // A host event supersedes the pending read, but cannot undo its invalidation.
        reader.prepare(WIDGET_HOST, day, 22L);
        reader.load(day, palette);
        assertEquals(3, reads.get());
        reader.prepare(CALENDAR, day, 23L);
        reader.load(day, palette);
        assertEquals(3, preparations.get());
        assertEquals(3, reads.get());
        assertEquals(2, calendars.get());
        reader.prepare(CLOCK, day.plusDays(1), 24L);
        reader.load(day.plusDays(1), palette);
        assertEquals(4, preparations.get());
        assertEquals(4, reads.get());
        assertEquals(3, calendars.get());
    }
}

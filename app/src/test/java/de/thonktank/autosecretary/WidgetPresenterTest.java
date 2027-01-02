package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;
import java.util.Collections;

import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.widget.WidgetPresenter;
import de.thonktank.autosecretary.widget.WidgetUiModel;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WidgetPresenterTest {
    private final Context context = ApplicationProvider.getApplicationContext();
    private final WidgetPresenter presenter = new WidgetPresenter(context);
    private final DayPalette palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO);

    private static final Instant NOON = Instant.parse("2026-11-30T12:00:00Z");

    @Test public void everySizeGetsItsDocumentedProjection() {
        WidgetPresenter.CycleData data = new WidgetPresenter.CycleData(
                DashboardFixtures.widgetDashboard(),
                new CalendarResult.Success(DashboardFixtures.calendarEvents()), palette, NOON);

        WidgetUiModel small = presenter.present(data, WidgetSizeClassifier.Size.SMALL);
        WidgetUiModel wide = presenter.present(data, WidgetSizeClassifier.Size.WIDE);
        WidgetUiModel tall = presenter.present(data, WidgetSizeClassifier.Size.TALL);
        WidgetUiModel large = presenter.present(data, WidgetSizeClassifier.Size.LARGE);

        assertTrue(small.steps.isEmpty());
        assertEquals(java.util.Arrays.asList(true, false), small.progress);
        assertNull(small.calendar);
        assertEquals(2, wide.steps.size());
        assertEquals("Duschen", wide.steps.get(0).title);
        assertEquals("3 Sätze · 8 Wiederholungen", wide.steps.get(0).subtitle);
        assertNull(wide.calendar);
        assertEquals("Urlaub", tall.calendar.title);
        assertEquals("Rechnung bezahlen", large.afterTitle);
        assertEquals(WidgetUiModel.PrimaryAction.NONE, large.primaryAction);
        assertTrue(large.showAdd);
    }

    @Test public void emptyProjectionOnlyOffersSafeEditorNavigation() {
        WidgetPresenter.CycleData data = new WidgetPresenter.CycleData(
                DashboardFixtures.emptyWidgetDashboard(),
                new CalendarResult.Success(DashboardFixtures.calendarEvents()), palette, NOON);

        WidgetUiModel small = presenter.present(data, WidgetSizeClassifier.Size.SMALL);
        WidgetUiModel large = presenter.present(data, WidgetSizeClassifier.Size.LARGE);

        assertTrue(small.empty);
        assertEquals(WidgetUiModel.PrimaryAction.OPEN_EDITOR, small.primaryAction);
        assertFalse(small.showAdd);
        assertTrue(large.showAdd);
        assertNull(large.calendar);
        assertEquals(WidgetUiModel.PrimaryAction.NONE, large.primaryAction);
    }

    @Test public void terminalConditionIsNeverExecutedDirectlyByTheWidget() {
        WidgetUiModel model = presenter.present(new WidgetPresenter.CycleData(
                        DashboardFixtures.ongoingWidgetDashboard(),
                        new CalendarResult.PermissionMissing(), palette),
                WidgetSizeClassifier.Size.TALL);

        assertEquals(WidgetUiModel.PrimaryAction.CONFIRM_CLOSE, model.primaryAction);
        assertEquals("ongoing", model.primaryActionId);
    }

    @Test public void showsNextStartFromTheSameDayCalendar() {
        CalendarResult day = new CalendarResult.Success(List.of(
                timed("Früh", "2026-11-30T08:00:00Z"),
                timed("Spät", "2026-11-30T16:00:00Z"),
                timed("Gleichzeitig", "2026-11-30T16:00:00Z")));
        assertCalendar("Früh", day, "2026-11-30T07:30:00Z");
        assertCalendar("Früh", day, "2026-11-30T08:00:59Z");
        assertCalendar("Spät", day, "2026-11-30T08:01:00Z");
        assertCalendar("Spät", day, "2026-11-30T12:00:00Z");
        assertCalendar("Spät", day, "2026-11-30T16:00:00Z");
        assertCalendar(null, day, "2026-11-30T17:00:00Z");
    }

    @Test public void elevenOClockAppointmentExpiresEvenWithAnEveningOrNightTheme() {
        CalendarResult day = new CalendarResult.Success(List.of(timed("Zahnarzt", "2026-11-30T11:00:00Z")));
        assertCalendar("Zahnarzt", day, "2026-11-30T09:40:00Z");
        assertCalendar(null, day, "2026-11-30T19:35:00Z");
        assertCalendar(null, day, "2026-11-30T23:50:00Z");
    }

    @Test public void midnightIsATimedStartAndYesterdayIsNeverNext() {
        CalendarResult day = new CalendarResult.Success(List.of(
                timed("Mitternacht", "2026-11-30T00:00:00Z"),
                timed("Gestern", "2026-11-29T23:55:00Z")));
        assertCalendar("Mitternacht", day, "2026-11-30T00:00:00Z");
        assertCalendar(null, day, "2026-11-30T00:01:00Z");
    }

    @Test public void usesInstantOrderWhenBerlinRepeatsAnHour() {
        ZoneId zone = ZoneId.of("Europe/Berlin");
        CalendarResult day = new CalendarResult.Success(List.of(
                new CalendarEventSnapshot("02:10", "Winter", Instant.parse("2026-10-25T01:10:00Z").atZone(zone)),
                new CalendarEventSnapshot("02:50", "Sommer", Instant.parse("2026-10-25T00:50:00Z").atZone(zone))));
        assertCalendar("Sommer", day, "2026-10-25T00:05:00Z");
        assertCalendar("Winter", day, "2026-10-25T00:55:00Z");
        assertCalendar(null, day, "2026-10-25T01:11:00Z");
    }

    @Test public void unavailableAndEmptyCalendarsHaveNoNextStart() {
        for (CalendarResult result : List.of(new CalendarResult.PermissionMissing(),
                new CalendarResult.ProviderUnavailable(), new CalendarResult.Error(new Exception()),
                new CalendarResult.Success(Collections.emptyList()))) {
            assertCalendar(null, result, NOON.toString());
        }
    }

    @Test public void statusRowsKeepTheirExplicitStatusSemantics() {
        CalendarResult result = new CalendarResult.Error(new Exception(), "Kalender nicht verfügbar");
        var item = presenter.present(new WidgetPresenter.CycleData(
                DashboardFixtures.widgetDashboard(), result, palette, NOON),
                WidgetSizeClassifier.Size.TALL).calendar;
        assertTrue(item.status);
        assertEquals("Kalender nicht verfügbar", item.title);
    }

    private CalendarEventSnapshot timed(String title, String start) {
        var local = Instant.parse(start).atZone(ZoneOffset.UTC);
        return new CalendarEventSnapshot(local.toLocalTime().toString(), title, local);
    }

    private void assertCalendar(String expected, CalendarResult day, String instant) {
        Instant now = Instant.parse(instant);
        var colors = DayPalette.at(now.atZone(ZoneOffset.UTC).toLocalTime(), DayPalette.Mode.AUTO);
        var data = new WidgetPresenter.CycleData(DashboardFixtures.widgetDashboard(), day, colors, now);
        for (var size : List.of(WidgetSizeClassifier.Size.TALL, WidgetSizeClassifier.Size.LARGE)) {
            var item = presenter.present(data, size).calendar;
            assertEquals(expected, item == null ? null : item.title);
        }
    }
}

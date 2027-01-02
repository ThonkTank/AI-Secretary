package de.thonktank.autosecretary.widget;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.today.TodayAgenda;

import java.time.Instant;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Supplier;

/** Owned by the serial widget executor. Invalidation precedes each interruptible read. */
final class WidgetContentReader {
    private final Supplier<LocalDate> reconcile;
    private final Function<LocalDate, TodayAgenda.Focus> focus;
    private final Supplier<CalendarResult> calendar;
    private final WidgetDashboardMapper mapper;
    private final String calendarErrorLabel;
    private LocalDate preparedDay;
    private WidgetDashboardUiModel currentDashboard;
    private Long nextDeadline;

    WidgetContentReader(Supplier<LocalDate> reconcile, Function<LocalDate, TodayAgenda.Focus> focus,
                        Supplier<CalendarResult> calendar, WidgetDashboardMapper mapper) {
        this(reconcile, focus, calendar, mapper, "");
    }

    WidgetContentReader(Supplier<LocalDate> reconcile, Function<LocalDate, TodayAgenda.Focus> focus,
                        Supplier<CalendarResult> calendar, WidgetDashboardMapper mapper,
                        String calendarErrorLabel) {
        this.reconcile = reconcile;
        this.focus = focus;
        this.calendar = calendar;
        this.mapper = mapper;
        this.calendarErrorLabel = calendarErrorLabel;
    }

    void prepare(boolean refreshDashboard, LocalDate day, long nowMillis) {
        boolean newDay = !day.equals(preparedDay);
        if (newDay || refreshDashboard
                || (nextDeadline != null && nowMillis >= nextDeadline)) {
            currentDashboard = null;
            preparedDay = null;
            preparedDay = reconcile.get();
        }
    }

    WidgetPresenter.CycleData loadPrepared(DayPalette palette, Instant now) {
        LocalDate day = java.util.Objects.requireNonNull(preparedDay);
        if (currentDashboard == null) {
            var fresh = focus.apply(day);
            nextDeadline = fresh.nextDeadline;
            currentDashboard = mapper.map(fresh);
        }
        CalendarResult currentCalendar;
        try {
            currentCalendar = calendar.get();
        } catch (RuntimeException error) {
            currentCalendar = new CalendarResult.Error(error, calendarErrorLabel);
        }
        return new WidgetPresenter.CycleData(currentDashboard, currentCalendar, palette, now);
    }
}

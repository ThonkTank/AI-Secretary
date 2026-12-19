package de.thonktank.autosecretary.widget;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause;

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
    private LocalDate preparedDay;
    private WidgetDashboardUiModel currentDashboard;
    private Long nextDeadline;

    WidgetContentReader(Supplier<LocalDate> reconcile, Function<LocalDate, TodayAgenda.Focus> focus,
                        Supplier<CalendarResult> calendar, WidgetDashboardMapper mapper) {
        this.reconcile = reconcile;
        this.focus = focus;
        this.calendar = calendar;
        this.mapper = mapper;
    }

    void prepare(PresentationInvalidationCause cause, LocalDate day, long nowMillis) {
        boolean newDay = !day.equals(preparedDay);
        boolean initial = cause == PresentationInvalidationCause.INITIAL;
        if (newDay || initial || cause == PresentationInvalidationCause.DATABASE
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
        return new WidgetPresenter.CycleData(currentDashboard, calendar.get(), palette, now);
    }
}

package de.thonktank.autosecretary.widget;

import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause;

import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Supplier;

/** Owned by the serial widget executor. Invalidation precedes each interruptible read. */
final class WidgetContentReader {
    private final Supplier<LocalDate> reconcile;
    private final Function<LocalDate, Dashboard> dashboard;
    private final Supplier<CalendarResult> calendar;
    private final WidgetDashboardMapper mapper;
    private LocalDate preparedDay;
    private WidgetDashboardUiModel currentDashboard;
    private CalendarResult currentCalendar;
    private Long nextDeadline;

    WidgetContentReader(Supplier<LocalDate> reconcile, Function<LocalDate, Dashboard> dashboard,
                        Supplier<CalendarResult> calendar, WidgetDashboardMapper mapper) {
        this.reconcile = reconcile;
        this.dashboard = dashboard;
        this.calendar = calendar;
        this.mapper = mapper;
    }

    void prepare(PresentationInvalidationCause cause, LocalDate day, long nowMillis) {
        boolean newDay = !day.equals(preparedDay);
        boolean initial = cause == PresentationInvalidationCause.INITIAL;
        if (newDay || initial || cause == PresentationInvalidationCause.CALENDAR
                || cause == PresentationInvalidationCause.CALENDAR_POLICY)
            currentCalendar = null;
        if (newDay || initial || cause == PresentationInvalidationCause.DATABASE
                || (nextDeadline != null && nowMillis >= nextDeadline)) {
            currentDashboard = null;
            preparedDay = null;
            LocalDate actualDay = reconcile.get();
            if (!actualDay.equals(day)) currentCalendar = null;
            preparedDay = actualDay;
        }
    }

    WidgetPresenter.CycleData loadPrepared(DayPalette palette) {
        return load(java.util.Objects.requireNonNull(preparedDay), palette);
    }

    WidgetPresenter.CycleData load(LocalDate day, DayPalette palette) {
        if (currentDashboard == null || !day.equals(preparedDay)) {
            Dashboard fresh = dashboard.apply(day);
            Long next = null;
            for (FlowRunSummary run : fresh.flowRuns) {
                Long deadline = run.readyAtEpochMillis;
                if (deadline != null && (next == null || deadline < next)) next = deadline;
            }
            nextDeadline = next;
            currentDashboard = mapper.map(fresh, day);
        }
        if (currentCalendar == null) currentCalendar = calendar.get();
        return new WidgetPresenter.CycleData(currentDashboard, currentCalendar, palette);
    }
}

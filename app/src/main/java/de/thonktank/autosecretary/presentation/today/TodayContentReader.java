package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause;

import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * One latest-read pipeline serializes preparation, reading and publication. Invalidated
 * projections stay dirty until a read of both inputs reaches publication.
 */
final class TodayContentReader {
    private final Supplier<LocalDate> currentDate;
    private final Supplier<LocalDate> reconcile;
    private final Function<LocalDate, TodayUiModel> dashboard;
    private final Supplier<CalendarResult> calendar;
    private LocalDate preparedDate;
    private TodayUiModel publishedDashboard;
    private volatile CalendarResult publishedCalendar;
    private final Predicate<CalendarResult> isCurrent;

    TodayContentReader(Supplier<LocalDate> currentDate, Supplier<LocalDate> reconcile,
                       Function<LocalDate, TodayUiModel> dashboard, Supplier<CalendarResult> calendar,
                       Predicate<CalendarResult> isCurrent) {
        this.currentDate = currentDate;
        this.reconcile = reconcile;
        this.dashboard = dashboard;
        this.calendar = calendar;
        this.isCurrent = isCurrent;
    }

    boolean calendarExpired() {
        CalendarResult last = publishedCalendar;
        return last != null && !isCurrent.test(last);
    }

    void prepare(PresentationInvalidation change) {
        LocalDate date = change.getClock() == null ? currentDate.get() : change.getClock().getDate();
        boolean newDay = !date.equals(preparedDate);
        PresentationInvalidationCause cause = change.getCause();
        if (newDay || cause != PresentationInvalidationCause.DATABASE) publishedCalendar = null;
        if (newDay || (cause != PresentationInvalidationCause.CALENDAR &&
                cause != PresentationInvalidationCause.CALENDAR_POLICY)) {
            publishedDashboard = null;
            preparedDate = null;
            LocalDate actualDate = reconcile.get();
            if (!actualDate.equals(date)) publishedCalendar = null;
            preparedDate = actualDate;
        }
    }

    Content read() {
        LocalDate date = java.util.Objects.requireNonNull(preparedDate);
        return new Content(date,
                publishedDashboard == null ? dashboard.apply(date) : publishedDashboard,
                publishedCalendar == null || calendarExpired() ? calendar.get() : publishedCalendar);
    }

    void published(Content content) {
        publishedDashboard = content.dashboard;
        publishedCalendar = content.calendar;
    }

    static final class Content {
        final LocalDate date;
        final TodayUiModel dashboard;
        final CalendarResult calendar;

        Content(LocalDate date, TodayUiModel dashboard, CalendarResult calendar) {
            this.date = date;
            this.dashboard = dashboard;
            this.calendar = calendar;
        }
    }
}

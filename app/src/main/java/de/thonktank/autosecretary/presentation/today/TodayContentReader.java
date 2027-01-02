package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.presentation.observable.DayRefresh;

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
    private boolean calendarPending;
    private boolean calendarReadStarted;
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

    boolean calendarPending() { return calendarPending; }

    boolean calendarReadStarted() { return calendarReadStarted; }

    void calendarFailed() {
        publishedCalendar = null;
        calendarPending = false;
        calendarReadStarted = false;
    }

    /** Resets a combined-read failure without discarding an otherwise valid calendar snapshot. */
    void calendarReadSkipped() {
        calendarPending = false;
        calendarReadStarted = false;
    }

    void prepare(DayRefresh change) {
        calendarReadStarted = false;
        LocalDate date = change.getClock() == null ? currentDate.get() : change.getClock().getDate();
        boolean newDay = !date.equals(preparedDate);
        boolean calendarChanged = newDay || change.getCalendar() || calendarExpired();
        if (calendarChanged) {
            publishedCalendar = null;
            calendarPending = true;
        }
        if (newDay || change.getDashboard()) {
            publishedDashboard = null;
            preparedDate = null;
            LocalDate actualDate = reconcile.get();
            if (!actualDate.equals(date)) publishedCalendar = null;
            preparedDate = actualDate;
        }
    }

    Content read() {
        LocalDate date = java.util.Objects.requireNonNull(preparedDate);
        TodayUiModel currentDashboard = publishedDashboard == null
                ? dashboard.apply(date) : publishedDashboard;
        CalendarResult currentCalendar;
        if (publishedCalendar == null || calendarExpired()) {
            calendarReadStarted = true;
            currentCalendar = calendar.get();
        } else {
            currentCalendar = publishedCalendar;
        }
        return new Content(date, currentDashboard, currentCalendar);
    }

    void published(Content content) {
        publishedDashboard = content.dashboard;
        publishedCalendar = content.calendar;
        calendarPending = false;
        calendarReadStarted = false;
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

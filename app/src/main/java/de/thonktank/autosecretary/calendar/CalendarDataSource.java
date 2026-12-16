package de.thonktank.autosecretary.calendar;

public interface CalendarDataSource {
    CalendarResult loadToday();

    /** Cheap validity check for a published result. Never queries the calendar provider. */
    default boolean isCurrent(CalendarResult published) {
        return published instanceof CalendarResult.Success;
    }

    Subscription observeChanges(Runnable observer);

    interface Subscription {
        void close();
    }
}

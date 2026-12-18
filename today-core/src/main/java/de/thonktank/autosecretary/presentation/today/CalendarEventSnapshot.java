package de.thonktank.autosecretary.presentation.today;

import java.time.Instant;
import java.time.ZonedDateTime;

public final class CalendarEventSnapshot {
    public final String time;
    public final String title;
    public final int minuteOfDay;
    /** Absent only for all-day events. Local minutes alone cannot identify a start. */
    public final Instant start;

    public CalendarEventSnapshot(String time, String title, ZonedDateTime timedStart) {
        this.time = time;
        this.title = title;
        minuteOfDay = timedStart == null ? 0 : timedStart.getHour() * 60 + timedStart.getMinute();
        start = timedStart == null ? null : timedStart.toInstant();
    }
}

package de.thonktank.autosecretary.presentation.today;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.Locale;

public final class CalendarEventSnapshot {
    /** Stable provider identity, or a deterministic legacy/fallback identity. */
    public final String calendarKey;
    public final String time;
    public final String title;
    public final int minuteOfDay;
    /** Absent only for all-day events. Local minutes alone cannot identify a start. */
    public final Instant start;

    public CalendarEventSnapshot(String time, String title, ZonedDateTime timedStart) {
        this(legacyKey(time, title, timedStart), time, title, timedStart);
    }

    public CalendarEventSnapshot(String calendarKey, String time, String title,
                                 ZonedDateTime timedStart) {
        if (calendarKey == null || time == null || title == null)
            throw new IllegalArgumentException("Calendar event identity and text are required");
        this.calendarKey = calendarKey;
        this.time = time;
        this.title = title;
        minuteOfDay = timedStart == null ? 0 : timedStart.getHour() * 60 + timedStart.getMinute();
        start = timedStart == null ? null : timedStart.toInstant();
    }

    public static CalendarEventSnapshot status(String key, String label) {
        return new CalendarEventSnapshot(key, "", label, null);
    }

    private static String legacyKey(String time, String title, ZonedDateTime timedStart) {
        String normalizedTitle = title == null ? "" : title.trim().toLowerCase(Locale.ROOT);
        String identity = timedStart == null ? "all-day:" + time : timedStart.toInstant().toString();
        return "calendar:legacy:" + normalizedTitle + ":" + identity;
    }
}

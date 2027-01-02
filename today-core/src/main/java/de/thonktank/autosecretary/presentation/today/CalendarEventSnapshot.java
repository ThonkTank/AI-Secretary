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
    /** True only for a provider-status row, never for a real appointment. */
    public final boolean status;

    public CalendarEventSnapshot(String time, String title, ZonedDateTime timedStart) {
        this(legacyKey(time, title, timedStart), time, title, timedStart, false);
    }

    public CalendarEventSnapshot(String calendarKey, String time, String title,
                                 ZonedDateTime timedStart) {
        this(calendarKey, time, title, timedStart, false);
    }

    private CalendarEventSnapshot(String calendarKey, String time, String title,
                                  ZonedDateTime timedStart, boolean status) {
        this(calendarKey, time, title,
                timedStart == null ? null : timedStart.toInstant(),
                timedStart == null ? 0 : timedStart.getHour() * 60 + timedStart.getMinute(),
                status);
    }

    private CalendarEventSnapshot(String calendarKey, String time, String title,
                                  Instant start, int minuteOfDay, boolean status) {
        if (calendarKey == null || time == null)
            throw new IllegalArgumentException("Calendar event identity and time are required");
        this.calendarKey = calendarKey;
        this.time = time;
        this.title = title;
        this.minuteOfDay = minuteOfDay;
        this.start = start;
        this.status = status;
    }

    public static CalendarEventSnapshot status(String key, String label) {
        return new CalendarEventSnapshot(key, "", label, null, true);
    }

    public CalendarEventSnapshot withCalendarKey(String key) {
        return new CalendarEventSnapshot(key, time, title, start, minuteOfDay, status);
    }

    private static String legacyKey(String time, String title, ZonedDateTime timedStart) {
        String normalizedTitle = title == null ? "" : title.trim().toLowerCase(Locale.ROOT);
        String identity = timedStart == null ? "all-day:" + time : timedStart.toInstant().toString();
        return "calendar:legacy:" + normalizedTitle + ":" + identity;
    }
}

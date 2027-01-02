package de.thonktank.autosecretary.calendar;

import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public abstract class CalendarResult {
    private CalendarResult() { }

    public List<CalendarEventSnapshot> events() {
        return Collections.emptyList();
    }

    /** Events plus one status row for the existing Today/Widget calendar surface. */
    public List<CalendarEventSnapshot> displayEvents() {
        return events();
    }

    public Throwable error() {
        return null;
    }

    private static List<CalendarEventSnapshot> statusEvent(String key, String label) {
        return label == null || label.isEmpty() ? Collections.emptyList()
                : Collections.singletonList(CalendarEventSnapshot.status(key, label));
    }

    public static final class Success extends CalendarResult {
        private final List<CalendarEventSnapshot> events;

        public Success(List<CalendarEventSnapshot> events) {
            List<CalendarEventSnapshot> ordered = new ArrayList<>(events);
            ordered.sort(Comparator.comparingInt((CalendarEventSnapshot event) -> event.minuteOfDay)
                    .thenComparing(event -> event.calendarKey));
            this.events = Collections.unmodifiableList(ordered);
        }

        @Override public List<CalendarEventSnapshot> events() { return events; }
    }

    public static final class PermissionMissing extends CalendarResult {
        private final String label;
        public PermissionMissing() { this(""); }
        public PermissionMissing(String label) { this.label = label; }
        @Override public List<CalendarEventSnapshot> displayEvents() {
            return statusEvent("calendar-status:permission-missing", label);
        }
    }

    public static final class ProviderUnavailable extends CalendarResult {
        private final String label;
        public ProviderUnavailable() { this(""); }
        public ProviderUnavailable(String label) { this.label = label; }
        @Override public List<CalendarEventSnapshot> displayEvents() {
            return statusEvent("calendar-status:provider-unavailable", label);
        }
    }

    public static final class Error extends CalendarResult {
        private final Throwable error;
        private final String label;

        public Error(Throwable error) { this(error, ""); }
        public Error(Throwable error, String label) {
            this.error = error;
            this.label = label;
        }

        @Override public Throwable error() { return error; }
        @Override public List<CalendarEventSnapshot> displayEvents() {
            return statusEvent("calendar-status:error", label);
        }
    }
}

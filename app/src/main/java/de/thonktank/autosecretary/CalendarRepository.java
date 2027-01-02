package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.calendar.CalendarDayWindow;
import de.thonktank.autosecretary.calendar.CalendarPolicy;
import de.thonktank.autosecretary.calendar.CalendarPolicyProvider;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.UiTextProvider;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Cached read-only projection of today's visible calendar instances. */
public final class CalendarRepository implements CalendarDataSource {
    private static final String TAG = "CalendarRepository";
    private static final int MAX_SNAPSHOT_ATTEMPTS = 3;
    private static final String GOOGLE_ACCOUNT_TYPE = "com.google";
    private final Context context;
    private final ContentResolver resolver;
    private final Clock clock;
    private final ZoneIdProvider zones;
    private final CalendarPolicyProvider policies;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final ContentObserver contentObserver;
    private final List<Runnable> observers = new CopyOnWriteArrayList<>();
    private final Object cacheLock = new Object();
    private final Object registrationLock = new Object();
    private boolean contentObserverRegistered;
    private DayCache cache;

    // Identity is the observer generation. All fields are guarded by cacheLock.
    private static final class DayCache {
        final LocalDate day;
        final ZoneId zone;
        final CalendarPolicy policy;
        final boolean granted;
        final Object retryLock = new Object();
        CalendarResult result;
        LocalDateTime limitedToMinute;

        DayCache(LocalDate day, ZoneId zone, CalendarPolicy policy, boolean granted,
                 String missingLabel) {
            this.day = day;
            this.zone = zone;
            this.policy = policy;
            this.granted = granted;
            if (!granted) result = new CalendarResult.PermissionMissing(missingLabel);
        }

        boolean reusable(LocalDateTime minute) {
            return result != null && (limitedToMinute == null || limitedToMinute.equals(minute));
        }
    }

    public CalendarRepository(Context context, Clock clock, ZoneIdProvider zones,
                              CalendarPolicyProvider policies, AppLogger logger,
                              UiTextProvider texts) {
        this.context = context.getApplicationContext();
        this.resolver = this.context.getContentResolver();
        this.clock = clock;
        this.zones = zones;
        this.policies = policies;
        this.logger = logger;
        this.texts = texts;
        this.contentObserver = new ContentObserver(null) {
            @Override public void onChange(boolean selfChange, Uri uri) {
                invalidate();
            }
        };
    }

    @Override public boolean isCurrent(CalendarResult published) {
        synchronized (cacheLock) {
            LocalDateTime now = minute();
            DayCache current = currentDay(now);
            return current.result == published && current.reusable(now);
        }
    }

    @Override public CalendarResult loadToday() {
        for (int attempt = 0; attempt < MAX_SNAPSHOT_ATTEMPTS; attempt++) {
            DayCache target;
            boolean retry;
            synchronized (cacheLock) {
                LocalDateTime now = minute();
                target = currentDay(now);
                if (target.reusable(now)) return target.result;
                retry = target.result != null;
            }
            CalendarResult result = retry ? retryExpired(target) : read(target);
            if (result != null) return result;
        }
        return new CalendarResult.Error(new IllegalStateException("Calendar changed during every read"),
                texts.text(R.string.calendar_error));
    }

    // Only retries for this generation wait for each other. A provider notification or
    // a new key can supersede an in-flight call without waiting for provider I/O.
    private CalendarResult retryExpired(DayCache target) {
        synchronized (target.retryLock) {
            synchronized (cacheLock) {
                LocalDateTime now = minute();
                if (target != currentDay(now)) return null;
                if (target.reusable(now)) return target.result;
            }
            return read(target);
        }
    }

    private LocalDateTime minute() {
        return clock.now().truncatedTo(ChronoUnit.MINUTES);
    }

    private DayCache currentDay(LocalDateTime now) {
        LocalDate day = now.toLocalDate();
        ZoneId zone = zones.zoneId();
        CalendarPolicy policy = policies.policy();
        boolean granted = context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED;
        if (cache == null || !cache.day.equals(day) || !cache.zone.equals(zone)
                || cache.policy != policy || cache.granted != granted)
            cache = new DayCache(day, zone, policy, granted,
                    texts.text(R.string.calendar_missing));
        return cache;
    }

    /** Null means the provider read was superseded by a new key or observer generation. */
    private CalendarResult read(DayCache target) {
        boolean observed = ensureContentObserverRegistered();
        CalendarResult loaded = query(target.day, target.zone, target.policy);
        synchronized (cacheLock) {
            LocalDateTime now = minute();
            if (target != currentDay(now)) return null;
            if (target.result instanceof CalendarResult.Success && target.reusable(now)
                    && (target.limitedToMinute == null || !(loaded instanceof CalendarResult.Success)))
                return target.result;
            // An unobserved snapshot and a transient failure are valid only for this minute.
            target.result = loaded;
            target.limitedToMinute = observed && loaded instanceof CalendarResult.Success ? null : now;
            return loaded;
        }
    }

    @Override public Subscription observeChanges(Runnable observer) {
        observers.add(observer);
        return () -> observers.remove(observer);
    }

    private boolean ensureContentObserverRegistered() {
        synchronized (registrationLock) {
            if (contentObserverRegistered) return true;
            try {
                resolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true,
                        contentObserver);
                contentObserverRegistered = true;
            } catch (SecurityException error) {
                logger.error(TAG, "Calendar permission disappeared during observer registration",
                        error);
            } catch (RuntimeException error) {
                logger.error(TAG, "Calendar observer is unavailable", error);
            }
            return contentObserverRegistered;
        }
    }

    private CalendarResult query(LocalDate day, ZoneId zone, CalendarPolicy policy) {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                != PackageManager.PERMISSION_GRANTED)
            return new CalendarResult.PermissionMissing(texts.text(R.string.calendar_missing));
        CalendarDayWindow window = CalendarDayWindow.of(day, zone);
        Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, window.begin.toEpochMilli());
        ContentUris.appendId(builder, window.endExclusive.toEpochMilli());
        String[] columns = {CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY};
        String selection = CalendarContract.Instances.VISIBLE + "=1 AND "
                + CalendarContract.Instances.STATUS + "!=" + CalendarContract.Events.STATUS_CANCELED + " AND ("
                + CalendarContract.Instances.SELF_ATTENDEE_STATUS + " IS NULL OR "
                + CalendarContract.Instances.SELF_ATTENDEE_STATUS + "!="
                + CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED + ")";
        String[] selectionArgs = null;
        if (policy == CalendarPolicy.GOOGLE_ONLY) {
            selection += " AND " + CalendarContract.Calendars.ACCOUNT_TYPE + "=?";
            selectionArgs = new String[]{GOOGLE_ACCOUNT_TYPE};
        }
        List<CalendarEventSnapshot> result = new ArrayList<>();
        try (Cursor cursor = resolver.query(builder.build(), columns, selection, selectionArgs,
                CalendarContract.Instances.BEGIN + " ASC")) {
            if (cursor == null)
                return new CalendarResult.ProviderUnavailable(texts.text(R.string.calendar_provider_unavailable));
            while (cursor.moveToNext()) {
                long calendarId = cursor.getLong(0);
                long eventId = cursor.getLong(1);
                String title = cursor.getString(2);
                long start = cursor.getLong(3);
                boolean allDay = cursor.getInt(4) != 0;
                result.add(toSnapshot(calendarId, eventId, title, start, allDay,
                        zone, texts));
            }
        } catch (SecurityException error) {
            logger.error(TAG, "Calendar permission disappeared during query", error);
            return new CalendarResult.PermissionMissing(texts.text(R.string.calendar_missing));
        } catch (IllegalArgumentException error) {
            logger.error(TAG, "Calendar provider is unavailable", error);
            return new CalendarResult.ProviderUnavailable(texts.text(R.string.calendar_provider_unavailable));
        } catch (RuntimeException error) {
            logger.error(TAG, "Calendar provider query failed", error);
            return new CalendarResult.Error(error, texts.text(R.string.calendar_error));
        }
        result.sort(Comparator.comparingInt((CalendarEventSnapshot event) -> event.minuteOfDay)
                .thenComparing(event -> event.start == null ? Instant.MAX : event.start)
                .thenComparing(event -> event.title.toLowerCase(Locale.ROOT))
                .thenComparing(event -> event.title)
                .thenComparing(event -> event.time)
                .thenComparing(event -> event.calendarKey));
        return new CalendarResult.Success(materializeDuplicateKeys(result));
    }

    /** Provider rows without a usable identity still receive a stable snapshot identity. */
    private static List<CalendarEventSnapshot> materializeDuplicateKeys(
            List<CalendarEventSnapshot> sorted) {
        Map<String, Integer> counts = new HashMap<>();
        for (CalendarEventSnapshot event : sorted)
            counts.merge(event.calendarKey, 1, Integer::sum);
        if (counts.values().stream().allMatch(count -> count == 1)) return sorted;

        Map<String, Integer> occurrences = new HashMap<>();
        List<CalendarEventSnapshot> materialized = new ArrayList<>(sorted.size());
        for (CalendarEventSnapshot event : sorted) {
            int count = counts.get(event.calendarKey);
            if (count == 1) {
                materialized.add(event);
                continue;
            }
            int occurrence = occurrences.merge(event.calendarKey, 1, Integer::sum) - 1;
            materialized.add(event.withCalendarKey(
                    event.calendarKey + ":duplicate:" + occurrence));
        }
        return materialized;
    }

    static CalendarEventSnapshot toSnapshot(String title, long start, boolean allDay, ZoneId zone,
                                             UiTextProvider texts) {
        return toSnapshot(0L, 0L, title, start, allDay, zone, texts);
    }

    static CalendarEventSnapshot toSnapshot(long calendarId, long eventId, String title, long start,
                                             boolean allDay, ZoneId zone, UiTextProvider texts) {
        java.time.ZonedDateTime local = Instant.ofEpochMilli(start).atZone(zone);
        String time = allDay ? texts.text(R.string.calendar_all_day)
                : local.format(DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY));
        String key = calendarId != 0L && eventId != 0L
                ? "calendar:" + calendarId + ":event:" + eventId + ":start:" + start
                : "calendar:fallback:" + (title == null ? "" : title.trim().toLowerCase(Locale.ROOT))
                    + ":start:" + start + ":all-day:" + allDay;
        return new CalendarEventSnapshot(key, time,
                title == null || title.trim().isEmpty() ? texts.text(R.string.calendar_untitled) : title,
                allDay ? null : local);
    }

    private void invalidate() {
        synchronized (cacheLock) { cache = null; }
        for (Runnable observer : observers) observer.run();
    }
}

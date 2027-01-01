package de.thonktank.autosecretary;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;
import android.net.Uri;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.calendar.CalendarDayWindow;
import de.thonktank.autosecretary.calendar.CalendarPolicy;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowContentResolver;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class CalendarIntegrationRobolectricTest {
    private static final LocalDate DAY = LocalDate.of(2026, 8, 15);
    private Context context;
    private RecordingCalendarProvider provider;
    private CalendarPolicy policy;
    private LocalDate day = DAY;
    private LocalTime time = LocalTime.NOON;

    @Before public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        policy = CalendarPolicy.ALL_VISIBLE;
        provider = RecordingCalendarProvider.install(context);
    }

    @After public void tearDown() {
        shadowApplication().denyPermissions(Manifest.permission.READ_CALENDAR);
    }

    @Test public void missingPermissionIsDifferentFromAnEmptyCalendar() {
        shadowApplication().denyPermissions(Manifest.permission.READ_CALENDAR);

        CalendarResult result = repository(ZoneId.of("Europe/Berlin")).loadToday();

        assertTrue(result instanceof CalendarResult.PermissionMissing);
        assertEquals(0, provider.queries);
    }

    @Test public void permissionChangeInvalidatesAPreviouslyCachedMissingResult() {
        shadowApplication().denyPermissions(Manifest.permission.READ_CALENDAR);
        CalendarRepository repository = repository(ZoneId.of("Europe/Berlin"));
        final int[] notifications = {0};
        repository.observeChanges(() -> notifications[0]++);
        assertTrue(repository.loadToday() instanceof CalendarResult.PermissionMissing);
        context.getContentResolver().notifyChange(CalendarContract.Events.CONTENT_URI, null);
        assertEquals(0, notifications[0]);

        shadowApplication().grantPermissions(Manifest.permission.READ_CALENDAR);

        assertTrue(repository.loadToday() instanceof CalendarResult.Success);
        assertEquals(1, provider.queries);
        context.getContentResolver().notifyChange(CalendarContract.Events.CONTENT_URI, null);
        assertEquals(1, notifications[0]);
        repository.loadToday();
        assertEquals(2, provider.queries);
    }

    @Test public void defaultPolicyReadsAllVisibleCalendarsAndMapsAllDayAndZone() {
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        provider.add("Frühstück", ZonedDateTime.of(2026, 8, 15, 8, 30, 0, 0, berlin)
                .toInstant().toEpochMilli(), false);
        provider.add("Urlaub", ZonedDateTime.of(2026, 8, 15, 0, 0, 0, 0,
                ZoneId.of("UTC")).toInstant().toEpochMilli(), true);

        CalendarResult result = repository(berlin).loadToday();

        assertTrue(result instanceof CalendarResult.Success);
        assertEquals(2, result.events().size());
        assertEquals("ganztägig", result.events().get(0).time);
        assertEquals(0, result.events().get(0).minuteOfDay);
        assertEquals("08:30", result.events().get(1).time);
        assertTrue(!provider.selection.contains(CalendarContract.Calendars.ACCOUNT_TYPE));
        assertNull(provider.selectionArgs);
    }

    @Test public void allDayAndLocalMidnightShareAMinuteButOnlyOneHasAStart() {
        ZoneId zone = ZoneId.of("Europe/Berlin");
        var midnight = DAY.atStartOfDay(zone).toInstant();
        provider.add("Mitternacht", midnight.toEpochMilli(), false);
        provider.add("Urlaub", DAY.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli(), true);
        var events = repository(zone).loadToday().events();
        assertEquals(0, events.get(0).minuteOfDay);
        assertEquals(0, events.get(1).minuteOfDay);
        assertEquals(midnight, events.get(0).start);
        assertNull(events.get(1).start);
    }

    @Test public void changingDayDuringQueryDiscardsOldStartsAndReusesTheNewDay() {
        ZoneId zone = ZoneId.of("Europe/Berlin");
        var repository = repository(zone);
        provider.add("Alt", DAY.atStartOfDay(zone).toInstant().toEpochMilli(), false);
        var next = DAY.plusDays(1).atStartOfDay(zone).toInstant();
        provider.afterSnapshot = () -> {
            day = DAY.plusDays(1);
            provider.rows.clear();
            provider.add("Neu", next.toEpochMilli(), false);
        };
        assertEquals(next, repository.loadToday().events().get(0).start);
        assertEquals("Neu", repository.loadToday().events().get(0).title);
        assertEquals(2, provider.queries);
    }

    private ShadowApplication shadowApplication() {
        return Shadow.extract(context);
    }

    @Test public void googleOnlyIsAnExplicitPolicy() {
        policy = CalendarPolicy.GOOGLE_ONLY;

        repository(ZoneId.of("Europe/Berlin")).loadToday();

        assertTrue(provider.selection.contains(CalendarContract.Calendars.ACCOUNT_TYPE));
        assertArrayEquals(new String[]{"com.google"}, provider.selectionArgs);
    }

    @Test public void cacheIsSharedUntilAContentChangeInvalidatesIt() {
        CalendarRepository repository = repository(ZoneId.of("Europe/Berlin"));
        final int[] notifications = {0};
        repository.observeChanges(() -> notifications[0]++);

        repository.loadToday();
        repository.loadToday();
        assertEquals(1, provider.queries);

        context.getContentResolver().notifyChange(CalendarContract.Events.CONTENT_URI, null);
        repository.loadToday();

        assertEquals(1, notifications[0]);
        assertEquals(2, provider.queries);
    }

    @Test public void lateProviderReadCannotReplaceAnInvalidatedSnapshot() throws Exception {
        checkLateRead(true);
    }

    @Test public void lateFailureReturnsTheConcurrentSuccessEvenWithoutInvalidation() throws Exception {
        provider.failure = new IllegalStateException("temporary");
        checkLateRead(false);
    }

    private void checkLateRead(boolean invalidate) throws Exception {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.add("Alt", 0L, true);
        CountDownLatch captured = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        provider.afterSnapshot = () -> {
            captured.countDown();
            try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
        };
        var worker = Executors.newSingleThreadExecutor();
        try {
            var oldRead = worker.submit(repository::loadToday);
            assertTrue(captured.await(5, TimeUnit.SECONDS));
            provider.rows.clear();
            provider.add("Neu", 0L, true);
            provider.failure = null;
            if (invalidate) context.getContentResolver().notifyChange(CalendarContract.Events.CONTENT_URI, null);
            assertEquals("Neu", repository.loadToday().events().get(0).title);
            release.countDown();
            assertEquals("Neu", oldRead.get(5, TimeUnit.SECONDS).events().get(0).title);
            assertEquals("Neu", repository.loadToday().events().get(0).title);
            assertEquals(2, provider.queries);
        } finally {
            release.countDown();
            worker.shutdownNow();
        }
    }

    @Test public void unavailableProviderAndUnexpectedErrorStayDistinguishable() {
        provider.returnNull = true;
        assertTrue(repository(ZoneId.of("UTC")).loadToday()
                instanceof CalendarResult.ProviderUnavailable);

        provider.returnNull = false;
        provider.failure = new IllegalStateException("broken provider");
        assertTrue(repository(ZoneId.of("UTC")).loadToday() instanceof CalendarResult.Error);
    }

    @Test public void unavailableProviderRecoversWithoutNotification() {
        provider.returnNull = true;
        checkRecovery(CalendarResult.ProviderUnavailable.class);
    }

    @Test public void failedProviderRecoversWithoutNotification() {
        provider.failure = new IllegalStateException("temporary");
        checkRecovery(CalendarResult.Error.class);
    }

    private void checkRecovery(Class<? extends CalendarResult> failureType) {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        for (int minute = 0; minute < 3; minute++) {
            time = LocalTime.NOON.plusMinutes(minute);
            for (int consumer = 0; consumer < 3; consumer++)
                assertEquals(failureType, repository.loadToday().getClass());
            assertEquals(minute + 1, provider.queries);
        }
        provider.returnNull = false;
        provider.failure = null;
        provider.add("Zurück", 0L, true);
        for (int minute = 3; minute < 14; minute++) {
            time = LocalTime.NOON.plusMinutes(minute);
            assertEquals("Zurück", repository.loadToday().events().get(0).title);
        }
        assertEquals(4, provider.queries);
    }

    @Test public void concurrentExpiredReadsShareOneProviderRetry() throws Exception {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.returnNull = true;
        assertTrue(repository.loadToday() instanceof CalendarResult.ProviderUnavailable);
        assertEquals(1, provider.queries);
        time = time.plusMinutes(1);
        provider.returnNull = false;
        provider.add("Zurück", 0L, true);

        CountDownLatch captured = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        provider.afterSnapshot = () -> {
            captured.countDown();
            try {
                assertTrue(release.await(15, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
        };
        var worker = Executors.newFixedThreadPool(2);
        var secondThread = new java.util.concurrent.atomic.AtomicReference<Thread>();
        try {
            var first = worker.submit(repository::loadToday);
            assertTrue(captured.await(5, TimeUnit.SECONDS));
            var second = worker.submit(() -> {
                secondThread.set(Thread.currentThread());
                return repository.loadToday();
            });
            // Prove actual overlap at the retry monitor while the provider holds the
            // first read. Merely submitting two tasks can pass even without coalescing.
            boolean waitingForRetry = false;
            for (int attempt = 0; attempt < 500 && !second.isDone(); attempt++) {
                Thread thread = secondThread.get();
                if (thread != null && thread.getState() == Thread.State.BLOCKED) {
                    StackTraceElement[] frames = thread.getStackTrace();
                    if (frames.length > 0
                            && frames[0].getClassName().equals(CalendarRepository.class.getName())
                            && frames[0].getMethodName().contains("retryExpired")) {
                        waitingForRetry = true;
                        break;
                    }
                }
                Thread.sleep(10);
            }
            assertTrue("Second reader must wait for the in-flight provider retry", waitingForRetry);
            release.countDown();

            CalendarResult recovered = first.get(5, TimeUnit.SECONDS);
            assertTrue(recovered instanceof CalendarResult.Success);
            assertEquals("Zurück", recovered.events().get(0).title);
            org.junit.Assert.assertSame(recovered, second.get(5, TimeUnit.SECONDS));
            org.junit.Assert.assertSame(recovered, repository.loadToday());
            assertEquals(2, provider.queries);
        } finally {
            release.countDown();
            worker.shutdownNow();
        }
    }

    @Test public void unobservedSnapshotIsReplacedWhenRegistrationRecovers() {
        ShadowContentResolver resolver = Shadow.extract(context.getContentResolver());
        Uri events = CalendarContract.Events.CONTENT_URI;
        resolver.setRegisterContentProviderException(events, new IllegalStateException("offline"));
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        try {
            assertTrue(repository.loadToday().events().isEmpty());
        } finally {
            resolver.clearRegisterContentProviderException(events);
        }
        provider.add("Unbemerkt", 0L, true);
        time = time.plusMinutes(1);
        assertEquals("Unbemerkt", repository.loadToday().events().get(0).title);
        time = time.plusMinutes(1);
        repository.loadToday();
        assertEquals(2, provider.queries);
    }

    @Test public void permissionLostDuringQueryNeverPublishesEvents() {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.add("Privat", 0L, true);
        provider.afterSnapshot = () -> shadowApplication().denyPermissions(Manifest.permission.READ_CALENDAR);
        assertTrue(repository.loadToday() instanceof CalendarResult.PermissionMissing);
        assertTrue(repository.loadToday() instanceof CalendarResult.PermissionMissing);
        assertEquals(1, provider.queries);
        provider.rows.clear();
        shadowApplication().grantPermissions(Manifest.permission.READ_CALENDAR);
        assertTrue(repository.loadToday().events().isEmpty());
        assertEquals(2, provider.queries);
    }

    @Test public void repeatedInvalidationsBoundWorkAndAllowTheNextRead() {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.afterSnapshot = new Runnable() {
            @Override public void run() {
                context.getContentResolver().notifyChange(CalendarContract.Events.CONTENT_URI, null);
                if (provider.queries < 4) provider.afterSnapshot = this;
            }
        };
        assertTrue(repository.loadToday() instanceof CalendarResult.Error);
        assertEquals(3, provider.queries);
        provider.afterSnapshot = null;
        assertTrue(repository.loadToday() instanceof CalendarResult.Success);
        assertEquals(4, provider.queries);
    }

    @Test public void policyChangeBeforePublicationDiscardsTheOldSelection() {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.add("Privat", 0L, true);
        provider.afterSnapshot = () -> {
            policy = CalendarPolicy.GOOGLE_ONLY;
            provider.rows.clear();
        };
        assertTrue(repository.loadToday().events().isEmpty());
        assertArrayEquals(new String[]{"com.google"}, provider.selectionArgs);
        assertEquals(2, provider.queries);
    }

    @Test public void discardedProviderFailureIsLoggedOnceBeforeTheGoogleRetry() {
        var failure = new IllegalStateException("temporary");
        var errors = new java.util.ArrayList<Throwable>();
        CalendarRepository repository = repository(ZoneId.of("UTC"), new AppLogger() {
            @Override public void info(String tag, String message) { }
            @Override public void error(String tag, String message, Throwable error) {
                assertEquals(1, provider.queries);
                errors.add(error);
            }
        });
        provider.add("Privat", 0L, true);
        provider.failure = failure;
        provider.afterSnapshot = () -> {
            assertNull(provider.selectionArgs);
            policy = CalendarPolicy.GOOGLE_ONLY;
            provider.rows.clear();
            provider.failure = null;
        };

        CalendarResult result = repository.loadToday();
        assertTrue(result instanceof CalendarResult.Success);
        assertTrue(result.events().isEmpty());
        assertTrue(provider.selection.contains(CalendarContract.Calendars.ACCOUNT_TYPE));
        assertArrayEquals(new String[]{"com.google"}, provider.selectionArgs);
        org.junit.Assert.assertSame(result, repository.loadToday());
        assertEquals(2, provider.queries);
        assertEquals(1, errors.size());
        org.junit.Assert.assertSame(failure, errors.get(0));
    }

    @Test public void providerSecurityExceptionRecoversWhilePermissionStaysGranted() {
        provider.failure = new SecurityException("provider denied access");
        checkRecovery(CalendarResult.PermissionMissing.class);
        assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,
                context.checkSelfPermission(Manifest.permission.READ_CALENDAR));
    }

    @Test public void backwardClockDoesNotFreezeFailureUntilTheOldTime() {
        CalendarRepository repository = repository(ZoneId.of("UTC"));
        provider.returnNull = true;
        assertTrue(repository.loadToday() instanceof CalendarResult.ProviderUnavailable);
        time = time.minusHours(1);
        provider.returnNull = false;
        assertTrue(repository.loadToday() instanceof CalendarResult.Success);
        assertEquals(2, provider.queries);
    }

    @Test public void dayWindowsRespectDstAndZoneBoundaries() {
        ZoneId berlin = ZoneId.of("Europe/Berlin");
        CalendarDayWindow spring = CalendarDayWindow.of(LocalDate.of(2026, 3, 29), berlin);
        CalendarDayWindow autumn = CalendarDayWindow.of(LocalDate.of(2026, 10, 25), berlin);
        CalendarDayWindow tokyo = CalendarDayWindow.of(DAY, ZoneId.of("Asia/Tokyo"));

        assertEquals(23, Duration.between(spring.begin, spring.endExclusive).toHours());
        assertEquals(25, Duration.between(autumn.begin, autumn.endExclusive).toHours());
        assertEquals("2026-08-14T15:00:00Z", tokyo.begin.toString());
    }

    private CalendarRepository repository(ZoneId zone) {
        return repository(zone, new NoOpLogger());
    }

    private CalendarRepository repository(ZoneId zone, AppLogger logger) {
        Clock clock = new Clock() {
            @Override public LocalDate today() { return day; }
            @Override public LocalTime time() { return time; }
        };
        return new CalendarRepository(context, clock, () -> zone, () -> policy,
                logger, new AndroidUiTextProvider(context));
    }

    private static final class NoOpLogger implements AppLogger {
        @Override public void info(String tag, String message) { }
        @Override public void error(String tag, String message, Throwable error) { }
    }
}

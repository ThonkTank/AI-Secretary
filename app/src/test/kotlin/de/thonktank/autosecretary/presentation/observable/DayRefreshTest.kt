package de.thonktank.autosecretary.presentation.observable

import de.thonktank.autosecretary.data.observable.ClockInvalidationReason
import de.thonktank.autosecretary.data.observable.ClockSnapshot
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class DayRefreshTest {
    private val midnight = ClockSnapshot(
        LocalDate.of(2026, 12, 20), LocalTime.MIDNIGHT, ClockInvalidationReason.MINUTE_TICK, 123L,
    )

    @Test fun databaseBurstDoesNotReloadAnUnchangedCalendar() {
        checkBurst(DayRefresh::today, DATABASE, DATABASE, DayRefresh(midnight, true, false))
    }

    @Test fun calendarAndDashboardBothStayDirtyInEitherOrder() {
        checkBurst(DayRefresh::today, CALENDAR_POLICY, DATABASE, DayRefresh(midnight, true, true))
        checkBurst(DayRefresh::today, DATABASE, CALENDAR, DayRefresh(midnight, true, true))
    }

    @Test fun resizeKeepsDatabaseWorkAndSuppliesTheLatestWidgetClock() {
        checkBurst(DayRefresh::widget, DATABASE, WIDGET_HOST, DayRefresh(midnight, true, true))
        checkBurst(DayRefresh::widget, CLOCK, WIDGET_HOST, DayRefresh(midnight, false, true))
    }

    private fun checkBurst(
        route: (PresentationInvalidation) -> DayRefresh,
        repeated: PresentationInvalidationCause,
        last: PresentationInvalidationCause,
        expected: DayRefresh,
    ) = runBlocking {
        val worker = Executors.newSingleThreadExecutor()
        val collector = Executors.newSingleThreadExecutor()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val preparations = mutableListOf<DayRefresh>()
        val reads = mutableListOf<DayRefresh>()
        val published = mutableListOf<DayRefresh>()
        val failures = mutableListOf<Throwable>()
        val initial = PresentationInvalidation(INITIAL, emptySet(), clock = midnight.copy(epochMillis = 0))
        val inputs = flow {
            emit(initial)
            started.await()
            repeat(1_000) { emit(initial.copy(cause = repeated)) }
            emit(initial.copy(cause = last, clock = midnight))
            // Let the collector cancel the first cycle before the worker returns.
            collector.execute(release::countDown)
        }
        val pipeline = DayRefresh.observe(
            inputs, route, worker, collector,
            { request ->
                preparations.add(request)
                if (preparations.size == 1) {
                    started.complete(Unit)
                    check(release.await(5, TimeUnit.SECONDS))
                }
            },
            { request ->
                reads.add(request)
                request
            },
            { published.add(it) },
            { failures.add(it) },
        )
        try {
            withTimeout(5_000) { pipeline.awaitStopped() }
            assertEquals(emptyList<Throwable>(), failures)
            assertEquals(2, preparations.size)
            assertEquals(listOf(route(initial), expected), preparations)
            assertEquals(listOf(expected), reads)
            assertEquals(listOf(expected), published)
        } finally {
            release.countDown()
            pipeline.close()
            collector.shutdownNow()
            worker.shutdownNow()
        }
    }
}

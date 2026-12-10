package de.thonktank.autosecretary.presentation.today

import de.thonktank.autosecretary.calendar.CalendarResult
import de.thonktank.autosecretary.data.observable.ClockInvalidationReason
import de.thonktank.autosecretary.data.observable.ClockSnapshot
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayContentReaderTest {
    @Test fun databaseReadOvertakingCalendarChangeStillPublishesFreshEvents() {
        checkOverlap(PresentationInvalidationCause.CALENDAR)
    }

    @Test fun databaseReadOvertakingMidnightNeverPairsNewDashboardWithYesterday() {
        checkOverlap(PresentationInvalidationCause.CLOCK)
    }

    @Test fun clockSignalWaitingAcrossMidnightPublishesTheActuallyPreparedDay() = runBlocking {
        val yesterday = LocalDate.of(2026, 8, 24)
        val day = AtomicReference(yesterday)
        val readDay = AtomicReference<LocalDate>()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val inputs = Channel<PresentationInvalidation>(Channel.UNLIMITED)
        val outputs = Channel<TodayContentReader.Content>(Channel.UNLIMITED)
        val reader = TodayContentReader(day::get, {
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            day.get()
        }, { date ->
            readDay.set(date)
            TodayUiModel.empty()
        }, { CalendarResult.Success(emptyList()) })
        val worker = Executors.newSingleThreadExecutor()
        val pipeline = LatestReadPipeline.prepared(
            inputs.receiveAsFlow(), worker, reader::prepare, { reader.read() },
            { reader.published(it); outputs.trySend(it) },
            { outputs.close(it) },
        )
        try {
            val clock = ClockSnapshot(yesterday, LocalTime.of(23, 59),
                ClockInvalidationReason.MINUTE_TICK, 0)
            inputs.trySend(PresentationInvalidation(PresentationInvalidationCause.INITIAL,
                emptySet(), clock = clock)).getOrThrow()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            day.set(yesterday.plusDays(1))
            release.countDown()
            val published = withTimeout(5_000) { outputs.receive() }
            // No second invalidation is required for the first current publication to be valid.
            assertEquals(day.get(), readDay.get())
            assertEquals(day.get(), published.date)
        } finally {
            release.countDown()
            pipeline.close()
            worker.shutdownNow()
        }
        Unit
    }

    private fun checkOverlap(cause: PresentationInvalidationCause) = runBlocking {
        val day = AtomicReference(LocalDate.of(2026, 8, 24))
        val calendarReads = AtomicInteger()
        val blockNextCalendarRead = AtomicBoolean()
        val started = CountDownLatch(1)
        val inputs = Channel<PresentationInvalidation>(Channel.UNLIMITED)
        val outputs = Channel<TodayContentReader.Content>(Channel.UNLIMITED)
        val reader = TodayContentReader(day::get, day::get, { TodayUiModel.empty() }, {
            val read = calendarReads.incrementAndGet()
            if (blockNextCalendarRead.getAndSet(false)) {
                started.countDown()
                CountDownLatch(1).await() // collectLatest interrupts this read.
            }
            CalendarResult.Success(listOf(CalendarEventSnapshot("", read.toString(), 0)))
        })
        val worker = Executors.newSingleThreadExecutor()
        val pipeline = LatestReadPipeline.prepared(
            inputs.receiveAsFlow(), worker, reader::prepare, { reader.read() },
            { reader.published(it); outputs.trySend(it) },
            { outputs.close(it) },
        )
        suspend fun next() = withTimeout(5_000) { outputs.receive() }
        fun signal(reason: PresentationInvalidationCause) {
            val clock = if (reason == PresentationInvalidationCause.CLOCK)
                ClockSnapshot(day.get(), LocalTime.MIDNIGHT, ClockInvalidationReason.MINUTE_TICK, 0)
                else null
            inputs.trySend(PresentationInvalidation(reason, emptySet(), clock = clock)).getOrThrow()
        }
        try {
            signal(PresentationInvalidationCause.INITIAL)
            assertEquals("1", next().calendar.events().single().title)
            blockNextCalendarRead.set(true)
            if (cause == PresentationInvalidationCause.CLOCK) day.set(day.get().plusDays(1))
            signal(cause)
            assertTrue(started.await(5, TimeUnit.SECONDS))
            signal(PresentationInvalidationCause.DATABASE)
            val fresh = next()
            assertEquals(day.get(), fresh.date)
            assertEquals("3", fresh.calendar.events().single().title)
            signal(PresentationInvalidationCause.DATABASE)
            assertEquals("3", next().calendar.events().single().title)
            assertEquals(3, calendarReads.get())
        } finally {
            pipeline.close()
            worker.shutdownNow()
        }
    }
}

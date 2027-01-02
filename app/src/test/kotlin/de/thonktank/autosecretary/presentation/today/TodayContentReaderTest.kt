package de.thonktank.autosecretary.presentation.today

import de.thonktank.autosecretary.calendar.CalendarResult
import de.thonktank.autosecretary.data.observable.ClockInvalidationReason
import de.thonktank.autosecretary.data.observable.ClockSnapshot
import de.thonktank.autosecretary.presentation.observable.DayRefresh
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
import org.junit.Assert.assertFalse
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
        }, { CalendarResult.Success(emptyList()) }, { true })
        val worker = Executors.newSingleThreadExecutor()
        val pipeline = DayRefresh.observe(
            inputs.receiveAsFlow(), DayRefresh::today, worker, null, reader::prepare, { reader.read() },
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

    @Test fun failedPreparationIsRetriedByCalendarImpulses() {
        for (cause in listOf(PresentationInvalidationCause.CALENDAR,
                PresentationInvalidationCause.CALENDAR_POLICY)) {
            for (previouslyPrepared in listOf(false, true)) {
                for (advanceDay in if (previouslyPrepared) listOf(false, true) else listOf(false)) {
                    var day = LocalDate.of(2026, 8, 24)
                    var fail = false
                    var preparations = 0
                    var reads = 0
                    var calendarReads = 0
                    val reader = TodayContentReader({ day }, {
                        preparations++
                        if (fail) throw IllegalStateException("preparation failed")
                        day
                    }, { date ->
                        assertEquals(day, date)
                        reads++
                        TodayUiModel.empty()
                    }, {
                        calendarReads++
                        CalendarResult.Success(listOf(CalendarEventSnapshot("", calendarReads.toString(), null)))
                    }, { true })
                    fun prepare(reason: PresentationInvalidationCause) =
                        reader.prepare(DayRefresh.today(PresentationInvalidation(reason, emptySet())))
                    if (previouslyPrepared) {
                        prepare(PresentationInvalidationCause.INITIAL)
                        reader.published(reader.read())
                    }
                    if (advanceDay) day = day.plusDays(1)
                    fail = true
                    val failedCause = if (previouslyPrepared) PresentationInvalidationCause.DATABASE
                        else PresentationInvalidationCause.INITIAL
                    try {
                        prepare(failedCause)
                        org.junit.Assert.fail("expected preparation failure")
                    } catch (expected: IllegalStateException) {
                        assertEquals("preparation failed", expected.message)
                    }
                    assertEquals(if (previouslyPrepared) 1 else 0, reads)
                    fail = false
                    prepare(cause)
                    val recovered = reader.read()
                    reader.published(recovered)
                    assertEquals(day, recovered.date)
                    assertEquals(if (previouslyPrepared) 3 else 2, preparations)
                    assertEquals(if (previouslyPrepared) 2 else 1, reads)
                    assertEquals(calendarReads.toString(), recovered.calendar.events().single().title)
                    val preparedCount = preparations
                    val readCount = reads
                    prepare(cause)
                    reader.published(reader.read())
                    assertEquals(preparedCount, preparations)
                    assertEquals(readCount, reads)
                }
            }
        }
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
            CalendarResult.Success(listOf(CalendarEventSnapshot("", read.toString(), null)))
        }, { true })
        val worker = Executors.newSingleThreadExecutor()
        val pipeline = DayRefresh.observe(
            inputs.receiveAsFlow(), DayRefresh::today, worker, null, reader::prepare, { reader.read() },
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


    @Test
    fun dashboardFailureDoesNotDiscardAValidCalendarSnapshot() {
        var calendarReads = 0
        val reader = TodayContentReader({ LocalDate.of(2026, 8, 24) },
            { LocalDate.of(2026, 8, 24) },
            { TodayUiModel.empty() },
            {
                calendarReads++
                CalendarResult.Success(listOf(CalendarEventSnapshot("calendar:1", "12:00", "Termin", null)))
            }, { true })

        reader.prepare(DayRefresh.today(PresentationInvalidation(
            PresentationInvalidationCause.INITIAL, emptySet())))
        reader.published(reader.read())
        reader.prepare(DayRefresh.today(PresentationInvalidation(
            PresentationInvalidationCause.DATABASE, emptySet())))
        reader.calendarReadSkipped()

        assertEquals("Termin", reader.read().calendar.events().single().title)
        assertEquals(1, calendarReads)
    }

    @Test
    fun aNewPreparationClearsThePreviousCalendarReadMarker() {
        var failDashboard = false
        val reader = TodayContentReader({ LocalDate.of(2026, 8, 24) },
            { LocalDate.of(2026, 8, 24) },
            { if (failDashboard) error("dashboard failed") else TodayUiModel.empty() },
            { error("calendar failed") }, { true })

        reader.prepare(DayRefresh.today(PresentationInvalidation(
            PresentationInvalidationCause.INITIAL, emptySet())))
        try { reader.read() } catch (_: IllegalStateException) { }
        assertTrue(reader.calendarReadStarted())

        failDashboard = true
        reader.prepare(DayRefresh.today(PresentationInvalidation(
            PresentationInvalidationCause.DATABASE, emptySet())))
        assertFalse(reader.calendarReadStarted())
    }
}

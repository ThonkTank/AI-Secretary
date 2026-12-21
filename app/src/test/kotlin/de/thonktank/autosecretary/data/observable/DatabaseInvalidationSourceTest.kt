package de.thonktank.autosecretary.data.observable

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.AppDatabase
import de.thonktank.autosecretary.data.local.OccurrenceEntity
import de.thonktank.autosecretary.data.local.OccurrenceStepEntity
import de.thonktank.autosecretary.data.local.RewardBookingEntity
import de.thonktank.autosecretary.data.local.StatsEntity
import de.thonktank.autosecretary.data.local.TaskEntity
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DatabaseInvalidationSourceTest {
    private val directExecutor = Executor { command -> command.run() }
    private val dashboardTables = setOf(
        "tasks",
        "task_steps",
        "task_schedule_entries",
        "occurrences",
        "occurrence_steps",
        "repetition_results",
        "stats",
        "combo_progress",
        "reward_bookings",
        "capacity_resources",
        "step_transitions",
        "flow_step_waits",
        "flow_run_edges",
        "flow_candidates",
        "flow_task_sheet_placements",
        "today_placements",
        "today_hidden_items",
        "task_resumptions",
        "step_resource_leases",
        "step_flow_runs",
        "flow_run_steps",
        "flow_run_resources",
    )
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(directExecutor)
            .setTransactionExecutor(directExecutor)
            .build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun initialEmissionContainsEveryDashboardTable() = runBlocking {
        val emissions = DatabaseInvalidationSource(database).changes.produceIn(this)

        assertEquals(dashboardTables, emissions.next())
        emissions.cancel()
    }

    @Test
    fun committedTransactionEmitsAfterBothWrites() = runBlocking {
        val emissions = DatabaseInvalidationSource(database).changes.produceIn(this)
        emissions.next()

        try {
            database.runInTransaction {
                database.rewards().putStats(StatsEntity(10))
                database.rewards().putStats(StatsEntity(20))
            }

            assertEquals(setOf("stats"), emissions.next())
            assertEquals(20, database.rewards().stats()?.xp)
        } finally {
            emissions.cancel()
        }
    }

    @Test
    fun rolledBackTransactionDoesNotEmitOrPersistAChange() = runBlocking {
        val emissions = DatabaseInvalidationSource(database).changes.produceIn(this)
        emissions.next()

        try {
            try {
                database.runInTransaction {
                    database.rewards().putStats(StatsEntity(99))
                    throw ExpectedRollback()
                }
            } catch (_: ExpectedRollback) {
                // Expected: the write and its invalidation must roll back together.
            }
            yield()

            assertTrue(emissions.tryReceive().isFailure)
            assertNull(database.rewards().stats())
        } finally {
            emissions.cancel()
        }
    }

    @Test
    fun unchangedCompletionLeavesCatalogQuietWhileExecutionChangesStillEmit() = runBlocking {
        val day = "2026-09-12"
        database.runInTransaction {
            database.catalog().insertTask(TaskEntity(
                "task", "Task", "DAILY", 1, 0, false, "", false, false,
                day, null, null, null, 0L, false, null, "FOREVER",
                null, null, null, null, ""
            ))
            database.occurrences().insertOccurrence(OccurrenceEntity("occurrence", "task", day, "OPEN", 0, null))
        }
        val emissions = DatabaseInvalidationSource(database).changes.produceIn(this)
        emissions.next()
        try {
            database.runInTransaction {
                database.catalog().updateCompletion("task", false, false, null, null, false)
            }
            yield()
            assertTrue("An identical nullable completion must not invalidate tasks", emissions.tryReceive().isFailure)

            database.runInTransaction {
                database.catalog().updateCompletion("task", false, false, day, day, true)
            }
            assertEquals(setOf("tasks"), emissions.next())

            database.runInTransaction {
                database.catalog().updateCompletion("task", false, false, day, day, true)
                database.occurrences().updateOccurrenceState("occurrence", "COMPLETED", day)
                database.rewards().insertRewardBooking(RewardBookingEntity(
                    "booking", "transaction", "occurrence", "occurrence", null, "task",
                    "SINGLE_COMPLETION", "VESSEL", 5, 1, day, null, 5
                ))
            }
            // The real Room event still refreshes the dashboard, but carries no catalog table.
            assertEquals(setOf("occurrences", "reward_bookings"), emissions.next())
            assertEquals("COMPLETED", database.occurrences().occurrence("occurrence").state)
            assertEquals(1, database.rewards().rewardBookings("occurrence").size)
        } finally {
            emissions.cancel()
        }
    }

    @Test
    fun rewardTransferInvalidatesBothTablesOnlyAfterCommit() = runBlocking {
        val day = "2026-09-12"
        database.runInTransaction {
            database.catalog().insertTask(TaskEntity(
                "task", "Task", "DAILY", 1, 0, false, "", false, false,
                day, null, null, null, 0L, false, null, "NONE",
                null, null, null, null, ""
            ))
            database.occurrences().insertOccurrence(OccurrenceEntity("source", "task", day, "OPEN", 0, null))
            database.occurrences().insertOccurrence(OccurrenceEntity("target", "task", "2026-09-13", "OPEN", 1, null))
            database.steps().insertOccurrenceSteps(listOf(OccurrenceStepEntity(
                "step", "source", 0, "Step", true, "NONE", null, null, null,
                "", "", null, "task"
            )))
            database.rewards().insertRewardBooking(RewardBookingEntity(
                "booking", "transaction", "source", "source", "step", "task",
                "STEP_COMPLETION", "VESSEL", 5, 1, day, null, 5
            ))
        }

        val emissions = DatabaseInvalidationSource(database).changes.produceIn(this)
        emissions.next()
        try {
            try {
                database.runInTransaction {
                    database.stepTransfers().relocateOccurrenceStep("step", "target", 0)
                    database.rewards().assignRewardBookings("step", "target")
                    throw ExpectedRollback()
                }
            } catch (_: ExpectedRollback) {
                // Both the snapshot and the ledger anchor must remain at the source.
            }
            yield()
            assertTrue(emissions.tryReceive().isFailure)
            assertEquals("source", database.rewards().ledgerRewardBooking("booking").effectiveOccurrenceId)

            database.runInTransaction {
                database.stepTransfers().relocateOccurrenceStep("step", "target", 0)
                database.rewards().assignRewardBookings("step", "target")
            }
            assertEquals(setOf("occurrence_steps", "reward_bookings"), emissions.next())
            val booking = database.rewards().ledgerRewardBooking("booking")
            assertEquals("source", booking.occurrenceId)
            assertEquals("target", booking.effectiveOccurrenceId)
            assertTrue(database.rewards().rewardBookings("source").isEmpty())
            assertEquals("booking", database.rewards().rewardBookings("target").single().id)
        } finally {
            emissions.cancel()
        }
    }

    private suspend fun <T> ReceiveChannel<T>.next(): T = withTimeout(5_000) { receive() }

    private class ExpectedRollback : RuntimeException()
}

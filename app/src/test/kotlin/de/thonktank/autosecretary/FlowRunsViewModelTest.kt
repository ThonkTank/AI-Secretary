package de.thonktank.autosecretary

import de.thonktank.autosecretary.infrastructure.AppLogger
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsComposeFixture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowRunsViewModelTest {
    private val runs = FlowRunsComposeFixture.runs()
    private val worker = Executors.newSingleThreadExecutor()
    private val logger = object : AppLogger {
        override fun info(tag: String, message: String) = Unit
        override fun error(tag: String, message: String, error: Throwable) = Unit
    }

    @Test
    fun refreshDuringReadPublishesTheLatestSnapshotAndKeepsPresentationTime() {
        val reads = AtomicInteger()
        val snapshotTaken = CountDownLatch(1)
        val release = CountDownLatch(1)
        val vm = FlowRunsViewModel({
            if (reads.incrementAndGet() == 1) {
                snapshotTaken.countDown()
                release.awaitChecked()
                runs.take(1)
            } else runs
        }, {}, { _, _, _ -> error("Unexpected write") }, logger, worker, 1_000L, null)
        try {
            snapshotTaken.awaitChecked()
            vm.dispatch(FlowRunsAction.presentAt(61_000L))
            vm.dispatch(FlowRunsAction.refresh())
            val latest = vm.awaitState { !it.loading && it.runs == runs }
            assertEquals(61_000L, latest.nowEpochMillis)
            vm.dispatch(FlowRunsAction.presentAt(121_000L))
            assertFalse(vm.state().value.loading)
            assertSame(latest.runs, vm.state().value.runs)
            assertEquals(121_000L, vm.state().value.nowEpochMillis)
            assertEquals(2, reads.get())
        } finally {
            release.countDown()
            vm.onCleared()
        }
    }

    @Test
    fun confirmedWritesQueueBehindReadAndSurviveRefreshDuringWrite() {
        val initialRead = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        val firstWrite = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)
        val writes = CopyOnWriteArrayList<String>()
        val vm = FlowRunsViewModel({
            val snapshot = runs.take(writes.size)
            initialRead.countDown()
            releaseRead.awaitChecked()
            snapshot
        }, {}, { run, wait, readyAt ->
            if (writes.isEmpty()) {
                firstWrite.countDown()
                releaseWrite.awaitChecked()
            }
            writes.add("$run/$wait/$readyAt")
        }, logger, worker, 0, null)
        try {
            initialRead.awaitChecked()
            val confirmed = FlowRunsAction.readyAt("run", "wait-a", 12_000)
            vm.dispatch(confirmed)
            vm.dispatch(confirmed)
            vm.dispatch(FlowRunsAction.readyAt("run", "wait-b", 14_000))
            releaseRead.countDown()
            firstWrite.awaitChecked()
            vm.dispatch(FlowRunsAction.refresh())
            vm.dispatch(FlowRunsAction.presentAt(6_000))
            assertTrue(vm.state().value.changing)
            releaseWrite.countDown()

            val latest = vm.awaitState { !it.changing && !it.loading && it.runs.size == 2 }
            assertEquals(listOf("run/wait-a/12000", "run/wait-b/14000"), writes.toList())
            assertEquals(6_000L, latest.nowEpochMillis)
        } finally {
            releaseRead.countDown()
            releaseWrite.countDown()
            vm.onCleared()
        }
    }

    @Test
    fun failedReadAndFailedWriteRemainVisibleUntilTheirMatchingAcknowledgement() {
        val reads = AtomicInteger()
        val vm = FlowRunsViewModel({
            if (reads.incrementAndGet() == 1) throw IllegalStateException("Lesefehler")
            runs
        }, {}, { _, _, _ -> throw IllegalStateException("Schreibfehler") }, logger, worker, 0, null)
        try {
            val readError = vm.awaitState { !it.loading && it.errorMessage == "Lesefehler" }
            vm.dispatch(FlowRunsAction.refresh())
            assertEquals(readError.errorId, vm.awaitState { it.runs == runs }.errorId)
            vm.dispatch(FlowRunsAction.readyAt("run", "wait", 4_000))
            val writeError = vm.awaitState { !it.changing && it.errorMessage == "Schreibfehler" }
            vm.dispatch(FlowRunsAction.acknowledgeError(readError.errorId))
            vm.dispatch(FlowRunsAction.presentAt(60_000))
            assertEquals(writeError.errorId, vm.state().value.errorId)
            vm.dispatch(FlowRunsAction.acknowledgeError(writeError.errorId))
            assertNull(vm.state().value.errorMessage)
        } finally {
            vm.onCleared()
        }
    }

    @Test
    fun clearingOwnerFinishesAcceptedWritesAndSuppressesFurtherPublications() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val written = CopyOnWriteArrayList<String>()
        val vm = FlowRunsViewModel({ runs }, {}, { _, wait, _ ->
            entered.countDown()
            release.awaitChecked()
            written.add(wait)
        }, logger, worker, 0, null)
        try {
            vm.awaitState { !it.loading }
            vm.dispatch(FlowRunsAction.readyAt("run", "wait-a", 1_000))
            entered.awaitChecked()
            vm.dispatch(FlowRunsAction.readyAt("run", "wait-b", 2_000))
            val beforeClose = vm.state().value
            vm.onCleared()
            vm.dispatch(FlowRunsAction.presentAt(60_000))
            release.countDown()
            assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
            assertEquals(listOf("wait-a", "wait-b"), written.toList())
            assertSame(beforeClose, vm.state().value)
        } finally {
            release.countDown()
            vm.onCleared()
        }
    }

    private fun CountDownLatch.awaitChecked() =
        assertTrue("Timed out waiting for worker", await(5, TimeUnit.SECONDS))

    private fun FlowRunsViewModel.awaitState(predicate: (FlowRunsScreenState) -> Boolean) =
        runBlocking { withTimeout(5_000) { state().first(predicate) } }
}

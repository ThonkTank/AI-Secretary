package de.thonktank.autosecretary

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.data.local.DatabaseFactory
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowGraphRun
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real monitor Factory and Room graph, without MainActivity, Today or installed widgets. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FlowRunsCurrentReadRobolectricTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val fixtureWorker = Executors.newSingleThreadExecutor()
    private val ids = AtomicInteger()
    private val now = AtomicLong(System.currentTimeMillis())
    private lateinit var container: AppContainer
    private var monitor: FlowRunsViewModel? = null
    private val clock = object : Clock {
        override fun today(): LocalDate = LocalDate.of(2026, 9, 17)
        override fun time(): LocalTime = LocalTime.NOON
    }

    @Before
    fun setup() {
        container = AppContainer(context, clock, { ZoneOffset.UTC },
            { "monitor-current-${ids.incrementAndGet()}" }, AndroidAppLogger(), DatabaseFactory(),
            { now.get() })
    }

    @After
    fun close() {
        monitor?.onCleared()
        if (::container.isInitialized) {
            container.widgetUpdates.stopObserving()
            container.presentationInvalidations.close()
            container.executors.widgetSerial.shutdown()
            container.executors.timerSerial.shutdown()
            container.database.close()
        }
        fixtureWorker.shutdownNow()
    }

    @Test
    fun openingIsolatedMonitorAfterDeadlineReadsActivatedRun() {
        val waiting = startWaitingRun()
        crossDeadline(waiting)
        val actual = openMonitor().awaitRead()
        assertPreparedRun(waiting, actual)
    }

    @Test
    fun refreshingIsolatedMonitorAfterDeadlineReadsActivatedRun() {
        val waiting = startWaitingRun()
        val vm = openMonitor()
        val initial = vm.awaitRead()
        assertEquals(waiting.id, initial.id)
        assertEquals(FlowGraphRun.State.WAITING_TIME, initial.steps.first().state)

        crossDeadline(waiting)
        vm.dispatch(FlowRunsAction.refresh())
        assertPreparedRun(waiting, vm.awaitRead())
    }

    @Test
    fun foregroundMonitorRefreshesAtItsOwnSubMinuteDeadline() {
        val waiting = startWaitingRun(30_000)
        val deadline = checkNotNull(waiting.readyAtEpochMillis)
        val vm = openMonitor()
        assertEquals(FlowGraphRun.State.WAITING_TIME, vm.awaitRead().steps.first().state)
        val main = shadowOf(Looper.getMainLooper())
        main.idle()
        vm.setFlowForeground(true)
        now.set(deadline - 1)
        main.idleFor(29_999, TimeUnit.MILLISECONDS)
        assertEquals(FlowGraphRun.State.WAITING_TIME, vm.state().value.runs.single().steps.first().state)
        now.set(deadline)
        main.idleFor(1, TimeUnit.MILLISECONDS)
        assertPreparedRun(waiting, vm.awaitRead())
        vm.setFlowForeground(false)
    }

    private fun startWaitingRun(waitMillis: Long = 60_000): FlowRunSummary = inFixture {
        val first = FlowEditorDraft.empty().rename("Monitor")
            .addStep("Start", FlowDelayPolicy.fixed(waitMillis))
            .addStep("Weiter", FlowDelayPolicy.fixed(0))
        val draft = first.withGraph(first.graph.join(
            listOf(first.graph.stepIds[0]), first.graph.stepIds[1]))
        container.flows.saveGraph.execute(draft.edit())
        container.today.materializeDue.execute()
        val candidate = container.today.loadDashboard.execute(clock.today())
            .flowTaskSheets.single().entries.single().targetId
        val runId = container.flows.runtime.start(candidate, null).runId
        val waiting = container.flows.loadFlowRuns.execute().single()
        assertEquals(runId, waiting.id)
        assertEquals(FlowGraphRun.State.WAITING_TIME, waiting.steps.first().state)
        assertNotNull(waiting.readyAtEpochMillis)
        waiting
    }

    private fun crossDeadline(waiting: FlowRunSummary) {
        val deadline = checkNotNull(waiting.readyAtEpochMillis)
        assertTrue(now.get() < deadline)
        now.set(deadline + 1)
        assertTrue(now.get() >= deadline)
        // No worker, scheduler or Today preparation is driven by this fixture.
    }

    private fun openMonitor(): FlowRunsViewModel =
        FlowRunsViewModel.Factory(container).create(FlowRunsViewModel::class.java, CreationExtras.Empty)
            .also {
                monitor = it
                assertEquals(now.get(), it.state().value.nowEpochMillis)
            }

    private fun FlowRunsViewModel.awaitRead(): FlowRunSummary = runBlocking {
        val read = withTimeout(5_000) { state().first { !it.loading } }
        assertNull(read.errorMessage)
        read.runs.single()
    }

    private fun assertPreparedRun(waiting: FlowRunSummary, actual: FlowRunSummary) {
        val persistedAtRead = inFixture { container.flows.loadFlowRuns.execute().single() }
        val reference = inFixture {
            container.flows.activateReadyFlows.execute()
            container.flows.loadFlowRuns.execute().single()
        }
        assertEquals(waiting.id, actual.id)
        assertEquals(waiting.steps.map { it.id }, actual.steps.map { it.id })
        assertEquals(FlowGraphRun.State.AVAILABLE, reference.steps.last().state)
        assertEquals(reference.steps.map { it.state }, actual.steps.map { it.state })
        assertEquals(reference.steps.map { it.state }, persistedAtRead.steps.map { it.state })
        // The next deadline is nullable once the waiting branch has activated.
        val expectedDeadline: Long? = reference.readyAtEpochMillis
        val actualDeadline: Long? = actual.readyAtEpochMillis
        val persistedDeadline: Long? = persistedAtRead.readyAtEpochMillis
        assertEquals(expectedDeadline, actualDeadline)
        assertEquals(expectedDeadline, persistedDeadline)
        assertEquals(reference.uncollectedTau, actual.uncollectedTau)
    }

    private fun <T> inFixture(action: () -> T): T =
        fixtureWorker.submit(Callable { action() }).get(5, TimeUnit.SECONDS)
}

package de.thonktank.autosecretary

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.data.local.DatabaseFactory
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowGraphRun.State
import de.thonktank.autosecretary.domain.usecase.FlowGraphCommands
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.domain.model.FlowTaskSheet
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import de.thonktank.autosecretary.domain.model.TaskId
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import de.thonktank.autosecretary.ui.today.ProductActivitySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 35, maxSdkVersion = 35)
class GraphFlowRunWaitInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val container = AutoSecretaryApplication.from(context).container()

    @Test
    fun cancellingThenConfirmingChangesOnlyTheSelectedWaitAcrossMonitorAndRoomReopening() {
        assertEquals("de.thonktank.autosecretary.test", context.packageName)
        val suffix = UUID.randomUUID().toString().take(8)
        val resourceName = "Ständer $suffix"
        val task = saveParallelFlow("Wäsche $suffix", resourceName)
        val dialogTitle = By.text(context.getString(R.string.flow_adjust_prompt_title))
        val screen = By.res(FlowRunsSemantics.SCREEN)
        try {
            container.today.materializeDue.execute()
            val candidate = entries(task).single { it.kind == FlowTaskSheet.Entry.Kind.CANDIDATE }
            val started = container.flows.runtime.start(candidate.targetId, null)
            assertEquals(FlowGraphCommands.Status.CHANGED, started.status)
            val runId = requireNotNull(started.runId)
            val initial = run(runId)
            for (title in listOf(FIRST_WAIT, SECOND_WAIT)) {
                val result = container.flows.runtime.complete(initial.steps.single { it.title == title }.id, null)
                assertEquals(FlowGraphCommands.Status.CHANGED, result.status)
            }
            val running = run(runId)
            val first = running.steps.single { it.title == FIRST_WAIT }
            val second = running.steps.single { it.title == SECOND_WAIT }
            val ready = running.steps.single { it.title == READY }
            val firstBefore = readWait(container.database, first.id)
            val secondBefore = readWait(container.database, second.id)
            val readyBefore = readWait(container.database, ready.id)
            assertEquals(State.WAITING_TIME, first.state)
            assertEquals(State.WAITING_TIME, second.state)
            assertEquals(State.AVAILABLE, ready.state)
            val capacity = heldResources(running)
            assertEquals(listOf(resourceName to 1), capacity)
            assertEquals(listOf(ready.id), offeredIds(task))

            ProductActivitySession(instrumentation).use { session ->
                session.launch()
                click(By.res(context.resources.getResourceName(R.id.task_list_filter)))
                click(By.text(context.getString(R.string.task_manage)))
                val preview = By.textContains("im Hintergrund")
                click(preview)
                try {
                    visible(By.res(FlowRunsSemantics.card(runId)))
                    visible(By.text("$READY · Bereit"))
                    visible(By.text("Belegt · 1 × $resourceName"))
                    visible(By.res(FlowRunsSemantics.adjustWait(first.waitId)))
                    val adjustSecond = By.res(FlowRunsSemantics.adjustWait(second.waitId))
                    click(adjustSecond)
                    visible(dialogTitle)
                    visible(By.clazz("android.widget.EditText")).text = "80"
                    click(By.res("android", "button2"))
                    assertTrue(device.wait(Until.gone(dialogTitle), TIMEOUT_MS))
                    assertEquals(firstBefore, readWait(container.database, first.id))
                    assertEquals(secondBefore, readWait(container.database, second.id))

                    click(adjustSecond)
                    visible(dialogTitle)
                    visible(By.text(context.getString(R.string.flow_unit_minutes)))
                    visible(By.clazz("android.widget.EditText")).text = "95"
                    val clickedAt = System.currentTimeMillis()
                    click(By.res("android", "button1"))
                    // The open monitor can still be displaying the preceding minute tick.
                    visible(By.text(Pattern.compile("${Pattern.quote(SECOND_WAIT)} · 1\u00a0h\u00a03[56]\u00a0min")))
                    val persisted = readWait(container.database, second.id)
                    val deadline = requireNotNull(persisted.readyAt)
                    assertTrue(deadline in (clickedAt + 95 * MINUTE)..(System.currentTimeMillis() + 95 * MINUTE))
                    assertEquals(secondBefore.copy(readyAt = deadline), persisted)
                    assertEquals(firstBefore, readWait(container.database, first.id))
                    assertEquals(readyBefore, readWait(container.database, ready.id))
                    assertEquals(capacity, heldResources(run(runId)))
                    assertEquals(listOf(ready.id), offeredIds(task))

                    click(By.res(FlowRunsSemantics.BACK))
                    assertTrue("Die Navigationsaktion muss zurück in die Verwaltung führen",
                        device.wait(Until.gone(screen), TIMEOUT_MS))
                    val reopened = DatabaseFactory().create(context)
                    try {
                        assertEquals(persisted, readWait(reopened, second.id))
                        assertEquals(firstBefore, readWait(reopened, first.id))
                        assertEquals(readyBefore, readWait(reopened, ready.id))
                    } finally {
                        reopened.close()
                    }
                    click(preview)
                    visible(By.text("$SECOND_WAIT · 1\u00a0h\u00a035\u00a0min"))
                    visible(By.text("$READY · Bereit"))
                } finally {
                    if (device.hasObject(screen)) device.pressBack()
                }
            }
        } finally {
            container.catalog.delete.execute(task)
            container.database.openHelper.writableDatabase.execSQL(
                "DELETE FROM capacity_resources WHERE name=?", arrayOf(resourceName),
            )
        }
    }

    private fun saveParallelFlow(title: String, resourceName: String): TaskId {
        val draft = FlowEditorDraft.empty().rename(title)
            .addStep("Sortieren", FlowDelayPolicy.fixed(0))
            .addStep(FIRST_WAIT, FlowDelayPolicy.fixed(30 * MINUTE))
            .addStep(SECOND_WAIT, FlowDelayPolicy.fixed(45 * MINUTE))
            .addStep(READY, FlowDelayPolicy.fixed(0))
        val (root, first, second, ready) = draft.graph.stepIds
        val graph = FlowTileGraph(draft.graph.stepIds, listOf(first, second, ready).map { FlowTileGraph.Link(root, it) })
        val capacities = draft.capacities.addResource(resourceName, 1)
        return container.flows.saveGraph.execute(
            draft.withGraph(graph).withCapacities(capacities.addLease(capacities.resources.single().key, root, ready, 1)).edit(),
        )
    }

    private fun run(runId: String): FlowRunSummary = container.flows.loadFlowRuns.execute().single { it.id == runId }

    private fun entries(task: TaskId): List<FlowTaskSheet.Entry> =
        container.today.loadDashboard.execute(container.clock.today()).flowTaskSheets
            .filter { it.task.id == task }.flatMap { it.entries }

    private fun offeredIds(task: TaskId): List<String> =
        entries(task).filter { it.kind == FlowTaskSheet.Entry.Kind.RUN_STEP }.map { it.targetId }

    private fun heldResources(run: FlowRunSummary): List<Pair<String, Int>> =
        run.resources.filter { it.state.consumesCapacity() }.map { it.name to it.units }

    private fun readWait(database: AppDatabase, id: String): StoredStep {
        val step = requireNotNull(database.steps().graphStep(id))
        return StoredStep(step.id, step.runId, step.state, step.readyAtEpochMillis, step.actionAtEpochMillis,
            step.chosenDelayMillis, step.earnedTau)
    }

    private data class StoredStep(
        val id: String, val runId: String, val state: String, val readyAt: Long?, val actionAt: Long?,
        val chosenDelay: Long?, val earnedTau: Long,
    )

    private fun visible(selector: BySelector) = requireNotNull(device.wait(Until.findObject(selector), TIMEOUT_MS)) {
        "Ablaufmonitor: fehlendes Element $selector"
    }

    private fun click(selector: BySelector) = visible(selector).click()

    private companion object {
        const val FIRST_WAIT = "Buntwäsche aufhängen"
        const val SECOND_WAIT = "Feinwäsche auslüften"
        const val READY = "Trockene Wäsche wegräumen"
        const val MINUTE = 60_000L
        const val TIMEOUT_MS = 10_000L
    }
}

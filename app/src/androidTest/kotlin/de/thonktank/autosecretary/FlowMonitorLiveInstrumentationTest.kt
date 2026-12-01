package de.thonktank.autosecretary

import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.data.preferences.UiThemeMode
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime
import java.util.UUID

@SdkSuppress(minSdkVersion = 35, maxSdkVersion = 35)
class FlowMonitorLiveInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = AutoSecretaryApplication.from(instrumentation.targetContext).container()

    @Test fun changingAWaitExternallyUpdatesTheAlreadyVisibleRun() {
        assertEquals("de.thonktank.autosecretary.test", instrumentation.targetContext.packageName)
        val suffix = UUID.randomUUID().toString().take(8)
        val seed = "Einweichen $suffix"
        val next = "Spülen $suffix"
        var draft = FlowEditorDraft.empty().rename("Live-Test $suffix")
            .addStep(seed, FlowDelayPolicy.fixed(3_600_000))
            .addStep(next, FlowDelayPolicy.fixed(0))
        draft = draft.withGraph(draft.graph.join(listOf(draft.graph.stepIds.first()), draft.graph.stepIds.last()))
        val task = app.flows.saveGraph.execute(draft.edit())
        try {
            app.today.materializeDue.execute()
            val candidate = app.today.loadDashboard.execute(app.clock.today()).flowTaskSheets
                .flatMap { it.entries }.single { it.candidateTemplate?.taskId == task }
            val runId = app.flows.runtime.start(candidate.targetId, null).runId
            val run = app.flows.loadFlowRuns.execute().single { it.id == runId }
            val wait = run.steps.single { it.canAdjustWait }
            ActivityScenario.launch(FlowRunsActivity::class.java).use {
                assertTrue(device.wait(Until.hasObject(By.res(FlowRunsSemantics.adjustWait(wait.waitId))), 8_000))
                assertTrue(app.flows.runtime.adjustWait(runId, wait.waitId, System.currentTimeMillis()))
                assertTrue("The running monitor did not show the newly available step",
                    device.wait(Until.hasObject(By.text("$next · Bereit")), 8_000))
            }
        } finally {
            app.catalog.delete.execute(task)
        }
    }

    @Test fun flowScreensRenderTheSelectedPaletteOnEntryAndWhileVisible() {
        assertEquals("de.thonktank.autosecretary.test", instrumentation.targetContext.packageName)
        val previous = app.uiPreferences.themeMode()
        try {
            for (host in listOf<Class<out ComponentActivity>>(FlowRunsActivity::class.java, FlowSetupActivity::class.java)) {
                app.uiPreferences.setThemeMode(UiThemeMode.DARK)
                ActivityScenario.launch(host).use { scenario ->
                    awaitBackground(scenario, DayPalette.at(LocalTime.NOON, DayPalette.Mode.DARK).background)
                    app.uiPreferences.setThemeMode(UiThemeMode.LIGHT)
                    awaitBackground(scenario, DayPalette.at(LocalTime.MIDNIGHT, DayPalette.Mode.LIGHT).background)
                }
            }
        } finally {
            app.uiPreferences.setThemeMode(previous)
        }
    }

    private fun awaitBackground(scenario: ActivityScenario<out ComponentActivity>, expected: Int) {
        val deadline = SystemClock.elapsedRealtime() + 8_000
        do {
            val bounds = Rect()
            scenario.onActivity { it.findViewById<View>(android.R.id.content).getGlobalVisibleRect(bounds) }
            val shot = instrumentation.uiAutomation.takeScreenshot()
            if (shot != null) {
                val image = if (shot.config == Bitmap.Config.HARDWARE) shot.copy(Bitmap.Config.ARGB_8888, false) else shot
                try {
                    // Both screens leave a gutter between their outer edge and their cards.
                    val x = bounds.left + 2
                    val y = bounds.centerY()
                    if (!bounds.isEmpty && x in 0 until image.width && y in 0 until image.height &&
                        image.getPixel(x, y) == expected) return
                } finally {
                    if (image !== shot) image.recycle()
                    shot.recycle()
                }
            }
            SystemClock.sleep(80)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("The flow screen never painted background ${Integer.toHexString(expected)}")
    }
}

package de.thonktank.autosecretary

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsComposeFixture
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Exercise the real Android accessibility/input surface, without the Compose Espresso idle bridge. */
class FlowRunsComposeInstrumentationTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(FlowRunsComposeHarnessActivity::class.java)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun backCrossesTheHostBoundaryExactlyOnce() {
        clickAction(FlowRunsSemantics.BACK, "back")
    }

    @Test
    fun eachParallelWaitReportsItsOwnIdentityAndDeadlineExactlyOnce() {
        with(FlowRunsComposeFixture) {
            findVisible(By.text("Trockene Wäsche wegräumen · Bereit"))
            findVisible(By.text("Belegt · 2 × Wäscheständer"))
            assertFalse(device.hasObject(By.textContains("Schrank schließen")))
            assertWaitLabel(FIRST_WAIT, "Wartezeit für Buntwäsche aufhängen ändern")
            assertWaitLabel(SECOND_WAIT, "Wartezeit für Feinwäsche auslüften ändern")
            clickAction(FlowRunsSemantics.adjustWait(FIRST_WAIT),
                "adjust:$PARALLEL_RUN:$FIRST_WAIT:$FIRST_READY_AT")
            clickAction(FlowRunsSemantics.adjustWait(SECOND_WAIT),
                "adjust:$PARALLEL_RUN:$SECOND_WAIT:$SECOND_READY_AT")
        }
    }

    @Test
    fun loadingEmptyErrorAndChangingStatesStayExplicit() {
        render(FlowRunsComposeFixture.loading())
        findVisible(By.res(FlowRunsSemantics.LOADING))
        assertFalse(device.hasObject(By.res(FlowRunsSemantics.EMPTY)))

        render(FlowRunsComposeFixture.empty())
        findVisible(By.res(FlowRunsSemantics.EMPTY))
        assertFalse(device.hasObject(By.res(FlowRunsSemantics.LOADING)))

        render(FlowRunsComposeFixture.error())
        findVisible(By.res(FlowRunsSemantics.ERROR))
        clickAction(FlowRunsSemantics.ERROR_DISMISS, "dismiss-error:1")

        render(FlowRunsComposeFixture.changing())
        findVisible(By.res(FlowRunsSemantics.CHANGING))
        for (waitId in listOf(FlowRunsComposeFixture.FIRST_WAIT, FlowRunsComposeFixture.SECOND_WAIT)) {
            val action = findVisible(By.res(FlowRunsSemantics.adjustWait(waitId)))
            assertFalse("Busy wait action must be disabled: $waitId", action.isEnabled)
        }
    }

    private fun render(state: FlowRunsScreenState) {
        activityRule.scenario.onActivity { it.render(state) }
        instrumentation.waitForIdleSync()
    }

    private fun assertWaitLabel(waitId: String, label: String) {
        val tag = FlowRunsSemantics.adjustWait(waitId)
        val bounds = findVisible(By.res(tag)).visibleBounds
        val labelled = findVisible(By.desc(label)).visibleBounds
        assertTrue("Wait label must belong to $tag",
            android.graphics.Rect.intersects(bounds, labelled))
    }

    private fun clickAction(tag: String, expectedAction: String) {
        findVisible(By.res(tag)).click()
        instrumentation.waitForIdleSync()
        activityRule.scenario.onActivity {
            assertEquals(expectedAction, it.lastAction)
            assertEquals(1, it.actionCount(expectedAction))
        }
    }

    private fun findVisible(selector: BySelector): UiObject2 {
        device.wait(Until.findObject(selector), 1_000)?.let { return it }
        // The real LazyColumn may not have composed an off-screen run. Scroll its
        // accessibility node rather than reaching into the Compose test tree.
        for (direction in listOf(Direction.DOWN, Direction.UP)) {
            for (attempt in 0 until 16) {
                val list = requireNotNull(device.wait(
                    Until.findObject(By.res(FlowRunsSemantics.SCREEN)), 5_000))
                val more = list.scroll(direction, 0.8f)
                device.wait(Until.findObject(selector), 500)?.let { return it }
                if (!more) break
            }
        }
        throw AssertionError("Flow monitor element not reachable: $selector")
    }
}

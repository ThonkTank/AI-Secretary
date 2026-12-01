package de.thonktank.autosecretary

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsComposeFixture
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@SdkSuppress(minSdkVersion = 37)
class FlowRunsComposeApi37InstrumentationTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(FlowRunsComposeHarnessActivity::class.java)

    @Test
    fun accessibleWaitActionReportsItsGraphIdentityExactlyOnce() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        with(FlowRunsComposeFixture) {
            val selector = By.res(FlowRunsSemantics.adjustWait(FIRST_WAIT))
                .desc("Wartezeit für Buntwäsche aufhängen ändern")
            requireNotNull(device.wait(Until.findObject(selector), 5_000)).click()
            instrumentation.waitForIdleSync()
            activityRule.scenario.onActivity {
                val expected = "adjust:$PARALLEL_RUN:$FIRST_WAIT:$FIRST_READY_AT"
                assertEquals(expected, it.lastAction)
                assertEquals(1, it.actionCount(expected))
            }
        }
    }
}

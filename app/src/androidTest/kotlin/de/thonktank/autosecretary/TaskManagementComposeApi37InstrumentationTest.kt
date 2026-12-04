package de.thonktank.autosecretary

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeFixture
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** API 37 canary that stays outside Compose's currently incompatible input test driver. */
@SdkSuppress(minSdkVersion = 37)
class TaskManagementComposeApi37InstrumentationTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(TaskManagementComposeHarnessActivity::class.java)

    private val device by lazy {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    }

    @Test
    fun visibleComposeControlsPublishAndRestoreTheManagementState() {
        assertTrue(device.wait(Until.hasObject(By.text("Morgenroutine")), UI_TIMEOUT_MS))
        val order = device.wait(Until.findObject(By.text("Reihenfolge")), UI_TIMEOUT_MS)
        assertNotNull(order)
        order.click()
        assertTrue(device.wait(Until.hasObject(By.text("Fertig")), UI_TIMEOUT_MS))
        assertActivity { it.state.mode == TaskManagementUiState.Mode.SORT }

        activityRule.scenario.recreate()

        assertTrue(device.wait(Until.hasObject(By.text("Fertig")), UI_TIMEOUT_MS))
        assertActivity { it.state.mode == TaskManagementUiState.Mode.SORT }
    }

    @Test
    fun accessibilityExpansionAndStableDropBoundaryRemainOperable() {
        assertTrue(device.wait(Until.hasObject(By.desc("Schritte anzeigen")), UI_TIMEOUT_MS))
        device.findObject(By.desc("Schritte anzeigen")).click()
        assertActivity { it.state.expandedCardKeys.isNotEmpty() }

        activityRule.scenario.onActivity { activity ->
            activity.render(
                TaskManagementComposeFixture.state()
                    .toggleExpanded(TaskListCatalog.cardKey("morning", TaskSlot.MORNING))
                    .toggleExpanded(TaskListCatalog.cardKey("bed", TaskSlot.MORNING)),
            )
            assertTrue(activity.taskManagement.dispatchDropForTest(
                "step:morning|MORNING:morning-step-0",
                "STEP_TARGET:bed|MORNING:end",
            ))
            assertEquals("step:morning-step-0:bed:null", activity.lastMove)
        }
    }

    private fun assertActivity(
        predicate: (TaskManagementComposeHarnessActivity) -> Boolean,
    ) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        activityRule.scenario.onActivity {
            assertTrue("All-tasks state did not reach the expected value", predicate(it))
        }
    }

    private companion object { const val UI_TIMEOUT_MS = 5_000L }
}

package de.thonktank.autosecretary

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.presentation.today.StepEditDraft
import de.thonktank.autosecretary.presentation.today.TodayAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Native accessibility/input canary covers API 37 without Compose's incompatible input driver. */
@SdkSuppress(minSdkVersion = 37)
class TaskCardPrototypeApi37InstrumentationTest {
    @get:Rule val activityRule = ActivityScenarioRule(TaskCardComparisonActivity::class.java)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)

    @Test fun cardAndStepMenuReachTheSharedEditorThroughAccessibility() {
        lateinit var activity: TaskCardComparisonActivity
        activityRule.scenario.onActivity { activity = it; it.switchRenderer("compose") }
        PresentationAwaiter.await(instrumentation, "Compose card ready", {
            !activity.currentState().loading && activity.currentState().today().focus != null
        }, activity.scroll)
        assertTrue(device.wait(Until.hasObject(By.res("prototype:task-header")), 5_000))
        val before = TaskCardComparisonActivity.fingerprint(activity.currentState())
        device.findObject(By.res("prototype:task-header")).click()
        PresentationAwaiter.await(instrumentation, "Card closed", { activity.currentState().today().focus == null }, activity.scroll)
        device.findObject(By.res("prototype:task-header")).click()
        PresentationAwaiter.await(instrumentation, "Card reopened", { activity.currentState().today().focus != null }, activity.scroll)
        val step = activity.currentState().today().focus!!.steps.first()
        assertTrue(device.wait(Until.hasObject(By.res("prototype:step:${step.id}:menu")), 5_000))
        device.findObject(By.res("prototype:step:${step.id}:menu")).click()
        val edit = activity.getString(R.string.action_edit_step)
        assertTrue(device.wait(Until.hasObject(By.text(edit)), 5_000))
        device.findObject(By.text(edit)).click()
        PresentationAwaiter.await(instrumentation, "Shared step editor", {
            activity.currentState().stepDialog is StepEditDraft
        }, activity.scroll)
        val draft = activity.currentState().stepDialog as StepEditDraft
        assertTrue(device.wait(Until.hasObject(By.res("step:${draft.step.id}:title")), 5_000))
        device.findObject(By.res("step:${draft.step.id}:title")).text = "Noch ungespeichert"
        assertTrue(device.wait(Until.hasObject(By.res("step-editor:cancel")), 5_000))
        device.findObject(By.res("step-editor:cancel")).click()
        PresentationAwaiter.await(instrumentation, "Draft dismissed", { activity.currentState().stepDialog == null }, activity.scroll)
        assertEquals(before, TaskCardComparisonActivity.fingerprint(activity.currentState()))
        assertEquals(1, activity.session.records.count { it.kind == TodayAction.Kind.EDIT_STEP })
    }
}

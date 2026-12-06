package de.thonktank.autosecretary

import android.Manifest
import android.animation.ValueAnimator
import android.os.Build
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel
import de.thonktank.autosecretary.presentation.today.StepCreateDraft
import de.thonktank.autosecretary.presentation.today.StepEditDraft
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayFeatureState
import de.thonktank.autosecretary.presentation.today.TodayRequest
import de.thonktank.autosecretary.timer.TimerSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Real Room/use-case/Today owner; only the presentation is experimental. */
@SdkSuppress(maxSdkVersion = 36)
class TaskCardPrototypeInstrumentationTest {
    @get:Rule val compose = createAndroidComposeRule<TaskCardComparisonActivity>()

    @Before fun openComposeCard() {
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.executeShellCommand(
                "pm grant ${instrumentation.targetContext.packageName} ${Manifest.permission.POST_NOTIFICATIONS}",
            ).close()
        }
        compose.waitUntil(10_000) { !state().loading && state().today().focus != null }
        compose.runOnUiThread { compose.activity.switchRenderer("compose") }
        compose.onNodeWithTag("prototype:task-header").assertExists()
    }

    @Test fun headerClickKeepsTheSameExecutionWhenClosingAndOpening() {
        val before = TaskCardComparisonActivity.fingerprint(state())
        val mark = records().size
        compose.onNodeWithTag("prototype:task-header").performTouchInput { click() }
        compose.waitUntil { state().today().focus == null }
        compose.onNodeWithTag("prototype:steps").assertDoesNotExist()
        compose.onNodeWithTag("prototype:task-header").performTouchInput { click() }
        compose.waitUntil { state().today().focus != null }
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertEquals(listOf(TodayAction.Kind.SELECT_TASK, TodayAction.Kind.SELECT_TASK),
            records().drop(mark).map { it.kind })
    }

    @Test fun accessibilityReorderCommitsExactlyOneMoveThroughToday() {
        val before = order()
        val moving = before[1]
        val row = compose.onNodeWithTag("prototype:step:$moving").fetchSemanticsNode()
        val label = compose.activity.getString(R.string.a11y_today_step_back)
        val move = row.config[SemanticsActions.CustomActions].single { it.label == label }
        val mark = records().size

        compose.runOnUiThread { assertTrue(move.action()) }

        val expected = before.filterNot { it == moving } + moving
        compose.waitUntil(10_000) {
            state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE && order() == expected
        }
        val changes = records().drop(mark).filter { it.kind in reorderKinds }
        assertEquals(listOf(TodayAction.Kind.BEGIN_REORDER, TodayAction.Kind.PREVIEW_REORDER,
            TodayAction.Kind.DROP_REORDER), changes.map { it.kind })
        assertEquals(before, changes[0].order)
        assertEquals(expected, changes[1].order)
        assertEquals(moving, changes[2].id)
        assertEquals(null, changes[2].relatedId)
        val finalActions = compose.onNodeWithTag("prototype:step:$moving").fetchSemanticsNode()
            .config[SemanticsActions.CustomActions]
        assertFalse(finalActions.any { it.label == label })
    }

    @Test fun longPressDragCancellationRestoresOrderAndDropPersistsOnlyItsPreview() {
        val before = order()
        val moving = before[1]
        val target = before[2]
        var mark = records().size

        dragToNextRow(moving, target, cancelDrag = true)

        compose.waitUntil { state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE }
        assertEquals(before, order())
        var changes = records().drop(mark).filter { it.kind in reorderKinds }
        assertEquals(1, changes.count { it.kind == TodayAction.Kind.BEGIN_REORDER })
        assertTrue(changes.any { it.kind == TodayAction.Kind.PREVIEW_REORDER })
        assertEquals(1, changes.count { it.kind == TodayAction.Kind.CANCEL_REORDER })
        assertEquals(0, changes.count { it.kind == TodayAction.Kind.DROP_REORDER })

        mark = records().size
        dragToNextRow(moving, target, cancelDrag = false)
        compose.waitUntil(10_000) { state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE }
        changes = records().drop(mark).filter { it.kind in reorderKinds }
        val finalPreview = changes.last { it.kind == TodayAction.Kind.PREVIEW_REORDER }.order
        assertEquals(1, changes.count { it.kind == TodayAction.Kind.DROP_REORDER })
        assertEquals(0, changes.count { it.kind == TodayAction.Kind.CANCEL_REORDER })
        assertEquals(finalPreview, order())
        assertTrue("Dragging $moving downward must move it after $target; previews=" +
            changes.filter { it.kind == TodayAction.Kind.PREVIEW_REORDER }.map { it.order },
            order().indexOf(moving) > before.indexOf(moving))
    }

    @Test fun stepMenuUsesSharedEditorAndRemovalRequiresItsExplicitConfirmation() {
        val step = step("Liegestütze")
        val beforeCount = steps().size
        compose.onNodeWithTag("prototype:step:${step.id}:menu").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.action_edit_step)).performClick()
        compose.waitUntil(5_000) { state().stepDialog is StepEditDraft }
        val draft = state().stepDialog as StepEditDraft
        compose.onNodeWithTag("step:${draft.step.id}:title").performTextReplacement("Liegestütze angepasst")
        compose.onNodeWithTag("step-editor:save").performClick()
        compose.waitUntil(10_000) {
            state().stepDialog == null && steps().any { it.id == step.id && it.title == "Liegestütze angepasst" }
        }
        assertEquals(beforeCount, steps().size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.EDIT_STEP && it.id == step.noteTargetId })

        compose.onNodeWithTag("prototype:step:${step.id}:menu").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.action_remove_step)).performClick()
        compose.onNodeWithTag("prototype:remove-confirmation").assertExists()
        compose.onNodeWithText(compose.activity.getString(R.string.today_cancel)).performClick()
        assertTrue(steps().any { it.id == step.id })
        assertEquals(0, records().count { it.kind == TodayAction.Kind.REMOVE_TODAY_STEP })

        compose.onNodeWithTag("prototype:step:${step.id}:menu").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.action_remove_step)).performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.today_remove_step_confirm)).performClick()
        compose.waitUntil(10_000) { steps().none { it.id == step.id } }
        assertEquals(beforeCount - 1, steps().size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.REMOVE_TODAY_STEP && it.id == step.id })
    }

    @Test fun addStepOnlyCommitsAfterTheSharedDraftIsValidAndSaved() {
        val beforeCount = steps().size
        compose.runOnUiThread { compose.activity.scroll.fullScroll(View.FOCUS_DOWN) }
        compose.onNodeWithTag("prototype:task:add-step").performTouchInput { click() }
        compose.waitUntil { state().stepDialog is StepCreateDraft }
        compose.onNodeWithTag("step-editor:save").performClick()
        compose.waitUntil { (state().stepDialog as? StepCreateDraft)?.validated == true }
        assertEquals(beforeCount, steps().size)
        val draft = state().stepDialog as StepCreateDraft
        compose.onNodeWithTag("step:${draft.step.id}:title").performTextReplacement("Mobilität")
        compose.onNodeWithTag("step-editor:save").performClick()
        compose.waitUntil(10_000) { state().stepDialog == null && steps().size == beforeCount + 1 }
        assertEquals(1, steps().count { it.title == "Mobilität" })
        assertEquals(1, records().count { it.kind == TodayAction.Kind.CREATE_STEP })
    }

    @Test fun repetitionTapAndSwipeKeepCorrectionAndNextSetSeparate() {
        val rowing = step("Rudern")
        if (state().timers.forStep(rowing.id) != null) {
            compose.onNodeWithTag("prototype:step:${rowing.id}:reward").assertIsNotEnabled()
            compose.onNodeWithTag("prototype:step:${rowing.id}:timer-reset").performClick()
            compose.waitUntil { state().timers.forStep(rowing.id) == null }
        }
        val before = state().repetitionInput.valueFor(step("Rudern"))
        val mark = records().size
        compose.onNodeWithTag("prototype:step:${rowing.id}:plus").performTouchInput { click() }
        compose.waitUntil { state().repetitionInput.valueFor(step("Rudern")) == before + 1 }
        assertEquals(1, records().drop(mark).count { it.kind == TodayAction.Kind.ADJUST_REPETITION })

        compose.onNodeWithTag("prototype:step:${rowing.id}:menu").performClick()
        compose.onNodeWithText(compose.activity.getString(R.string.content_edit_set, 1)).performClick()
        compose.waitUntil { state().repetitionInput.editingIndexFor(step("Rudern")) == 0 }
        val setCount = step("Rudern").repetitionProgress!!.repetitions.size
        val value = state().repetitionInput.valueFor(step("Rudern"))
        compose.onNodeWithTag("prototype:step:${rowing.id}:plus").performClick()
        compose.waitUntil { state().repetitionInput.valueFor(step("Rudern")) == value + 1 }
        compose.onNodeWithTag("prototype:step:${rowing.id}:reward").performClick()
        compose.waitUntil(10_000) { step("Rudern").repetitionProgress!!.repetitions.first() == value + 1 }
        assertEquals(setCount, step("Rudern").repetitionProgress!!.repetitions.size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.SUBMIT_REPETITION })

        // A right swipe records the next set even when an existing set was selected before it.
        val header = compose.onNodeWithTag("prototype:step:${rowing.id}:title")
        header.performTouchInput {
            down(Offset(1f, height / 2f))
            moveTo(Offset(width + 150f, height / 2f), 150)
            up()
        }
        compose.waitUntil(10_000) { step("Rudern").repetitionProgress!!.repetitions.size == setCount + 1 }
        assertEquals(1, records().count { it.kind == TodayAction.Kind.SUBMIT_NEXT_REPETITION })
        dismissTimerNotice()
        compose.onNodeWithTag("prototype:step:${rowing.id}:reward").assertIsNotEnabled()
    }

    @Test fun durationTimerControlsAddressOneSessionAndDoNotCompleteTheStep() {
        val duration = step("Planke")
        val before = TaskCardComparisonActivity.fingerprint(state())
        compose.onNodeWithTag("prototype:step:${duration.id}:timer-start").performClick()
        compose.waitUntil(5_000) { state().timers.forStep(duration.id)?.state == TimerSession.State.RUNNING }
        dismissTimerNotice()
        val timerId = state().timers.forStep(duration.id)!!.id
        compose.onNodeWithTag("prototype:step:${duration.id}:timer-toggle").performClick()
        compose.waitUntil { state().timers.forStep(duration.id)?.state == TimerSession.State.PAUSED }
        compose.onNodeWithTag("prototype:step:${duration.id}:timer-toggle").performClick()
        compose.waitUntil { state().timers.forStep(duration.id)?.state == TimerSession.State.RUNNING }
        compose.onNodeWithTag("prototype:step:${duration.id}:timer-reset").performClick()
        compose.waitUntil { state().timers.forStep(duration.id) == null }
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertEquals(listOf(TodayAction.Kind.PAUSE_TIMER, TodayAction.Kind.RESUME_TIMER, TodayAction.Kind.RESET_TIMER),
            records().filter { it.id == timerId }.map { it.kind })
        assertEquals(1, records().count { it.kind == TodayAction.Kind.START_DURATION_TIMER && it.id == duration.id })
    }

    @Test fun swipeRemovalOnlyAnimatesAfterTheRealStepCommit() {
        val target = step("Dehnen")
        val title = compose.onNodeWithTag("prototype:step:${target.id}:title")
        val top = title.fetchSemanticsNode().boundsInRoot.top
        compose.runOnUiThread {
            compose.activity.scroll.scrollTo(0,
                (top - 120 * compose.activity.resources.displayMetrics.density).toInt().coerceAtLeast(0))
        }
        PresentationTrace.clear()
        val before = TaskCardComparisonActivity.fingerprint(state())
        title.performTouchInput {
            down(Offset(1f, height / 2f))
            moveTo(Offset(width + 150f, height / 2f), 150)
            cancel()
        }
        compose.waitForIdle()
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertFalse(PresentationTrace.describe().contains("prototype-removal/exit-start"))

        title.performTouchInput {
            down(Offset(1f, height / 2f))
            moveTo(Offset(width + 150f, height / 2f), 150)
            up()
        }
        compose.waitUntil(10_000) { steps().single { it.id == target.id }.done }
        compose.onNodeWithTag("prototype:step:${target.id}").assertDoesNotExist()
        assertEquals(1, records().count { it.kind == TodayAction.Kind.ADVANCE_STEP && it.id == target.id })
        if (ValueAnimator.areAnimatorsEnabled()) {
            compose.waitUntil(5_000) { PresentationTrace.describe().contains("prototype-removal/exit-end") }
            val trace = PresentationTrace.describe()
            assertTrue(trace, trace.contains("prototype-removal/exit-start"))
            assertTrue(trace, trace.contains("prototype-removal/shift"))
        } else {
            assertFalse(PresentationTrace.describe().contains("prototype-removal/exit-start"))
        }
    }

    private fun dragToNextRow(moving: String, target: String, cancelDrag: Boolean) {
        val handle = compose.onNodeWithTag("prototype:step:$moving:title")
        handle.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout().toLong() + 150L)
        compose.waitUntil { state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.DRAGGING }
        val origin = handle.fetchSemanticsNode().boundsInRoot
        val destination = compose.onNodeWithTag("prototype:step:$target").fetchSemanticsNode().boundsInRoot
        handle.performTouchInput {
            moveTo(Offset(origin.width / 2f, destination.bottom - origin.top - 2f), 200)
        }
        compose.waitUntil { state().feature.reorder.previewOrder != state().feature.reorder.canonicalOrder }
        handle.performTouchInput { if (cancelDrag) cancel() else up() }
    }

    private fun state() = compose.activity.currentState()

    private fun dismissTimerNotice() {
        compose.waitUntil(5_000) { state().requests.any { it.kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS } }
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(device.wait(Until.hasObject(By.text(compose.activity.getString(R.string.timer_permission_title))), 5_000))
        device.findObject(By.res("android:id/button2")).click()
        compose.waitUntil { state().requests.none { it.kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS } }
    }

    private fun records() = compose.activity.session.records
    private fun steps(): List<FocusStepUiModel> = state().today().openTasks.single().detail.steps
    private fun step(title: String) = steps().single { it.title == title }
    private fun order(): List<String> = state().feature.reorder.canonicalOrder
    private val reorderKinds = setOf(TodayAction.Kind.BEGIN_REORDER, TodayAction.Kind.PREVIEW_REORDER,
        TodayAction.Kind.CANCEL_REORDER, TodayAction.Kind.DROP_REORDER)
}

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

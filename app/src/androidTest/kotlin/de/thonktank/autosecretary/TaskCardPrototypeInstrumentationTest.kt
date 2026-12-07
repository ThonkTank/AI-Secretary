package de.thonktank.autosecretary

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.ValueAnimator
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.ext.junit.rules.ActivityScenarioRule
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
class TaskCardPrototypeInstrumentationTest {
    @get:Rule val activityRule = ActivityScenarioRule(TaskCardComparisonActivity::class.java)
    private val ui by lazy { NativeScreen(activityRule.scenario) }
    private val scrollView = By.clazz("android.widget.ScrollView")

    @Before fun openComposeCard() {
        if (Build.VERSION.SDK_INT >= 33) {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.uiAutomation.executeShellCommand(
                "pm grant ${instrumentation.targetContext.packageName} ${Manifest.permission.POST_NOTIFICATIONS}",
            ).close()
        }
        await(10_000) { !state().loading && state().today().focus != null }
        ui.onActivity { it.switchRenderer("compose") }
        findTag("prototype:task-header")
    }

    @Test fun headerClickKeepsTheSameExecutionWhenClosingAndOpening() {
        val before = TaskCardComparisonActivity.fingerprint(state())
        val mark = records().size
        clickTag("prototype:task-header")
        await { state().today().focus == null }
        ui.gone(By.res("prototype:steps"))
        clickTag("prototype:task-header")
        await { state().today().focus != null }
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertEquals(listOf(TodayAction.Kind.SELECT_TASK, TodayAction.Kind.SELECT_TASK),
            records().drop(mark).map { it.kind })

        // Preserve the API37 canary's distinct canceled-edit contract.
        val first = state().today().focus!!.steps.first()
        val editMark = records().size
        clickTag("prototype:step:${first.id}:menu")
        clickText(R.string.action_edit_step)
        await { state().stepDialog is StepEditDraft }
        val draft = state().stepDialog as StepEditDraft
        ui.replaceText(By.res("step:${draft.step.id}:title"), "Noch ungespeichert")
        clickTag("step-editor:cancel")
        await { state().stepDialog == null }
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertEquals(1, records().drop(editMark).count { it.kind == TodayAction.Kind.EDIT_STEP })
    }

    @Test fun accessibilityReorderCommitsExactlyOneMoveThroughToday() {
        val before = order()
        val moving = before[1]
        val tag = "prototype:step:$moving"
        findTag(tag)
        val label = text(R.string.a11y_today_step_back)
        assertTrue(ui.actionLabels(tag).contains(label))
        val mark = records().size

        ui.customAction(tag, label)

        val expected = before.filterNot { it == moving } + moving
        await(10_000) {
            state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE && order() == expected
        }
        val changes = records().drop(mark).filter { it.kind in reorderKinds }
        assertEquals(listOf(TodayAction.Kind.BEGIN_REORDER, TodayAction.Kind.PREVIEW_REORDER,
            TodayAction.Kind.DROP_REORDER), changes.map { it.kind })
        assertEquals(before, changes[0].order)
        assertEquals(expected, changes[1].order)
        assertEquals(moving, changes[2].id)
        assertEquals(null, changes[2].relatedId)
        findTag(tag)
        assertFalse(ui.actionLabels(tag).contains(label))
    }

    @Test fun longPressDragCancellationRestoresOrderAndDropPersistsOnlyItsPreview() {
        val before = order()
        val moving = before[1]
        val target = before[2]
        var mark = records().size

        dragToNextRow(moving, target, cancelDrag = true)

        await { state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE }
        assertEquals(before, order())
        var changes = records().drop(mark).filter { it.kind in reorderKinds }
        assertEquals(1, changes.count { it.kind == TodayAction.Kind.BEGIN_REORDER })
        assertTrue(changes.any { it.kind == TodayAction.Kind.PREVIEW_REORDER })
        assertEquals(1, changes.count { it.kind == TodayAction.Kind.CANCEL_REORDER })
        assertEquals(0, changes.count { it.kind == TodayAction.Kind.DROP_REORDER })

        mark = records().size
        dragToNextRow(moving, target, cancelDrag = false)
        await(10_000) { state().feature.reorder.phase == TodayFeatureState.Reorder.Phase.IDLE }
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
        clickTag("prototype:step:${step.id}:menu")
        clickText(R.string.action_edit_step)
        await(5_000) { state().stepDialog is StepEditDraft }
        val draft = state().stepDialog as StepEditDraft
        ui.replaceText(By.res("step:${draft.step.id}:title"), "Liegestütze angepasst", scrollView)
        clickTag("step-editor:save")
        await(10_000) {
            state().stepDialog == null && steps().any { it.id == step.id && it.title == "Liegestütze angepasst" }
        }
        assertEquals(beforeCount, steps().size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.EDIT_STEP && it.id == step.noteTargetId })

        clickTag("prototype:step:${step.id}:menu")
        clickText(R.string.action_remove_step)
        findTag("prototype:remove-confirmation")
        clickText(R.string.today_cancel)
        assertTrue(steps().any { it.id == step.id })
        assertEquals(0, records().count { it.kind == TodayAction.Kind.REMOVE_TODAY_STEP })

        clickTag("prototype:step:${step.id}:menu")
        clickText(R.string.action_remove_step)
        clickText(R.string.today_remove_step_confirm)
        await(10_000) { steps().none { it.id == step.id } }
        assertEquals(beforeCount - 1, steps().size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.REMOVE_TODAY_STEP && it.id == step.id })
    }

    @Test fun addStepOnlyCommitsAfterTheSharedDraftIsValidAndSaved() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val keyboardSetting = device.executeShellCommand("settings get secure show_ime_with_hard_keyboard").trim()
        val keyboardPackage = device.executeShellCommand("settings get secure default_input_method")
            .trim().substringBefore('/')
        val accessibilityFlags = instrumentation.uiAutomation.serviceInfo.flags
        try {
            device.executeShellCommand("settings put secure show_ime_with_hard_keyboard 1")
            val info = instrumentation.uiAutomation.serviceInfo
            info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            instrumentation.uiAutomation.serviceInfo = info

            val beforeCount = steps().size
            ui.onActivity { it.scroll.fullScroll(View.FOCUS_DOWN) }
            clickTag("prototype:task:add-step")
            await { state().stepDialog is StepCreateDraft }
            // Finish mounting the Compose dialog before handing readiness checks to UIAutomator.
            ui.instrumentation.waitForIdleSync()
            val titleTag = "step:${(state().stepDialog as StepCreateDraft).step.id}:title"
            assertTrue("The shared dialog must be visible before interacting",
                device.wait(Until.hasObject(By.res("step-editor:dialog")), 5_000))
            assertTrue("The title input must have focus before interacting",
                device.wait(Until.hasObject(By.res(titleTag).focused(true)), 5_000))
            assertTrue("The editor keyboard must be visible before interacting",
                device.wait(Until.hasObject(By.pkg(keyboardPackage)), 5_000))
            assertTrue("An input-method window must be present",
                instrumentation.uiAutomation.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD })
            // performClick is a real Android touch. Wait for the native dialog/IME transition,
            // whose changing button coordinates are not governed by the Compose test clock.
            device.waitForIdle()
            clickTag("step-editor:save")
            await { (state().stepDialog as? StepCreateDraft)?.validated == true }
            assertEquals(beforeCount, steps().size)
            val draft = state().stepDialog as StepCreateDraft
            ui.replaceText(By.res("step:${draft.step.id}:title"), "Mobilität", scrollView)
            clickTag("step-editor:save")
            await(10_000) { state().stepDialog == null && steps().size == beforeCount + 1 }
            assertEquals(1, steps().count { it.title == "Mobilität" })
            assertEquals(1, records().count { it.kind == TodayAction.Kind.CREATE_STEP })
        } finally {
            try {
                device.executeShellCommand(if (keyboardSetting == "null")
                    "settings delete secure show_ime_with_hard_keyboard"
                else "settings put secure show_ime_with_hard_keyboard $keyboardSetting")
            } finally {
                val info = instrumentation.uiAutomation.serviceInfo
                info.flags = accessibilityFlags
                instrumentation.uiAutomation.serviceInfo = info
            }
        }
    }

    @Test fun repetitionTapAndSwipeKeepCorrectionAndNextSetSeparate() {
        val rowing = step("Rudern")
        if (state().timers.forStep(rowing.id) != null) {
            assertFalse(findTag("prototype:step:${rowing.id}:reward").isEnabled)
            clickTag("prototype:step:${rowing.id}:timer-reset")
            await { state().timers.forStep(rowing.id) == null }
        }
        val before = state().repetitionInput.valueFor(step("Rudern"))
        val mark = records().size
        clickTag("prototype:step:${rowing.id}:plus")
        await { state().repetitionInput.valueFor(step("Rudern")) == before + 1 }
        assertEquals(1, records().drop(mark).count { it.kind == TodayAction.Kind.ADJUST_REPETITION })

        clickTag("prototype:step:${rowing.id}:menu")
        clickText(R.string.content_edit_set, 1)
        await { state().repetitionInput.editingIndexFor(step("Rudern")) == 0 }
        val setCount = step("Rudern").repetitionProgress!!.repetitions.size
        val value = state().repetitionInput.valueFor(step("Rudern"))
        clickTag("prototype:step:${rowing.id}:plus")
        await { state().repetitionInput.valueFor(step("Rudern")) == value + 1 }
        clickTag("prototype:step:${rowing.id}:reward")
        await(10_000) { step("Rudern").repetitionProgress!!.repetitions.first() == value + 1 }
        assertEquals(setCount, step("Rudern").repetitionProgress!!.repetitions.size)
        assertEquals(1, records().count { it.kind == TodayAction.Kind.SUBMIT_REPETITION })

        // A right swipe records the next set even when an existing set was selected before it.
        swipeTitle("prototype:step:${rowing.id}:title", cancel = false)
        await(10_000) { step("Rudern").repetitionProgress!!.repetitions.size == setCount + 1 }
        assertEquals(1, records().count { it.kind == TodayAction.Kind.SUBMIT_NEXT_REPETITION })
        dismissTimerNotice()
        assertFalse(findTag("prototype:step:${rowing.id}:reward").isEnabled)
    }

    @Test fun durationTimerControlsAddressOneSessionAndDoNotCompleteTheStep() {
        val duration = step("Planke")
        val before = TaskCardComparisonActivity.fingerprint(state())
        clickTag("prototype:step:${duration.id}:timer-start")
        await(5_000) { state().timers.forStep(duration.id)?.state == TimerSession.State.RUNNING }
        dismissTimerNotice()
        val timerId = state().timers.forStep(duration.id)!!.id
        clickTag("prototype:step:${duration.id}:timer-toggle")
        await { state().timers.forStep(duration.id)?.state == TimerSession.State.PAUSED }
        clickTag("prototype:step:${duration.id}:timer-toggle")
        await { state().timers.forStep(duration.id)?.state == TimerSession.State.RUNNING }
        clickTag("prototype:step:${duration.id}:timer-reset")
        await { state().timers.forStep(duration.id) == null }
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertEquals(listOf(TodayAction.Kind.PAUSE_TIMER, TodayAction.Kind.RESUME_TIMER, TodayAction.Kind.RESET_TIMER),
            records().filter { it.id == timerId }.map { it.kind })
        assertEquals(1, records().count { it.kind == TodayAction.Kind.START_DURATION_TIMER && it.id == duration.id })
    }

    @Test fun swipeRemovalOnlyAnimatesAfterTheRealStepCommit() {
        val target = step("Dehnen")
        val titleTag = "prototype:step:${target.id}:title"
        findTag(titleTag)
        PresentationTrace.clear()
        val before = TaskCardComparisonActivity.fingerprint(state())
        swipeTitle(titleTag, cancel = true)
        ui.instrumentation.waitForIdleSync()
        assertEquals(before, TaskCardComparisonActivity.fingerprint(state()))
        assertFalse(PresentationTrace.describe().contains("prototype-removal/exit-start"))

        swipeTitle(titleTag, cancel = false)
        await(10_000) { steps().single { it.id == target.id }.done }
        ui.gone(By.res("prototype:step:${target.id}"))
        assertEquals(1, records().count { it.kind == TodayAction.Kind.ADVANCE_STEP && it.id == target.id })
        if (ValueAnimator.areAnimatorsEnabled()) {
            await(5_000) { PresentationTrace.describe().contains("prototype-removal/exit-end") }
            val trace = PresentationTrace.describe()
            assertTrue(trace, trace.contains("prototype-removal/exit-start"))
            assertTrue(trace, trace.contains("prototype-removal/shift"))
        } else {
            assertFalse(PresentationTrace.describe().contains("prototype-removal/exit-start"))
        }
    }

    private fun dragToNextRow(moving: String, target: String, cancelDrag: Boolean) {
        findTag("prototype:step:$target")
        val origin = findTag("prototype:step:$moving:title").visibleBounds
        val movingBounds = ui.find(By.res("prototype:step:$moving")).visibleBounds
        val targetBounds = ui.find(By.res("prototype:step:$target")).visibleBounds
        val viewport = ui.find(scrollView).visibleBounds
        val endY = (targetBounds.exactCenterY() +
            (origin.exactCenterY() - movingBounds.exactCenterY()) + targetBounds.height() * .25f)
            .coerceIn(viewport.top + 2f, viewport.bottom - 2f)
        assertTrue("The pointer must cross the next row boundary", endY > origin.exactCenterY())
        PresentationTrace.clear()
        ui.pointer(origin.exactCenterX(), origin.exactCenterY(),
            destination = { origin.exactCenterX() to endY },
            holdMillis = ViewConfiguration.getLongPressTimeout().toLong() + 150L,
            moveMillis = 300, cancel = cancelDrag,
            afterHold = { ui.await("card long press") {
                it.currentState().feature.reorder.phase == TodayFeatureState.Reorder.Phase.DRAGGING
            } },
            afterMove = { ui.await("card preview crosses next row") {
                val reorder = it.currentState().feature.reorder
                reorder.phase == TodayFeatureState.Reorder.Phase.DRAGGING &&
                    reorder.previewOrder != reorder.canonicalOrder
            } })
    }

    private fun findTag(tag: String) = ui.find(By.res(tag), scrollView)
    private fun clickTag(tag: String) = ui.click(By.res(tag), scrollView)
    private fun text(id: Int, vararg args: Any) = ui.read { it.getString(id, *args) }
    private fun clickText(id: Int, vararg args: Any) = ui.click(By.text(text(id, *args)), scrollView)

    private fun swipeTitle(tag: String, cancel: Boolean) {
        val bounds = findTag(tag).visibleBounds
        val endX = minOf(ui.device.displayWidth - 2f, bounds.right + ui.read {
            150f * it.resources.displayMetrics.density
        })
        ui.pointer(bounds.left + 2f, bounds.exactCenterY(),
            destination = { endX to bounds.exactCenterY() },
            moveMillis = 150, cancel = cancel)
    }

    private fun await(timeout: Long = 5_000, predicate: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeout
        do {
            if (predicate()) return
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Card state did not settle: " + PresentationTrace.describe())
    }

    private fun state() = ui.read { it.currentState() }

    private fun dismissTimerNotice() {
        await(5_000) { state().requests.any { it.kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS } }
        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        assertTrue(device.wait(Until.hasObject(By.text(text(R.string.timer_permission_title))), 5_000))
        device.findObject(By.res("android:id/button2")).click()
        await { state().requests.none { it.kind == TodayRequest.Kind.REQUEST_TIMER_PERMISSIONS } }
    }

    private fun records() = ui.read { it.session.records.toList() }
    private fun steps(): List<FocusStepUiModel> = state().today().openTasks.single().detail.steps
    private fun step(title: String) = steps().single { it.title == title }
    private fun order(): List<String> = state().feature.reorder.canonicalOrder
    private val reorderKinds = setOf(TodayAction.Kind.BEGIN_REORDER, TodayAction.Kind.PREVIEW_REORDER,
        TodayAction.Kind.CANCEL_REORDER, TodayAction.Kind.DROP_REORDER)
}

package de.thonktank.autosecretary

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.thonktank.autosecretary.editor.EditorStepChange
import de.thonktank.autosecretary.presentation.today.StepEditDraft
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.ui.leaf.WoodGrainRenderPipeline
import java.io.File
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Host contracts use the real database and screen owners on every supported native API. */
@RunWith(AndroidJUnit4::class)
class TaskCardComparisonInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun recordingLayersPreserveHardwarePixels() =
        de.thonktank.autosecretary.ui.today.compose.PrototypeRecordingPixelProbe.verify(instrumentation)

    @Test fun changingRendererRetainsCommittedDataAndTheSingleActionOwner() {
        launch("native", "routine").use { scenario ->
            var activity = activity(scenario)
            ready(activity, "native", true)
            val owner = activity.session
            val before = TaskCardComparisonActivity.fingerprint(activity.currentState())
            val beforeCount = owner.records.size
            scenario.onActivity { it.findViewById<View>(R.id.card_prototype_advance).performClick() }
            await(activity, "The genuine step transaction reaches the renderer") {
                TaskCardComparisonActivity.fingerprint(activity.currentState()) != before
            }
            val committed = TaskCardComparisonActivity.fingerprint(activity.currentState())
            assertEquals(beforeCount + 1, owner.records.size)
            scenario.onActivity { it.switchRenderer("compose") }
            ready(activity, "compose", true)
            assertSame(owner, activity.session)
            assertEquals(committed, TaskCardComparisonActivity.fingerprint(activity.currentState()))
            scenario.onActivity { it.findViewById<View>(R.id.card_prototype_toggle).performClick() }
            ready(activity, "compose", false)
            scenario.onActivity { it.switchRenderer("native") }
            ready(activity, "native", false)
            assertEquals(committed, TaskCardComparisonActivity.fingerprint(activity.currentState()))
            scenario.recreate()
            activity = activity(scenario)
            ready(activity, "native", false)
            assertSame(owner, activity.session)
            assertEquals(committed, TaskCardComparisonActivity.fingerprint(activity.currentState()))
        }
    }

    @Test fun trainingWarmupSkipsOnlyTheSeededRestAndRecordsOneNewSet() {
        for (renderer in listOf("native", "compose")) {
            launch(renderer, "training").use { scenario ->
                val activity = activity(scenario)
                ready(activity, renderer, true)
                val probe = activity.findViewById<View>(R.id.card_prototype_timer_probe)
                await(activity, "Seeded training rest is published") {
                    probe.contentDescription == "card-prototype-timer:rest-blocked"
                }
                val first = activity.currentState().feature.focus.rows.first().step
                val initialRest = activity.currentState().timers.sessions.single {
                    it.stepId == first.id && it.activeRest()
                }
                val before = TaskCardComparisonActivity.fingerprint(activity.currentState())
                val count = activity.session.records.size
                val sets = first.repetitionProgress!!.repetitions.size
                scenario.onActivity { it.findViewById<View>(R.id.card_prototype_timer_probe).performClick() }
                await(activity, "Regular timer reset releases the seeded rest") {
                    !activity.currentState().timers.restBlocks(first.id) &&
                        probe.contentDescription == "card-prototype-timer:idle"
                }
                assertEquals(before, TaskCardComparisonActivity.fingerprint(activity.currentState()))
                val reset = activity.session.records.drop(count).single()
                assertEquals(initialRest.id, (reset as TodayAction.ResetTimer).timerId)
                scenario.onActivity { it.findViewById<View>(R.id.card_prototype_advance).performClick() }
                await(activity, "Exactly one additional set and its new rest reach the shared owner") {
                    val state = activity.currentState()
                    val step = state.today().openTasks.single().detail.steps.first { it.id == first.id }
                    step.repetitionProgress!!.repetitions.size == sets + 1 &&
                        state.timers.sessions.any { it.stepId == first.id && it.id != initialRest.id && it.activeRest() }
                }
                assertEquals(1, activity.session.records.drop(count).count {
                    it is TodayAction.SubmitRepetition && it.stepId == first.id
                })
            }
        }
    }

    @Test fun editorDraftSurvivesRecreationAndCancelNeverWrites() {
        launch("compose", "routine").use { scenario ->
            var activity = activity(scenario)
            ready(activity, "compose", true)
            val owner = activity.session
            val original = TaskCardComparisonActivity.fingerprint(activity.currentState())
            val step = activity.currentState().feature.focus.rows.first().step
            scenario.onActivity { it.session.actions.emit(TodayAction.EditStep(step.noteTargetId)) }
            await(activity, "Shared step editor loads the selected occurrence") {
                activity.currentState().stepDialog is StepEditDraft
            }
            scenario.onActivity {
                val draft = it.currentState().stepDialog as StepEditDraft
                it.session.today.changeStepEdit(draft.id, draft.step.id, EditorStepChange.title("Nur ein Entwurf"))
            }
            scenario.recreate()
            activity = activity(scenario)
            await(activity, "The retained editor draft returns after recreation") {
                (activity.currentState().stepDialog as? StepEditDraft)?.step?.text == "Nur ein Entwurf"
            }
            assertSame(owner, activity.session)
            scenario.onActivity { it.session.today.cancelStepDialog() }
            await(activity, "Cancel closes the existing draft") { activity.currentState().stepDialog == null }
            assertEquals(original, TaskCardComparisonActivity.fingerprint(activity.currentState()))
            scenario.onActivity { it.switchRenderer("native") }
            ready(activity, "native", true)
            assertEquals(original, TaskCardComparisonActivity.fingerprint(activity.currentState()))
        }
    }

    @Test fun switchingAndRecreationPreserveTheStressCardScrollPosition() {
        launch("compose", "stress").use { scenario ->
            var activity = activity(scenario)
            ready(activity, "compose", true)
            scenario.onActivity { it.scroll.scrollTo(0, 300) }
            await(activity, "Stress fixture has genuine scrollable content") { activity.scroll.scrollY == 300 }
            scenario.recreate()
            activity = activity(scenario)
            ready(activity, "compose", true)
            await(activity, "Recreated renderer restores the scroll anchor") { activity.scroll.scrollY == 300 }
            scenario.onActivity { it.switchRenderer("native") }
            ready(activity, "native", true)
            await(activity, "Renderer switch restores the visible scroll position") { activity.scroll.scrollY == 300 }
        }
    }

    @Test fun capturePairedCardArtifactsForEveryScenarioAndExpansionState() {
        val directory = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?: instrumentation.targetContext.getExternalFilesDir(null)!!.absolutePath, "card-comparison")
        check(directory.isDirectory || directory.mkdirs())
        for (fixture in CardPrototypeSession.SCENARIOS) {
            launch("native", fixture).use { scenario ->
                val activity = activity(scenario)
                for (expanded in listOf(true, false)) {
                    if (!expanded) scenario.onActivity {
                        it.findViewById<View>(R.id.card_prototype_toggle).performClick()
                    }
                    for (renderer in listOf("native", "compose")) {
                        scenario.onActivity { it.switchRenderer(renderer) }
                        ready(activity, renderer, expanded)
                        settleGraphics(activity)
                        val bounds = Rect()
                        scenario.onActivity {
                            assertTrue(it.findViewById<View>(R.id.card_prototype_surface).getGlobalVisibleRect(bounds))
                        }
                        val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                        val card = Bitmap.createBitmap(screen, bounds.left, bounds.top,
                            minOf(bounds.width(), screen.width - bounds.left),
                            minOf(bounds.height(), screen.height - bounds.top))
                        File(directory, "$fixture-$renderer-${if (expanded) "open" else "closed"}.png")
                            .outputStream().use { assertTrue(card.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                        // Geometry readiness alone does not guarantee that Android drew a large
                        // software layer. Check the actual light-palette pixels in the screenshot.
                        if (fixture == "routine" && (expanded || renderer == "compose")) {
                            val pixels = IntArray(card.width * card.height)
                            card.getPixels(pixels, 0, card.width, 0, 0, card.width, card.height)
                            val ink = pixels.count { color ->
                                val red = color shr 16 and 255
                                val green = color shr 8 and 255
                                val blue = color and 255
                                red > 190 && red - green > 22 && green - blue > 35
                            }
                            assertTrue("Missing visible rings on $renderer, expanded=$expanded: $ink pixels", ink > 100)
                        }
                        card.recycle()
                        screen.recycle()
                    }
                }
            }
        }
    }

    @Test fun listKeepsAtLeastAsManyFullyVisibleTasksWithAndWithoutTheCalendar() {
        val viewport = ComposeCatalogViewport()
        val counts = mutableMapOf<String, List<Int>>()
        launch("native", "list").use { scenario ->
            val activity = activity(scenario)
            ready(activity, "native", true)
            scenario.onActivity { it.findViewById<View>(R.id.card_prototype_toggle).performClick() }
            for (renderer in listOf("native", "compose")) {
                scenario.onActivity { it.switchRenderer(renderer) }
                ready(activity, renderer, false)
                fun countRows(): Int {
                    settleGraphics(activity)
                    var count = 0
                    scenario.onActivity { owner ->
                        val day = owner.currentState().today()
                        assertEquals(64, day.openTasks.size)
                        assertTrue(day.openTasks.count { it.row.grainLevel > 0 } >= 50)
                        val native = owner.native
                        count = if (native == null) viewport.fullyVisibleCount(owner) else {
                            // Native rows are slightly rotated. Their screen-space bounding boxes
                            // are taller than their layout heights even when completely visible.
                            val window = screenBounds(owner.scroll)
                            day.openTasks.mapNotNull { native.header(it.key()) }.count { header ->
                                val rect = screenBounds(header)
                                !rect.isEmpty && rect.top >= window.top && rect.bottom <= window.bottom
                            }
                        }
                    }
                    assertTrue("No complete tasks in $renderer", count > 0)
                    return count
                }
                val top = countRows()
                val key = activity.currentState().today().openTasks.first().key()
                if (renderer == "compose") viewport.scrollToKey(activity, key)
                else scenario.onActivity { owner ->
                    val header = requireNotNull(owner.native?.header(key))
                    val delta = screenBounds(header).top - screenBounds(owner.scroll).top
                    owner.scroll.scrollBy(0, kotlin.math.floor(delta).toInt())
                }
                counts[renderer] = listOf(top, countRows())
            }
        }
        val directory = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?: instrumentation.targetContext.getExternalFilesDir(null)!!.absolutePath, "card-comparison")
        check(directory.isDirectory || directory.mkdirs())
        File(directory, "visible-tasks.txt").writeText("calendar, first task\n" + counts)
        for (index in 0..1) assertTrue("Visible tasks $counts", counts.getValue("compose")[index] >=
            counts.getValue("native")[index])
    }

    private fun screenBounds(view: View): RectF {
        val transform = Matrix()
        view.transformMatrixToGlobal(transform)
        return RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()).also { transform.mapRect(it) }
    }

    private fun settleGraphics(activity: TaskCardComparisonActivity) {
        WoodGrainRenderPipeline.awaitIdleForTest()
        val drawn = CountDownLatch(1)
        val duration = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT).motion.vesselFillDurationMs
        Handler(Looper.getMainLooper()).postDelayed({
            activity.scroll.postOnAnimation { activity.scroll.postOnAnimation { drawn.countDown() } }
        }, duration)
        assertTrue("The declared vessel transition and next frame finish", drawn.await(5, TimeUnit.SECONDS))
        WoodGrainRenderPipeline.awaitIdleForTest()
        instrumentation.runOnMainSync { }
    }

    private fun launch(renderer: String, fixture: String) = ActivityScenario.launch<TaskCardComparisonActivity>(
        Intent(instrumentation.targetContext, TaskCardComparisonActivity::class.java)
            .putExtra("renderer", renderer).putExtra("scenario", fixture))

    private fun activity(scenario: ActivityScenario<TaskCardComparisonActivity>): TaskCardComparisonActivity {
        val result = AtomicReference<TaskCardComparisonActivity>()
        scenario.onActivity { result.set(it) }
        return result.get()
    }

    private fun ready(activity: TaskCardComparisonActivity, renderer: String, expanded: Boolean) {
        val marker = "card-prototype:$renderer:${activity.session.scenario}:${if (expanded) "open" else "closed"}"
        await(activity, "The $renderer card is drawn in the expected state") {
            activity.findViewById<TextView>(R.id.card_prototype_state).contentDescription == marker
        }
    }

    private fun await(activity: TaskCardComparisonActivity, message: String, condition: () -> Boolean) {
        PresentationAwaiter.await(instrumentation, message, condition,
            activity.scroll, activity.findViewById(R.id.card_prototype_surface))
    }
}

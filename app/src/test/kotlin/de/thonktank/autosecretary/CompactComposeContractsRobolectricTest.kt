package de.thonktank.autosecretary

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.presentation.editor.StepEditorDialog
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsComposeFixture
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import de.thonktank.autosecretary.presentation.today.StepCreateDraft
import de.thonktank.autosecretary.presentation.today.StepDialogDraft
import de.thonktank.autosecretary.presentation.today.StepNoteDraft
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

/** Functional replacements for five redundant bitmap variants; the real Compose surfaces remain under test. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-mdpi")
class CompactComposeContractsRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val visibleProperty = "robolectric.areWindowsMarkedVisible"
    private var previousVisibility: String? = null

    @Before fun makeWindowsVisible() {
        previousVisibility = System.getProperty(visibleProperty)
        System.setProperty(visibleProperty, "true")
    }

    @After fun restoreWindowVisibility() {
        if (previousVisibility == null) System.clearProperty(visibleProperty)
        else System.setProperty(visibleProperty, previousVisibility!!)
    }

    @Test fun titleLimitKeepsCompleteEmojiOnly() {
        Robolectric.buildActivity(TaskEditorComposeHarnessActivity::class.java).use { host ->
            compose.runOnUiThread {
                host.setup().get().render(TaskEditorGoldenScenario.ALL[0].state(), today = TaskEditorGoldenScenario.TODAY)
            }
            val title = compose.onNodeWithTag("task:title").performScrollTo()
            val exact = "a".repeat(118) + "🚀"
            title.performTextReplacement(exact + "x")
            compose.runOnIdle { assertEquals(exact, host.get().state.draft.title) }
            val prefix = "a".repeat(119)
            title.performTextReplacement(prefix + "🚀")
            compose.runOnIdle { assertEquals(prefix, host.get().state.draft.title) }
        }
    }

    @Test fun restoredOverlongTitleShowsTheLimitWithoutChangingTheDraft() {
        Robolectric.buildActivity(TaskEditorComposeHarnessActivity::class.java).use { host ->
            val raw = "a".repeat(121)
            compose.runOnUiThread {
                val state = EditorUiState.create()
                val restored = EditorUiState.fromBundle(state.withDraft(state.draft.copy(title = raw)).toBundle())
                host.setup().get().render(restored)
            }
            compose.onNodeWithTag("task-editor:primary").performClick()
            compose.onNodeWithText("höchstens 120 Zeichen", substring = true).assertExists()
            compose.runOnIdle { assertEquals(raw, host.get().state.draft.title) }
        }
    }

    @Test fun compactTitleAndRhythmRemainEditableAtLargeFontScale() {
        Robolectric.buildActivity(TaskEditorComposeHarnessActivity::class.java).use { host ->
            compose.runOnUiThread {
                val activity = host.setup().get()
                val config = Configuration(activity.resources.configuration).apply { fontScale = 1.5f }
                @Suppress("DEPRECATION")
                activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
                activity.render(TaskEditorGoldenScenario.ALL[0].state(), today = TaskEditorGoldenScenario.TODAY)
            }
            compose.waitForIdle()
            val activity = host.get()
            assertEquals(320, activity.resources.configuration.screenWidthDp)
            assertEquals(1.5f, activity.resources.configuration.fontScale, .01f)
            val root = compactBounds("task-editor:compose")
            val title = compose.onNodeWithTag("task:title").performScrollTo()
            fits(title, root)
            title.performTextReplacement("Kompakte Routine")
            compose.runOnIdle { assertEquals("Kompakte Routine", activity.state.draft.title) }
            activate(compose.onNodeWithTag("task-editor:primary"), root)
            compose.runOnIdle { assertEquals(EditorUiState.Page.SCHEDULE, activity.state.navigation.page) }

            compose.runOnUiThread {
                activity.render(TaskEditorGoldenScenario.ALL[3].state(), today = TaskEditorGoldenScenario.TODAY)
            }
            compose.waitForIdle()
            for (label in listOf(R.string.rhythm_once, R.string.rhythm_daily,
                R.string.rhythm_weekdays, R.string.rhythm_every_n, R.string.day_mon,
                R.string.day_tue, R.string.day_wed, R.string.day_thu, R.string.day_fri,
                R.string.day_sat, R.string.day_sun)) {
                fits(compose.onNodeWithText(activity.getString(label)).performScrollTo(), root)
            }
            activate(compose.onNodeWithText(activity.getString(R.string.day_sun)).performScrollTo(), root)
            compose.runOnIdle { assertEquals(95, activity.state.draft.weekdayMask) }
            activate(compose.onNodeWithText(activity.getString(R.string.duration_45)).performScrollTo(), root)
            compose.runOnIdle { assertEquals(45, activity.state.draft.estimatedMinutes) }
            activate(compose.onNodeWithTag("task-editor:primary"), root)
            compose.runOnIdle { assertEquals(EditorUiState.Page.STEPS, activity.state.navigation.page) }
        }
    }

    @Test fun standardFlowMonitorKeepsEveryActionReachableAt320dp() {
        Robolectric.buildActivity(FlowRunsComposeHarnessActivity::class.java).use { host ->
            compose.runOnUiThread { host.setup() }
            compose.waitForIdle()
            assertEquals(320, host.get().resources.configuration.screenWidthDp)
            val list = compose.onNodeWithTag(FlowRunsSemantics.SCREEN)
            val viewport = compactBounds(FlowRunsSemantics.SCREEN)
            with(FlowRunsComposeFixture) {
                for ((wait, deadline) in listOf(FIRST_WAIT to FIRST_READY_AT, SECOND_WAIT to SECOND_READY_AT)) {
                    val tag = FlowRunsSemantics.adjustWait(wait)
                    list.performScrollToNode(hasTestTag(tag))
                    activate(compose.onNodeWithTag(tag), viewport)
                    val expected = "adjust:$PARALLEL_RUN:$wait:$deadline"
                    compose.runOnIdle {
                        assertEquals(expected, host.get().lastAction)
                        assertEquals(1, host.get().actionCount(expected))
                    }
                }
                for (id in listOf("shoes", "flowers")) {
                    val tag = FlowRunsSemantics.card(id)
                    list.performScrollToNode(hasTestTag(tag))
                    fits(compose.onNodeWithTag(tag), viewport)
                }
            }
            list.performScrollToNode(hasTestTag(FlowRunsSemantics.BACK))
            activate(compose.onNodeWithTag(FlowRunsSemantics.BACK), viewport)
            compose.runOnIdle { assertEquals(1, host.get().actionCount("back")) }
        }
    }

    @Test fun darkNoteAndCreateDialogsRetainEditableFieldsAndExplicitSave() {
        val palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.DARK)
        var draft: StepDialogDraft? by mutableStateOf(
            StepNoteDraft("execution", "40 kg\nSitz 7\nLangsam absenken", "", false))
        val saved = mutableListOf<String>()
        Robolectric.buildActivity(ComponentActivity::class.java).use { host ->
            compose.runOnUiThread {
                val activity = host.setup().get()
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        val value = draft ?: return@setContent
                        StepEditorDialog(value, palette,
                            onChangeStep = { change ->
                                val current = draft as StepCreateDraft
                                draft = current.change(change.apply(current.step))
                            },
                            onChangeNote = { note ->
                                val current = draft as StepNoteDraft
                                draft = StepNoteDraft(current.id, note, "", false)
                            },
                            onSave = {
                                saved += when (val current = draft) {
                                    is StepNoteDraft -> current.text
                                    is StepCreateDraft -> current.step.text
                                    else -> error("No active editor")
                                }
                                draft = null
                            },
                            onDismiss = { draft = null })
                    }
                })
            }
            val dialog = compose.onNodeWithTag("step-editor:dialog")
            val note = compose.onNodeWithTag("step:execution:note")
            fits(note, dialog.fetchSemanticsNode().boundsInRoot)
            note.performTextReplacement("Neue Notiz")
            compose.runOnIdle { assertEquals("Neue Notiz", (draft as StepNoteDraft).text) }
            activate(compose.onNodeWithTag("step-editor:save"), dialog.fetchSemanticsNode().boundsInRoot)
            compose.runOnIdle { assertEquals(listOf("Neue Notiz"), saved) }

            val create = StepCreateDraft.start("execution", false)
            compose.runOnUiThread { draft = create }
            val title = compose.onNodeWithTag("step:${create.step.id}:title").performScrollTo()
            fits(title, dialog.fetchSemanticsNode().boundsInRoot)
            title.performTextReplacement("Neuer Schritt")
            compose.runOnIdle { assertEquals("Neuer Schritt", (draft as StepCreateDraft).step.text) }
            activate(compose.onNodeWithTag("step-editor:save"), dialog.fetchSemanticsNode().boundsInRoot)
            compose.runOnIdle { assertEquals(listOf("Neue Notiz", "Neuer Schritt"), saved) }
        }
    }

    private fun compactBounds(tag: String): Rect {
        val bounds = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Real compact viewport: $bounds", bounds.width > 0 && bounds.width <= 321f)
        return bounds
    }

    private fun fits(node: SemanticsNodeInteraction, viewport: Rect) {
        val bounds = node.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue("Action outside horizontal viewport: $bounds in $viewport",
            bounds.width > 0 && bounds.left >= viewport.left - 1f && bounds.right <= viewport.right + 1f)
    }

    private fun activate(node: SemanticsNodeInteraction, viewport: Rect) {
        fits(node, viewport)
        node.assertIsEnabled().performSemanticsAction(SemanticsActions.OnClick) { click ->
            assertTrue("Actual accessibility action must be handled", click())
        }
    }
}

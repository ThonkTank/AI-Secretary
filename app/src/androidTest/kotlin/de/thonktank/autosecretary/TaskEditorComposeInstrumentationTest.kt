package de.thonktank.autosecretary

import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskEditConflict
import de.thonktank.autosecretary.domain.model.TaskDefinitionMerge
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class TaskEditorComposeInstrumentationTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(TaskEditorComposeHarnessActivity::class.java)
    private val ui by lazy { NativeScreen(activityRule.scenario) }

    @Before
    fun renderReferenceState() {
        render(taskEditorComposeReferenceState())
        ui.find(By.res("task:title"))
    }

    @Test
    fun titleAndWizardNavigationPublishThroughTheSingleEditorState() {
        ui.replaceText(By.res("task:title"), "Abendroutine")
        ui.await("title edit") { it.state.draft.title == "Abendroutine" }
        assertEquals(EditorUiState.Page.TITLE, state().navigation.page)

        next(EditorUiState.Page.SCHEDULE)
        ui.find(By.text("Wann kommt das dran?"))
        ui.click(By.text("täglich"), scroll())
        ui.await("daily cadence") { it.state.draft.recurrence == Recurrence.DAILY }
    }

    @Test
    fun concurrentTitleShowsBothValuesAndRequiresAnExplicitChoice() {
        val base = taskEditorComposeEditReferenceState()
        val mine = TaskEditorStateReducer.updateTitle(base, "Eigener Titel")
        val stored = TaskEditorStateReducer.updateTitle(base, "Geänderter Titel")
        val error = try {
            TaskDefinitionMerge.merge(base.definition(), mine.definition(), stored.definition())
            error("Ein Titelkonflikt wurde erwartet")
        } catch (conflict: TaskEditConflict) {
            conflict
        }
        render(mine.withConflict(TaskEditorConflict.from(error)))
        ui.find(By.text("Eigener Titel"), scroll())
        ui.find(By.text("Geänderter Titel"), scroll())
        assertFalse(ui.find(By.text("Speichern"), scroll()).isEnabled)
        ui.click(By.res("task-editor:conflict:TITLE:true"), scroll())
        ui.click(By.text("Speichern"), scroll())
        ui.await("conflict resolved and save requested") { it.saveCount == 1 }
    }

    @Test
    fun completeCreateJourneyVisitsEveryPageAndSavesOnce() {
        next(EditorUiState.Page.SCHEDULE)
        next(EditorUiState.Page.STEPS)
        next(EditorUiState.Page.SUMMARY)
        ui.click(By.text("Speichern"))
        ui.await("one save") { it.saveCount == 1 && it.state.saving }
        assertEquals("Morgenroutine", state().draft.title)
        assertFalse(ui.find(By.text("Bitte kurz warten …")).isEnabled)
    }

    @Test
    fun everySummaryChangeRowPublishesItsDeclaredReturnTarget() {
        val summary = taskEditorComposeEditReferenceState().withPage(EditorUiState.Page.SUMMARY, false)
        val targets = listOf(
            "Titel" to EditorUiState.Page.TITLE,
            "Rhythmus" to EditorUiState.Page.SCHEDULE,
            "wann am Tag" to EditorUiState.Page.SCHEDULE,
            "geschätzte Dauer" to EditorUiState.Page.SCHEDULE,
            "Zeitraum" to EditorUiState.Page.TITLE,
            "Schritte" to EditorUiState.Page.STEPS,
            "Notiz" to EditorUiState.Page.TITLE,
        )
        for ((label, target) in targets) {
            render(summary)
            ui.click(By.descContains(label), scroll())
            ui.await("summary return target $label") {
                it.state.navigation.page == target && it.state.navigation.returnToSummary
            }
        }
    }

    @Test
    fun stepsCanBeAddedEditedMovedAndRemovedThroughCompose() {
        render(taskEditorComposeReferenceState().withPage(EditorUiState.Page.STEPS, false))
        ui.click(By.res("task-editor:add-step"), scroll())
        ui.await("new expanded step") { it.state.navigation.expandedStepId != null }
        val addedId = checkNotNull(state().navigation.expandedStepId)
        ui.replaceText(By.res("step:$addedId:title"), "Dritter Schritt", scroll())
        ui.await("edited new step") { it.state.draft.steps.last().text == "Dritter Schritt" }
        ui.click(By.text("übernehmen"), scroll())
        ui.await("step detail closed") { it.state.navigation.expandedStepId == null }
        ui.click(By.desc("Dehnen nach unten verschieben"), scroll())
        ui.await("step moved") { it.state.draft.steps.first().text == "Atmen" }
        ui.click(By.res("task-editor:step:$addedId"), scroll())
        ui.await("step detail opened") { it.state.navigation.expandedStepId == addedId }
        ui.click(By.text("entfernen"), scroll())
        ui.await("step removed") { it.state.draft.steps.none { step -> step.id == addedId } }
    }

    @Test
    fun normalStepsHaveNoCompetingFlowEditorEntry() {
        render(taskEditorComposeReferenceState().withPage(EditorUiState.Page.STEPS, false))
        ui.find(By.res("task-editor:step:step-1"))
        ui.gone(By.res("task-editor:flow-open"))
        activityRule.scenario.recreate()
        ui.find(By.res("task-editor:step:step-1"))
        assertEquals(EditorUiState.Page.STEPS, state().navigation.page)
        ui.gone(By.res("task-editor:flow-open"))
    }

    @Test
    fun recreationKeepsTheAuthoritativeDraftAndCurrentPage() {
        ui.replaceText(By.res("task:title"), "Nach Recreation")
        ui.await("title edit") { it.state.draft.title == "Nach Recreation" }
        next(EditorUiState.Page.SCHEDULE)
        activityRule.scenario.recreate()
        ui.find(By.text("Wann kommt das dran?"))
        assertEquals("Nach Recreation", state().draft.title)
        assertEquals(EditorUiState.Page.SCHEDULE, state().navigation.page)
    }

    @Test
    fun focusedInputAndPageScrollSurviveRecreation() {
        render(taskEditorComposeReferenceState().withPage(EditorUiState.Page.STEPS, false)
            .withExpandedStep("step-1"))
        val note = By.res("step:step-1:note")
        val scrollTag = "task-editor:scroll:STEPS:step-1"
        val viewport = By.res(scrollTag)
        ui.click(note, viewport)
        ui.replaceText(note, "nach Recreation weiter", viewport)
        ui.await("note draft") { it.state.draft.steps.first().note == "nach Recreation weiter" }
        hideKeyboard()
        val focused = ui.find(By.res("step:step-1:note").focused(true), viewport)
        val before = focused.visibleBounds.top - ui.find(viewport).visibleBounds.top
        assertTrue("The page must actually be scrolled before recreation",
            ui.accessibilityNode(scrollTag).actionList.any {
                it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ||
                    it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
            })

        activityRule.scenario.recreate()
        hideKeyboard()
        // No scroll-to-element here: it would hide a restoration failure.
        val restored = ui.find(By.res("step:step-1:note").focused(true))
        assertEquals("nach Recreation weiter", state().draft.steps.first().note)
        val after = restored.visibleBounds.top - ui.find(viewport).visibleBounds.top
        val tolerance = ui.read { 2f * it.resources.displayMetrics.density }
        assertTrue("Visible note position changed: $before -> $after", abs(after - before) <= tolerance)
    }

    @Test
    fun discardPromptSurvivesRecreationAndNeedsAnExplicitChoice() {
        ui.click(By.desc("abbrechen"))
        ui.find(By.res("task-editor:prompt"))
        assertEquals(EditorUiState.Prompt.DISCARD, state().feedback.prompt)
        ui.gone(By.desc("abbrechen"))
        activityRule.scenario.recreate()
        ui.find(By.res("task-editor:prompt"))
        assertEquals(EditorUiState.Prompt.DISCARD, state().feedback.prompt)
        ui.click(By.text("weiter bearbeiten"))
        ui.await("discard dismissed") { it.state.feedback.prompt == EditorUiState.Prompt.NONE }
        assertEquals(0, ui.read { it.dismissCount })
    }

    @Test
    fun hostBackDispatcherUsesTheSameStateDrivenPromptPath() {
        ui.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.await("discard prompt") { it.state.feedback.prompt == EditorUiState.Prompt.DISCARD }
        ui.find(By.res("task-editor:prompt"))
        ui.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.await("discard canceled") { it.state.feedback.prompt == EditorUiState.Prompt.NONE }
        ui.gone(By.res("task-editor:prompt"))
        assertEquals(0, ui.read { it.dismissCount })
    }

    @Test
    fun saveDeleteAndConfirmedCloseRebindBeforeTheyCanRepeat() {
        render(taskEditorComposeReferenceState().withPage(EditorUiState.Page.SUMMARY, false))
        ui.click(By.text("Speichern"))
        ui.await("save") { it.saveCount == 1 && it.state.saving }
        assertFalse(ui.find(By.text("Bitte kurz warten …")).isEnabled)
        render(taskEditorComposeEditReferenceState().withPage(EditorUiState.Page.SUMMARY, false))
        ui.click(By.text("Löschen"))
        ui.find(By.res("task-editor:prompt"))
        ui.click(By.text("Löschen"))
        ui.await("delete") { it.deleteCount == 1 && it.state.saving }
        assertFalse(ui.find(By.text("Bitte kurz warten …")).isEnabled)
        render(taskEditorComposeReferenceState())
        ui.click(By.desc("abbrechen"))
        activityRule.scenario.recreate()
        ui.click(By.text("Verwerfen"))
        ui.await("confirmed dismissal") { it.dismissCount == 1 && !it.state.open }
        ui.gone(By.res("task-editor:compose"))
    }

    @Test
    fun controlsExposeMinimumTargetsAndStepMoveActions() {
        val bounds = ui.find(By.desc("abbrechen")).visibleBounds
        val minimum = ui.read { 48f * it.resources.displayMetrics.density }
        assertTrue(bounds.width() >= minimum)
        assertTrue(bounds.height() >= minimum)
        next(EditorUiState.Page.SCHEDULE)
        next(EditorUiState.Page.STEPS)
        ui.find(By.res("task-editor:step:step-1"))
        ui.find(By.desc("Dehnen nach unten verschieben"), scroll())
    }

    private fun render(state: EditorUiState) = ui.onActivity { it.render(state) }
    private fun state() = ui.read { it.state }
    private fun next(target: EditorUiState.Page) {
        ui.click(By.text("weiter"))
        ui.await("wizard page $target") { it.state.navigation.page == target }
    }
    private fun scroll(): BySelector {
        val state = state()
        return if (state.conflict != null) By.res("task-editor:conflict")
        else By.res("task-editor:scroll:${state.navigation.page}:${state.navigation.expandedStepId ?: "list"}")
    }
    private fun hideKeyboard() {
        ui.onActivity {
            ViewCompat.getWindowInsetsController(it.window.decorView)?.hide(WindowInsetsCompat.Type.ime())
        }
        ui.await("IME hidden") {
            ViewCompat.getRootWindowInsets(it.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) != true
        }
    }
}

package de.thonktank.autosecretary

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.filters.SdkSuppress
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskEditConflict
import de.thonktank.autosecretary.domain.model.TaskDefinitionMerge
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@SdkSuppress(maxSdkVersion = 36)
class TaskEditorComposeInstrumentationTest {
    @get:Rule
    val compose = createAndroidComposeRule<TaskEditorComposeHarnessActivity>()

    @Before
    fun renderReferenceState() {
        compose.runOnUiThread { compose.activity.render(taskEditorComposeReferenceState()) }
        compose.waitForIdle()
    }

    @Test
    fun titleAndWizardNavigationPublishThroughTheSingleEditorState() {
        compose.onNodeWithTag("task:title").performTextReplacement("Abendroutine")
        compose.waitUntil { compose.activity.state.draft.title == "Abendroutine" }
        assertEquals(EditorUiState.Page.TITLE, compose.activity.state.navigation.page)

        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.SCHEDULE }
        compose.onNodeWithText("Wann kommt das dran?").assertExists()
        compose.onNodeWithText("täglich").performClick()
        assertEquals(Recurrence.DAILY, compose.activity.state.draft.recurrence)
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
        compose.runOnUiThread { compose.activity.render(mine.withConflict(TaskEditorConflict.from(error))) }
        compose.onNodeWithText("Eigener Titel").assertExists()
        compose.onNodeWithText("Geänderter Titel").assertExists()
        compose.onNodeWithText("Speichern").assertIsNotEnabled()
        compose.onNodeWithTag("task-editor:conflict:TITLE:true").performScrollTo().performClick()
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        compose.waitUntil { compose.activity.saveCount == 1 }
    }

    @Test
    fun completeCreateJourneyVisitsEveryPageAndSavesOnce() {
        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.SCHEDULE }
        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.STEPS }
        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.SUMMARY }
        compose.onNodeWithText("Speichern").performClick()

        compose.waitUntil { compose.activity.saveCount == 1 && compose.activity.state.saving }
        assertEquals("Morgenroutine", compose.activity.state.draft.title)
        compose.onNodeWithText("Bitte kurz warten …").assertIsNotEnabled()
    }

    @Test
    fun everySummaryChangeRowPublishesItsDeclaredReturnTarget() {
        val summary = taskEditorComposeEditReferenceState().withPage(
            EditorUiState.Page.SUMMARY,
            false,
        )
        val targets = listOf(
            "Titel" to EditorUiState.Page.TITLE,
            "Rhythmus" to EditorUiState.Page.SCHEDULE,
            "wann am Tag" to EditorUiState.Page.SCHEDULE,
            "geschätzte Dauer" to EditorUiState.Page.SCHEDULE,
            "Zeitraum" to EditorUiState.Page.TITLE,
            "Schritte" to EditorUiState.Page.STEPS,
            "Notiz" to EditorUiState.Page.TITLE,
        )

        targets.forEach { (label, target) ->
            compose.runOnUiThread { compose.activity.render(summary) }
            compose.waitForIdle()
            compose.onNode(hasContentDescription(label, substring = true))
                .performScrollTo()
                .performClick()
            compose.waitUntil {
                compose.activity.state.navigation.page == target && compose.activity.state.navigation.returnToSummary
            }
        }
    }

    @Test
    fun stepsCanBeAddedEditedMovedAndRemovedThroughCompose() {
        compose.runOnUiThread {
            compose.activity.render(
                taskEditorComposeReferenceState().withPage(EditorUiState.Page.STEPS, false),
            )
        }
        compose.waitForIdle()
        compose.onNodeWithTag("task-editor:add-step").performClick()
        compose.waitUntil { compose.activity.state.navigation.expandedStepId != null }
        val addedId = checkNotNull(compose.activity.state.navigation.expandedStepId)

        compose.onNodeWithTag("step:$addedId:title").performTextReplacement("Dritter Schritt")
        compose.waitUntil {
            compose.activity.state.draft.steps.last().text == "Dritter Schritt"
        }
        compose.onNodeWithText("übernehmen").performClick()
        compose.waitUntil { compose.activity.state.navigation.expandedStepId == null }

        compose.onNodeWithContentDescription("Dehnen nach unten verschieben").performClick()
        compose.waitUntil { compose.activity.state.draft.steps.first().text == "Atmen" }

        compose.onNodeWithTag("task-editor:step:$addedId").performClick()
        compose.waitUntil { compose.activity.state.navigation.expandedStepId == addedId }
        compose.onNodeWithText("entfernen").performClick()
        compose.waitUntil { compose.activity.state.draft.steps.none { it.id == addedId } }
    }

    @Test
    fun normalStepsHaveNoCompetingFlowEditorEntry() {
        compose.runOnUiThread {
            compose.activity.render(
                taskEditorComposeReferenceState().withPage(EditorUiState.Page.STEPS, false),
            )
        }
        compose.waitForIdle()

        compose.onNodeWithTag("task-editor:flow-open").assertDoesNotExist()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        assertEquals(EditorUiState.Page.STEPS, compose.activity.state.navigation.page)
        compose.onNodeWithTag("task-editor:flow-open").assertDoesNotExist()
    }

    @Test
    fun recreationKeepsTheAuthoritativeDraftAndCurrentPage() {
        compose.onNodeWithTag("task:title").performTextReplacement("Nach Recreation")
        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.SCHEDULE }

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        compose.onNodeWithText("Wann kommt das dran?").assertExists()
        assertEquals("Nach Recreation", compose.activity.state.draft.title)
        assertEquals(EditorUiState.Page.SCHEDULE, compose.activity.state.navigation.page)
    }

    @Test
    fun focusedInputAndPageScrollSurviveRecreation() {
        val detail = taskEditorComposeReferenceState()
            .withPage(EditorUiState.Page.STEPS, false)
            .withExpandedStep("step-1")
        compose.runOnUiThread { compose.activity.render(detail) }
        compose.waitForIdle()
        val note = compose.onNodeWithTag("step:step-1:note")
        note.performScrollTo()
        note.performTextReplacement("nach Recreation weiter")
        compose.waitUntil { compose.activity.state.draft.steps.first().note == "nach Recreation weiter" }
        val before = scrollPosition("task-editor:scroll:STEPS:step-1")
        assertTrue(before > 0f)

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        compose.onNodeWithTag("step:step-1:note").assertIsFocused()
        assertEquals("nach Recreation weiter", compose.activity.state.draft.steps.first().note)
        val restored = scrollPosition("task-editor:scroll:STEPS:step-1")
        assertTrue("scroll $restored did not restore $before", restored >= before - 1f)
    }





    @Test
    fun discardPromptSurvivesRecreationAndNeedsAnExplicitChoice() {
        compose.onNodeWithContentDescription("abbrechen").performClick()
        compose.onNodeWithTag("task-editor:prompt").assertExists()
        assertEquals(EditorUiState.Prompt.DISCARD, compose.activity.state.feedback.prompt)
        compose.onNodeWithContentDescription("abbrechen").assertDoesNotExist()

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithTag("task-editor:prompt").assertExists()
        assertEquals(EditorUiState.Prompt.DISCARD, compose.activity.state.feedback.prompt)

        compose.onNodeWithText("weiter bearbeiten").performClick()
        compose.waitUntil { compose.activity.state.feedback.prompt == EditorUiState.Prompt.NONE }
        assertEquals(0, compose.activity.dismissCount)
    }

    @Test
    fun hostBackDispatcherUsesTheSameStateDrivenPromptPath() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil { compose.activity.state.feedback.prompt == EditorUiState.Prompt.DISCARD }
        compose.onNodeWithTag("task-editor:prompt").assertExists()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil { compose.activity.state.feedback.prompt == EditorUiState.Prompt.NONE }
        compose.onNodeWithTag("task-editor:prompt").assertDoesNotExist()
        assertEquals(0, compose.activity.dismissCount)
    }

    @Test
    fun saveDeleteAndConfirmedCloseRebindBeforeTheyCanRepeat() {
        compose.runOnUiThread {
            compose.activity.render(taskEditorComposeReferenceState().withPage(
                EditorUiState.Page.SUMMARY,
                false,
            ))
        }
        compose.waitForIdle()
        compose.onNodeWithText("Speichern").performClick()
        compose.waitUntil { compose.activity.saveCount == 1 && compose.activity.state.saving }
        compose.onNodeWithText("Bitte kurz warten …").assertIsNotEnabled()

        compose.runOnUiThread {
            compose.activity.render(taskEditorComposeEditReferenceState().withPage(
                EditorUiState.Page.SUMMARY,
                false,
            ))
        }
        compose.waitForIdle()
        compose.onNodeWithText("Löschen").performClick()
        compose.onNodeWithTag("task-editor:prompt").assertExists()
        compose.onNodeWithText("Löschen").performClick()
        compose.waitUntil { compose.activity.deleteCount == 1 && compose.activity.state.saving }
        compose.onNodeWithText("Bitte kurz warten …").assertIsNotEnabled()

        compose.runOnUiThread { compose.activity.render(taskEditorComposeReferenceState()) }
        compose.waitForIdle()
        compose.onNodeWithContentDescription("abbrechen").performClick()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        compose.onNodeWithText("Verwerfen").performClick()
        compose.waitUntil { compose.activity.dismissCount == 1 && !compose.activity.state.open }
        compose.onNodeWithTag("task-editor:compose").assertDoesNotExist()
    }

    @Test
    fun controlsExposeMinimumTargetsAndStepMoveActions() {
        val cancelBounds = compose.onNodeWithContentDescription("abbrechen")
            .fetchSemanticsNode().boundsInRoot
        val minimum = with(compose.density) { 48f * density }
        assertTrue(cancelBounds.width >= minimum)
        assertTrue(cancelBounds.height >= minimum)

        compose.onNodeWithText("weiter").performClick()
        compose.onNodeWithText("weiter").performClick()
        compose.waitUntil { compose.activity.state.navigation.page == EditorUiState.Page.STEPS }
        compose.onNodeWithTag("task-editor:step:step-1").assertExists()
        compose.onNodeWithContentDescription("Dehnen nach unten verschieben").assertExists()
    }

    private fun scrollPosition(tag: String): Float = compose.onNodeWithTag(tag)
        .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
}

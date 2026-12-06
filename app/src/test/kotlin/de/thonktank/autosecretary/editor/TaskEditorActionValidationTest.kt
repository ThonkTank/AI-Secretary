package de.thonktank.autosecretary.editor

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.ValidationIssue
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepActivationKind
import de.thonktank.autosecretary.domain.model.StepPrescription
import de.thonktank.autosecretary.editor.TaskEditorStateReducer.Effect
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TaskEditorActionValidationTest {
    private val today = LocalDate.of(2026, 8, 23)

    @Test
    fun fieldCorrectionRefreshesAttemptedValidationBeforeAdvancing() {
        val invalid = validState().withDraft(validState().draft.copy(title = ""))
        val blocked = TaskEditorStateReducer.reduce(invalid, TaskEditorAction.advance(), today)
        assertEquals(EditorUiState.Page.TITLE, blocked.state.navigation.page)
        assertTrue(blocked.state.feedback.issues.contains(ValidationIssue.task(ValidationIssue.Field.TITLE)))
        assertEquals(Effect.NONE, blocked.effect)

        val corrected = TaskEditorStateReducer.reduce(blocked.state, TaskEditorAction.title("Lesen"), today)
        assertTrue(corrected.state.feedback.issues.isEmpty())
        val advanced = TaskEditorStateReducer.reduce(corrected.state, TaskEditorAction.advance(), today)
        assertEquals(EditorUiState.Page.SCHEDULE, advanced.state.navigation.page)
        assertEquals(Effect.NONE, advanced.effect)
    }

    @Test
    fun invalidSaveRoutesToTheFirstFieldWithoutRequestingPersistence() {
        val state = validState()
        val invalid = state.withDraft(state.draft.copy(title = "", note = ""))
            .withPage(EditorUiState.Page.SUMMARY, false)

        val result = TaskEditorStateReducer.reduce(invalid, TaskEditorAction.save(), today)

        assertEquals(Effect.NONE, result.effect)
        assertEquals(EditorUiState.Page.TITLE, result.state.navigation.page)
        assertTrue(result.state.navigation.returnToSummary)
    }

    @Test
    fun promptAndStepBackRemainIndependentFromTheDraft() {
        val dirty = validState()
        val prompting = TaskEditorStateReducer.reduce(dirty, TaskEditorAction.requestClose(), today)
        assertEquals(EditorUiState.Prompt.DISCARD, prompting.state.feedback.prompt)
        assertEquals(dirty.draft.snapshot(), prompting.state.draft.snapshot())

        val detail = dirty.withExpandedStep("step-1")
        val result = TaskEditorStateReducer.reduce(detail, TaskEditorAction.back(), today)
        assertNull(result.state.navigation.expandedStepId)
        assertEquals(detail.draft.snapshot(), result.state.draft.snapshot())
        assertEquals(Effect.NONE, result.effect)
    }

    private fun validState(): EditorUiState {
        val state = EditorUiState.create()
        return state.withDraft(state.draft.copy(
            title = "Morgenroutine", estimatedMinutes = 30, intervalDays = 1,
            note = "ruhig beginnen",
            steps = listOf(EditorStepState("step-1", "Dehnen", StepCadenceMode.ALWAYS, 0, null,
                StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED)),
            nextDraftIdentity = 2,
        ))
    }
}

package de.thonktank.autosecretary.presentation.editor

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorValidator
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepActivationKind
import de.thonktank.autosecretary.domain.model.StepPrescription
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class TaskEditorComposeDispatcherTest {
    private val today = LocalDate.of(2026, 8, 23)

    @Test
    fun everyDraftTransitionLeavesThroughTheOwnerCallback() {
        val state = validState()
        val recorder = Recorder()
        dispatcher(state, recorder).advance()

        assertEquals(EditorUiState.Page.SCHEDULE, recorder.draft?.navigation?.page)
        assertNull(recorder.saved)
        assertEquals(0, recorder.dismisses)
    }

    @Test
    fun invalidSaveRoutesToTheFirstFieldWithoutCallingSave() {
        val state = validState()
        val invalid = state.withDraft(state.draft.copy(title = "", note = ""))
            .withPage(EditorUiState.Page.SUMMARY, false)
        val recorder = Recorder()

        dispatcher(invalid, recorder).save()

        assertNull(recorder.saved)
        assertEquals(EditorUiState.Page.TITLE, recorder.draft?.navigation?.page)
        assertEquals(true, recorder.draft?.navigation?.returnToSummary)
    }

    @Test
    fun promptAndStepBackAreStateTransitionsRatherThanLocalFlags() {
        val dirty = validState()
        val recorder = Recorder()
        dispatcher(dirty, recorder).requestClose()
        assertEquals(EditorUiState.Prompt.DISCARD, recorder.draft?.feedback?.prompt)

        val detail = dirty.withExpandedStep("step-1").withFeedback(
            dirty.feedback.issues,
            EditorUiState.Prompt.NONE,
            dirty.feedback.storageError,
        )
        recorder.draft = null
        dispatcher(detail, recorder).back()
        assertNull(recorder.draft?.navigation?.expandedStepId)
    }

    private fun dispatcher(state: EditorUiState, recorder: Recorder) =
        TaskEditorComposeDispatcher(state, today, recorder.callbacks(), TaskEditorValidator())

    private fun validState(): EditorUiState {
        val state = EditorUiState.create()
        return state.withDraft(state.draft.copy(
            title = "Morgenroutine",
            estimatedMinutes = 30,
            intervalDays = 1,
            note = "ruhig beginnen",
            steps = listOf(EditorStepState(
                "step-1", "Dehnen", StepCadenceMode.ALWAYS, 0, null,
                StepPrescription.forAmount(StepAmount.none()), "",
                StepActivationKind.SCHEDULED)),
            nextDraftIdentity = 2,
        ))
    }

    private class Recorder {
        var draft: EditorUiState? = null
        var saved: EditorUiState? = null
        var dismisses = 0

        fun callbacks() = TaskEditorComposeCallbacks(
            onDraftChanged = { draft = it },
            onSave = { saved = it },
            onDelete = { },
            onDismiss = { dismisses++ },
        )
    }
}

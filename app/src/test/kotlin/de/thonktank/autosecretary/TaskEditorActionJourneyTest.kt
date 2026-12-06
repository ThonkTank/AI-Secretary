package de.thonktank.autosecretary

import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.editor.TaskEditorStateReducer.Effect
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TaskEditorActionJourneyTest {
    @Test
    fun createJourneyVisitsEveryPageAndRequestsSavingTheCurrentDraft() {
        val journey = Journey(valid(EditorUiState.Page.TITLE))

        journey.send(TaskEditorAction.advance())
        assertEquals(EditorUiState.Page.SCHEDULE, journey.state.navigation.page)
        journey.send(TaskEditorAction.advance())
        assertEquals(EditorUiState.Page.STEPS, journey.state.navigation.page)
        journey.send(TaskEditorAction.advance())
        assertEquals(EditorUiState.Page.SUMMARY, journey.state.navigation.page)
        journey.send(TaskEditorAction.title("Aktueller Titel"))
        val saving = journey.send(TaskEditorAction.save())

        assertEquals(Effect.SAVE, saving.effect)
        assertEquals("Aktueller Titel", saving.state.draft.title)
    }

    @Test
    fun backUsesCurrentNavigationAndPromptStateAcrossSuccessiveEvents() {
        val journey = Journey(valid(EditorUiState.Page.SCHEDULE))

        journey.send(TaskEditorAction.back())
        assertEquals(EditorUiState.Page.TITLE, journey.state.navigation.page)
        journey.send(TaskEditorAction.navigate(EditorUiState.Page.STEPS, false))
        journey.send(TaskEditorAction.back())
        assertEquals(EditorUiState.Page.SCHEDULE, journey.state.navigation.page)
        journey.send(TaskEditorAction.navigate(EditorUiState.Page.SUMMARY, false))
        journey.send(TaskEditorAction.back())
        assertEquals(EditorUiState.Page.STEPS, journey.state.navigation.page)

        journey.send(TaskEditorAction.navigate(EditorUiState.Page.TITLE, true))
        journey.send(TaskEditorAction.back())
        assertEquals(EditorUiState.Page.SUMMARY, journey.state.navigation.page)
        assertFalse(journey.state.navigation.returnToSummary)

        journey.send(TaskEditorAction.requestClose())
        assertEquals(EditorUiState.Prompt.DISCARD, journey.state.feedback.prompt)
        assertEquals(Effect.NONE, journey.send(TaskEditorAction.back()).effect)
        assertEquals(EditorUiState.Prompt.NONE, journey.state.feedback.prompt)
    }

    @Test
    fun closeAndDeleteRequireTheCurrentExplicitConfirmation() {
        assertEquals(Effect.DISMISS,
            Journey(EditorUiState.create()).send(TaskEditorAction.requestClose()).effect)

        val create = Journey(valid(EditorUiState.Page.TITLE))
        assertEquals(Effect.NONE, create.send(TaskEditorAction.requestClose()).effect)
        assertEquals(EditorUiState.Prompt.DISCARD, create.state.feedback.prompt)
        create.send(TaskEditorAction.cancelPrompt())
        assertEquals(EditorUiState.Prompt.NONE, create.state.feedback.prompt)
        assertEquals(Effect.NONE, create.send(TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DISCARD)).effect)
        create.send(TaskEditorAction.requestClose())
        assertEquals(Effect.DISMISS, create.send(TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DISCARD)).effect)

        val initial = valid(EditorUiState.Page.SUMMARY)
        val edit = Journey(EditorUiState(true, false, false, "task-1", initial.draft,
            initial.navigation, TaskEditorFeedback.empty(), initial.draft.snapshot()))
        assertEquals(Effect.NONE, edit.send(TaskEditorAction.requestDelete()).effect)
        assertEquals(EditorUiState.Prompt.DELETE, edit.state.feedback.prompt)
        val deleting = edit.send(TaskEditorAction.confirmPrompt(EditorUiState.Prompt.DELETE))
        assertEquals(Effect.DELETE, deleting.effect)
        assertEquals("task-1", deleting.state.taskId)
    }

    private class Journey(var state: EditorUiState) {
        fun send(action: TaskEditorAction): TaskEditorStateReducer.Transition =
            TaskEditorStateReducer.reduce(state, action, TODAY).also { state = it.state }
    }

    private companion object {
        val TODAY: LocalDate = LocalDate.of(2026, 8, 23)

        fun valid(page: EditorUiState.Page): EditorUiState {
            val state = EditorUiState.create()
            return state.withDraft(state.draft.copy(
                title = "Morgenroutine", estimatedMinutes = 30, intervalDays = 1,
            )).withPage(page, false)
        }
    }
}

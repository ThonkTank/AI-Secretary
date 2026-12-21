package de.thonktank.autosecretary.editor

import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.TaskEditorValidator
import java.time.LocalDate

/** Session-local undo. Only the owner keeps drafts, never the rendered view. */
class TaskEditorEdits {
    private val undo = ArrayDeque<TaskEditorDraft>()
    private var typing: String? = null
    val canUndo get() = undo.isNotEmpty()

    fun clear() {
        undo.clear()
        typing = null
    }

    fun reduce(state: EditorUiState, action: TaskEditorAction, today: LocalDate): TaskEditorStateReducer.Transition {
        if (state.taskId == null || !state.open || state.saving || state.loading ||
            state.conflict != null || state.feedback.prompt != EditorUiState.Prompt.NONE)
            return TaskEditorStateReducer.reduce(state, action, today)

        if (action is TaskEditorAction.Command && action.intent == TaskEditorAction.Intent.UNDO && canUndo) {
            typing = null
            val previous = undo.removeLast()
            // Never reuse an ID addressed by a delayed input from a removed row.
            val restored = state.withDraft(previous.copy(nextDraftIdentity = state.draft.nextDraftIdentity), null)
                .withPage(EditorUiState.Page.SUMMARY, false)
            return TaskEditorStateReducer.Transition(
                TaskEditorStateReducer.liveValidation(restored, TaskEditorValidator().issues(restored, today)))
        }
        val transition = TaskEditorStateReducer.reduce(state, action, today)
        val next = transition.state
        if (state.navigation.addingSteps) {
            if (!next.navigation.addingSteps && undo.lastOrNull()?.snapshot() == next.draft.snapshot())
                undo.removeLast()
            return transition
        }
        val group = when (action) {
            is TaskEditorAction.Title -> "title"
            is TaskEditorAction.Note -> "note"
            is TaskEditorAction.StepChanged -> {
                val before = state.draft.steps.find { it.id == action.stepId }
                val after = next.draft.steps.find { it.id == action.stepId }
                when {
                    before?.text != after?.text -> "title:${action.stepId}"
                    before?.note != after?.note -> "note:${action.stepId}"
                    else -> null
                }
            }
            else -> null
        }
        if (state.draft !== next.draft && (group == null || group != typing) &&
            state.draft.snapshot() != next.draft.snapshot()) {
            if (undo.size == 40) undo.removeFirst()
            undo.addLast(state.draft)
        }
        typing = group
        return transition
    }
}

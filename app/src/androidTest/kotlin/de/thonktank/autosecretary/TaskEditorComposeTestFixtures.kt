package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepActivationKind
import de.thonktank.autosecretary.domain.model.StepPrescription

internal fun taskEditorComposeReferenceState(): EditorUiState {
    val steps = listOf(
        editorStep("step-1", "Dehnen"),
        editorStep("step-2", "Atmen"),
    )
    val state = EditorUiState.create()
    return state.withDraft(state.draft.copy(
        title = "Morgenroutine",
        estimatedMinutes = 30,
        intervalDays = 1,
        note = "ruhig beginnen",
        steps = steps,
        nextDraftIdentity = 3,
    ))
}

private fun editorStep(id: String, text: String) = EditorStepState(
    id, text, StepCadenceMode.ALWAYS, 0, null,
    StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED)

internal fun taskEditorComposeEditReferenceState(): EditorUiState {
    val bundle = taskEditorComposeReferenceState().toBundle()
    bundle.putString("task_id", "task-1")
    return EditorUiState.fromBundle(bundle)
}

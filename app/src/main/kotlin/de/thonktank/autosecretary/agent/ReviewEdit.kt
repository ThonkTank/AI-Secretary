package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.TaskEditorValidator
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind

/** An event is valid only for the precise revision shown to the user. */
class ReviewEdit(private val id: String, private val revision: Int, private val index: Int, private val action: Action) {
    sealed interface Action
    object Toggle : Action
    object KeepBoth : Action
    class Choose(val reference: String) : Action
    class Correct(val draft: TaskEditorDraft) : Action

    fun apply(current: AssistantReview?, inference: AgentInference): AssistantReview {
        require(current != null && current.id == id && current.revision == revision && index in current.rows.indices) {
            "Bitte prüfe die aktuelle Vorschau."
        }
        val row = current.rows[index]
        val changed = when (action) {
            Toggle -> row.copy(selected = !row.selected)
            KeepBoth -> {
                require(row.needsDecision)
                row.copy(allowDuplicate = true)
            }
            is Choose -> return inference.choose(current, index, action.reference)
            is Correct -> {
                require(!row.needsTarget && row.kind != Kind.DELETE)
                val result = row.copy(draft = action.draft, questions = emptyList(),
                    allowDuplicate = row.allowDuplicate && action.draft.title == row.draft.title)
                require(TaskEditorValidator().issues(result.editor(), inference.today()).isEmpty())
                result
            }
        }
        val updated = current.replace(index, changed)
        return if (action is Correct) inference.checkDuplicates(updated) else updated
    }
}

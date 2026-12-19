package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.TaskEditorValidator
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet
import de.thonktank.autosecretary.domain.model.AgentTaskOperation
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind
import de.thonktank.autosecretary.domain.model.TaskId
import java.time.LocalDate

/** Only a reviewed, selected row can produce an executable operation. */
data class ReviewRow(
    val kind: Kind,
    val source: String,
    val draft: TaskEditorDraft,
    val original: TaskEditorDraft? = null,
    val target: String? = null,
    val fingerprint: String? = null,
    val questions: List<String> = emptyList(),
    val selected: Boolean = kind != Kind.DELETE,
    val duplicate: Boolean = false,
    val allowDuplicate: Boolean = false,
    val choices: List<String> = emptyList(),
    val pendingFields: String = "",
) {
    fun editor(): EditorUiState = EditorUiState.review(target, draft, original)
    val needsTarget get() = kind != Kind.CREATE && target == null
    val needsDecision get() = duplicate && !allowDuplicate

    fun ready(day: LocalDate): Boolean = !needsTarget && !needsDecision && questions.isEmpty() &&
        (kind == Kind.DELETE || TaskEditorValidator().issues(editor(), day).isEmpty())

    fun operation(day: LocalDate): AgentTaskOperation {
        require(selected && ready(day)) { "Bitte kläre die offenen Angaben für „${draft.title}“." }
        return when (kind) {
            Kind.CREATE -> AgentTaskOperation.create(draft.definition())
            Kind.UPDATE -> AgentTaskOperation.update(TaskId.of(target), fingerprint, draft.definition())
            Kind.DELETE -> AgentTaskOperation.delete(TaskId.of(target), fingerprint)
        }
    }
}

data class AssistantReview(val id: String, val revision: Int, val rows: List<ReviewRow>) {
    init {
        require(id.isNotBlank() && rows.size in 1..AgentTaskChangeSet.MAX_OPERATIONS) {
            "Bitte teile den Auftrag in Gruppen mit höchstens ${AgentTaskChangeSet.MAX_OPERATIONS} Aufgaben auf."
        }
    }

    fun changeSet(day: LocalDate): AgentTaskChangeSet {
        val selected = rows.filter { it.selected }
        require(selected.isNotEmpty()) { "Bitte mindestens eine Änderung auswählen." }
        return AgentTaskChangeSet(id, "${selected.size} Änderungen", selected.map { it.operation(day) })
    }

    fun message(): String {
        val questions = rows.flatMap { it.questions }.distinct()
        val summary = "${rows.size} Aufgaben · ${rows.sumOf { it.draft.steps.size }} Schritte"
        return if (questions.isEmpty()) "$summary. Bitte prüfe die Vorschau."
        else "$summary. " + questions.take(3).joinToString(" ") +
            if (questions.size > 3) " Weitere Fragen stehen bei den Einträgen." else ""
    }

    fun nextRevision(): AssistantReview = copy(revision = revision + 1)

    fun replace(index: Int, row: ReviewRow): AssistantReview =
        copy(revision = revision + 1, rows = rows.toMutableList().apply { set(index, row) })

    companion object { const val MAX_INPUT = 100_000 }
}

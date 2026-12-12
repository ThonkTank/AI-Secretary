package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.domain.model.FlowTileGraph
import java.util.Collections

/** Complete, immutable input for one open form. Numeric text is parsed only on confirmation. */
sealed interface FlowEditorForm {
    val id: String?

    data class Step(
        override val id: String?,
        val nameText: String,
        val waitInput: FlowWaitInput,
        val daysText: String? = null,
        val position: FlowStepPosition? = null,
    ) : FlowEditorForm {
        companion object {
            fun open(draft: FlowEditorDraft, id: String?): Step {
                val step = id?.let { draft.step(it) }
                val wait = id?.let { draft.waits.getValue(it) } ?: FlowDelayPolicy.fixed(0)
                val days = if (id in draft.graph.roots() || id == null && draft.steps.isEmpty())
                    (step?.intervalDays ?: 1).toString() else null
                return Step(id, step?.text.orEmpty(), FlowWaitInput.fromPolicy(wait), days)
            }
        }
    }

    data class Resource(
        override val id: String?,
        val nameText: String,
        val totalText: String,
    ) : FlowEditorForm

    data class Lease(
        override val id: String?,
        val resourceId: String,
        val quantityText: String,
        val fromStepId: String,
        val toStepId: String,
        val releaseAfterWait: Boolean,
    ) : FlowEditorForm
}

/** A proposal belongs to the step form; it changes the draft only with the other confirmed fields. */
sealed interface FlowStepPosition {
    val label: String

    data class Relative(
        val targetId: String,
        val placement: FlowTileGraph.Placement,
        val branch: Boolean,
        override val label: String,
    ) : FlowStepPosition

    data class Join(val targetId: String, override val label: String) : FlowStepPosition

    class After(parents: List<String>, override val label: String) : FlowStepPosition {
        // A caller may keep and mutate its list after a checkpoint has been queued.
        val parents: List<String> = Collections.unmodifiableList(ArrayList(parents))

        override fun equals(other: Any?): Boolean =
            other is After && parents == other.parents && label == other.label

        override fun hashCode(): Int = 31 * parents.hashCode() + label.hashCode()
        override fun toString(): String = "After(parents=$parents, label=$label)"
    }

    fun applyTo(graph: FlowTileGraph, source: String): FlowTileGraph = when (this) {
        is Relative -> graph.place(source, targetId, placement, branch)
        is Join -> graph.join(listOf(source), targetId)
        is After -> graph.after(source, graph.stepIds.filter { it in parents })
    }
}

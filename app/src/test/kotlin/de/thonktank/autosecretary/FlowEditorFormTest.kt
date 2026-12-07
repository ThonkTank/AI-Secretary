package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowTileGraph
import org.junit.Assert.*
import org.junit.Test

/** Proposal values need neither a ViewModel nor an Android host. */
class FlowEditorFormTest {
    @Test fun predecessorSelectionFreezesItsInputAndChangesOnlyTheProposedGraph() {
        val graph = FlowTileGraph(listOf("a", "b", "c", "d"),
            listOf("a" to "b", "a" to "c", "b" to "d", "c" to "d")
                .map { FlowTileGraph.Link(it.first, it.second) })
        val input = mutableListOf("b")
        val proposal = FlowStepPosition.After(input, "Nach B")
        input += "c"
        assertEquals(listOf("b"), proposal.parents)
        assertThrows(UnsupportedOperationException::class.java) {
            (proposal.parents as MutableList<String>).add("c")
        }
        assertEquals(listOf("b"), proposal.applyTo(graph, "d").predecessors("d"))
        assertEquals(listOf("b", "c"), graph.predecessors("d"))
    }

    @Test fun joinProposalConnectsTheSelectedSourceToItsSharedSuccessor() {
        val graph = FlowTileGraph(listOf("a", "b", "c"), listOf(FlowTileGraph.Link("a", "b")))
        val changed = FlowStepPosition.Join("b", "Gemeinsamer Folgeschritt").applyTo(graph, "c")
        assertEquals(setOf("a", "c"), changed.predecessors("b").toSet())
        assertEquals(listOf("a"), graph.predecessors("b"))
    }

    @Test fun relativeProposalRetainsItsBranchScopeAndPlacement() {
        val graph = FlowTileGraph(listOf("a", "b", "c", "x"),
            listOf(FlowTileGraph.Link("a", "b"), FlowTileGraph.Link("b", "c")))
        val changed = FlowStepPosition.Relative("x", FlowTileGraph.Placement.AFTER, true, "Nach X")
            .applyTo(graph, "a")
        assertEquals(listOf("x"), changed.predecessors("a"))
        assertEquals(listOf("a"), changed.predecessors("b"))
        assertEquals(listOf("b"), changed.predecessors("c"))
        assertEquals(listOf("a", "x"), graph.roots())
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import de.thonktank.autosecretary.domain.model.FlowDefinitionException;
import de.thonktank.autosecretary.domain.model.FlowTileGraph;
import de.thonktank.autosecretary.domain.model.FlowTileGraph.Link;
import de.thonktank.autosecretary.domain.model.FlowTileGraph.Placement;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public final class FlowTileGraphTest {
    @Test public void newlyReadyTileCanOvertakeAnAlreadyReadyLaterTile() {
        FlowTileGraph graph = new FlowTileGraph(Arrays.asList("z", "start", "a", "end"),
                Arrays.asList(link("start", "z"), link("a", "end"), link("z", "end")));
        assertEquals(Arrays.asList("start", "a"), graph.roots());
        assertEquals(Arrays.asList("start", "z", "a", "end"), graph.topologicalOrder());
        assertTrue(graph.isRoot("start"));
        assertTrue(graph.isRoot("a"));
        assertFalse(graph.isRoot("z"));
        assertFalse(graph.isRoot("removed"));
        assertFalse(graph.isRoot(null));
    }

    @Test public void orderAndStartsAreImmutableAndBelongToOneGraphVersion() {
        FlowTileGraph graph = new FlowTileGraph(Arrays.asList("a", "b"), Collections.emptyList());
        FlowTileGraph joined = graph.join(Collections.singletonList("b"), "a");
        assertThrows(UnsupportedOperationException.class, () -> graph.roots().clear());
        assertThrows(UnsupportedOperationException.class, () -> graph.topologicalOrder().clear());
        assertEquals(Arrays.asList("a", "b"), graph.roots());
        assertEquals(Arrays.asList("a", "b"), graph.topologicalOrder());
        assertEquals(Collections.singletonList("b"), joined.roots());
        assertEquals(Arrays.asList("b", "a"), joined.topologicalOrder());
        assertFalse(joined.isRoot("a"));
    }

    @Test public void alternativeLaundryStartsDoNotBecomeJoinRequirements() {
        FlowTileGraph graph = new FlowTileGraph(Arrays.asList("b", "w", "h", "a", "p"),
                Arrays.asList(link("b", "h"), link("w", "h"), link("h", "a"), link("a", "p")));
        FlowTileGraph run = graph.reachableFrom("b");
        assertEquals(Arrays.asList("b", "h", "a", "p"), run.topologicalOrder());
        assertEquals(Collections.singletonList("b"), run.predecessors("h"));
        assertEquals(Arrays.asList("b", "w"), graph.predecessors("h"));
    }

    @Test public void unequalParallelBranchesKeepBothJoinPredecessors() {
        FlowTileGraph graph = dinner();
        assertEquals(Arrays.asList("b", "d"), graph.predecessors("s"));
        assertEquals(Arrays.asList("v", "k", "d", "b", "s"), graph.topologicalOrder());
        assertEquals(new java.util.LinkedHashSet<>(Arrays.asList("k", "b")), graph.branchFrom("k"));
        assertFalse(graph.branchFrom("k").contains("s"));
    }

    @Test public void lateralPlacementKeepsTheExistingCommonContinuation() {
        FlowTileGraph original = new FlowTileGraph(Arrays.asList("a", "b", "c", "new"),
                Arrays.asList(link("a", "b"), link("b", "c")));
        FlowTileGraph proposal = original.place("new", "b", Placement.RIGHT, false);
        assertEquals(Collections.singletonList("a"), proposal.predecessors("new"));
        assertEquals(Collections.singletonList("c"), proposal.successors("new"));
        assertEquals(Arrays.asList("b", "new"), proposal.predecessors("c"));
        assertTrue(original.predecessors("new").isEmpty());
        FlowTileGraph joined = proposal.join(Collections.singletonList("new"), "c");
        assertEquals(Arrays.asList("b", "new"), joined.predecessors("c"));
        assertEquals(original.stepIds.size(), joined.stepIds.size());
    }

    @Test public void resizingReleasesALaneUntilTheNextSharedContinuationAndCanBeReversed() {
        FlowTileGraph common = new FlowTileGraph(Arrays.asList("a", "b", "c", "d", "e"),
                Arrays.asList(link("a", "b"), link("a", "c"), link("b", "d"),
                        link("c", "d"), link("d", "e")));
        FlowTileGraph narrow = common.after("d", Collections.singletonList("b"));
        assertEquals(Collections.singletonList("b"), narrow.predecessors("d"));
        assertEquals(Arrays.asList("d", "c"), narrow.predecessors("e"));
        assertFalse(narrow.reaches("c", "d"));
        FlowTileGraph wide = narrow.after("d", Arrays.asList("b", "c"));
        assertEquals(new java.util.HashSet<>(common.links), new java.util.HashSet<>(wide.links));
        assertEquals(common.stepIds, wide.stepIds);
        assertThrows(FlowDefinitionException.class, () -> common.after("d", Collections.singletonList("e")));
        assertThrows(FlowDefinitionException.class, () -> common.after("d", Collections.emptyList()));
    }

    @Test public void newStepsAppendBelowAllOpenLanesAndLateralOrderIsDirectional() {
        FlowTileGraph g = new FlowTileGraph(Arrays.asList("a", "b", "c"),
                Collections.singletonList(link("a", "b")));
        FlowTileGraph appended = g.append("end");
        assertEquals(Arrays.asList("b", "c"), appended.predecessors("end"));
        assertEquals(Arrays.asList("a", "c"), appended.roots());
        assertEquals(Arrays.asList("a", "c", "b"), g.place("c", "b", Placement.LEFT, false).stepIds);
        assertEquals(Arrays.asList("a", "b", "c"), g.place("c", "b", Placement.RIGHT, false).stepIds);
    }

    @Test public void expandingIntoAnotherLaneKeepsBothExistingContinuationsBelowTheTile() {
        FlowTileGraph g = new FlowTileGraph(Arrays.asList("a", "b", "c", "d", "e", "f"),
                Arrays.asList(link("a", "b"), link("a", "c"), link("b", "d"),
                        link("d", "e"), link("c", "f")));
        FlowTileGraph wide = g.after("d", Arrays.asList("b", "c"));
        assertEquals(Arrays.asList("b", "c"), wide.predecessors("d"));
        assertEquals(Collections.singletonList("d"), wide.predecessors("e"));
        assertEquals(Collections.singletonList("d"), wide.predecessors("f"));
        assertEquals(g.stepIds, wide.stepIds);
    }

    @Test public void insertionBeforeAndAfterPreservesAllIdentities() {
        FlowTileGraph g = new FlowTileGraph(Arrays.asList("a", "b", "x"),
                Collections.singletonList(link("a", "b")));
        FlowTileGraph before = g.place("x", "b", Placement.BEFORE, false);
        FlowTileGraph after = g.place("x", "a", Placement.AFTER, false);
        assertEquals(Arrays.asList("a", "x", "b"), before.topologicalOrder());
        assertEquals(before.topologicalOrder(), after.topologicalOrder());
        assertEquals(Arrays.asList(link("a", "x"), link("x", "b")), before.links);
    }

    @Test public void movingAJoinKeepsExistingPathsAndSkipsRedundantBridgesInOrder() {
        var graph = new FlowTileGraph(Arrays.asList("a", "b", "join", "x", "y", "z", "target"),
                Arrays.asList(link("a", "join"), link("b", "join"), link("b", "a"),
                        link("join", "x"), link("join", "y"), link("join", "z"),
                        link("x", "y"), link("b", "z")));
        var moved = graph.place("join", "target", Placement.AFTER, false);
        assertEquals(Arrays.asList(link("b", "a"), link("x", "y"), link("b", "z"),
                link("a", "x"), link("a", "z"), link("target", "join")), moved.links);
        assertEquals(java.util.Set.of("b", "a", "x", "y", "z"), moved.reachableIds("b"));
        assertThrows(UnsupportedOperationException.class, () -> moved.reachableIds("b").clear());
        assertThrows(FlowDefinitionException.class, () -> moved.reachableIds("missing"));
    }

    @Test public void movingBranchDoesNotMoveItsJoin() {
        FlowTileGraph result = dinner().place("k", "d", Placement.AFTER, true);
        assertEquals(Collections.singletonList("d"), result.predecessors("k"));
        assertEquals(Collections.singletonList("k"), result.predecessors("b"));
        assertEquals(Collections.singletonList("b"), result.predecessors("s"));
    }

    @Test public void cyclesDuplicateEdgesAndForeignTargetsAreRejected() {
        assertThrows(FlowDefinitionException.class, () -> dinner().join(Collections.singletonList("s"), "v"));
        assertThrows(FlowDefinitionException.class, () -> dinner().place("k", "b", Placement.RIGHT, true));
        assertThrows(FlowDefinitionException.class, () -> new FlowTileGraph(Arrays.asList("a", "a"), Collections.emptyList()));
        assertThrows(FlowDefinitionException.class, () -> new FlowTileGraph(Arrays.asList("a", "b"), Arrays.asList(link("a", "b"), link("a", "b"))));
        assertThrows(FlowDefinitionException.class, () -> dinner().join(Collections.singletonList("missing"), "s"));
    }

    private static Link link(String a, String b) { return new Link(a, b); }
    private static FlowTileGraph dinner() {
        return new FlowTileGraph(Arrays.asList("v", "k", "d", "b", "s"), Arrays.asList(
                link("v", "k"), link("v", "d"), link("k", "b"), link("b", "s"), link("d", "s")));
    }
}

package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.model.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class FlowGraphBaselineTest {
    private static final TaskId ID = TaskId.of("flow");
    private static final StepPrescription NONE = StepPrescription.forAmount(StepAmount.none());

    @Test public void notesPrescriptionsAndRememberedWaitsAreNotEditorConflicts() {
        TaskStepTemplate before = step("Start", NONE, "", 0);
        TaskStepTemplate after = step("Start", StepPrescription.forAmount(StepAmount.repetitions(5)), "New note", 0);
        var first = baseline(before, FlowDelayPolicy.rememberLast(100));
        var later = baseline(after, FlowDelayPolicy.rememberLast(100).remember(500));
        assertEquals(first, later);
        assertNotEquals(first, baseline(after, FlowDelayPolicy.rememberLast(200)));
        assertNotEquals(first, baseline(step("New title", NONE, "", 0), FlowDelayPolicy.rememberLast(100)));
        assertNotEquals(first, baseline(step("Start", NONE, "", 2), FlowDelayPolicy.rememberLast(100)));
    }

    @Test public void desiredPersistentIdentitiesMatchLiveWhileNewStepsRequireTheirReceipt() {
        var step = step("Start", NONE, "", 0);
        var graph = definition(step, FlowDelayPolicy.fixed(100));
        var edit = new FlowGraphEdit(ID, "Flow", graph.graph, List.of(step.definition()),
                Map.of("a", FlowDelayPolicy.fixed(100)), List.of(), List.of());
        assertEquals(FlowGraphBaseline.definition(task(), List.of(step), graph), FlowGraphBaseline.desired(edit));
        var added = new TaskStepDefinition(null, 0, "Start", 0, 0, NONE, "", StepActivationKind.SCHEDULED);
        var newEdit = new FlowGraphEdit(ID, "Flow", graph.graph, List.of(added), edit.waits, List.of(), List.of());
        assertNull(FlowGraphBaseline.desired(newEdit));
    }

    @Test public void storageOrderingOfEdgesAndLeasesDoesNotCauseAConflict() {
        var root = step("Start", NONE, "", 0);
        var left = new TaskStepTemplate("b", ID, 1, "Left", 0, 0, NONE, "", StepActivationKind.FOLLOW_UP);
        var right = new TaskStepTemplate("c", ID, 2, "Right", 0, 0, NONE, "", StepActivationKind.FOLLOW_UP);
        var steps = List.of(root, left, right);
        var ab = new FlowTileGraph.Link("a", "b");
        var ac = new FlowTileGraph.Link("a", "c");
        var nodes = steps.stream().map(step -> new FlowGraphDefinition.Node(step.id, step.text,
                step.prescription, step.note, FlowDelayPolicy.fixed(0))).toList();
        var firstLease = new FlowGraphDefinition.Lease("one", "rack", "a", "b", 1, false);
        var secondLease = new FlowGraphDefinition.Lease("two", "rack", "a", "c", 1, true);
        var first = new FlowGraphDefinition(ID, new FlowTileGraph(List.of("a", "b", "c"), List.of(ab, ac)),
                nodes, List.of(firstLease, secondLease));
        var second = new FlowGraphDefinition(ID, new FlowTileGraph(List.of("a", "b", "c"), List.of(ac, ab)),
                nodes, List.of(secondLease, firstLease));
        String observed = FlowGraphBaseline.definition(task(), steps, first);
        assertEquals(observed, FlowGraphBaseline.definition(task(), steps, second));
        var edit = new FlowGraphEdit(ID, "Flow", second.graph, steps.stream().map(TaskStepTemplate::definition).toList(),
                Map.of("a", FlowDelayPolicy.fixed(0), "b", FlowDelayPolicy.fixed(0), "c", FlowDelayPolicy.fixed(0)),
                List.of(new FlowGraphEdit.Resource("rack", "rack", "Rack", 2, false)),
                List.of(new FlowGraphEdit.Binding(new FlowGraphEdit.Lease("two", "two", "rack", "a", "c", 1), true),
                        new FlowGraphEdit.Binding(new FlowGraphEdit.Lease("one", "one", "rack", "a", "b", 1), false)));
        assertEquals(observed, FlowGraphBaseline.desired(edit));
    }

    @Test public void creationStillCapturesAnImmutableSharedResourceCatalog() {
        var resources = new ArrayList<>(List.of(new CapacityResource("rack", "Rack", 1)));
        var baseline = FlowGraphBaseline.capture(null, List.of(), null, resources);
        resources.clear();
        assertNull(baseline.definition);
        assertEquals(1, baseline.resources.get("rack").capacity);
        assertThrows(UnsupportedOperationException.class, () -> baseline.resources.clear());
    }

    private static FlowGraphBaseline baseline(TaskStepTemplate step, FlowDelayPolicy wait) {
        return FlowGraphBaseline.capture(task(), List.of(step), definition(step, wait), List.of());
    }

    private static FlowGraphDefinition definition(TaskStepTemplate step, FlowDelayPolicy wait) {
        var node = new FlowGraphDefinition.Node(step.id, step.text, step.prescription, step.note, wait);
        return new FlowGraphDefinition(ID, new FlowTileGraph(List.of(step.id), List.of()), List.of(node), List.of());
    }

    private static TaskStepTemplate step(String text, StepPrescription prescription, String note, int days) {
        return new TaskStepTemplate("a", ID, 0, text, 0, days, prescription, note, StepActivationKind.SCHEDULED);
    }

    private static Task task() {
        var calendar = new TaskCalendar(ID, TaskKind.FLOW, Recurrence.DAILY, 1, 0, null, null,
                TaskBoundKind.FOREVER, null, null, null, MissedOccurrenceMode.COLLAPSE);
        return new Task(calendar, "Flow", false, "", false, false, null, null, 0, false, null, null, "", TaskPriority.NORMAL);
    }
}

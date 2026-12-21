package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowGraphEdit;
import de.thonktank.autosecretary.domain.model.FlowTileGraph;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

final class LaundryFlowFixture {
    static FlowGraphEdit graph(Task task, List<TaskStepDefinition> steps, int dryingCapacity, RoomRepositoryFixture repository) {
        var links = new ArrayList<FlowTileGraph.Link>();
        var waits = new LinkedHashMap<String, FlowDelayPolicy>();
        var bindings = new ArrayList<FlowGraphEdit.Binding>();
        for (String seed : List.of("colors", "whites", "sheets", "towels")) {
            links.add(new FlowTileGraph.Link(seed, "hang"));
            waits.put(seed, FlowDelayPolicy.rememberLast(7_200_000L));
            bindings.add(binding("washer", seed, "hang"));
            bindings.add(binding("dry", seed, "take-down"));
        }
        links.add(new FlowTileGraph.Link("hang", "take-down"));
        links.add(new FlowTileGraph.Link("take-down", "put-away"));
        waits.put("hang", FlowDelayPolicy.rememberLast(86_400_000L));
        waits.put("take-down", FlowDelayPolicy.fixed(0));
        waits.put("put-away", FlowDelayPolicy.fixed(0));
        return new FlowGraphEdit(task.id, task.title,
                new FlowTileGraph(steps.stream().map(step -> step.id).toList(), links),
                steps, waits, List.of(new FlowGraphEdit.Resource("washer", null, "Waschmaschine", 1, true),
                        new FlowGraphEdit.Resource("dry", null, "Trockenplatz", dryingCapacity, true)), bindings,
                de.thonktank.autosecretary.domain.model.FlowGraphBaseline.capture(task,
                        repository.stepTemplates.templates(task.id), null, repository.capacities.capacityResources()));
    }

    private static FlowGraphEdit.Binding binding(String resource, String acquire, String release) {
        return new FlowGraphEdit.Binding(new FlowGraphEdit.Lease(resource + "-" + acquire, null,
                resource, acquire, release, 1), false);
    }
}

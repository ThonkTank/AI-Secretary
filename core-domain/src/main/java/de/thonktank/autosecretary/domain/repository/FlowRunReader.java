package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read within the caller's transaction. Visibility never determines capacity usage. */
public interface FlowRunReader {
    /** Active runs with a performed start and a live task, in queue order. */
    List<FlowRunSummary> visibleRuns();
    /** Reserved and active units of all active runs, including hidden ones. */
    Map<String, Long> activeUnitsFor(Set<String> resourceIds);
}

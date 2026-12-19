package de.thonktank.autosecretary.domain.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** One acquisition step takes all its bindings together, even across different release points. */
public final class FlowStepDemand {
    private final Map<String, Long> units = new HashMap<>();

    /** The running total identifies the first binding that exceeds a resource's capacity. */
    public long add(String resourceId, int count) {
        if (count < 1) throw new IllegalArgumentException("Positive units required");
        return units.merge(resourceId, (long) count, Math::addExact);
    }

    public Map<String, Long> units() {
        return Collections.unmodifiableMap(units);
    }
}

package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import java.util.List;
import java.util.Set;

/** Live limits for the resources referenced by a run or a proposed start. */
public interface CapacityReader {
    List<CapacityResource> capacityResourcesFor(Set<String> ids);
}

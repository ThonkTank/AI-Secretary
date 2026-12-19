package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared editor catalog. Name checks and changes belong to the enclosing graph save. */
public interface CapacityCatalog extends CapacityReader {
    List<CapacityResource> capacityResources();
    /** Normalized name to current resource ID. */
    Map<String, String> nameOwners(Set<String> normalizedNames);
    void save(List<Change> changes);

    final class Change {
        public final CapacityResource before;
        public final CapacityResource after;

        public Change(CapacityResource before, CapacityResource after) {
            if (before != null && !before.id.equals(after.id))
                throw new IllegalArgumentException("A resource cannot change identity");
            this.before = before;
            this.after = after;
        }
    }
}

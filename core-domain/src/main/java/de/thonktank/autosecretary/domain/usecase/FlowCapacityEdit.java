package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.FlowGraphEdit;
import de.thonktank.autosecretary.domain.model.FlowGraphEditProblem;
import de.thonktank.autosecretary.domain.repository.CapacityCatalog;

import java.util.*;

/** Merge edited resources with the live limits required by this graph's bindings. */
final class FlowCapacityEdit {
    static Map<String, CapacityResource> save(FlowGraphEdit edit, CapacityCatalog catalog, IdGenerator ids) {
        Set<String> used = new HashSet<>();
        for (var binding : edit.bindings) used.add(binding.lease.resourceKey);
        Set<String> required = new HashSet<>();
        for (var draft : edit.resources)
            if (draft.persistedId != null && (draft.changed || used.contains(draft.key)))
                required.add(draft.persistedId);

        Map<String, CapacityResource> live = new HashMap<>();
        for (var resource : catalog.capacityResourcesFor(required)) live.put(resource.id, resource);
        Map<String, CapacityResource> resolved = new HashMap<>();
        List<CapacityCatalog.Change> changes = new ArrayList<>();
        Map<String, FlowGraphEdit.Resource> claimed = new LinkedHashMap<>();
        Set<String> released = new HashSet<>();
        for (var draft : edit.resources) {
            if (draft.persistedId != null && !required.contains(draft.persistedId)) continue;
            var old = live.get(draft.persistedId);
            if (draft.persistedId != null && old == null)
                throw new FlowGraphEditProblem("resource", draft.key, "Kapazität existiert nicht mehr: " + draft.name);
            if (draft.changed && draft.persistedId != null) {
                CapacityResource original = edit.baseline == null ? null : edit.baseline.resources.get(draft.persistedId);
                CapacityResource desired = new CapacityResource(draft.persistedId, draft.name, draft.capacity);
                if (original == null || (!old.equals(original) && !old.equals(desired)))
                    throw new FlowGraphEditProblem("conflict", draft.key,
                            "Die Kapazität wurde inzwischen geändert oder ihr Ausgangsstand fehlt. "
                                    + "Deine Eingaben bleiben erhalten. Bitte schließen und den Ablauf erneut öffnen.");
            }
            CapacityResource value = old;
            if (old == null || draft.changed)
                value = new CapacityResource(old == null ? ids.nextId() : old.id, draft.name, draft.capacity);
            resolved.put(draft.key, value);
            if (value.equals(old)) continue;
            changes.add(new CapacityCatalog.Change(old, value));
            if (old != null && old.normalizedName.equals(value.normalizedName)) continue;
            if (old != null) released.add(old.id);
            if (claimed.put(value.normalizedName, draft) != null) throw duplicate(draft);
        }
        // Validate the final assignment, including swaps and names taken since the editor opened.
        catalog.nameOwners(claimed.keySet()).forEach((name, owner) -> {
            if (!released.contains(owner)) throw duplicate(claimed.get(name));
        });
        if (!changes.isEmpty()) catalog.save(changes);
        return resolved;
    }

    private static FlowGraphEditProblem duplicate(FlowGraphEdit.Resource draft) {
        return new FlowGraphEditProblem("resource", draft.key, "Kapazitätsname existiert bereits: " + draft.name);
    }
}

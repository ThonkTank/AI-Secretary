package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.repository.CapacityCatalog;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RoomCapacityCatalog implements CapacityCatalog {
    private final AppDatabase database;
    private final CapacityDao dao;
    private final RoomIdQueries queries;
    private final FlowEntityMapper mapper = new FlowEntityMapper();

    public RoomCapacityCatalog(AppDatabase database) {
        this.database = database;
        dao = database.capacities();
        queries = new RoomIdQueries(database);
    }

    @Override public List<CapacityResource> capacityResources() {
        return map(dao.all());
    }

    @Override public List<CapacityResource> capacityResourcesFor(Set<String> ids) {
        return map(queries.byId(new ArrayList<>(ids), dao::byId));
    }

    @Override public Map<String, String> nameOwners(Set<String> normalizedNames) {
        Map<String, String> owners = new LinkedHashMap<>();
        for (var row : queries.byId(new ArrayList<>(normalizedNames), dao::byName))
            owners.put(row.normalizedName, row.id);
        return owners;
    }

    private List<CapacityResource> map(List<CapacityResourceEntity> rows) {
        List<CapacityResource> result = new ArrayList<>(rows.size());
        for (var row : rows) result.add(mapper.toDomain(row));
        return result;
    }

    @Override public void save(List<Change> changes) {
        if (!database.inTransaction()) throw new IllegalStateException("Capacity edits require a graph transaction");
        Set<String> names = new HashSet<>();
        List<CapacityResourceEntity> added = new ArrayList<>(), updated = new ArrayList<>();
        for (var change : changes) {
            names.add(change.after.normalizedName);
            if (change.before == null) added.add(mapper.toEntity(change.after));
            else updated.add(mapper.toEntity(change.after));
        }
        // SQLite checks uniqueness per row. Only stage a key another resource takes over.
        for (var change : changes) {
            var old = change.before;
            if (old == null || old.normalizedName.equals(change.after.normalizedName)
                    || !names.contains(old.normalizedName)) continue;
            if (dao.releaseName(old.id, old.normalizedName, "flow-edit-" + UUID.randomUUID()) != 1)
                throw new IllegalStateException("Capacity name changed during save");
        }
        if (!updated.isEmpty() && dao.update(updated) != updated.size())
            throw new IllegalStateException("Capacity disappeared during save");
        if (!added.isEmpty()) dao.insert(added);
    }
}

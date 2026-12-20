package de.thonktank.autosecretary.domain.schedule;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.DefinitionCatalog;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Append positions for one ordered definition batch, inside its write transaction.
 * Read each tail at its first append, after any earlier removals. Each definition
 * occurs once, so no later change can remove a position appended by this batch.
 */
public final class DefinitionOrder {
    private final DefinitionCatalog catalog;
    private final IdGenerator ids;
    private final Map<TaskSlot, Long> tails = new EnumMap<>(TaskSlot.class);
    private Long catalogTail;

    public DefinitionOrder(DefinitionCatalog catalog, IdGenerator ids) {
        this.catalog = catalog;
        this.ids = ids;
    }

    public long appendTask() {
        catalogTail = TaskOrdering.nextCatalogOrder(catalogTail == null ? catalog.maxCatalogOrder() : catalogTail);
        return catalogTail;
    }

    private long appendSlot(TaskSlot slot) {
        long next = TaskSchedule.nextOrder(tails.computeIfAbsent(slot, catalog::maxScheduleOrder));
        tails.put(slot, next);
        return next;
    }

    /** Uses the task snapshot already read in the caller's create/edit transaction. */
    public void sync(TaskId id, List<TaskScheduleEntry> current, TaskDefinition definition) {
        Map<TaskSlot, TaskScheduleEntry> existing = new EnumMap<>(TaskSlot.class);
        for (TaskScheduleEntry entry : current) {
            if (!entry.taskId.equals(id)) throw new IllegalArgumentException("Foreign placement");
            existing.put(entry.slot, entry);
        }
        List<TaskScheduleEntry> additions = new ArrayList<>();
        for (TaskSlot slot : TaskSchedule.desiredSlots(definition)) {
            if (existing.remove(slot) == null)
                additions.add(new TaskScheduleEntry(ids.nextId(), id, slot, appendSlot(slot)));
        }
        for (TaskScheduleEntry removed : existing.values())
            catalog.deleteScheduleEntry(removed.id);
        if (!additions.isEmpty()) catalog.insertScheduleEntries(additions);
    }
}

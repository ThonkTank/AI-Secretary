package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.RewardRepository;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Resolves attendance obligations independently from the points awarded for that attendance. */
final class ComboObligationResolver {
    private final RewardRepository repository;
    private final Map<String, Occurrence> origins = new HashMap<>();

    ComboObligationResolver(RewardRepository repository) {
        this.repository = repository;
    }

    void load(List<String> ids) {
        if (ids.isEmpty()) return;
        for (String id : ids) origins.put(id, null);
        origins.putAll(repository.scheduledOrigins(ids));
    }

    void resolve(String ownerId, Task task, Occurrence occurrence, LocalDate date) {
        resolve(Collections.singletonList(ownerId), task, occurrence, date);
    }

    void resolve(List<String> owners, Task task, Occurrence occurrence, LocalDate date) {
        if (owners.isEmpty() || task == null || occurrence == null) return;
        Occurrence source = scheduledSource(occurrence);
        if (source == null) return;
        // A second result for A must never consume the next open date B.
        TaskSlot collapseSlot = task.calendar.missedOccurrenceMode == MissedOccurrenceMode.COLLAPSE
                ? source.scheduledSlot() : null;
        repository.resolveAssignedObligations(owners, source.id, collapseSlot, date);
    }

    void reopen(String ownerId, Occurrence occurrence, LocalDate date) {
        Occurrence source = scheduledSource(occurrence);
        if (source == null) return;
        repository.reopenObligations(ownerId, source.id, date);
    }

    /** ACCUMULATE carries copy the due date and explicitly identify their predecessor. */
    private Occurrence scheduledSource(Occurrence current) {
        if (current == null) return null;
        if (current.carriedFromId() == null) return current;
        if (!origins.containsKey(current.id)) load(Collections.singletonList(current.id));
        return origins.get(current.id);
    }
}

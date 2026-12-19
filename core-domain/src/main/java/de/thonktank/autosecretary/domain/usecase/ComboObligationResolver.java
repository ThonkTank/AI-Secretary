package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/** Resolves attendance obligations independently from the points awarded for that attendance. */
final class ComboObligationResolver {
    private final TodayRepository repository;

    ComboObligationResolver(TodayRepository repository) {
        this.repository = repository;
    }

    void resolve(String ownerId, Task task, Occurrence occurrence, LocalDate date) {
        resolve(Collections.singletonList(ownerId), task, occurrence, date);
    }

    void resolve(List<String> owners, Task task, Occurrence occurrence, LocalDate date) {
        if (owners.isEmpty() || task == null || occurrence == null) return;
        Occurrence source = scheduledSource(occurrence);
        if (source == null) return;
        // A second result for A must never consume the next open date B.
        TaskSlot collapseSlot = task.missedOccurrenceMode == MissedOccurrenceMode.COLLAPSE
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
        String predecessor = current.carriedFromId();
        return predecessor == null ? current
                : repository.carrySource(predecessor, current.taskId, current.scheduledOn);
    }
}

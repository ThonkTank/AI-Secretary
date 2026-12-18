package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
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
        for (ComboObligation value : repository.openAssignedObligations(owners, source.id, collapseSlot))
            repository.updateComboObligation(value.resolve(date));
    }

    void reopen(String ownerId, Occurrence occurrence, LocalDate date) {
        Occurrence source = scheduledSource(occurrence);
        if (source == null) return;
        for (ComboObligation value : repository.resolvedComboObligations(ownerId, source.id, date))
            repository.updateComboObligation(value.reopen());
    }

    /** ACCUMULATE carries copy the due date and explicitly identify their predecessor. */
    private Occurrence scheduledSource(Occurrence current) {
        if (current == null || current.carriedFromId() == null) return current;
        var seen = new HashSet<String>();
        while (current.carriedFromId() != null) {
            if (!seen.add(current.id)) return null;
            Occurrence prior = repository.findOccurrence(current.carriedFromId());
            if (prior == null || !prior.taskId.equals(current.taskId)
                    || !prior.scheduledOn.equals(current.scheduledOn)) return null;
            current = prior;
        }
        return current;
    }
}

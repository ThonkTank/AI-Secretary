package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/** Resolves attendance obligations independently from the points awarded for that attendance. */
final class ComboObligationResolver {
    private final TodayRepository repository;

    ComboObligationResolver(TodayRepository repository) {
        this.repository = repository;
    }

    void resolve(String ownerId, Task task, Occurrence occurrence, LocalDate date) {
        if (task == null || occurrence == null) return;
        List<ComboObligation> matches = repository.openComboObligations(ownerId, occurrence.slot);
        if (matches.isEmpty()) return;
        if (task.missedOccurrenceMode == MissedOccurrenceMode.ACCUMULATE) {
            // Prefer this execution's obligation, then the oldest matching scheduled date.
            ComboObligation selected = matches.stream().min(Comparator
                    .comparing((ComboObligation value) -> !value.occurrenceId.equals(occurrence.id))
                    .thenComparing(value -> value.scheduledOn)
                    .thenComparing(value -> value.id)).get();
            repository.updateComboObligation(selected.resolve(date));
            return;
        }
        for (ComboObligation value : matches)
            repository.updateComboObligation(value.resolve(date));
    }

    void reopen(String ownerId, Occurrence occurrence, LocalDate date) {
        if (occurrence == null) return;
        for (ComboObligation value : repository.resolvedComboObligations(
                ownerId, occurrence.slot, occurrence.id, date))
            repository.updateComboObligation(value.reopen());
    }
}

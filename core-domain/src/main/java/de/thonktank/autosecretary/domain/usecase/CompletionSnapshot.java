package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One consistent execution and its effective balance, valid only inside the owning transaction. */
final class CompletionSnapshot {
    final Occurrence occurrence;
    final Task task;
    final LocalDate day;
    final List<OccurrenceStep> steps;
    final RewardLedger ledger;

    CompletionSnapshot(Occurrence occurrence, Task task, LocalDate day,
                       List<OccurrenceStep> steps, RewardLedger ledger) {
        if (task != null && !task.id.equals(occurrence.taskId))
            throw new IllegalArgumentException("Task does not own this execution");
        for (OccurrenceStep step : steps)
            if (!occurrence.id.equals(step.occurrenceId))
                throw new IllegalArgumentException("Step does not belong to this execution");
        this.occurrence = occurrence;
        this.task = task;
        this.day = day;
        this.ledger = ledger;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
    }
}

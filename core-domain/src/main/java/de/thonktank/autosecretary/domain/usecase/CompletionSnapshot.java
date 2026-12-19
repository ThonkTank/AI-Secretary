package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.Task;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One consistent execution and its effective balance, valid only inside the owning transaction. */
abstract class CompletionSnapshot {
    final Occurrence occurrence;
    final Task task;
    final LocalDate day;
    final List<OccurrenceStep> steps;

    private CompletionSnapshot(Occurrence occurrence, Task task, LocalDate day, List<OccurrenceStep> steps) {
        if (task != null && !task.id.equals(occurrence.taskId))
            throw new IllegalArgumentException("Task does not own this execution");
        for (OccurrenceStep step : steps)
            if (!occurrence.id.equals(step.occurrenceId))
                throw new IllegalArgumentException("Step does not belong to this execution");
        this.occurrence = occurrence;
        this.task = task;
        this.day = day;
        this.steps = Collections.unmodifiableList(new ArrayList<>(steps));
    }

    /** Only commands that can post step rewards require per-step balances. */
    static final class Before extends CompletionSnapshot {
        final RewardLedger ledger;

        Before(Occurrence occurrence, Task task, LocalDate day, List<OccurrenceStep> steps, RewardLedger ledger) {
            super(occurrence, task, day, steps);
            this.ledger = ledger;
        }
    }

    /** Final step state and the postings made by this command, ready for harvest. */
    static final class Result extends CompletionSnapshot {
        final List<RewardBooking> bookings;
        final RewardLedger.HarvestBalance balance;

        Result(Before before, List<OccurrenceStep> steps, List<RewardBooking> bookings) {
            super(before.occurrence, before.task, before.day, steps);
            this.bookings = Collections.unmodifiableList(bookings);
            this.balance = before.ledger.afterSteps(occurrence.id, bookings);
        }

        Result(Occurrence occurrence, Task task, LocalDate day, List<OccurrenceStep> steps,
               RewardLedger.HarvestBalance balance) {
            super(occurrence, task, day, steps);
            this.bookings = Collections.emptyList();
            this.balance = balance;
        }
    }
}

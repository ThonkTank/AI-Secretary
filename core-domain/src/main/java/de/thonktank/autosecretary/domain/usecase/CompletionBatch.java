package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.CompletionCatalog;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceRepository;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;
import de.thonktank.autosecretary.domain.today.DayResumptions.Holds;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** A single command or day settlement. Post in execution order, project once from final rows. */
final class CompletionBatch {
    private final OccurrenceRepository today;
    private final ExecutionStepRepository steps;
    private final CompletionStateMachine states;
    private final List<OccurrenceStep.ProgressChange> progress = new ArrayList<>();
    private final Map<TaskId, Task> affected = new LinkedHashMap<>();
    final RewardAccounting.Batch accounts;

    CompletionBatch(OccurrenceRepository today, ExecutionStepRepository steps, RewardAccounting.Batch accounts,
                    CompletionStateMachine states) {
        this.today = today;
        this.steps = steps;
        this.states = states;
        this.accounts = accounts;
    }

    enum CompletionInput { FILL_PLANNED, POSITIVE_ACTUALS }

    CompletionSnapshot.Result completeSteps(CompletionSnapshot.Before before, CompletionInput input,
                                             Holds holds, Supplier<String> transactionIds) {
        Occurrence occurrence = before.occurrence;
        if (occurrence.kind == OccurrenceKind.FLOW_STEP)
            throw new IllegalArgumentException("Graph steps require their runtime transition");
        List<OccurrenceStep> after = new ArrayList<>(before.steps.size());
        List<OccurrenceStep> completed = new ArrayList<>();
        for (OccurrenceStep step : before.steps) {
            if (step.done || holds.deferred(step.id)
                    || (input == CompletionInput.FILL_PLANNED && holds.skipped(step.id))
                    || (input == CompletionInput.POSITIVE_ACTUALS && !step.hasPositivePartialResult())
                    || (step.repetitionProgress == null && before.ledger.hasActiveStep(step.id))) {
                after.add(step);
                continue;
            }
            OccurrenceStep next = input == CompletionInput.FILL_PLANNED && step.repetitionProgress != null
                    ? step.fillPlannedResults() : states.completeStep(occurrence, step);
            progress.add(new OccurrenceStep.ProgressChange(step, next));
            completed.add(next);
            after.add(next);
        }
        // Each ID is visited once, so a sibling's posting cannot alter its prior step balance.
        return new CompletionSnapshot.Result(before, after,
                accounts.confirmCompleted(before, completed, transactionIds));
    }

    void closeZero(Occurrence occurrence, Task task, LocalDate day) {
        if (task == null) return;
        accounts.resolveTask(task, occurrence, day);
        update(task, states.completeOccurrence(occurrence, day));
    }

    void harvestCondition(Task task, Occurrence occurrence) {
        today.harvestCondition(occurrence);
        affected.put(task.id, task);
    }

    void update(Task task, Occurrence occurrence) {
        today.updateOccurrenceState(occurrence);
        if (occurrence.kind != OccurrenceKind.FLOW_STEP) affected.put(task.id, task);
    }

    void finish(CompletionCatalog catalog) {
        // Harvest uses the final snapshot. Only the outer command needs to persist the steps.
        if (!progress.isEmpty()) steps.updateExecutionProgress(progress);
        if (affected.isEmpty()) return;
        var inputs = today.scheduleInputs(new ArrayList<>(affected.keySet()));
        var schedules = new ScheduleProjector();
        for (Task task : affected.values())
            catalog.updateCompletion(schedules.project(task, inputs.get(task.id)));
    }
}

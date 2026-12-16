package de.thonktank.autosecretary.domain.usecase;

/** Focused application commands and queries for today's execution. */
public final class TodayUseCases {
    public final AddTodayStep addTodayStep;
    public final RemoveTodayStep removeTodayStep;
    public final EditStep editStep;
    public final EditStepNote editStepNote;
    public final MoveTodayItem moveItem;
    public final StepExecutionService steps;
    public final OccurrenceCompletionService occurrences;
    public final MoveTodayStep moveTodayStep;
    public final ApplyComboDecay applyComboDecay;
    public final SettlePreviousPartialOccurrences settlePreviousPartialOccurrences;
    public final MaterializeDueOccurrences materializeDue;
    public final LoadDashboard loadDashboard;

    public TodayUseCases(TodayExecution execution, MoveTodayStep moveTodayStep,
                         ApplyComboDecay applyComboDecay,
                         MaterializeDueOccurrences materializeDue, LoadDashboard loadDashboard,
                         MoveTodayItem moveItem, EditStepNote editStepNote, EditStep editStep,
                         AddTodayStep addTodayStep, RemoveTodayStep removeTodayStep) {
        this.steps = execution.steps;
        this.occurrences = execution.occurrences;
        this.settlePreviousPartialOccurrences = execution.settlePreviousPartialOccurrences;
        this.moveTodayStep = moveTodayStep;
        this.applyComboDecay = applyComboDecay;
        this.materializeDue = materializeDue;
        this.loadDashboard = loadDashboard;
        this.moveItem = moveItem;
        this.editStepNote = editStepNote;
        this.editStep = editStep;
        this.addTodayStep = addTodayStep;
        this.removeTodayStep = removeTodayStep;
    }
}

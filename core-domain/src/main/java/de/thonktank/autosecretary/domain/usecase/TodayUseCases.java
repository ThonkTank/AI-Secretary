package de.thonktank.autosecretary.domain.usecase;

/** Focused application commands and queries for today's execution. */
public final class TodayUseCases {
    public final AddTodayStep addTodayStep;
    public final RemoveTodayStep removeTodayStep;
    public final EditStep editStep;
    public final EditStepNote editStepNote;
    public final MoveTodayItem moveItem;
    public final ToggleStep toggleStep;
    public final AdvanceTodayStep advanceTodayStep;
    public final MoveTodayStep moveTodayStep;
    public final RecordRepetitionResult recordRepetitionResult;
    public final CorrectRepetitionResult correctRepetitionResult;
    public final RecordSetResult recordSetResult;
    public final CorrectSetResult correctSetResult;
    public final FinishStepForToday finishStepForToday;
    public final CompleteOccurrence complete;
    public final CompleteRemainingSteps completeRemainingSteps;
    public final HarvestOccurrence harvest;
    public final UndoOccurrence undoOccurrence;
    public final ApplyComboDecay applyComboDecay;
    public final SettlePreviousPartialOccurrences settlePreviousPartialOccurrences;
    public final CloseOngoingTask closeOngoing;
    public final MaterializeDueOccurrences materializeDue;
    public final LoadDashboard loadDashboard;

    public TodayUseCases(ToggleStep toggleStep,
                         AdvanceTodayStep advanceTodayStep, MoveTodayStep moveTodayStep,
                         RecordRepetitionResult recordRepetitionResult,
                         CorrectRepetitionResult correctRepetitionResult,
                         RecordSetResult recordSetResult, CorrectSetResult correctSetResult,
                         FinishStepForToday finishStepForToday, CompleteOccurrence complete,
                         CompleteRemainingSteps completeRemainingSteps,
                         HarvestOccurrence harvest, UndoOccurrence undoOccurrence,
                         ApplyComboDecay applyComboDecay,
                         SettlePreviousPartialOccurrences settlePreviousPartialOccurrences,
                         CloseOngoingTask closeOngoing,
                         MaterializeDueOccurrences materializeDue,
                         LoadDashboard loadDashboard, MoveTodayItem moveItem, EditStepNote editStepNote) {
        this(toggleStep, advanceTodayStep, moveTodayStep, recordRepetitionResult,
                correctRepetitionResult, recordSetResult, correctSetResult, finishStepForToday,
                complete, completeRemainingSteps, harvest, undoOccurrence, applyComboDecay,
                settlePreviousPartialOccurrences, closeOngoing, materializeDue, loadDashboard,
                moveItem, editStepNote, null, null);
    }

    public TodayUseCases(ToggleStep toggleStep,
                         AdvanceTodayStep advanceTodayStep, MoveTodayStep moveTodayStep,
                         RecordRepetitionResult recordRepetitionResult,
                         CorrectRepetitionResult correctRepetitionResult,
                         RecordSetResult recordSetResult, CorrectSetResult correctSetResult,
                         FinishStepForToday finishStepForToday, CompleteOccurrence complete,
                         CompleteRemainingSteps completeRemainingSteps,
                         HarvestOccurrence harvest, UndoOccurrence undoOccurrence,
                         ApplyComboDecay applyComboDecay,
                         SettlePreviousPartialOccurrences settlePreviousPartialOccurrences,
                         CloseOngoingTask closeOngoing,
                         MaterializeDueOccurrences materializeDue,
                         LoadDashboard loadDashboard, MoveTodayItem moveItem, EditStepNote editStepNote,
                         EditStep editStep, AddTodayStep addTodayStep) {
        this(toggleStep, advanceTodayStep, moveTodayStep, recordRepetitionResult,
                correctRepetitionResult, recordSetResult, correctSetResult, finishStepForToday,
                complete, completeRemainingSteps, harvest, undoOccurrence, applyComboDecay,
                settlePreviousPartialOccurrences, closeOngoing, materializeDue, loadDashboard,
                moveItem, editStepNote, editStep, addTodayStep, null);
    }

    public TodayUseCases(ToggleStep toggleStep,
                         AdvanceTodayStep advanceTodayStep, MoveTodayStep moveTodayStep,
                         RecordRepetitionResult recordRepetitionResult,
                         CorrectRepetitionResult correctRepetitionResult,
                         RecordSetResult recordSetResult,
                         CorrectSetResult correctSetResult,
                         FinishStepForToday finishStepForToday, CompleteOccurrence complete,
                         CompleteRemainingSteps completeRemainingSteps,
                         HarvestOccurrence harvest, UndoOccurrence undoOccurrence,
                         ApplyComboDecay applyComboDecay,
                         SettlePreviousPartialOccurrences settlePreviousPartialOccurrences,
                         CloseOngoingTask closeOngoing,
                         MaterializeDueOccurrences materializeDue,
                         LoadDashboard loadDashboard, MoveTodayItem moveItem, EditStepNote editStepNote,
                         EditStep editStep, AddTodayStep addTodayStep, RemoveTodayStep removeTodayStep) {
        this.addTodayStep = addTodayStep;
        this.removeTodayStep = removeTodayStep;
        this.editStep = editStep;
        this.editStepNote = editStepNote;
        this.moveItem = moveItem;
        this.toggleStep = toggleStep;
        this.advanceTodayStep = advanceTodayStep;
        this.moveTodayStep = moveTodayStep;
        this.recordRepetitionResult = recordRepetitionResult;
        this.correctRepetitionResult = correctRepetitionResult;
        this.recordSetResult = recordSetResult;
        this.correctSetResult = correctSetResult;
        this.finishStepForToday = finishStepForToday;
        this.complete = complete;
        this.completeRemainingSteps = completeRemainingSteps;
        this.harvest = harvest;
        this.undoOccurrence = undoOccurrence;
        this.applyComboDecay = applyComboDecay;
        this.settlePreviousPartialOccurrences = settlePreviousPartialOccurrences;
        this.closeOngoing = closeOngoing;
        this.materializeDue = materializeDue;
        this.loadDashboard = loadDashboard;
    }
}

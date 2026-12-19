package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.StepEditRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Patches one step and its source without rewriting its task or execution history. */
public final class EditStep {
    private final StepEditRepository steps;
    private final TransactionRunner transactions;

    public EditStep(StepEditRepository steps, TransactionRunner transactions) {
        this.steps = steps; this.transactions = transactions;
    }

    public EditableStep load(String id) {
        return transactions.inTransaction(() -> required(id));
    }

    /** Resolve the full editor or its note-only fallback in one read. Missing targets return null. */
    public StepEditTarget open(String id) {
        return transactions.inTransaction(() -> steps.findTarget(id));
    }

    /** Returns whether changed prescription values were deferred to future executions. */
    public boolean save(String id, TaskStepDefinition original, TaskStepDefinition desired) {
        return transactions.inTransaction(() -> {
            StepEditPlan edit = new StepEditPlan(required(id), original, desired);
            steps.apply(edit);
            return edit.deferred;
        });
    }

    private EditableStep required(String id) {
        if (steps.findTarget(id) instanceof EditableStep step) return step;
        throw new IllegalArgumentException("Schritt oder dauerhafte Vorlage ist nicht mehr vorhanden.");
    }
}

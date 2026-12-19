package de.thonktank.autosecretary.data.local;

import androidx.annotation.NonNull;

import de.thonktank.autosecretary.domain.model.StepEditPlan;

/** Partial Room update: execution state, identities, rewards and times are never written. */
public final class StepDetailsUpdate {
    @NonNull public String id;
    @NonNull public String text;
    @NonNull public String note;
    @NonNull public String amountKind;
    public Integer plannedSets, plannedReps, plannedDurationSeconds;
    @NonNull public String restTimerMode;
    public Integer restTimerSeconds;

    public StepDetailsUpdate(String id, String text, String note, String amountKind,
                             Integer plannedSets, Integer plannedReps, Integer plannedDurationSeconds,
                             String restTimerMode, Integer restTimerSeconds) {
        this.id = id; this.text = text; this.note = note; this.amountKind = amountKind;
        this.plannedSets = plannedSets; this.plannedReps = plannedReps;
        this.plannedDurationSeconds = plannedDurationSeconds;
        this.restTimerMode = restTimerMode; this.restTimerSeconds = restTimerSeconds;
    }

    StepDetailsUpdate apply(StepEditPlan edit) {
        if (edit.text != null) text = edit.text;
        if (edit.note != null) note = edit.note;
        var rest = edit.restFor("SETS_REPS".equals(amountKind));
        if (edit.amount != null) {
            var stored = new StoredPrescription(edit.source.prescription);
            amountKind = stored.kind;
            plannedSets = stored.sets;
            plannedReps = stored.repetitions;
            plannedDurationSeconds = stored.durationSeconds;
        }
        if (rest != null) {
            restTimerMode = rest.mode.name();
            restTimerSeconds = rest.customSeconds;
        }
        return this;
    }
}

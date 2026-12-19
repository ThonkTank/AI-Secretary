package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.*;

/** Shared column layout of reusable, materialized and frozen steps. */
final class StoredPrescription {
    final String kind, restMode;
    final Integer sets, repetitions, durationSeconds, restSeconds;

    StoredPrescription(StepPrescription value) {
        StepAmount amount = value.amount;
        kind = amount.kind().storageCode();
        sets = amount instanceof StepAmount.SetsReps s ? s.sets : null;
        if (amount instanceof StepAmount.SetsReps s) repetitions = s.repetitions;
        else if (amount instanceof StepAmount.Repetitions r) repetitions = r.repetitions;
        else repetitions = null;
        durationSeconds = amount instanceof StepAmount.Duration d ? d.seconds : null;
        restMode = value.rest.mode.name();
        restSeconds = value.rest.customSeconds;
    }

    static StepPrescription read(String kind, Integer sets, Integer reps, Integer seconds,
                                 String restMode, Integer restSeconds) {
        return new StepPrescription(StepAmount.fromStorage(StepAmountKind.fromStorage(kind), sets, reps, seconds),
                RestTimerPolicy.fromStorage(restMode, restSeconds));
    }
}

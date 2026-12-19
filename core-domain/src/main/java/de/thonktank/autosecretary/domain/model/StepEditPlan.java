package de.thonktank.autosecretary.domain.model;

/** Merge an editor delta with the live template. Null execution fields mean keep the local value. */
public final class StepEditPlan {
    public final EditableStep target;
    public final TaskStepTemplate source;
    public final String text, note;
    public final boolean deferred;
    public final StepAmount amount;
    private final RestTimerPolicy rest;

    public StepEditPlan(EditableStep target, TaskStepDefinition original, TaskStepDefinition desired) {
        this.target = target;
        TaskStepTemplate live = target.source;
        if (!live.id.equals(original.id) || !live.id.equals(desired.id))
            throw new IllegalArgumentException("Die Schrittvorlage hat sich geändert. Bitte erneut öffnen.");
        text = original.text.equals(desired.text) ? null : desired.text;
        note = original.note.equals(desired.note) ? null : desired.note;
        boolean changeAmount = !original.prescription.amount.equals(desired.prescription.amount);
        boolean changeRest = !original.prescription.rest.equals(desired.prescription.rest);
        StepAmount next = changeAmount ? desired.prescription.amount : live.prescription.amount;
        RestTimerPolicy pause = changeRest ? desired.prescription.rest : live.prescription.rest;
        if (!(next instanceof StepAmount.SetsReps)) pause = RestTimerPolicy.off();
        boolean cadence = !target.once && live.activationKind != StepActivationKind.FOLLOW_UP
                && (original.weekdayMask != desired.weekdayMask || original.intervalDays != desired.intervalDays);
        source = new TaskStepTemplate(live.id, live.taskId, live.position, text == null ? live.text : text,
                cadence ? desired.weekdayMask : live.weekdayMask, cadence ? desired.intervalDays : live.intervalDays,
                new StepPrescription(next, pause), note == null ? live.note : note, live.activationKind);
        deferred = target.prescriptionProtected && (changeAmount || changeRest);
        amount = changeAmount && !deferred ? next : null;
        rest = changeRest && !deferred ? pause : null;
    }

    public boolean changesExecution() {
        return text != null || note != null || amount != null || rest != null;
    }

    /** A frozen execution may have a different amount or pause from today's template. */
    public RestTimerPolicy restFor(boolean wasSets) {
        if (amount == null && rest == null) return null;
        boolean sets = amount == null ? wasSets : amount instanceof StepAmount.SetsReps;
        if (!sets) return RestTimerPolicy.off();
        return wasSets ? rest : source.prescription.rest;
    }
}

package de.thonktank.autosecretary.presentation.today;

import android.os.Bundle;

import de.thonktank.autosecretary.EditorStepState;
import de.thonktank.autosecretary.domain.model.StepActivationKind;

import java.util.UUID;

/** A new step remains a draft until its stable creation request is explicitly saved. */
public final class StepCreateDraft extends StepDialogDraft {
    public final String requestId, occurrenceId;
    public final EditorStepState step;
    public final boolean once, validated, receiptCheckRequired, reconciling;

    private StepCreateDraft(String requestId, String occurrenceId, EditorStepState step,
                            boolean once, String error, boolean saving, boolean validated,
                            boolean receiptCheckRequired, boolean reconciling) {
        super(requestId, error, saving);
        this.requestId = requestId;
        this.occurrenceId = occurrenceId;
        this.step = step;
        this.once = once;
        this.validated = validated;
        this.receiptCheckRequired = receiptCheckRequired;
        this.reconciling = reconciling;
    }

    public static StepCreateDraft start(String occurrenceId, boolean once) {
        String requestId = UUID.randomUUID().toString();
        EditorStepState blank = EditorStepState.blank(1);
        EditorStepState initial = new EditorStepState("draft:" + requestId, blank.text,
                blank.cadenceMode, blank.weekdayMask, blank.intervalDays,
                blank.prescription, blank.note, blank.activationKind);
        return new StepCreateDraft(requestId, occurrenceId, initial,
                once, "", false, false, false, false);
    }

    public boolean showCadence() { return !once; }

    @Override public boolean busy() { return saving || reconciling; }

    @Override public boolean editable() { return !busy() && !receiptCheckRequired; }

    public StepCreateDraft change(EditorStepState value) {
        return new StepCreateDraft(requestId, occurrenceId, value, once, "", false,
                validated, receiptCheckRequired, reconciling);
    }

    public StepCreateDraft status(String error, boolean saving) {
        return new StepCreateDraft(requestId, occurrenceId, step, once, error, saving,
                true, receiptCheckRequired, reconciling);
    }

    StepCreateDraft receiptCheck(String error, boolean checking) {
        return new StepCreateDraft(requestId, occurrenceId, step, once, error, false,
                validated, true, checking);
    }

    StepCreateDraft reconciled() {
        return new StepCreateDraft(requestId, occurrenceId, step, once, error, false,
                validated, false, false);
    }

    @Override public Bundle saved() {
        Bundle value = new Bundle();
        value.putString("id", requestId);
        value.putString("occurrence", occurrenceId);
        value.putBundle("step", step.toBundle());
        value.putBoolean("once", once);
        value.putBoolean("validated", validated);
        value.putString("error", error);
        return value;
    }

    public static StepCreateDraft restore(Bundle value) {
        if (value == null || value.getString("id", "").isEmpty()
                || value.getString("occurrence", "").isEmpty()
                || value.getBundle("step") == null) return null;
        EditorStepState step = EditorStepState.fromBundle(value.getBundle("step"));
        if (step.id == null || !step.isDraftIdentity()
                || step.activationKind != StepActivationKind.SCHEDULED) return null;
        // The database may have committed before the previous host acknowledged success.
        // Never allow edits or repeat a write until that receipt has been checked.
        return new StepCreateDraft(value.getString("id"), value.getString("occurrence"),
                step, value.getBoolean("once"), value.getString("error", ""), false,
                value.getBoolean("validated"), true, false);
    }
}

package de.thonktank.autosecretary.presentation.today;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.AnyThread;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.EditorStepState;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.StepEditorValidator;
import de.thonktank.autosecretary.editor.EditorStepChange;
import de.thonktank.autosecretary.domain.model.StepNote;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.UiTextProvider;

import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns Today's single step dialog on the main thread. Domain calls run on the worker. */
final class TodayStepDialogs {
    private static final String SAVED = "today.stepDialog";

    private final TodayUseCases today;
    private final SavedStateHandle saved;
    private final Executor worker;
    private final UiTextProvider texts;
    private final AppLogger logger;
    private final Consumer<StepDialogDraft> publish;
    private final BiConsumer<TodayRequest.Kind, String> feedback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object pendingOpens = new Object();

    @Nullable private StepDialogDraft draft;
    private boolean loading;
    private long generation;
    private boolean available = true;
    private volatile boolean closed;

    TodayStepDialogs(TodayUseCases today, SavedStateHandle saved, Executor worker,
                     UiTextProvider texts, AppLogger logger, Consumer<StepDialogDraft> publish,
                     BiConsumer<TodayRequest.Kind, String> feedback) {
        this.today = today;
        this.saved = saved;
        this.worker = worker;
        this.texts = texts;
        this.logger = logger;
        this.publish = publish;
        this.feedback = feedback;
        Bundle value = saved.get(SAVED);
        if (value != null) {
            draft = StepEditDraft.restore(value.getBundle("step"));
            if (draft == null) draft = StepNoteDraft.restore(value.getBundle("note"));
            if (draft == null) draft = StepCreateDraft.restore(value.getBundle("create"));
        }
    }

    @Nullable StepDialogDraft draft() { return draft; }

    /** Called after the owner's initial state is mounted; restoration never starts a write. */
    void reconcileRestoredDraft() {
        if (draft instanceof StepCreateDraft) reconcile((StepCreateDraft) draft);
    }

    @AnyThread void create(String occurrenceId) {
        openDraft("load step creation", () -> {
            var context = today.addTodayStep.loadIfAvailable(occurrenceId);
            if (context == null) throw new IllegalArgumentException(texts.text(R.string.error_step_add));
            return StepCreateDraft.start(occurrenceId, context.once);
        });
    }

    @AnyThread void open(String stepId) {
        openDraft("load step", () -> {
            var step = today.editStep.loadIfAvailable(stepId);
            if (step != null) return StepEditDraft.from(step);
            // An existing execution can outlive its source and still keep editable notes.
            StepNote note = today.editStepNote.load(stepId);
            if (note == null) throw new IllegalArgumentException("Der Schritt ist nicht mehr vorhanden.");
            return new StepNoteDraft(note.id, note.note, "", false);
        });
    }

    @AnyThread private void openDraft(String operation, Supplier<StepDialogDraft> load) {
        // Today actions can also be dispatched outside the UI thread.
        if (Looper.myLooper() != main.getLooper()) {
            main.postAtTime(() -> openDraft(operation, load), pendingOpens, SystemClock.uptimeMillis());
            return;
        }
        if (closed || !available || draft != null || loading) return;
        loading = true;
        generation++;
        submit(operation, load, this::setDraft, error -> {
            loading = false;
            feedback.accept(TodayRequest.Kind.ERROR, message(error));
        });
    }

    void setAvailable(boolean value) {
        if (available == value) return;
        // Discard unprocessed opens from the previous destination, including time spent hidden.
        main.removeCallbacksAndMessages(pendingOpens);
        available = value;
        if (!value && loading) {
            loading = false;
            generation++;
        }
    }

    void changeNote(String text) {
        if (draft instanceof StepNoteDraft && !draft.saving && !closed)
            setDraft(new StepNoteDraft(draft.id, text, "", false));
    }

    void changeStep(String dialogId, String stepId, EditorStepChange change) {
        if (draft == null || !draft.id.equals(dialogId) || !draft.editable() || closed) return;
        if (draft instanceof StepEditDraft) {
            StepEditDraft step = (StepEditDraft) draft;
            if (!step.step.id.equals(stepId)) return;
            EditorStepState changed = change.apply(step.step);
            if (changed != step.step) setDraft(step.change(changed));
        } else if (draft instanceof StepCreateDraft) {
            StepCreateDraft step = (StepCreateDraft) draft;
            if (!step.step.id.equals(stepId)) return;
            EditorStepState changed = change.apply(step.step);
            if (changed != step.step) setDraft(step.change(changed));
        }
    }

    void cancel() {
        main.removeCallbacksAndMessages(pendingOpens);
        if (closed || (draft != null && draft.saving)) return;
        if (!loading && draft == null) return;
        generation++;
        setDraft(null);
    }

    void save() {
        if (closed || draft == null || draft.busy()) return;
        if (draft instanceof StepCreateDraft) {
            saveNewStep((StepCreateDraft) draft);
            return;
        }
        if (draft instanceof StepNoteDraft) {
            StepNoteDraft note = (StepNoteDraft) draft;
            setDraft(new StepNoteDraft(note.id, note.text, "", true));
            submit("save note", () -> {
                today.editStepNote.save(note.id, note.text);
                return false;
            }, this::savedSuccessfully, error ->
                    setDraft(new StepNoteDraft(note.id, note.text, texts.text(R.string.error_change_save), false)));
        } else {
            StepEditDraft step = (StepEditDraft) draft;
            if (!StepEditorValidator.issues(step.step, step.showCadence()).isEmpty()) {
                setDraft(step.status("", false));
                return;
            }
            setDraft(step.status("", true));
            submit("save step", () -> today.editStep.save(step.id,
                    step.original.definition(0, step.once), step.step.definition(0, step.once)),
                    this::savedSuccessfully, error -> setDraft(step.status(message(error), false)));
        }
    }

    private void saveNewStep(StepCreateDraft step) {
        if (step.receiptCheckRequired) {
            reconcile(step.receiptCheck("", false));
            return;
        }
        if (!StepEditorValidator.issues(step.step, step.showCadence()).isEmpty()) {
            setDraft(step.status("", false));
            return;
        }
        setDraft(step.status("", true));
        submit("create step", () -> today.addTodayStep.executeOnce(step.requestId,
                step.occurrenceId, step.step.definition(0, step.once), () -> !closed), added -> {
            if (added) setDraft(null);
            else setDraft(step.status(texts.text(R.string.error_step_add), false));
        }, error -> reconcile(step.status(message(error), false)));
    }

    private void reconcile(StepCreateDraft step) {
        if (closed || step.reconciling) return;
        StepCreateDraft checking = step.receiptCheck(step.error, true);
        setDraft(checking);
        submit("reconcile step creation", () -> today.addTodayStep.wasApplied(step.requestId),
                applied -> setDraft(applied ? null : checking.reconciled()),
                error -> setDraft(step.receiptCheck(message(error), false)));
    }

    private void savedSuccessfully(boolean deferred) {
        setDraft(null);
        if (deferred) feedback.accept(TodayRequest.Kind.INFO, texts.text(R.string.step_edit_deferred));
    }

    private String message(RuntimeException error) {
        if (error instanceof IllegalArgumentException && error.getMessage() != null)
            return error.getMessage();
        return texts.text(R.string.error_change_save);
    }

    private <T> void submit(String operation, Supplier<T> work, Consumer<T> success,
                            Consumer<RuntimeException> failure) {
        long session = generation;
        worker.execute(() -> {
            try {
                T result = work.get();
                deliver(session, () -> success.accept(result));
            } catch (RuntimeException error) {
                logger.error("TodayStepDialogs", operation, error);
                deliver(session, () -> failure.accept(error));
            }
        });
    }

    @AnyThread private void deliver(long session, Runnable result) {
        main.post(() -> {
            if (!closed && generation == session) result.run();
        });
    }

    private void setDraft(@Nullable StepDialogDraft value) {
        loading = false;
        draft = value;
        persist();
        publish.accept(value);
    }

    private void persist() {
        if (draft == null) {
            saved.remove(SAVED);
            return;
        }
        Bundle value = new Bundle();
        String kind = draft instanceof StepEditDraft ? "step"
                : draft instanceof StepCreateDraft ? "create" : "note";
        value.putBundle(kind, draft.saved());
        saved.set(SAVED, value);
    }

    void close() {
        closed = true;
        main.removeCallbacksAndMessages(null);
    }
}

package de.thonktank.autosecretary;

import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.domain.model.TaskDetails;
import de.thonktank.autosecretary.domain.model.TaskEditConflict;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.editor.TaskEditorStateReducer;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.UiTextProvider;

import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Sole state owner and command boundary for the task editor. */
public final class TaskEditorViewModel extends ViewModel {
    private static final String SAVED_EDITOR = "editor";
    private static final String SAVED_REQUESTS = "editor_requests";
    private static final String SAVED_REQUEST_SEQUENCE = "editor_request_sequence";

    private final CatalogUseCases catalog;
    private final FlowUseCases flows;
    private final TodayUseCases today;
    private final Clock clock;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final FlowWakeScheduler wakeScheduler;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final TaskEditorRequestSavedStateAdapter requestAdapter =
            new TaskEditorRequestSavedStateAdapter();
    private final MutableStateFlow<TaskEditorScreenState> state;
    private final Set<UiCommand> running = new LinkedHashSet<>();
    private final Object lock = new Object();
    private final Object actionLock = new Object();
    private TaskEditorScreenState current;
    private long requestSequence;
    private long openGeneration;
    private final File sessionDirectory;
    private TaskEditorSessionStore session;
    private Bundle reference;
    private boolean cleared;
    private String creationRequest;
    private static final String SESSION_ID = "session_id";
    private static final String CREATION_REQUEST = "creation_request";

    TaskEditorViewModel(CatalogUseCases catalog, FlowUseCases flows, TodayUseCases today,
                        Clock clock, AppLogger logger, UiTextProvider texts,
                        SavedStateHandle savedState, ExecutorService worker,
                        FlowWakeScheduler wakeScheduler, File sessionDirectory) {
        this.sessionDirectory = sessionDirectory;
        this.catalog = catalog;
        this.flows = flows;
        this.today = today;
        this.clock = clock;
        this.logger = logger;
        this.texts = texts;
        this.savedState = savedState;
        this.worker = worker;
        this.wakeScheduler = wakeScheduler;
        reference = savedState.get(SAVED_EDITOR);
        List<TaskEditorRequest> requests = requestAdapter.decode(savedState.get(SAVED_REQUESTS));
        Long restoredSequence = savedState.get(SAVED_REQUEST_SEQUENCE);
        requestSequence = restoredSequence == null ? 0L : restoredSequence;
        for (TaskEditorRequest request : requests)
            requestSequence = Math.max(requestSequence, sequenceOf(request.id));
        boolean restoring = reference != null && !reference.isEmpty();
        current = new TaskEditorScreenState(restoring ? EditorUiState.loading(null) : EditorUiState.closed(), requests);
        state = StateFlowKt.MutableStateFlow(current);
        savedState.setSavedStateProvider(SAVED_EDITOR, this::checkpointForHost);
        if (restoring) {
            Bundle previous = reference;
            long generation = openGeneration;
            worker.execute(() -> restore(previous, generation));
        }
    }

    private void restore(Bundle previous, long generation) {
        String receipt = previous.getString(CREATION_REQUEST);
        TaskEditorSessionStore recovered = null;
        try {
            if (previous.containsKey(SESSION_ID))
                recovered = new TaskEditorSessionStore(sessionDirectory, previous.getString(SESSION_ID));
            boolean committed = receipt != null ? catalog.saveTaskConfiguration.alreadyCreated(receipt)
                    : recovered != null && catalog.saveTaskConfiguration.alreadyUpdated(recovered.getId());
            if (committed && recovered != null) {
                try {
                    recovered.discardCommitted();
                } catch (IOException cleanupError) {
                    logger.error("TaskEditorViewModel", "Unable to remove the committed draft", cleanupError);
                }
            }
            Bundle draft = committed ? null : recovered == null ? previous : recovered.restore();
            EditorUiState editor = EditorUiState.fromBundle(draft);
            if (draft != null && !editor.open)
                throw new IOException("Unbekannter gespeicherter Aufgabenentwurf");
            if (editor.saving)
                editor = TaskEditorStateReducer.feedback(TaskEditorStateReducer.saving(editor, false),
                        Collections.emptySet(), EditorUiState.Prompt.NONE, texts.text(R.string.error_change_save));
            if (editor.open && recovered == null) {
                // Commit the migration before replacing the last inline copy of a legacy draft.
                recovered = newSession();
                recovered.schedule(editor);
                recovered.checkpoint();
            }
            synchronized (actionLock) {
                synchronized (lock) {
                    if (generation != openGeneration) {
                        if (!cleared && recovered != null && !committed) discard(recovered);
                        return;
                    }
                    session = committed ? null : recovered;
                    creationRequest = receipt;
                    current = current.withContent(editor);
                    rememberReference();
                    state.setValue(current);
                }
                if (editor.open && editor.loading) open(editor.taskId, null, false);
            }
        } catch (IOException | RuntimeException error) {
            logger.error("TaskEditorViewModel", "Unable to restore the saved draft", error);
            synchronized (lock) {
                if (generation != openGeneration) return;
                // Keep the original reference for another recovery attempt.
                current = current.withContent(EditorUiState.closed());
                enqueueLocked(new TaskEditorRequest(nextRequestIdLocked(), texts.text(R.string.error_editor_session_restore)));
                state.setValue(current);
            }
        }
    }

    public StateFlow<TaskEditorScreenState> state() { return state; }

    public void dispatch(TaskEditorAction action) {
        if (action == null) throw new IllegalArgumentException("Action is required");
        synchronized (actionLock) {
            if (!cleared) reduce(action);
        }
    }

    private void reduce(TaskEditorAction action) {
        if (action instanceof TaskEditorAction.Open) {
            TaskEditorAction.Open open = (TaskEditorAction.Open) action;
            open(open.taskId, open.stepId, open.addStep);
        } else if (action instanceof TaskEditorAction.DraftChanged)
            changeDraft(((TaskEditorAction.DraftChanged) action).draft);
        else if (action instanceof TaskEditorAction.Save)
            save(((TaskEditorAction.Save) action).draft);
        else if (action instanceof TaskEditorAction.Delete)
            delete(((TaskEditorAction.Delete) action).taskId);
        else if (action instanceof TaskEditorAction.Dismiss)
            dismiss();
        else if (action instanceof TaskEditorAction.RequestAcknowledged)
            acknowledgeRequest(((TaskEditorAction.RequestAcknowledged) action).requestId);
        else throw new IllegalArgumentException("Unsupported editor action " + action.getClass());
    }

    private void open(String taskId, String stepId, boolean addStep) {
        if (taskId == null) {
            synchronized (lock) {
                openGeneration++;
                endSession();
                creationRequest = java.util.UUID.randomUUID().toString();
            }
            setContent(EditorUiState.create(defaultSlot(clock.time())));
            return;
        }
        UiCommand key = new UiCommand(UiCommand.Kind.LOAD_EDITOR, taskId);
        if (!begin(key)) return;
        long generation;
        synchronized (lock) {
            generation = ++openGeneration;
            endSession();
        }
        setContent(EditorUiState.loading(taskId));
        worker.execute(() -> {
            try {
                TaskDetails details = catalog.loadTaskDetails.execute(TaskId.of(taskId));
                if (details == null) {
                    finish(key);
                    failLoad(generation, texts.text(R.string.error_task_missing),
                            new IllegalArgumentException("Missing task " + taskId));
                    return;
                }
                if (details.kind == de.thonktank.autosecretary.domain.model.TaskKind.FLOW) {
                    finish(key);
                    synchronized (lock) {
                        if (generation != openGeneration) return;
                        current = current.withContent(EditorUiState.closed());
                        persistContent();
                        enqueueLocked(new TaskEditorRequest(nextRequestIdLocked(), "Ablauf bearbeiten", taskId));
                    }
                    return;
                }
                EditorUiState loaded = EditorUiState.edit(details);
                if (addStep) loaded = TaskEditorStateReducer.addStep(loaded);
                else if (stepId != null) loaded = TaskEditorStateReducer.expandStep(loaded, stepId);
                finish(key);
                publishIfCurrent(generation, loaded);
            } catch (RuntimeException error) {
                finish(key);
                failLoad(generation, texts.text(R.string.error_editor_load), error);
            }
        });
    }

    private void dismiss() {
        synchronized (lock) { openGeneration++; }
        setContent(EditorUiState.closed());
    }

    private void changeDraft(EditorUiState draft) {
        if (draft.open && !draft.loading) setContent(draft);
    }

    private void save(EditorUiState draft) {
        if (draft.conflict == null) {
            persistDraft(draft);
            return;
        }
        if (!draft.conflict.complete()) return;
        try {
            persistDraft(draft.resolvedConflict());
        } catch (IllegalArgumentException incompatibleChoices) {
            setContent(draft.withFeedback(draft.feedback.issues, EditorUiState.Prompt.NONE,
                    incompatibleChoices.getMessage()));
        }
    }

    private void persistDraft(EditorUiState draft) {
        Set<ValidationIssue> issues = new TaskEditorValidator().issues(draft, clock.today());
        if (!issues.isEmpty()) {
            setContent(TaskEditorStateReducer.allValidationAttempted(draft, issues));
            return;
        }
        UiCommand key = new UiCommand(draft.taskId == null ? UiCommand.Kind.CREATE
                : UiCommand.Kind.UPDATE, draft.taskId == null ? "new" : draft.taskId);
        if (!begin(key)) return;
        long generation;
        String request;
        TaskEditorSessionStore savingSession;
        synchronized (lock) {
            generation = openGeneration;
            setContent(TaskEditorStateReducer.saving(draft, true));
            request = creationRequest;
            savingSession = session;
        }
        worker.execute(() -> {
            try {
                savingSession.checkpoint();
                if (draft.taskId == null) catalog.saveTaskConfiguration.createOnce(request, draft.definition());
                else catalog.saveTaskConfiguration.updateOnce(savingSession.getId(), TaskId.of(draft.taskId),
                        draft.baseline.definition(), draft.definition());
                try {
                    today.materializeDue.execute();
                    flows.activateReadyFlows.execute();
                    if (wakeScheduler != null) wakeScheduler.reschedule();
                } catch (RuntimeException runtimeError) {
                    logger.error("TaskEditorViewModel",
                            "Task saved but flow activation refresh failed", runtimeError);
                }
                finish(key);
                publishIfCurrent(generation, EditorUiState.closed());
            } catch (TaskEditConflict conflict) {
                finish(key);
                publishIfCurrent(generation, draft.withConflict(TaskEditorConflict.from(conflict)));
            } catch (IOException | RuntimeException error) {
                logger.error("TaskEditorViewModel", "Editor save failed", error);
                finish(key);
                String message = error.getMessage();
                if (message == null || message.trim().isEmpty())
                    message = texts.text(R.string.error_change_save);
                publishIfCurrent(generation, TaskEditorStateReducer.feedback(
                        TaskEditorStateReducer.saving(draft, false), Collections.emptySet(),
                        EditorUiState.Prompt.NONE, message));
            }
        });
    }

    private void delete(String taskId) {
        UiCommand key = new UiCommand(UiCommand.Kind.DELETE, taskId);
        if (!begin(key)) return;
        EditorUiState draft;
        long generation;
        synchronized (lock) {
            draft = current.content;
            generation = openGeneration;
        }
        setContent(TaskEditorStateReducer.saving(draft, true));
        worker.execute(() -> {
            try {
                catalog.delete.execute(TaskId.of(taskId));
                finish(key);
                publishIfCurrent(generation, EditorUiState.closed());
            } catch (RuntimeException error) {
                logger.error("TaskEditorViewModel", "Editor delete failed", error);
                finish(key);
                publishIfCurrent(generation, TaskEditorStateReducer.feedback(
                        TaskEditorStateReducer.saving(draft, false), Collections.emptySet(),
                        EditorUiState.Prompt.NONE, texts.text(R.string.error_change_save)));
            }
        });
    }

    private boolean begin(UiCommand key) {
        synchronized (lock) { return running.add(key); }
    }

    private void finish(UiCommand key) {
        synchronized (lock) { running.remove(key); }
    }

    private void failLoad(long generation, String message, RuntimeException error) {
        logger.error("TaskEditorViewModel", "Editor load failed", error);
        synchronized (lock) {
            if (generation != openGeneration) return;
            current = current.withContent(EditorUiState.closed());
            persistContent();
            enqueueLocked(new TaskEditorRequest(nextRequestIdLocked(), message));
        }
    }

    private void publishIfCurrent(long generation, EditorUiState value) {
        synchronized (lock) {
            if (generation != openGeneration) return;
            current = current.withContent(value);
            persistContent();
            state.setValue(current);
        }
    }

    private void setContent(EditorUiState value) {
        synchronized (lock) {
            current = current.withContent(value);
            persistContent();
            state.setValue(current);
        }
    }

    private void acknowledgeRequest(String requestId) {
        synchronized (lock) {
            TaskEditorScreenState next = current.acknowledge(requestId);
            if (next == current) return;
            current = next;
            persistRequests();
            state.setValue(current);
        }
    }

    private void enqueueLocked(TaskEditorRequest request) {
        TaskEditorScreenState next = current.enqueue(request);
        if (next == current) return;
        current = next;
        persistRequests();
        state.setValue(current);
    }

    private String nextRequestIdLocked() {
        requestSequence++;
        savedState.set(SAVED_REQUEST_SEQUENCE, requestSequence);
        return "task-editor:" + requestSequence;
    }

    private TaskEditorSessionStore newSession() {
        return new TaskEditorSessionStore(sessionDirectory, java.util.UUID.randomUUID().toString());
    }

    private void persistContent() {
        if (current.content.open) {
            if (session == null) session = newSession();
            session.schedule(current.content);
        } else endSession();
        rememberReference();
    }

    private void rememberReference() {
        reference = null;
        if (session != null) {
            if (current.content.taskId != null) creationRequest = null;
            else if (creationRequest == null) creationRequest = java.util.UUID.randomUUID().toString();
            reference = new Bundle();
            reference.putString(SESSION_ID, session.getId());
            if (creationRequest != null) reference.putString(CREATION_REQUEST, creationRequest);
        }
        savedState.set(SAVED_EDITOR, reference);
    }

    private Bundle checkpointForHost() {
        synchronized (lock) {
            if (session != null) {
                try {
                    session.checkpoint();
                } catch (IOException error) {
                    logger.error("TaskEditorViewModel", "Unable to checkpoint the draft", error);
                    enqueueLocked(new TaskEditorRequest(nextRequestIdLocked(), texts.text(R.string.error_editor_session_write)));
                }
            }
            return reference == null ? new Bundle() : reference;
        }
    }

    private void endSession() {
        if (session != null) {
            TaskEditorSessionStore finished = session;
            worker.execute(() -> discard(finished));
            session = null;
        }
        creationRequest = null;
    }

    private void discard(TaskEditorSessionStore finished) {
        try {
            finished.discard();
        } catch (IOException error) {
            logger.error("TaskEditorViewModel", "Unable to remove the finished draft", error);
        }
    }

    private void persistRequests() {
        savedState.set(SAVED_REQUESTS, requestAdapter.encode(current.requests));
    }

    private static long sequenceOf(String requestId) {
        if (requestId == null || !requestId.startsWith("task-editor:")) return 0L;
        try {
            return Long.parseLong(requestId.substring("task-editor:".length()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    static TaskSlot defaultSlot(LocalTime time) {
        if (time.isBefore(LocalTime.of(11, 0))) return TaskSlot.MORNING;
        if (time.isBefore(LocalTime.of(17, 0))) return TaskSlot.MIDDAY;
        if (time.isBefore(LocalTime.of(21, 0))) return TaskSlot.EVENING;
        return TaskSlot.LATER;
    }

    @Override protected void onCleared() {
        synchronized (actionLock) {
            synchronized (lock) {
                cleared = true;
                openGeneration++;
                savedState.clearSavedStateProvider(SAVED_EDITOR);
                if (session != null) {
                    try {
                        session.close();
                    } catch (IOException error) {
                        logger.error("TaskEditorViewModel", "Unable to finish writing the draft", error);
                    }
                }
            }
        }
        worker.shutdown();
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        private final Supplier<ExecutorService> workers;

        public Factory(AppContainer container) { this(container, Executors::newSingleThreadExecutor); }

        Factory(AppContainer container, Supplier<ExecutorService> workers) {
            this.container = container;
            this.workers = workers;
        }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(TaskEditorViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new TaskEditorViewModel(container.catalog, container.flows,
                    container.today, container.clock, container.logger,
                    container.texts, SavedStateHandleSupport.createSavedStateHandle(extras),
                    workers.get(), container.flowWakeScheduler, new File(java.util.Objects.requireNonNull(
                            extras.get(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY)).getNoBackupFilesDir(), "task-editor"));
        }
    }
}

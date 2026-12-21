package de.thonktank.autosecretary;

import android.os.Bundle;

import de.thonktank.autosecretary.presentation.PendingRequests;

import androidx.annotation.NonNull;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.domain.model.TaskEditConflict;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.editor.TaskEditorStateReducer;
import de.thonktank.autosecretary.editor.TaskEditorEdits;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.UiTextProvider;

import java.io.File;
import java.io.IOException;
import java.time.LocalTime;
import java.util.Collections;
import java.util.LinkedHashSet;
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

    private final CatalogUseCases catalog;
    private final CurrentDayPreparation currentDay;
    private final Clock clock;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final TaskEditorRequestSavedStateAdapter requestState;
    private final MutableStateFlow<TaskEditorScreenState> state;
    private final Set<UiCommand> running = new LinkedHashSet<>();
    private final Object lock = new Object();
    private final Object actionLock = new Object();
    private TaskEditorScreenState current;
    private final TaskEditorEdits edits = new TaskEditorEdits();
    private long openGeneration;
    private final File sessionDirectory;
    private TaskEditorSessionStore session;
    private Bundle reference;
    private boolean cleared;
    private String creationRequest;
    private static final String SESSION_ID = "session_id";
    private static final String CREATION_REQUEST = "creation_request";

    TaskEditorViewModel(CatalogUseCases catalog, CurrentDayPreparation currentDay,
                        Clock clock, AppLogger logger, UiTextProvider texts,
                        SavedStateHandle savedState, ExecutorService worker, File sessionDirectory) {
        this.sessionDirectory = sessionDirectory;
        this.catalog = catalog;
        this.currentDay = currentDay;
        this.clock = clock;
        this.logger = logger;
        this.texts = texts;
        this.savedState = savedState;
        this.worker = worker;
        reference = savedState.get(SAVED_EDITOR);
        requestState = new TaskEditorRequestSavedStateAdapter(savedState);
        var requests = requestState.restore();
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
            SheetData sheet = editor.open && !editor.loading && editor.taskId != null
                    ? loadSheet(TaskId.of(editor.taskId), null) : null;
            synchronized (actionLock) {
                synchronized (lock) {
                    if (generation != openGeneration) {
                        if (!cleared && recovered != null && !committed) discard(recovered);
                        return;
                    }
                    session = committed ? null : recovered;
                    creationRequest = receipt;
                    current = sheet == null ? current.withContent(editor, openGeneration)
                            : new TaskEditorScreenState(editor, current.requests, generation,
                                    sheet.calendar, sheet.history, false);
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
                current = current.withContent(EditorUiState.closed(), openGeneration);
                enqueueLocked(new TaskEditorRequest(requestState.nextId(), texts.text(R.string.error_editor_session_restore)));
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
        } else if (action instanceof TaskEditorAction.Input)
            input((TaskEditorAction.Input) action);
        else if (action instanceof TaskEditorAction.RequestAcknowledged)
            acknowledgeRequest(((TaskEditorAction.RequestAcknowledged) action).requestId);
        else throw new IllegalArgumentException("Editor input requires its opening generation");
    }

    private void input(TaskEditorAction.Input input) {
        synchronized (lock) {
            if (input.generation != openGeneration) return;
            TaskEditorStateReducer.Transition next =
                    edits.reduce(current.content, input.event, clock.today());
            switch (next.effect) {
                case SAVE -> persistDraft(next.state);
                case DELETE -> delete(next.state.taskId);
                case DISMISS -> dismiss();
                case NONE -> {
                    if (next.state != current.content) setContent(next.state);
                }
            }
        }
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
                var details = catalog.loadTaskCatalog.find(TaskId.of(taskId));
                if (details == null) {
                    finish(key);
                    failLoad(generation, texts.text(R.string.error_task_missing),
                            new IllegalArgumentException("Missing task " + taskId));
                    return;
                }
                if (details.task.kind == de.thonktank.autosecretary.domain.model.TaskKind.FLOW) {
                    finish(key);
                    synchronized (lock) {
                        if (generation != openGeneration) return;
                        current = current.withContent(EditorUiState.closed(), openGeneration);
                        persistContent();
                        enqueueLocked(new TaskEditorRequest(requestState.nextId(), "Ablauf bearbeiten", taskId));
                    }
                    return;
                }
                EditorUiState loaded = EditorUiState.edit(details);
                if (addStep) loaded = TaskEditorStateReducer.addStep(loaded);
                else if (stepId != null) loaded = TaskEditorStateReducer.expandStep(loaded, stepId);
                var sheet = loadSheet(details.task.id, details.task.calendar);
                finish(key);
                synchronized (lock) {
                    if (generation != openGeneration) return;
                    current = new TaskEditorScreenState(loaded, current.requests, generation,
                            sheet.calendar, sheet.history, false);
                    persistContent();
                    state.setValue(current);
                }
            } catch (RuntimeException error) {
                finish(key);
                failLoad(generation, texts.text(R.string.error_editor_load), error);
            }
        });
    }

    private static final class SheetData {
        final TaskCalendar calendar;
        final LoadTaskHistory.History history;

        SheetData(TaskCalendar calendar, LoadTaskHistory.History history) {
            this.calendar = calendar;
            this.history = history;
        }
    }

    private SheetData loadSheet(TaskId id, TaskCalendar calendar) {
        try {
            if (calendar == null) {
                var item = catalog.loadTaskCatalog.find(id);
                if (item != null) calendar = item.task.calendar;
            }
            return new SheetData(calendar, catalog.loadTaskHistory.load(id, clock.today()));
        } catch (RuntimeException error) {
            logger.error("TaskEditorViewModel", "Unable to load the task history", error);
            return new SheetData(calendar, null);
        }
    }

    private void dismiss() {
        synchronized (lock) { openGeneration++; }
        setContent(EditorUiState.closed());
    }

    private void persistDraft(EditorUiState draft) {
        Set<ValidationIssue> issues = new TaskEditorValidator().issues(draft, clock.today());
        if (!issues.isEmpty()) {
            setContent(TaskEditorStateReducer.routeValidationFailure(draft, issues));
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
                    currentDay.prepare();
                } catch (RuntimeException runtimeError) {
                    logger.error("TaskEditorViewModel",
                            "Task saved but current day refresh failed", runtimeError);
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
                catalog.definitions.delete(TaskId.of(taskId));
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
            current = current.withContent(EditorUiState.closed(), openGeneration);
            persistContent();
            enqueueLocked(new TaskEditorRequest(requestState.nextId(), message));
        }
    }

    private void publishIfCurrent(long generation, EditorUiState value) {
        synchronized (lock) {
            if (generation != openGeneration) return;
            if (value.conflict != null) edits.clear();
            current = current.edited(value, openGeneration, edits.getCanUndo());
            persistContent();
            state.setValue(current);
        }
    }

    private void setContent(EditorUiState value) {
        synchronized (lock) {
            current = current.edited(value, openGeneration, edits.getCanUndo());
            persistContent();
            state.setValue(current);
        }
    }

    private void publishRequests(PendingRequests<TaskEditorRequest> requests) {
        if (requests == current.requests) return;
        requestState.save(requests);
        current = current.withRequests(requests);
        state.setValue(current);
    }

    private void acknowledgeRequest(String requestId) {
        synchronized (lock) { publishRequests(current.requests.acknowledge(requestId)); }
    }

    private void enqueueLocked(TaskEditorRequest request) {
        publishRequests(current.requests.enqueue(request));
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
                    enqueueLocked(new TaskEditorRequest(requestState.nextId(), texts.text(R.string.error_editor_session_write)));
                }
            }
            return reference == null ? new Bundle() : reference;
        }
    }

    private void endSession() {
        edits.clear();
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

    public static TaskSlot defaultSlot(LocalTime time) {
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
            return (T) new TaskEditorViewModel(container.catalog, container.currentDay,
                    container.clock, container.logger,
                    container.texts, SavedStateHandleSupport.createSavedStateHandle(extras),
                    workers.get(), new File(java.util.Objects.requireNonNull(
                            extras.get(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY)).getNoBackupFilesDir(), "task-editor"));
        }
    }
}

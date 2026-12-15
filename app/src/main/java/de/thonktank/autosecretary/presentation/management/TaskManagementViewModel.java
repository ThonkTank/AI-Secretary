package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import androidx.annotation.NonNull;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.UiCommand;

import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.usecase.UpdateTask;
import de.thonktank.autosecretary.domain.repository.TaskCatalogQuery;
import de.thonktank.autosecretary.domain.usecase.DeleteTask;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveResult;
import de.thonktank.autosecretary.domain.steps.MoveTaskStep;
import de.thonktank.autosecretary.domain.steps.StepMoveRequest;
import de.thonktank.autosecretary.domain.steps.StepTransferResult;
import de.thonktank.autosecretary.domain.steps.StepSwapRequest;
import de.thonktank.autosecretary.domain.steps.SwapTaskSteps;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import de.thonktank.autosecretary.presentation.navigation.AppNavigator;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Independent state owner and command boundary for the management tab. */
public final class TaskManagementViewModel extends ViewModel {
    /** SavedStateHandle is nested below this AndroidX registry key on already-installed versions. */
    public static final String REGISTRY_KEY = "androidx.lifecycle.ViewModelProvider.DefaultKey:"
            + "de.thonktank.autosecretary.presentation.alltasks.AllTasksViewModel";
    private final TaskListStateOwner taskList;

    private static final String SAVED_PRESENTATION = "all_tasks_filter";
    private static final String SAVED_REQUESTS = "all_tasks_requests";
    private static final String SAVED_REQUEST_SEQUENCE = "all_tasks_request_sequence";

    private final UpdateTask update;
    private final TaskCatalogQuery catalog;
    private final MoveScheduleEntry moveSchedule;
    private final MoveTaskStep moveStep;
    private final SwapTaskSteps swapSteps;
    private final DeleteTask deleteTask;
    private final UiTextProvider texts;
    private final AppNavigator navigator;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final LatestReadPipeline<PresentationInvalidation, TaskCatalog> reads;
    private final TaskManagementSavedStateAdapter savedStateAdapter = new TaskManagementSavedStateAdapter();
    private final TaskManagementRequestSavedStateAdapter requestStateAdapter =
            new TaskManagementRequestSavedStateAdapter();
    private final MutableStateFlow<TaskManagementScreenState> state;
    private final Set<UiCommand> running = new LinkedHashSet<>();
    private final Object lock = new Object();
    private final Object actionLock = new Object();
    private TaskManagementScreenState current;
    private long requestSequence;

    public TaskManagementViewModel(TaskCatalogQuery catalog, UpdateTask update, MoveScheduleEntry moveSchedule,
                      MoveTaskStep moveStep, SwapTaskSteps swapSteps, DeleteTask deleteTask,
                      UiTextProvider texts, SavedStateHandle savedState,
                      ExecutorService worker, PresentationInvalidationSource invalidations,
                      Executor collectionExecutor, AppNavigator navigator, TaskListStateOwner taskList) {
        this.taskList = taskList;
        this.catalog = catalog;
        this.update = update;
        this.moveSchedule = moveSchedule;
        this.moveStep = moveStep;
        this.swapSteps = swapSteps;
        this.deleteTask = deleteTask;
        this.texts = texts;
        if (navigator == null) throw new IllegalArgumentException("Navigator is required");
        this.navigator = navigator;
        this.savedState = savedState;
        this.worker = worker;
        TaskManagementPresentationState presentation = savedStateAdapter.decode(
                savedState.get(SAVED_PRESENTATION), taskList.legacyWeekday());
        List<TaskManagementRequest> requests = requestStateAdapter.decode(
                savedState.get(SAVED_REQUESTS));
        Long restoredSequence = savedState.get(SAVED_REQUEST_SEQUENCE);
        requestSequence = restoredSequence == null ? 0L : restoredSequence;
        for (TaskManagementRequest request : requests)
            requestSequence = Math.max(requestSequence, sequenceOf(request.id));
        current = new TaskManagementScreenState(TaskManagementUiState.from(null, presentation), requests)
                .withCatalogLoading(true);
        state = StateFlowKt.MutableStateFlow(current);
        taskList.bindControls(presentation.filter, presentation.priorityOrder,
                presentation.mode == TaskManagementUiState.Mode.SORT,
                (filter, order) -> updatePresentation(p -> p.withFilter(filter).withPriorityOrder(order)));
        if (collectionExecutor == null)
            reads = LatestReadPipeline.reading(invalidations.getCatalogChanges(), worker,
                    ignored -> catalog.execute(), this::publishCatalog,
                    this::catalogReadFailed);
        else
            reads = LatestReadPipeline.reading(invalidations.getCatalogChanges(), worker,
                    collectionExecutor, ignored -> catalog.execute(), this::publishCatalog,
                    this::catalogReadFailed);
    }

    public StateFlow<TaskManagementScreenState> state() { return state; }

    /** The only screen input. Synchronization makes reduction serial across all callers. */
    public void dispatch(TaskManagementAction action) {
        if (action == null) throw new IllegalArgumentException("Action is required");
        synchronized (actionLock) { reduce(action); }
    }

    private void reduce(TaskManagementAction action) {
        if (action instanceof TaskManagementAction.QueryChanged change)
            taskList.updateFilter(filter -> filter.withQuery(change.value));
        else if (action instanceof TaskManagementAction.StatusChanged change)
            taskList.updateFilter(filter -> filter.withStatus(change.value));
        else if (action instanceof TaskManagementAction.SlotsChanged change)
            taskList.updateFilter(filter -> filter.withSlots(change.value));
        else if (action instanceof TaskManagementAction.RecurrencesChanged change)
            taskList.updateFilter(filter -> filter.withRecurrences(change.value));
        else if (action instanceof TaskManagementAction.WeekdayChanged change)
            updatePresentation(p -> p.mode == TaskManagementUiState.Mode.SORT
                    ? p.withSortWeekday(change.value) : p);
        else if (action instanceof TaskManagementAction.ModeChanged mode) {
            updatePresentation(p -> p.withMode(mode.value));
            taskList.setActiveOnly(mode.value == TaskManagementUiState.Mode.SORT);
        } else if (action instanceof TaskManagementAction.ResetFilters) {
            updatePresentation(TaskManagementPresentationState::resetSortWeekdayIfVisible);
            taskList.updateFilter(TaskListFilter::resetVisibleFilters);
        } else if (action instanceof TaskManagementAction.CardToggled)
            updatePresentation(presentation -> presentation.toggleExpanded(
                    ((TaskManagementAction.CardToggled) action).cardKey));
        else if (action instanceof TaskManagementAction.SetPriority change) {
            run(new UiCommand(UiCommand.Kind.ORGANIZE, change.taskId.value), () -> {
                update.setPriority(change.taskId, change.priority);
                return 0;
            });
        } else if (action instanceof TaskManagementAction.ReorderPriority move) {
            run(new UiCommand(UiCommand.Kind.MOVE, move.source.value), () -> {
                update.reorderWithinPriority(move.source, move.target, move.after);
                return 0;
            });
        } else if (action instanceof TaskManagementAction.EditTask) {
            TaskManagementAction.EditTask edit = (TaskManagementAction.EditTask) action;
            navigator.navigate(AppDestination.editTask(edit.taskId));
        } else if (action instanceof TaskManagementAction.EditStep) {
            TaskManagementAction.EditStep edit = (TaskManagementAction.EditStep) action;
            navigator.navigate(AppDestination.editStep(edit.taskId, edit.stepId));
        } else if (action instanceof TaskManagementAction.AddStep) {
            TaskManagementAction.AddStep edit = (TaskManagementAction.AddStep) action;
            navigator.navigate(AppDestination.addStep(edit.taskId));
        } else if (action instanceof TaskManagementAction.DeleteRequested) {
            TaskManagementAction.DeleteRequested delete = (TaskManagementAction.DeleteRequested) action;
            enqueueRequest(TaskManagementRequest.confirmDelete(nextRequestId(), delete.taskId,
                    delete.title));
        } else if (action instanceof TaskManagementAction.RequestAcknowledged)
            acknowledgeRequest(((TaskManagementAction.RequestAcknowledged) action).requestId);
        else if (action instanceof TaskManagementAction.DeleteConfirmed)
            confirmDelete(((TaskManagementAction.DeleteConfirmed) action).requestId);
        else if (action instanceof TaskManagementAction.ScheduleMoved)
            moveSchedule(((TaskManagementAction.ScheduleMoved) action).request);
        else if (action instanceof TaskManagementAction.StepMoved)
            moveStep(((TaskManagementAction.StepMoved) action).request);
        else if (action instanceof TaskManagementAction.StepsSwapped)
            swapSteps(((TaskManagementAction.StepsSwapped) action).request);
        else throw new IllegalArgumentException("Unsupported action " + action.getClass());
    }

    private void moveSchedule(ScheduleMoveRequest request) {
        UiCommand key = new UiCommand(UiCommand.Kind.ORGANIZE,
                "schedule:" + request.entryId.value);
        run(key, () -> scheduleError(moveSchedule.execute(request)));
    }

    private void moveStep(StepMoveRequest request) {
        UiCommand key = new UiCommand(UiCommand.Kind.ORGANIZE, "step:" + request.stepId.value);
        run(key, () -> stepError(moveStep.execute(request)));
    }

    private void swapSteps(StepSwapRequest request) {
        UiCommand key = new UiCommand(UiCommand.Kind.ORGANIZE, "step:" + request.stepId.value);
        run(key, () -> stepError(swapSteps.execute(request)));
    }

    private void delete(TaskId taskId) {
        UiCommand key = new UiCommand(UiCommand.Kind.DELETE, taskId.value);
        run(key, () -> {
            deleteTask.execute(taskId);
            return 0;
        });
    }

    private void run(UiCommand key, Command command) {
        if (!begin(key)) return;
        worker.execute(() -> {
            try {
                int error = command.execute();
                if (error != 0) {
                    fail(key, texts.text(error));
                    return;
                }
                synchronized (lock) {
                    running.remove(key);
                }
            } catch (RuntimeException error) {
                fail(key, texts.text(R.string.error_change_save));
            }
        });
    }

    private int scheduleError(ScheduleMoveResult result) {
        switch (result) {
            case MOVED: return 0;
            case REJECTED_INACTIVE_TASK: return R.string.error_management_inactive;
            case REJECTED_DUPLICATE_SLOT: return R.string.error_schedule_duplicate;
            case REJECTED_TODAY_SLOT_OCCUPIED: return R.string.error_schedule_today_occupied;
            default: return R.string.error_task_missing;
        }
    }

    private int stepError(StepTransferResult result) {
        switch (result) {
            case DEFINITION_AND_TODAY_MOVED: case STEPS_SWAPPED: case UNCHANGED: return 0;
            case DEFINITION_ONLY_FOR_FUTURE:
                enqueueMessage(TaskManagementRequest.Kind.INFO,
                        texts.text(R.string.step_effective_next_occurrence));
                return 0;
            case REJECTED_ARCHIVED_TASK: return R.string.error_management_inactive;
            case REJECTED_OCCUPIED_TARGET: return R.string.error_step_target_occupied;
            case REJECTED_INVALID_POSITION_SEQUENCE: return R.string.error_step_order_invalid;
            default: return R.string.error_task_missing;
        }
    }

    private boolean begin(UiCommand key) {
        synchronized (lock) {
            if (!running.add(key)) return false;
            return true;
        }
    }

    private void fail(UiCommand key, String message) {
        synchronized (lock) { running.remove(key); }
        enqueueMessage(TaskManagementRequest.Kind.ERROR, message);
    }

    private void publishCatalog(TaskCatalog value) {
        synchronized (lock) {
            current = current.withContent(current.content.withCatalog(value)).withCatalogLoading(false);
            state.setValue(current);
        }
    }

    private void catalogReadFailed(Throwable error) {
        synchronized (lock) {
            current = current.withCatalogLoading(false);
            enqueueMessage(TaskManagementRequest.Kind.ERROR, texts.text(R.string.error_catalog_load));
            // Even deduplicated feedback must release a waiting restored menu.
            state.setValue(current);
        }
    }

    private void updatePresentation(PresentationChange change) {
        synchronized (lock) {
            TaskManagementPresentationState presentation = change.apply(current.content.presentation);
            current = current.withContent(TaskManagementUiState.from(current.content.catalog,
                    presentation));
            savedState.set(SAVED_PRESENTATION, savedStateAdapter.encode(presentation));
            state.setValue(current);
        }
    }

    private String nextRequestId() {
        synchronized (lock) {
            requestSequence++;
            savedState.set(SAVED_REQUEST_SEQUENCE, requestSequence);
            return "all-tasks:" + requestSequence;
        }
    }

    private void enqueueMessage(TaskManagementRequest.Kind kind, String message) {
        enqueueRequest(TaskManagementRequest.message(nextRequestId(), kind, message));
    }

    private void enqueueRequest(TaskManagementRequest request) {
        synchronized (lock) {
            TaskManagementScreenState next = current.enqueue(request);
            if (next == current) return;
            current = next;
            persistRequests();
            state.setValue(current);
        }
    }

    private void acknowledgeRequest(String requestId) {
        synchronized (lock) {
            TaskManagementScreenState next = current.acknowledge(requestId);
            if (next == current) return;
            current = next;
            persistRequests();
            state.setValue(current);
        }
    }

    private void confirmDelete(String requestId) {
        TaskId taskId;
        synchronized (lock) {
            TaskManagementRequest request = current.request(requestId);
            if (request == null || request.kind != TaskManagementRequest.Kind.CONFIRM_DELETE
                    || request.taskId == null) return;
            taskId = request.taskId;
            current = current.acknowledge(requestId);
            persistRequests();
            state.setValue(current);
        }
        delete(taskId);
    }

    private void persistRequests() {
        savedState.set(SAVED_REQUESTS, requestStateAdapter.encode(current.requests));
    }

    private static long sequenceOf(String requestId) {
        if (requestId == null || !requestId.startsWith("all-tasks:")) return 0L;
        try {
            return Long.parseLong(requestId.substring("all-tasks:".length()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    @Override public void onCleared() {
        reads.close();
        worker.shutdown();
    }

    private interface PresentationChange {
        TaskManagementPresentationState apply(TaskManagementPresentationState presentation);
    }
    private interface Command { int execute(); }

    public static final class Factory implements ViewModelProvider.Factory {
        private final TaskListStateOwner taskList;
        private final AppContainer container;
        private final AppNavigator navigator;
        private final Supplier<ExecutorService> workers;

        public Factory(AppContainer container, AppNavigator navigator, TaskListStateOwner taskList) {
            this(container, navigator, taskList, Executors::newSingleThreadExecutor);
        }

        Factory(AppContainer container, AppNavigator navigator, TaskListStateOwner taskList,
                Supplier<ExecutorService> workers) {
            this.taskList = taskList;
            this.container = container;
            this.navigator = navigator;
            this.workers = workers;
        }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(TaskManagementViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new TaskManagementViewModel(container.catalog.loadTaskCatalog, container.catalog.update,
                    container.catalog.moveScheduleEntry, container.catalog.moveTaskStep,
                    container.catalog.swapTaskSteps, container.catalog.delete, container.texts,
                    SavedStateHandleSupport.createSavedStateHandle(extras), workers.get(),
                    container.presentationInvalidations, null, navigator, taskList);
        }
    }
}

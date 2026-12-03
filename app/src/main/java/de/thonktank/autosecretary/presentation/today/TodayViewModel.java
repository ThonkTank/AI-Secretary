package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.StepToggleCommand;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.EditorStepState;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.RepetitionInputReducer;
import de.thonktank.autosecretary.RepetitionInputState;
import de.thonktank.autosecretary.RewardEffect;
import de.thonktank.autosecretary.RewardEffectQueue;
import de.thonktank.autosecretary.UiCommand;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.data.preferences.DisplayPreferences;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.today.AdvanceTodayStepResult;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveResult;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import de.thonktank.autosecretary.presentation.navigation.AppNavigator;
import de.thonktank.autosecretary.presentation.observable.DashboardInvalidationRouting;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.data.observable.ClockSnapshot;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerSession;

import java.time.LocalDate;
import java.util.Collections;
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

public final class TodayViewModel extends ViewModel {
    private static final String SAVED_REQUESTS = "today_requests";
    private static final String SAVED_REQUEST_SEQUENCE = "today_request_sequence";
    private static final String SAVED_TIMER_PERMISSION_WARNED = "today_timer_permission_warned";
    private final TodayUseCases today;
    @Nullable private final FlowUseCases flows;
    @Nullable private final FlowDeadlineScheduler flowDeadlines;
    private final CatalogUseCases catalog;
    private final DashboardPresenter dashboard;
    private final CalendarDataSource calendar;
    private final UiPreferences preferences;
    private final Clock clock;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final AppNavigator navigator;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final LatestReadPipeline<PresentationInvalidation, Content> contentReads;
    private final LatestReadPipeline<PresentationInvalidation, FocusStepLimit> appearanceReads;
    private final RewardEffectQueue rewardQueue = new RewardEffectQueue();
    private final RepetitionInputReducer repetitionInputReducer = new RepetitionInputReducer();
    private final TodayRequestSavedStateAdapter requestState =
            new TodayRequestSavedStateAdapter();
    private final MutableStateFlow<TodayScreenState> state;
    private final Object stateLock = new Object();
    private final Object actionLock = new Object();
    private final TodayCoordinator todayCoordinator;
    private final TodayStepDialogs stepDialogs;
    @Nullable private final TimerManager timers;
    private final StepToggleCommand stepToggle;
    private final TimerManager.Listener timerListener = this::publishTimers;
    private boolean timerPermissionWarningShown;
    private TodayScreenState current;
    private LocalDate loadedDate;
    private TodayUiModel overview = TodayUiModel.empty();
    private boolean allTasksVisible;
    private boolean listScopeKnown;
    private boolean overviewLoaded;
    private boolean restoringSelection;
    public void showAllExecutions(boolean all) {
        synchronized (actionLock) {
            if (listScopeKnown && all == allTasksVisible) return;
            listScopeKnown = true;
            allTasksVisible = all;
            if (overviewLoaded) selectTodayItem(selectedItemKey);
        }
    }
    private String selectedItemKey;
    private List<CalendarEventSnapshot> calendarEvents = Collections.emptyList();
    private long requestSequence;

    public TodayViewModel(AppContainer container, AppNavigator navigator,
                   SavedStateHandle savedState, ExecutorService worker) {
        this(container.today, container.catalog,
                container.dashboardPresenter, container.calendar,
                container.uiPreferences, container.clock, container.logger, container.texts,
                container.presentationInvalidations, container.timers, navigator,
                savedState, worker, null, container.flows,
                new FlowDeadlineScheduler(container.clockInvalidations::materializeForeground));
    }

    public TodayViewModel(TodayUseCases today, CatalogUseCases catalog,
                  DashboardPresenter dashboard,
                  CalendarDataSource calendar,
                  UiPreferences preferences, Clock clock, AppLogger logger,
                  UiTextProvider texts, PresentationInvalidationSource invalidations,
                  SavedStateHandle savedState, ExecutorService worker,
                  @Nullable Executor collectionExecutor) {
        this(today, catalog, dashboard, calendar, preferences, clock, logger, texts,
                invalidations,
                null, destination -> { }, savedState, worker, collectionExecutor);
    }

    public TodayViewModel(TodayUseCases today, CatalogUseCases catalog,
                  DashboardPresenter dashboard,
                  CalendarDataSource calendar,
                  UiPreferences preferences, Clock clock, AppLogger logger,
                  UiTextProvider texts, PresentationInvalidationSource invalidations,
                  @Nullable TimerManager timers, AppNavigator navigator,
                  SavedStateHandle savedState,
                  ExecutorService worker, @Nullable Executor collectionExecutor) {
        this(today, catalog, dashboard, calendar, preferences, clock, logger, texts, invalidations,
                timers, navigator, savedState, worker, collectionExecutor, null, null);
    }

    /** Shared production/test composition; flow scheduling exists before the initial read starts. */
    public TodayViewModel(TodayUseCases today, CatalogUseCases catalog,
                  DashboardPresenter dashboard, CalendarDataSource calendar,
                  UiPreferences preferences, Clock clock, AppLogger logger,
                  UiTextProvider texts, PresentationInvalidationSource invalidations,
                  @Nullable TimerManager timers, AppNavigator navigator, SavedStateHandle savedState,
                  ExecutorService worker, @Nullable Executor collectionExecutor,
                  @Nullable FlowUseCases flows, @Nullable FlowDeadlineScheduler flowDeadlines) {
        this.today = today;
        this.flows = flows;
        this.flowDeadlines = flowDeadlines;
        this.catalog = catalog;
        this.dashboard = dashboard;
        this.calendar = calendar;
        this.preferences = preferences;
        this.clock = clock;
        this.logger = logger;
        this.texts = texts;
        this.navigator = navigator;
        this.savedState = savedState;
        selectedItemKey = savedState.get("today_selected_item");
        restoringSelection = selectedItemKey != null;
        this.worker = worker;
        this.timers = timers;
        this.stepToggle = new StepToggleCommand(today.toggleStep, timers);
        DisplayPreferences display = preferences.displayPreferences();
        List<TodayRequest> restored = requestState.decode(savedState.get(SAVED_REQUESTS));
        Long sequence = savedState.get(SAVED_REQUEST_SEQUENCE);
        requestSequence = sequence == null ? 0L : sequence;
        for (TodayRequest request : restored)
            requestSequence = Math.max(requestSequence, sequenceOf(request.id));
        Boolean warned = savedState.get(SAVED_TIMER_PERMISSION_WARNED);
        timerPermissionWarningShown = Boolean.TRUE.equals(warned);
        TodayUiModel initial = TodayUiModel.empty();
        current = new TodayScreenState(TodayFeatureState.idle(initial), true,
                Collections.emptySet(), RepetitionInputState.idle(), display.focusStepLimit,
                timers == null ? TimerManager.Snapshot.empty() : timers.snapshot(),
                rewardQueue.snapshot(), restored);
        stepDialogs = new TodayStepDialogs(today, savedState, worker, texts, logger,
                this::publishStepDialog,
                (kind, message) -> enqueue(TodayRequest.feedback(nextRequestId(), kind, message)));
        current = current.withStepDialog(stepDialogs.draft());
        state = StateFlowKt.MutableStateFlow(current);
        todayCoordinator = new TodayCoordinator(initial,
                this::persistTodayReorder, this::publishTodayFeatureState);
        if (timers != null) timers.addListener(timerListener);
        DashboardInvalidationRouting routing = new DashboardInvalidationRouting(
                invalidations, this::loadedDashboardDate);
        if (collectionExecutor == null) {
            contentReads = LatestReadPipeline.prepared(routing.getContentChanges(), worker,
                    this::prepareContent, this::loadContent, this::publishContent,
                    this::contentReadFailed);
            appearanceReads = LatestReadPipeline.reading(routing.getTodayPreferenceChanges(), worker,
                    this::loadAppearance, this::publishAppearance,
                    this::appearanceReadFailed);
        } else {
            contentReads = LatestReadPipeline.prepared(routing.getContentChanges(), worker,
                    collectionExecutor, this::prepareContent, this::loadContent,
                    this::publishContent, this::contentReadFailed);
            appearanceReads = LatestReadPipeline.reading(routing.getTodayPreferenceChanges(), worker,
                    collectionExecutor, this::loadAppearance, this::publishAppearance,
                    this::appearanceReadFailed);
        }
    }

    public StateFlow<TodayScreenState> state() { return state; }

    /** The only Today input; host, view and worker races reduce serially. */
    public void dispatch(TodayAction action) {
        if (action == null) throw new IllegalArgumentException("Today action is required");
        synchronized (actionLock) { reduce(action); }
    }

    private void reduce(TodayAction action) {
        switch (action.kind) {
            case SELECT_TASK -> {
                String key = action.target.item.key();
                selectTodayItem(key.equals(selectedItemKey) ? null : key);
            }
            case SHOW_OVERVIEW -> selectTodayItem(null);
            case HIDE_TASK -> moveTodayItem(action.target.item, MoveTodayItem.Action.HIDE);
            case RESTORE_TASK -> moveTodayItem(action.target.item, MoveTodayItem.Action.RESTORE);
            case TOMORROW -> run(command(UiCommand.Kind.ORGANIZE, action.id), () -> today.moveItem.tomorrow(
                    TodayPlacement.Kind.valueOf(action.target.item.kind.name()), action.id, action.relatedId));
            case REORDER_TASK -> run(command(UiCommand.Kind.ORGANIZE, action.id),
                    () -> today.moveItem.drop(action.id, action.relatedId, action.value != 0));
            case DEFER -> moveTodayItem(action.target.item, MoveTodayItem.Action.LATER);
            case ADD_TODAY_STEP -> run(command(UiCommand.Kind.ORGANIZE, action.id), () -> {
                if (!today.addTodayStep.execute(action.id, action.text))
                    throw new IllegalArgumentException(texts.text(R.string.error_step_add));
            });
            case SORT_TODAY_STEPS -> run(command(UiCommand.Kind.ORGANIZE, action.id), () -> {
                TodayStepMoveResult result = today.moveTodayStep.reorder(action.id, action.order);
                if (!result.moved() && result.status != TodayStepMoveResult.Status.NO_CHANGE)
                    throw new IllegalArgumentException(texts.text(R.string.error_step_order_invalid));
            });
            case EDIT_STEP -> stepDialogs.open(TodayStepDialogs.Kind.STEP, action.id);
            case EDIT_STEP_NOTE -> stepDialogs.open(TodayStepDialogs.Kind.NOTE, action.id);
            case ADD_TASK -> navigator.navigate(AppDestination.newTask());
            case OPEN_TASK_MENU -> enqueue(TodayRequest.task(nextRequestId(),
                    TodayRequest.Kind.TASK_MENU, action.target));
            case EDIT_TASK -> {
                TodayRequest request = consume(action.id, TodayRequest.Kind.TASK_MENU);
                if (request != null)
                    navigator.navigate(AppDestination.editTask(TaskId.of(request.taskId)));
            }
            case REQUEST_MOVE_TASK -> replaceTaskRequest(action.id, TodayRequest.Kind.TASK_MENU,
                    TodayRequest.Kind.CHOOSE_MOVE);
            case MOVE_TASK -> {
                TodayRequest request = consume(action.id, TodayRequest.Kind.CHOOSE_MOVE);
                if (request != null) move(request.taskId, request.target.slot, action.slot);
            }
            case REQUEST_DELETE_TASK -> replaceTaskRequest(action.id, TodayRequest.Kind.TASK_MENU,
                    TodayRequest.Kind.CONFIRM_DELETE);
            case CONFIRM_DELETE_TASK -> {
                TodayRequest request = consume(action.id, TodayRequest.Kind.CONFIRM_DELETE);
                if (request != null) delete(request.taskId);
            }
            case CONFIRM_CLOSE_TASK -> {
                TodayRequest request = consume(action.id, TodayRequest.Kind.CONFIRM_CLOSE);
                if (request != null) close(request.taskId);
            }
            case ACKNOWLEDGE_REQUEST -> acknowledgeRequest(action.id);
            case ACKNOWLEDGE_REWARD -> publishRewards(rewardQueue.acknowledge(action.id));
            case COMPLETE_OCCURRENCE -> completeOccurrence(action.id);
            case REQUEST_CLOSE -> enqueue(TodayRequest.close(nextRequestId(), action.id, action.text));
            case COMPLETE_REMAINING -> completeRemaining(action.id);
            case HARVEST -> harvest(action.id);
            case COLLECT_READY -> runTodayReward(command(UiCommand.Kind.HARVEST, action.id),
                    () -> today.harvest.collectReady(action.id));
            case END_DAY_HINT -> enqueue(TodayRequest.feedback(nextRequestId(),
                    TodayRequest.Kind.INFO, texts.text(R.string.today_end_hint)));
            case REQUEST_END_DAY -> enqueue(TodayRequest.endDay(nextRequestId(), action.target, clock.today()));
            case CONFIRM_END_DAY -> {
                TodayRequest request = consume(action.id, TodayRequest.Kind.CONFIRM_END_DAY);
                if (request != null) endDay(request);
            }
            case START_FLOW_CANDIDATE -> startFlowCandidate(action.id, null);
            case START_FLOW_CANDIDATE_WITH_DELAY -> startFlowCandidate(action.id, action.longValue);
            case COMPLETE_FLOW_STEP -> completeFlowStep(action.id, null);
            case COMPLETE_FLOW_STEP_WITH_DELAY -> completeFlowStep(action.id, action.longValue);
            case COLLECT_FLOW -> collectFlow(action.id);
            case ADJUST_FLOW_WAIT -> adjustFlowWait(action.id, action.relatedId, action.longValue);
            case TOGGLE_STEP -> toggleStep(action.id, null);
            case TOGGLE_STEP_WITH_DELAY -> toggleStep(action.id, action.longValue);
            case FINISH_STEP -> finishStep(action.id);
            case ADVANCE_STEP -> runTodayAdvance(command(UiCommand.Kind.ADVANCE_TODAY_STEP,
                    action.id), action.id);
            case UNDO_OCCURRENCE -> undoOccurrence(action.id);
            case ADJUST_REPETITION, EDIT_REPETITION, SUBMIT_REPETITION, SUBMIT_NEXT_REPETITION -> reduceRepetitionInput(action);
            case START_DURATION_TIMER -> startDurationTimer(action.id, action.text, action.value);
            case PAUSE_TIMER -> {
                if (timers != null) timers.pause(action.id);
            }
            case RESUME_TIMER -> resumeTimer(action.id);
            case RESET_TIMER -> {
                if (timers != null) timers.reset(action.id);
            }
            case OBSERVE_TIMER -> {
                if (timers != null) timers.observeCompletion(action.id);
            }
            case SELECT_STEP, BEGIN_REORDER, PREVIEW_REORDER, CANCEL_REORDER, DROP_REORDER, MOVE_STEP ->
                    todayCoordinator.applyStepAction(action);
            default -> throw new AssertionError("Unhandled Today action " + action.kind);
        }
    }

    private void selectTodayItem(@Nullable String key) {
        restoringSelection = false;
        TodayUiModel selected = overview.select(key, allTasksVisible);
        selectedItemKey = selected.focus == null ? null : key;
        savedState.set("today_selected_item", selectedItemKey);
        todayCoordinator.rebind(selected);
    }

    private void publishStepDialog(@Nullable StepDialogDraft draft) {
        synchronized (stateLock) { publish(current.withStepDialog(draft)); }
    }

    @MainThread public void setStepDialogsAvailable(boolean available) { stepDialogs.setAvailable(available); }
    @MainThread public void changeStepEdit(EditorStepState value) { stepDialogs.changeStep(value); }
    @MainThread public void changeStepNote(String text) { stepDialogs.changeNote(text); }
    @MainThread public void cancelStepEdit() { stepDialogs.cancel(TodayStepDialogs.Kind.STEP); }
    @MainThread public void cancelStepNote() { stepDialogs.cancel(TodayStepDialogs.Kind.NOTE); }
    @MainThread public void saveStepEdit() { stepDialogs.save(TodayStepDialogs.Kind.STEP); }
    @MainThread public void saveStepNote() { stepDialogs.save(TodayStepDialogs.Kind.NOTE); }

    private void enqueue(TodayRequest request) {
        synchronized (stateLock) { publish(current.enqueue(request)); }
    }

    @Nullable private TodayRequest consume(String id, TodayRequest.Kind kind) {
        synchronized (stateLock) {
            TodayRequest request = current.request(id);
            if (request == null || request.kind != kind) return null;
            publish(current.acknowledge(id));
            return request;
        }
    }

    private void acknowledgeRequest(String id) {
        synchronized (stateLock) { publish(current.acknowledge(id)); }
    }

    private void replaceTaskRequest(String id, TodayRequest.Kind currentKind,
                                    TodayRequest.Kind nextKind) {
        synchronized (stateLock) {
            TodayRequest request = current.request(id);
            if (request == null || request.kind != currentKind) return;
            TodayRequest confirmation = TodayRequest.task(nextRequestId(),
                    nextKind, request.target);
            publish(current.replace(id, confirmation));
        }
    }

    private String nextRequestId() {
        synchronized (stateLock) {
            requestSequence++;
            savedState.set(SAVED_REQUEST_SEQUENCE, requestSequence);
            return "today-request-" + requestSequence;
        }
    }

    private static long sequenceOf(String id) {
        if (id == null || !id.startsWith("today-request-")) return 0L;
        try {
            return Long.parseLong(id.substring("today-request-".length()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private void reduceRepetitionInput(TodayAction action) {
        if ((action.kind == TodayAction.Kind.SUBMIT_REPETITION || action.kind == TodayAction.Kind.SUBMIT_NEXT_REPETITION)
                && restTimerBlocks(action.id)) {
            enqueue(TodayRequest.feedback(nextRequestId(), TodayRequest.Kind.INFO,
                    texts.text(R.string.rest_timer_still_running)));
            return;
        }
        RepetitionInputReducer.Submission submission;
        synchronized (stateLock) {
            RepetitionInputReducer.Result result = repetitionInputReducer.reduce(
                    current.repetitionInput, current.feature.focus, action);
            submission = result.submission;
            if (result.state != current.repetitionInput) {
                publish(current.withRepetitionInput(result.state));
            }
        }
        if (submission == null) return;
        if (submission.correction())
            correctRepetitionResult(submission);
        else recordRepetitionResult(submission);
    }

    private void recordRepetitionResult(RepetitionInputReducer.Submission submission) {
        runTodayStepResult(command(UiCommand.Kind.RECORD_REPETITION_RESULT, submission.stepId),
                () -> today.recordSetResult.execute(submission.stepId,
                        repetitionResult(submission)));
    }
    private void correctRepetitionResult(RepetitionInputReducer.Submission submission) {
        runTodayStepResult(command(UiCommand.Kind.CORRECT_REPETITION_RESULT, submission.stepId),
                () -> today.correctSetResult.execute(submission.stepId,
                        submission.editingIndex, repetitionResult(submission)));
    }

    private static SetResult repetitionResult(RepetitionInputReducer.Submission value) {
        return new SetResult(value.value);
    }
    private void close(String taskId) {
        runTodayReward(command(UiCommand.Kind.CLOSE, taskId),
                () -> today.closeOngoing.execute(TaskId.of(taskId)));
    }
    private void move(String taskId, @Nullable TaskSlot sourceSlot, TaskSlot targetSlot) {
        run(command(UiCommand.Kind.MOVE, taskId), () -> {
            ScheduleMoveResult result = catalog.moveTaskPlacement.execute(
                    TaskId.of(taskId), sourceSlot, targetSlot);
            if (result != ScheduleMoveResult.MOVED)
                throw new IllegalArgumentException(scheduleMoveMessage(result));
        });
    }
    private void delete(String taskId) {
        run(command(UiCommand.Kind.DELETE, taskId),
                () -> catalog.delete.execute(TaskId.of(taskId)));
    }

    private void completeOccurrence(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.COMPLETE, occurrenceId),
                () -> today.complete.execute(occurrenceId));
    }

    private void completeRemaining(String occurrenceId) {
        Set<String> timerStepIds = focusStepIds();
        runTodayReward(command(UiCommand.Kind.COMPLETE_REMAINING, occurrenceId),
                () -> {
                    RewardReceipt receipt = today.completeRemainingSteps.execute(occurrenceId);
                    if (timers != null)
                        for (String stepId : timerStepIds) timers.resetForStep(stepId);
                    return receipt;
                });
    }

    private void harvest(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.HARVEST, occurrenceId),
                () -> today.harvest.execute(occurrenceId));
    }

    private void endDay(TodayRequest request) {
        String occurrenceId = request.target.item.id;
        runTodayReward(command(UiCommand.Kind.HARVEST, occurrenceId), () -> {
            var result = today.harvest.endForToday(occurrenceId, request.requestedDay);
            if (timers != null) for (String stepId : result.timerSteps) timers.resetForStep(stepId);
            return result.reward;
        });
    }

    private void moveTodayItem(TodayItemTarget target, MoveTodayItem.Action action) {
        if (target == null) return;
        run(command(UiCommand.Kind.ORGANIZE, target.id), () -> today.moveItem.execute(
                TodayPlacement.Kind.valueOf(target.kind.name()),
                target.id, action));
    }

    private void startFlowCandidate(String candidateId, Long chosenDelayMillis) {
        if (flows == null) return;
        runTodayReward(command(UiCommand.Kind.TOGGLE_STEP, candidateId),
                () -> flows.startFlowCandidate.execute(candidateId, chosenDelayMillis).reward);
    }

    private void completeFlowStep(String runtimeStepId, Long chosenDelayMillis) {
        if (flows == null || flows.runtime == null) return;
        runTodayReward(command(UiCommand.Kind.TOGGLE_STEP, runtimeStepId),
                () -> flows.runtime.complete(runtimeStepId, chosenDelayMillis).reward);
    }

    private void collectFlow(String runId) {
        if (flows == null || flows.runtime == null) return;
        runTodayReward(command(UiCommand.Kind.HARVEST, runId), () -> flows.runtime.collect(runId).reward);
    }

    private void adjustFlowWait(String runId, String waitId, long readyAt) {
        if (flows == null || flows.runtime == null) return;
        run(command(UiCommand.Kind.TOGGLE_STEP, waitId), () -> flows.runtime.adjustWait(runId, waitId, readyAt));
    }

    private void toggleStep(String stepId, Long chosenDelayMillis) {
        runTodayReward(command(UiCommand.Kind.TOGGLE_STEP, stepId),
                () -> stepToggle.execute(stepId, chosenDelayMillis));
    }

    private void finishStep(String stepId) {
        runTodayReward(command(UiCommand.Kind.FINISH_STEP, stepId),
                () -> {
                    RewardReceipt receipt = today.finishStepForToday.execute(stepId);
                    if (timers != null) timers.resetForStep(stepId);
                    return receipt;
                });
    }

    private void undoOccurrence(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.UNDO, occurrenceId),
                () -> today.undoOccurrence.execute(occurrenceId));
    }

    private void startDurationTimer(String stepId, String title, int seconds) {
        if (timers == null) return;
        timers.start(stepId, title, TimerSession.Kind.DURATION, seconds);
        warnAboutTimerPermissions();
    }

    private void resumeTimer(String timerId) {
        if (timers != null) {
            timers.resume(timerId);
            warnAboutTimerPermissions();
        }
    }

    static UiCommand command(UiCommand.Kind kind, String id) {
        return new UiCommand(kind, id);
    }

    private void run(UiCommand key, Action action) {
        if (!begin(key, false)) return;
        worker.execute(() -> {
            try {
                action.run();
                finishCommand(key);
            } catch (IllegalArgumentException error) {
                fail(key, error.getMessage(), error);
            } catch (RuntimeException error) {
                fail(key, texts.text(R.string.error_change_save), error);
            }
        });
    }

    private void runTodayReward(UiCommand key, RewardAction action) {
        if (!begin(key, false)) return;
        worker.execute(() -> {
            try {
                RewardReceipt receipt = action.run();
                finishCommand(key);
                enqueueReward(receipt, key);
            } catch (IllegalArgumentException error) {
                fail(key, error.getMessage(), error);
            } catch (RuntimeException error) {
                fail(key, texts.text(R.string.error_change_save), error);
            }
        });
    }

    private void runTodayAdvance(UiCommand key, String stepId) {
        if (!begin(key, false)) return;
        worker.execute(() -> {
            try {
                AdvanceTodayStepResult result = today.advanceTodayStep.execute(stepId);
                finishCommand(key);
                enqueueReward(result.rewardReceipt, key);
            } catch (RuntimeException error) {
                fail(key, texts.text(R.string.error_change_save), error);
            }
        });
    }

    private void runTodayStepResult(UiCommand key, StepResultAction action) {
        if (!begin(key, false)) return;
        worker.execute(() -> {
            try {
                StepExecutionResult result = action.run();
                startRestTimerAfterRecordedSet(result);
                finishCommand(key);
                enqueueReward(result.rewardReceipt, key);
            } catch (IllegalArgumentException error) {
                fail(key, error.getMessage(), error);
            } catch (RuntimeException error) {
                fail(key, texts.text(R.string.error_change_save), error);
            }
        });
    }

    private void persistTodayReorder(TodayReducer.ReorderWrite write) {
        String commandId = write.commandId;
        UiCommand key = command(UiCommand.Kind.MOVE_TODAY_STEP, commandId);
        if (!begin(key, false)) return;
        worker.execute(() -> {
            try {
                TodayStepMoveResult result = today.moveTodayStep.execute(
                        write.stepId, write.beforeStepId);
                if (result.status == TodayStepMoveResult.Status.MOVED
                        || result.status == TodayStepMoveResult.Status.NO_CHANGE) {
                    todayCoordinator.reorderSucceeded(commandId, result);
                    finishCommand(key);
                } else {
                    todayCoordinator.reorderFailed(commandId);
                    fail(key, texts.text(R.string.error_change_save),
                            new IllegalArgumentException("Today reorder rejected: "
                                    + result.status));
                }
            } catch (RuntimeException error) {
                todayCoordinator.reorderFailed(commandId);
                fail(key, texts.text(R.string.error_change_save), error);
            }
        });
    }

    private void finishCommand(UiCommand key) {
        synchronized (stateLock) {
            Set<UiCommand> actions = new LinkedHashSet<>(current.runningActions);
            actions.remove(key);
            publish(current.withRunningActions(actions).withLoading(false));
        }
    }

    private void enqueueReward(RewardReceipt receipt, UiCommand key) {
        RewardEffect effect = RewardEffect.from(receipt, key);
        if (effect != null) publishRewards(rewardQueue.enqueue(effect));
    }

    private void publishRewards(RewardEffectQueue.Snapshot rewards) {
        synchronized (stateLock) { publish(current.withRewards(rewards)); }
    }

    private Content loadContent(PresentationInvalidation invalidation) {
        ClockSnapshot snapshot = invalidation.getClock();
        LocalDate today = snapshot == null ? clock.now().toLocalDate() : snapshot.getDate();
        boolean dashboardOnly = invalidation.getCause() == PresentationInvalidationCause.DATABASE
                && loadedDashboardDate() != null;
        return new Content(dashboard.loadOverview(today), dashboardOnly ? null : calendar.loadToday(), today);
    }

    private void prepareContent(PresentationInvalidation invalidation) {
        if (invalidation.getCause() != PresentationInvalidationCause.CALENDAR
                && invalidation.getCause() != PresentationInvalidationCause.CALENDAR_POLICY)
            dashboard.prepare();
    }

    private FocusStepLimit loadAppearance(PresentationInvalidation invalidation) {
        DisplayPreferences display = invalidation.getDisplayPreferences();
        return (display == null ? preferences.displayPreferences() : display).focusStepLimit;
    }

    private LocalDate loadedDashboardDate() {
        synchronized (stateLock) { return loadedDate; }
    }

    private boolean begin(UiCommand key, boolean loading) {
        synchronized (stateLock) {
            if (current.runningActions.contains(key)) return false;
            Set<UiCommand> actions = new LinkedHashSet<>(current.runningActions);
            actions.add(key);
            TodayScreenState next = current.withRunningActions(actions);
            if (loading) next = next.withLoading(true);
            publish(next);
            return true;
        }
    }

    private void publishContent(Content content) {
        List<CalendarEventSnapshot> eventsSnapshot;
        synchronized (stateLock) {
            eventsSnapshot = content.calendar == null
                    ? calendarEvents : content.calendar.events();
            if (content.calendar != null)
                calendarEvents = Collections.unmodifiableList(
                        new java.util.ArrayList<>(eventsSnapshot));
        }
        TodayUiModel composed = content.dashboard.withCalendar(eventsSnapshot);
        synchronized (stateLock) { loadedDate = content.date; }
        if (flowDeadlines != null) flowDeadlines.update(composed.flowRuns);
        synchronized (actionLock) {
            overview = composed;
            overviewLoaded = true;
            if (restoringSelection && !listScopeKnown)
                todayCoordinator.rebind(overview);
            else
                selectTodayItem(selectedItemKey);
        }
    }

    private void fail(UiCommand key, String message, RuntimeException error) {
        logger.error("TodayViewModel", "Presentation operation failed: " + key, error);
        String feedback = message == null || message.trim().isEmpty()
                ? texts.text(R.string.error_change_save) : message;
        synchronized (stateLock) {
            Set<UiCommand> actions = new LinkedHashSet<>(current.runningActions);
            actions.remove(key);
            TodayRequest request = TodayRequest.feedback(nextRequestId(),
                    TodayRequest.Kind.ERROR, feedback);
            publish(current.withRunningActions(actions).withLoading(false).enqueue(request));
        }
    }

    private void contentReadFailed(Throwable error) {
        logger.error("TodayViewModel", "Today projection failed", error);
        synchronized (stateLock) {
            TodayRequest request = TodayRequest.feedback(nextRequestId(),
                    TodayRequest.Kind.ERROR, texts.text(R.string.error_dashboard_load));
            publish(current.withLoading(false).enqueue(request));
        }
    }

    private void appearanceReadFailed(Throwable error) {
        logger.error("TodayViewModel", "Today preference projection failed", error);
    }

    private void publishTodayFeatureState(TodayFeatureState feature) {
        synchronized (stateLock) { publish(current.withFeature(feature)); }
    }

    private void publishAppearance(FocusStepLimit focusStepLimit) {
        synchronized (stateLock) { publish(current.withFocusStepLimit(focusStepLimit)); }
    }

    private void publishTimers(TimerManager.Snapshot snapshot) {
        synchronized (stateLock) { publish(current.withTimers(snapshot)); }
    }

    private Set<String> focusStepIds() {
        Set<String> stepIds = new LinkedHashSet<>();
        TodayUiModel today;
        synchronized (stateLock) { today = current.today(); }
        if (today.focus != null)
            for (de.thonktank.autosecretary.presentation.today.FocusStepUiModel step
                    : today.focus.steps) stepIds.add(step.id);
        return stepIds;
    }

    private void startRestTimerAfterRecordedSet(StepExecutionResult result) {
        if (timers == null || result.status != StepExecutionResult.Status.RECORDED
                || result.step == null) return;
        int seconds = result.step.prescription.rest.effectiveSeconds(
                preferences.restTimerDefaultSeconds());
        if (seconds < 1) return;
        timers.start(result.step.id, result.step.text, TimerSession.Kind.REST, seconds);
        warnAboutTimerPermissions();
    }

    private boolean restTimerBlocks(String stepId) {
        if (timers == null) return false;
        TimerSession session = timers.snapshot().forStep(stepId);
        return session != null && session.kind == TimerSession.Kind.REST
                && (session.state == TimerSession.State.RUNNING
                || session.state == TimerSession.State.PAUSED);
    }

    private void warnAboutTimerPermissions() {
        if (timers == null || timerPermissionWarningShown || !timers.snapshot().degraded()) return;
        timerPermissionWarningShown = true;
        savedState.set(SAVED_TIMER_PERMISSION_WARNED, true);
        enqueue(TodayRequest.timerPermissions(nextRequestId()));
    }

    private String scheduleMoveMessage(ScheduleMoveResult result) {
        switch (result) {
            case REJECTED_INACTIVE_TASK: return texts.text(R.string.error_management_inactive);
            case REJECTED_DUPLICATE_SLOT: return texts.text(R.string.error_schedule_duplicate);
            case REJECTED_TODAY_SLOT_OCCUPIED:
                return texts.text(R.string.error_schedule_today_occupied);
            default: return texts.text(R.string.error_task_missing);
        }
    }

    public void setFlowForeground(boolean foreground) {
        if (flowDeadlines != null) flowDeadlines.setForeground(foreground);
    }

    @Override public void onCleared() {
        stepDialogs.close();
        if (flowDeadlines != null) flowDeadlines.close();
        contentReads.close();
        appearanceReads.close();
        if (timers != null) timers.removeListener(timerListener);
        worker.shutdown();
    }

    interface Action { void run(); }
    interface RewardAction { RewardReceipt run(); }
    interface StepResultAction { StepExecutionResult run(); }

    private static final class Content {
        final TodayUiModel dashboard;
        final CalendarResult calendar;
        final LocalDate date;
        Content(TodayUiModel dashboard, CalendarResult calendar, LocalDate date) {
            this.dashboard = dashboard;
            this.calendar = calendar;
            this.date = date;
        }
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        private final AppNavigator navigator;
        private final Supplier<ExecutorService> workers;

        public Factory(AppContainer container, AppNavigator navigator) {
            this(container, navigator, Executors::newSingleThreadExecutor);
        }

        Factory(AppContainer container, AppNavigator navigator,
                Supplier<ExecutorService> workers) {
            this.container = container;
            this.navigator = navigator;
            this.workers = workers;
        }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(TodayViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new TodayViewModel(container, navigator,
                    SavedStateHandleSupport.createSavedStateHandle(extras), workers.get());
        }
    }

    private void publish(TodayScreenState value) {
        current = value;
        savedState.set(SAVED_REQUESTS, requestState.encode(value.requests));
        state.setValue(value);
    }
}

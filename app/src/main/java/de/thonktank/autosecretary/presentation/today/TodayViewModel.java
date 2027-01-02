package de.thonktank.autosecretary.presentation.today;

import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner;
import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.editor.EditorStepChange;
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
import de.thonktank.autosecretary.data.preferences.DisplayPreferences;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.domain.today.TodayStepMoveResult;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.DashboardPresenter;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import de.thonktank.autosecretary.presentation.navigation.AppNavigator;
import de.thonktank.autosecretary.presentation.observable.DashboardInvalidationRouting;
import de.thonktank.autosecretary.presentation.observable.DayRefresh;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerSession;

import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

public final class TodayViewModel extends ViewModel {
    private static final String SAVED_TIMER_PERMISSION_WARNED = "today_timer_permission_warned";
    private final TodayUseCases today;
    @Nullable private final FlowUseCases flows;
    @Nullable private final FlowDeadlineScheduler flowDeadlines;
    private final CatalogUseCases catalog;
    private final TodayContentReader contents;
    private final UiPreferences preferences;
    private final Clock clock;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final AppNavigator navigator;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final LatestReadPipeline<DayRefresh, TodayContentReader.Content> contentReads;
    private final LatestReadPipeline<PresentationInvalidation, FocusStepLimit> appearanceReads;
    private final RewardEffectQueue rewardQueue = new RewardEffectQueue();
    private final RepetitionInputReducer repetitionInputReducer = new RepetitionInputReducer();
    private final TodayRequestSavedStateAdapter requestState;
    private final MutableStateFlow<TodayScreenState> state;
    private final Object stateLock = new Object();
    private final Object actionLock = new Object();
    private final TodayCoordinator todayCoordinator;
    private final TodayStepDialogs stepDialogs;
    @Nullable private final TimerManager timers;
    private final TimerManager.Listener timerListener = this::publishTimers;
    private boolean timerPermissionWarningShown;
    private TodayScreenState current;
    private LocalDate loadedDate;
    public final TaskListStateOwner taskList;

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
        this.contents = new TodayContentReader(clock::today, dashboard::prepareDate,
                dashboard::loadOverview, calendar::loadToday, calendar::isCurrent);
        this.preferences = preferences;
        this.clock = clock;
        this.logger = logger;
        this.texts = texts;
        this.navigator = navigator;
        this.savedState = savedState;
        this.worker = worker;
        this.timers = timers;
        DisplayPreferences display = preferences.displayPreferences();
        requestState = new TodayRequestSavedStateAdapter(savedState);
        var restored = requestState.restore();
        Boolean warned = savedState.get(SAVED_TIMER_PERMISSION_WARNED);
        timerPermissionWarningShown = Boolean.TRUE.equals(warned);
        TodayUiModel initial = TodayUiModel.empty().select(null, TaskListStateOwner.restoredScope(savedState));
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
        taskList = new TaskListStateOwner(savedState, todayCoordinator::rebind);
        if (timers != null) timers.addListener(timerListener);
        DashboardInvalidationRouting routing = new DashboardInvalidationRouting(
                invalidations, this::loadedDashboardDate, contents::calendarExpired);
        contentReads = DayRefresh.observe(routing.getContentChanges(), DayRefresh::today,
                worker, collectionExecutor, this::prepareContent, ignored -> contents.read(),
                this::publishContent, this::contentReadFailed);
        appearanceReads = LatestReadPipeline.reading(routing.getTodayPreferenceChanges(), worker,
                collectionExecutor, this::loadAppearance, this::publishAppearance,
                this::appearanceReadFailed);
        stepDialogs.reconcileRestoredDraft();
    }

    public StateFlow<TodayScreenState> state() { return state; }

    /** The only Today input; host, view and worker races reduce serially. */
    public void dispatch(TodayAction action) {
        if (action == null) throw new IllegalArgumentException("Today action is required");
        synchronized (actionLock) { reduce(action); }
    }

    private void reduce(TodayAction action) {
        if (action instanceof TodayAction.StepInteraction step) todayCoordinator.applyStepAction(step);
        else if (action instanceof TodayAction.Repetition input) reduceRepetitionInput(input);
        else if (action instanceof TodayAction.StartDurationTimer start)
            startDurationTimer(start.stepId, start.title, start.seconds);
        else if (action instanceof TodayAction.Timer timer) controlTimer(timer);
        else if (action instanceof TodayAction.AcknowledgeReward ack)
            acknowledgeReward(ack.rewardId);
        else if (action instanceof TodayAction.ListAction input) updateList(input);
        else if (action instanceof TodayAction.Dialog input) handleDialog(input);
        else if (action instanceof TodayAction.Occurrence input) updateOccurrence(input);
        else if (action instanceof TodayAction.Step input) handleStep(input);
        else if (action instanceof TodayAction.Flow input) handleFlow(input);
        else throw new AssertionError(action.getClass());
    }

    private void updateList(TodayAction.ListAction action) {
        if (action instanceof TodayAction.AddTask) navigator.navigate(AppDestination.newTask());
        else if (action instanceof TodayAction.ShowOverview) taskList.collapse();
        else if (action instanceof TodayAction.ChooseScope choice) taskList.chooseScope(choice.scope);
        else if (action instanceof TodayAction.SelectTask select) taskList.toggle(select.item.key());
        else if (action instanceof TodayAction.HideTask hide)
            moveTodayItem(hide.item, MoveTodayItem.Action.HIDE);
        else if (action instanceof TodayAction.RestoreTask restore)
            moveTodayItem(restore.item, MoveTodayItem.Action.RESTORE);
        else if (action instanceof TodayAction.Defer defer)
            moveTodayItem(defer.item, MoveTodayItem.Action.LATER);
        else if (action instanceof TodayAction.Tomorrow move) {
            var item = move.item;
            run(command(UiCommand.Kind.ORGANIZE, item.id),
                    () -> today.moveItem.tomorrow(item.kind, item.id, move.stepId));
        } else if (action instanceof TodayAction.ReorderTask move) {
            String source = move.source.key();
            run(command(UiCommand.Kind.MOVE, source),
                    () -> today.moveItem.drop(source, move.anchor.key(), move.after));
        } else throw new AssertionError(action.getClass());
    }

    private void handleDialog(TodayAction.Dialog action) {
        if (action instanceof TodayAction.OpenTaskMenu menu)
            enqueue(TodayRequest.task(nextRequestId(), TodayRequest.Kind.TASK_MENU, menu.target));
        else if (action instanceof TodayAction.RequestClose close)
            enqueue(TodayRequest.close(nextRequestId(), close.taskId, close.title));
        else if (action instanceof TodayAction.RequestEndDay end)
            enqueue(TodayRequest.endDay(nextRequestId(), end.target, clock.today()));
        else if (action instanceof TodayAction.EndDayHint)
            enqueue(TodayRequest.feedback(nextRequestId(), TodayRequest.Kind.INFO, texts.text(R.string.today_end_hint)));
        else if (action instanceof TodayAction.EditTask edit) {
            TodayRequest request = consume(edit.requestId, TodayRequest.Kind.TASK_MENU);
            if (request != null) navigator.navigate(AppDestination.editTask(TaskId.of(request.taskId)));
        } else if (action instanceof TodayAction.RequestDeleteTask delete)
            replaceTaskRequest(delete.requestId, TodayRequest.Kind.TASK_MENU, TodayRequest.Kind.CONFIRM_DELETE);
        else if (action instanceof TodayAction.ConfirmDeleteTask confirm) {
            TodayRequest request = consume(confirm.requestId, TodayRequest.Kind.CONFIRM_DELETE);
            if (request != null) delete(request.taskId);
        } else if (action instanceof TodayAction.ConfirmCloseTask confirm) {
            TodayRequest request = consume(confirm.requestId, TodayRequest.Kind.CONFIRM_CLOSE);
            if (request != null) close(request.taskId);
        } else if (action instanceof TodayAction.ConfirmEndDay confirm) {
            TodayRequest request = consume(confirm.requestId, TodayRequest.Kind.CONFIRM_END_DAY);
            if (request != null) endDay(request);
        } else if (action instanceof TodayAction.AcknowledgeRequest ack) acknowledgeRequest(ack.requestId);
        else throw new AssertionError(action.getClass());
    }

    private void updateOccurrence(TodayAction.Occurrence action) {
        String id = action.occurrenceId;
        if (action instanceof TodayAction.CompleteOccurrence) completeOccurrence(id);
        else if (action instanceof TodayAction.CompleteRemaining) completeRemaining(id);
        else if (action instanceof TodayAction.Harvest) harvest(id);
        else if (action instanceof TodayAction.CollectReady)
            runTodayReward(command(UiCommand.Kind.HARVEST, id),
                    () -> today.occurrences.collectReadyOccurrence(id));
        else if (action instanceof TodayAction.UndoOccurrence) undoOccurrence(id);
        else throw new AssertionError(action.getClass());
    }

    private void handleStep(TodayAction.Step action) {
        if (action instanceof TodayAction.CreateStep create) stepDialogs.create(create.occurrenceId);
        else if (action instanceof TodayAction.RemoveTodayStep remove) removeStep(remove.stepId);
        else if (action instanceof TodayAction.EditStep edit) stepDialogs.open(edit.stepId);
        else if (action instanceof TodayAction.FinishStep finish) finishStep(finish.stepId);
        else if (action instanceof TodayAction.AdvanceStep advance)
            runTodayAdvance(command(UiCommand.Kind.ADVANCE_TODAY_STEP, advance.stepId), advance.stepId);
        else if (action instanceof TodayAction.ToggleStep toggle) toggleStep(toggle.stepId, toggle.delayMillis);
        else throw new AssertionError(action.getClass());
    }

    private void handleFlow(TodayAction.Flow action) {
        if (action instanceof TodayAction.StartFlowCandidate start)
            startFlowCandidate(start.candidateId, start.delayMillis);
        else if (action instanceof TodayAction.CompleteFlowStep complete)
            completeFlowStep(complete.runtimeStepId, complete.delayMillis);
        else if (action instanceof TodayAction.CollectFlow collect) collectFlow(collect.runId);
        else if (action instanceof TodayAction.AdjustFlowWait wait)
            adjustFlowWait(wait.runId, wait.waitId, wait.readyAtEpochMillis);
        else throw new AssertionError(action.getClass());
    }

    private void controlTimer(TodayAction.Timer action) {
        if (action instanceof TodayAction.ResumeTimer) resumeTimer(action.timerId);
        else if (timers != null) {
            if (action instanceof TodayAction.PauseTimer) timers.pause(action.timerId);
            else if (action instanceof TodayAction.ResetTimer) timers.reset(action.timerId);
            else if (action instanceof TodayAction.ObserveTimer) timers.observeCompletion(action.timerId);
            else throw new AssertionError(action.getClass());
        }
    }

    private void removeStep(String stepId) {
        run(command(UiCommand.Kind.ORGANIZE, stepId), () -> {
            var result = today.removeTodayStep.execute(stepId);
            if (result == de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.PROTECTED)
                throw new IllegalArgumentException(texts.text(R.string.error_step_remove_protected));
            if (result != de.thonktank.autosecretary.domain.usecase.RemoveTodayStep.Result.REMOVED)
                throw new IllegalArgumentException(texts.text(R.string.error_step_remove));
        });
    }

    private void publishStepDialog(@Nullable StepDialogDraft draft) {
        synchronized (stateLock) { publish(current.withStepDialog(draft)); }
    }

    @MainThread public void setStepDialogsAvailable(boolean available) { stepDialogs.setAvailable(available); }
    @MainThread public void changeStepEdit(String dialogId, String stepId, EditorStepChange change) {
        stepDialogs.changeStep(dialogId, stepId, change);
    }
    @MainThread public void changeStepNote(String text) { stepDialogs.changeNote(text); }
    @MainThread public void cancelStepDialog() { stepDialogs.cancel(); }
    @MainThread public void saveStepDialog() { stepDialogs.save(); }

    private void enqueue(TodayRequest request) {
        synchronized (stateLock) { publish(current.withRequests(current.requests.enqueue(request))); }
    }

    @Nullable private TodayRequest consume(String id, TodayRequest.Kind kind) {
        synchronized (stateLock) {
            TodayRequest request = current.request(id);
            if (request == null || request.kind != kind) return null;
            publish(current.withRequests(current.requests.acknowledge(id)));
            return request;
        }
    }

    private void acknowledgeRequest(String id) {
        synchronized (stateLock) { publish(current.withRequests(current.requests.acknowledge(id))); }
    }

    private void replaceTaskRequest(String id, TodayRequest.Kind currentKind,
                                    TodayRequest.Kind nextKind) {
        synchronized (stateLock) {
            TodayRequest request = current.request(id);
            if (request == null || request.kind != currentKind) return;
            TodayRequest confirmation = TodayRequest.task(nextRequestId(),
                    nextKind, request.target);
            publish(current.withRequests(current.requests.replace(id, confirmation)));
        }
    }

    private String nextRequestId() {
        synchronized (stateLock) {
            return requestState.nextId();
        }
    }

    private void reduceRepetitionInput(TodayAction.Repetition action) {
        if (action instanceof TodayAction.Submission && restTimerBlocks(action.stepId)) {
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
                () -> today.steps.recordSetResult(submission.stepId,
                        repetitionResult(submission)));
    }
    private void correctRepetitionResult(RepetitionInputReducer.Submission submission) {
        runTodayStepResult(command(UiCommand.Kind.CORRECT_REPETITION_RESULT, submission.stepId),
                () -> today.steps.correctSetResult(submission.stepId,
                        submission.editingIndex, repetitionResult(submission)));
    }

    private static SetResult repetitionResult(RepetitionInputReducer.Submission value) {
        return new SetResult(value.value);
    }
    private void close(String taskId) {
        runTodayReward(command(UiCommand.Kind.CLOSE, taskId),
                () -> today.occurrences.closeCondition(TaskId.of(taskId)));
    }
    private void delete(String taskId) {
        run(command(UiCommand.Kind.DELETE, taskId),
                () -> catalog.definitions.delete(TaskId.of(taskId)));
    }

    private void completeOccurrence(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.COMPLETE, occurrenceId),
                () -> today.occurrences.completeOccurrence(occurrenceId));
    }

    private void completeRemaining(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.COMPLETE_REMAINING, occurrenceId),
                () -> today.occurrences.completeRemainingSteps(occurrenceId));
    }

    private void harvest(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.HARVEST, occurrenceId),
                () -> today.occurrences.harvestOccurrence(occurrenceId));
    }

    private void endDay(TodayRequest request) {
        String occurrenceId = request.target.item.id;
        runTodayReward(command(UiCommand.Kind.HARVEST, occurrenceId),
                () -> today.occurrences.endForToday(occurrenceId, request.requestedDay));
    }

    private void moveTodayItem(TodayItemTarget target, MoveTodayItem.Action action) {
        if (target == null) return;
        run(command(UiCommand.Kind.ORGANIZE, target.id), () -> today.moveItem.execute(
                target.kind, target.id, action));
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
                () -> today.steps.toggleStep(stepId, chosenDelayMillis));
    }

    private void finishStep(String stepId) {
        runTodayReward(command(UiCommand.Kind.FINISH_STEP, stepId),
                () -> today.steps.finishStepForToday(stepId));
    }

    private void undoOccurrence(String occurrenceId) {
        runTodayReward(command(UiCommand.Kind.UNDO, occurrenceId),
                () -> today.occurrences.undoOccurrence(occurrenceId));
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

    private void run(UiCommand key, Runnable action) {
        runCommand(key, () -> {
            action.run();
            return null;
        }, true);
    }

    private void runTodayReward(UiCommand key, Supplier<RewardReceipt> action) {
        runCommand(key, action, true);
    }

    private void runTodayAdvance(UiCommand key, String stepId) {
        // Advance reports a general save error even for invalid input.
        runCommand(key, () -> today.steps.advanceStepWithPlannedResult(stepId).rewardReceipt, false);
    }

    private void runTodayStepResult(UiCommand key, Supplier<StepExecutionResult> action) {
        runTodayReward(key, () -> {
            StepExecutionResult result = action.get();
            if (result.status == StepExecutionResult.Status.REST_ACTIVE)
                enqueue(TodayRequest.feedback(nextRequestId(), TodayRequest.Kind.INFO,
                        texts.text(R.string.rest_timer_still_running)));
            if (result.restStarted) warnAboutTimerPermissions();
            return result.rewardReceipt;
        });
    }

    /** Standard write lifecycle; an absent receipt needs no presentation effect. */
    private void runCommand(UiCommand key, Supplier<RewardReceipt> action, boolean exposeValidationMessage) {
        if (!begin(key)) return;
        worker.execute(() -> {
            try {
                RewardReceipt receipt = action.get();
                finishCommand(key);
                if (receipt != null) enqueueReward(receipt, key);
            } catch (RuntimeException error) {
                String message = exposeValidationMessage && error instanceof IllegalArgumentException
                        ? error.getMessage() : texts.text(R.string.error_change_save);
                fail(key, message, error);
            }
        });
    }

    private void persistTodayReorder(TodayReducer.ReorderWrite write) {
        String commandId = write.commandId;
        UiCommand key = command(UiCommand.Kind.MOVE_TODAY_STEP, commandId);
        if (!begin(key)) return;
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
        if (effect == null) return;
        synchronized (stateLock) {
            publish(current.withRewards(rewardQueue.enqueue(effect)));
        }
    }

    private void acknowledgeReward(String rewardId) {
        synchronized (stateLock) {
            publish(current.withRewards(rewardQueue.acknowledge(rewardId)));
        }
    }

    private FocusStepLimit loadAppearance(PresentationInvalidation invalidation) {
        DisplayPreferences display = invalidation.getDisplayPreferences();
        return (display == null ? preferences.displayPreferences() : display).focusStepLimit;
    }

    private LocalDate loadedDashboardDate() {
        synchronized (stateLock) { return loadedDate; }
    }

    private boolean begin(UiCommand key) {
        synchronized (stateLock) {
            if (current.runningActions.contains(key)) return false;
            Set<UiCommand> actions = new LinkedHashSet<>(current.runningActions);
            actions.add(key);
            publish(current.withRunningActions(actions));
            return true;
        }
    }

    private void prepareContent(DayRefresh refresh) {
        contents.prepare(refresh);
        if (!contents.calendarPending()) return;
        synchronized (stateLock) {
            TodayUiModel today = current.today();
            if (!today.calendar.isEmpty())
                taskList.overviewChanged(today.withCalendar(Collections.emptyList()));
        }
    }

    private void publishContent(TodayContentReader.Content content) {
        contents.published(content);
        TodayUiModel composed = content.dashboard.withCalendarSnapshot(
                content.calendar.displayEvents());
        synchronized (stateLock) { loadedDate = content.date; }
        if (flowDeadlines != null) flowDeadlines.update(composed.flowRuns);
        taskList.overviewChanged(composed);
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
            publish(current.withRunningActions(actions).withLoading(false)
                    .withRequests(current.requests.enqueue(request)));
        }
    }

    private void contentReadFailed(Throwable error) {
        logger.error("TodayViewModel", "Today projection failed", error);
        boolean calendarFailed = contents.calendarPending() && contents.calendarReadStarted();
        if (calendarFailed) contents.calendarFailed();
        else contents.calendarReadSkipped();
        synchronized (stateLock) {
            if (calendarFailed) {
                TodayUiModel failed = current.today().withCalendar(Collections.singletonList(
                        CalendarEventSnapshot.status("calendar-status:error",
                                texts.text(R.string.calendar_error))));
                taskList.overviewChanged(failed);
            }
            TodayRequest request = TodayRequest.feedback(nextRequestId(),
                    TodayRequest.Kind.ERROR, texts.text(R.string.error_dashboard_load));
            publish(current.withLoading(false).withRequests(current.requests.enqueue(request)));
        }
    }

    private void appearanceReadFailed(Throwable error) {
        logger.error("TodayViewModel", "Today preference projection failed", error);
    }

    private void publishTodayFeatureState(TodayFeatureState feature) {
        synchronized (stateLock) { publish(current.withFeature(feature, current.loading && loadedDate == null)); }
    }

    private void publishAppearance(FocusStepLimit focusStepLimit) {
        synchronized (stateLock) { publish(current.withFocusStepLimit(focusStepLimit)); }
    }

    private void publishTimers(TimerManager.Snapshot snapshot) {
        synchronized (stateLock) { publish(current.withTimers(snapshot)); }
    }

    private boolean restTimerBlocks(String stepId) {
        return timers != null && timers.snapshot().restBlocks(stepId);
    }

    private void warnAboutTimerPermissions() {
        if (timers == null || timerPermissionWarningShown) return;
        // A platform capability query is advisory, never a failure of a committed write.
        try {
            if (!timers.snapshot().degraded()) return;
        } catch (RuntimeException error) {
            logger.error("TodayViewModel", "Could not check timer permissions", error);
            return;
        }
        timerPermissionWarningShown = true;
        savedState.set(SAVED_TIMER_PERMISSION_WARNED, true);
        enqueue(TodayRequest.timerPermissions(nextRequestId()));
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

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        private final AppNavigator navigator;
        private final boolean legacyAll;

        public Factory(AppContainer container, AppNavigator navigator, boolean legacyAll) {
            this.container = container;
            this.navigator = navigator;
            this.legacyAll = legacyAll;
        }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(TodayViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            var saved = SavedStateHandleSupport.createSavedStateHandle(extras);
            TaskListStateOwner.restoreLegacyScope(saved, legacyAll);
            return (T) new TodayViewModel(container, navigator, saved, Executors.newSingleThreadExecutor());
        }
    }

    private void publish(TodayScreenState value) {
        if (value.requests != current.requests) requestState.save(value.requests);
        current = value;
        state.setValue(value);
    }
}

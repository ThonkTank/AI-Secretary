package de.thonktank.autosecretary.presentation.options;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.CalendarPermissionStatus;
import de.thonktank.autosecretary.CalendarUiState;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.calendar.CalendarDataSource;
import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.data.preferences.DisplayPreferences;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.RequestSequence;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.OptionsInvalidationRouting;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource;
import de.thonktank.autosecretary.update.application.UpdateClock;
import de.thonktank.autosecretary.update.application.UpdateErrorReporter;
import de.thonktank.autosecretary.update.application.UpdateExecutor;
import de.thonktank.autosecretary.update.application.UpdateExecutorFactory;
import de.thonktank.autosecretary.update.application.UpdatePreferences;
import de.thonktank.autosecretary.update.application.UpdateRepository;
import de.thonktank.autosecretary.update.application.VerifiedUpdate;
import de.thonktank.autosecretary.update.domain.UpdateCheckResult;
import de.thonktank.autosecretary.update.domain.UpdateFailure;
import de.thonktank.autosecretary.update.domain.UpdateInfo;
import de.thonktank.autosecretary.update.presentation.UpdateUiState;

import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Sole state and action owner for options, permission and updater presentation. */
public final class OptionsViewModel extends ViewModel {
    private static final String INSTALL_SETTINGS_ID = "options_install_settings_id";
    private static final String SAVED_REQUESTS = "options_requests";
    private static final String SAVED_REQUEST_SEQUENCE = "options_request_sequence";

    private final UiPreferences preferences;
    private volatile CalendarResult publishedCalendar;
    private final Clock clock;
    private final AppLogger logger;
    private final UiTextProvider texts;
    private final UpdateRepository updateRepository;
    private final UpdatePreferences updatePreferences;
    private final UpdateErrorReporter updateErrors;
    private final UpdateClock updateClock;
    private final boolean automaticChecks;
    private final Runnable calendarInvalidated;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final UpdateExecutor updateWorker;
    private final LatestReadPipeline<PresentationInvalidation, Appearance> appearanceReads;
    private final LatestReadPipeline<PresentationInvalidation, CalendarResult> calendarReads;
    private final OptionsRequestSavedStateAdapter requestState =
            new OptionsRequestSavedStateAdapter();
    private final MutableStateFlow<OptionsScreenState> state;
    private final Object lock = new Object();
    private final Object actionLock = new Object();
    private OptionsScreenState current;
    private VerifiedUpdate verified;
    private long requestSequence;
    private long workflowGeneration;
    private boolean cleared;

    public OptionsViewModel(UiPreferences preferences, CalendarDataSource calendar, Clock clock,
                     AppLogger logger, UiTextProvider texts,
                     UpdateRepository updateRepository, UpdatePreferences updatePreferences,
                     UpdateErrorReporter updateErrors, UpdateClock updateClock,
                     boolean automaticChecks, Runnable calendarInvalidated,
                     SavedStateHandle savedState, ExecutorService worker,
                     UpdateExecutor updateWorker, PresentationInvalidationSource invalidations,
                     @Nullable Executor collectionExecutor) {
        this.preferences = required(preferences);
        required(calendar);
        this.clock = required(clock);
        this.logger = required(logger);
        this.texts = required(texts);
        this.updateRepository = required(updateRepository);
        this.updatePreferences = required(updatePreferences);
        this.updateErrors = required(updateErrors);
        this.updateClock = required(updateClock);
        this.automaticChecks = automaticChecks;
        this.calendarInvalidated = required(calendarInvalidated);
        this.savedState = required(savedState);
        this.worker = required(worker);
        this.updateWorker = required(updateWorker);

        DisplayPreferences display = preferences.displayPreferences();
        List<OptionsRequest> restored = requestState.decode(savedState.get(SAVED_REQUESTS));
        Long sequence = savedState.get(SAVED_REQUEST_SEQUENCE);
        requestSequence = sequence == null ? 0L : sequence;
        UpdateUiState update = UpdateUiState.idle();
        for (OptionsRequest request : restored) {
            requestSequence = Math.max(requestSequence, sequenceOf(request.id));
            if (request.kind == OptionsRequest.Kind.INSTALL_UPDATE) {
                update = UpdateUiState.checking();
            } else if (request.kind == OptionsRequest.Kind.UPDATE_AVAILABLE) {
                update = UpdateUiState.available(request.update);
            } else if (request.kind == OptionsRequest.Kind.UPDATE_ERROR) {
                update = UpdateUiState.error(request.errorKind, request.message);
            }
        }
        RequestSequence.checkpoint(savedState, SAVED_REQUEST_SEQUENCE, requestSequence);
        current = new OptionsScreenState(palette(display, clock.time()), display.themeMode,
                display.focusStepLimit, display.restTimerDefaultSeconds, display.comboPolicy,
                CalendarPermissionStatus.UNKNOWN,
                CalendarUiState.empty(), update, restored);
        String launchId = pendingInstallSettingsId();
        if (launchId != null) {
            OptionsRequest launch = current.request(launchId);
            if (launch == null || !launch.needsRevalidation() || launch.installPermissionResult != null)
                savedState.remove(INSTALL_SETTINGS_ID);
        }
        OptionsRequest pending = pendingRestore();
        if (pending != null) current = current.withUpdate(UpdateUiState.checking());
        state = StateFlowKt.MutableStateFlow(current.forHost());

        OptionsInvalidationRouting routing = new OptionsInvalidationRouting(invalidations,
                () -> publishedCalendar != null && !calendar.isCurrent(publishedCalendar));
        if (collectionExecutor == null) {
            appearanceReads = LatestReadPipeline.reading(routing.getAppearanceChanges(), worker,
                    this::loadAppearance, this::publishAppearance, this::appearanceReadFailed);
            calendarReads = LatestReadPipeline.reading(routing.getCalendarChanges(), worker,
                    ignored -> calendar.loadToday(), this::publishCalendar,
                    this::calendarReadFailed);
        } else {
            appearanceReads = LatestReadPipeline.reading(routing.getAppearanceChanges(), worker,
                    collectionExecutor, this::loadAppearance, this::publishAppearance,
                    this::appearanceReadFailed);
            calendarReads = LatestReadPipeline.reading(routing.getCalendarChanges(), worker,
                    collectionExecutor, ignored -> calendar.loadToday(), this::publishCalendar,
                    this::calendarReadFailed);
        }
        if (pending != null) startRestore(pending);
    }

    public StateFlow<OptionsScreenState> state() { return state; }

    /** Options action input; reduction is serial even when host and worker race. */
    public void dispatch(OptionsAction action) {
        if (action == null) throw new IllegalArgumentException("Action is required");
        synchronized (actionLock) { reduce(action); }
    }

    private void reduce(OptionsAction action) {
        if (action instanceof OptionsAction.ThemeSelected)
            preferences.setThemeMode(((OptionsAction.ThemeSelected) action).mode);
        else if (action instanceof OptionsAction.FocusStepLimitSelected)
            preferences.setFocusStepLimit(((OptionsAction.FocusStepLimitSelected) action).limit);
        else if (action instanceof OptionsAction.RestTimerDefaultChanged)
            preferences.setRestTimerDefaultSeconds(
                    ((OptionsAction.RestTimerDefaultChanged) action).seconds);
        else if (action instanceof OptionsAction.ComboPolicySelected)
            preferences.setComboPolicy(((OptionsAction.ComboPolicySelected) action).policy);
        else if (action instanceof OptionsAction.PermissionObserved)
            observePermission((OptionsAction.PermissionObserved) action);
        else if (action instanceof OptionsAction.CalendarPermissionSelected)
            requestCalendarPermission();
        else if (action instanceof OptionsAction.OpenFlowSetupSelected)
            enqueue(OptionsRequest.system(nextRequestId(), OptionsRequest.Kind.OPEN_FLOW_SETUP));
        else if (action instanceof OptionsAction.OpenFlowRunsSelected)
            enqueue(OptionsRequest.system(nextRequestId(), OptionsRequest.Kind.OPEN_FLOW_RUNS));
        else if (action instanceof OptionsAction.Resumed) {
            if (automaticChecks) check(true);
        } else if (action instanceof OptionsAction.ManualUpdateSelected)
            manualUpdateAction();
        else if (action instanceof OptionsAction.UpdateAccepted) {
            OptionsAction.UpdateAccepted accepted = (OptionsAction.UpdateAccepted) action;
            download(accepted.requestId, accepted.update);
        } else if (action instanceof OptionsAction.UpdatePostponed) {
            OptionsAction.UpdatePostponed postponed = (OptionsAction.UpdatePostponed) action;
            postponeOffer(postponed.requestId, postponed.update);
        } else if (action instanceof OptionsAction.InstallPermissionResult)
            completeInstallPermission((OptionsAction.InstallPermissionResult) action);
        else if (action instanceof OptionsAction.InstallerFailed) {
            failInstaller(((OptionsAction.InstallerFailed) action).requestId);
        } else if (action instanceof OptionsAction.RequestAcknowledged)
            acknowledge(((OptionsAction.RequestAcknowledged) action).requestId);
        else throw new IllegalArgumentException("Unsupported action " + action.getClass());
    }

    private void observePermission(OptionsAction.PermissionObserved action) {
        CalendarPermissionStatus permission = action.granted
                ? CalendarPermissionStatus.GRANTED
                : !preferences.calendarPermissionAsked() || action.showRationale
                ? CalendarPermissionStatus.REQUESTABLE
                : CalendarPermissionStatus.DENIED_TO_SETTINGS;
        boolean changed;
        synchronized (lock) {
            changed = current.calendarPermission != permission;
            if (changed) publish(current.withPermission(permission));
        }
        if (changed) calendarInvalidated.run();
    }

    private void requestCalendarPermission() {
        CalendarPermissionStatus permission;
        synchronized (lock) { permission = current.calendarPermission; }
        if (permission == CalendarPermissionStatus.GRANTED
                || permission == CalendarPermissionStatus.DENIED_TO_SETTINGS)
            enqueue(OptionsRequest.system(nextRequestId(),
                    OptionsRequest.Kind.OPEN_APP_SETTINGS));
        else {
            preferences.markCalendarPermissionAsked();
            enqueue(OptionsRequest.system(nextRequestId(),
                    OptionsRequest.Kind.REQUEST_CALENDAR_PERMISSION));
        }
    }

    private void manualUpdateAction() {
        UpdateUiState update;
        synchronized (lock) { update = current.update; }
        if (update.status == UpdateUiState.Status.AVAILABLE) download(null, update.update);
        else if (update.status == UpdateUiState.Status.READY) requestInstall();
        else check(false);
    }

    private boolean hasUpdateWork() {
        for (OptionsRequest request : current.requests)
            if (request.kind == OptionsRequest.Kind.UPDATE_AVAILABLE
                    || request.kind == OptionsRequest.Kind.INSTALL_UPDATE) return true;
        return false;
    }

    private void check(boolean automatic) {
        final long generation;
        synchronized (lock) {
            if (busy(current.update) || cleared || hasUpdateWork()) return;
            if (automatic) {
                long now = updateClock.nowMillis();
                if (!updatePreferences.shouldCheckUpdates(now)) return;
                updatePreferences.markUpdateCheck(now);
            }
            generation = ++workflowGeneration;
            verified = null;
            publish(current.withUpdate(UpdateUiState.checking()));
        }
        updateWorker.execute(() -> {
            try {
                UpdateCheckResult result = updateRepository.check();
                synchronized (lock) {
                    if (!currentGeneration(generation)) return;
                    if (!result.isAvailable()) {
                        publish(current.withUpdate(UpdateUiState.current()));
                        return;
                    }
                    UpdateInfo update = result.availableUpdate();
                    OptionsScreenState next = current.withUpdate(UpdateUiState.available(update));
                    if (!automatic || updatePreferences.shouldPromptForUpdate(
                            update.versionCode, updateClock.nowMillis()))
                        next = next.enqueue(OptionsRequest.available(nextRequestId(), update));
                    publishRequests(next);
                }
            } catch (UpdateFailure error) {
                handleFailure(generation, error, R.string.error_update_check, automatic);
            }
        });
    }

    private void download(@Nullable String requestId, UpdateInfo update) {
        if (update == null) return;
        final long generation;
        synchronized (lock) {
            if (cleared || current.update.status != UpdateUiState.Status.AVAILABLE
                    || !update.sameRelease(current.update.update)) return;
            OptionsRequest offer = requestId == null ? matchingOffer(update)
                    : current.request(requestId);
            if (requestId != null && !matchesOffer(offer, update)) return;
            if (offer == null && hasUpdateWork()) return;
            generation = ++workflowGeneration;
            verified = null;
            OptionsScreenState next = current.withUpdate(UpdateUiState.downloading(update, 0));
            if (offer != null) next = next.acknowledge(offer.id);
            publishRequests(next);
        }
        updateWorker.execute(() -> {
            try {
                VerifiedUpdate result = updateRepository.download(update,
                        progress -> publishUpdate(generation,
                                UpdateUiState.downloading(update, progress)));
                synchronized (lock) {
                    if (!currentGeneration(generation)) return;
                    verified = result;
                    publishRequests(current.withUpdate(UpdateUiState.ready(result.info))
                            .enqueue(OptionsRequest.install(nextRequestId(), result)));
                }
            } catch (UpdateFailure error) {
                handleFailure(generation, error, R.string.error_update_download, false);
            }
        });
    }

    @Nullable private OptionsRequest matchingOffer(UpdateInfo update) {
        for (OptionsRequest request : current.requests)
            if (matchesOffer(request, update)) return request;
        return null;
    }

    private static boolean matchesOffer(@Nullable OptionsRequest request, UpdateInfo update) {
        return request != null && request.kind == OptionsRequest.Kind.UPDATE_AVAILABLE
                && update != null && update.sameRelease(request.update);
    }

    private void postponeOffer(String id, UpdateInfo update) {
        synchronized (lock) {
            OptionsRequest request = current.request(id);
            if (cleared || current.update.status != UpdateUiState.Status.AVAILABLE
                    || !matchesOffer(request, update)
                    || !update.sameRelease(current.update.update)) return;
            updatePreferences.postponeUpdate(update.versionCode, updateClock.nowMillis());
            publishRequests(current.acknowledge(id));
        }
    }

    private void requestInstall() {
        synchronized (lock) {
            if (cleared || current.update.status != UpdateUiState.Status.READY
                    || verified == null || !verified.info.sameRelease(current.update.update)
                    || hasUpdateWork()) return;
            enqueueLocked(OptionsRequest.install(nextRequestId(), verified));
        }
    }

    @Nullable private OptionsRequest pendingRestore() {
        for (OptionsRequest request : current.requests)
            if (request.needsRevalidation()) return request;
        return null;
    }

    private void startRestore(OptionsRequest pending) {
        synchronized (actionLock) {
            final long generation;
            synchronized (lock) {
                if (cleared) return;
                generation = ++workflowGeneration;
            }
            updateWorker.execute(() -> {
                VerifiedUpdate result;
                try {
                    result = updateRepository.revalidate(pending.update, pending.restoredPath);
                } catch (UpdateFailure error) {
                    updateErrors.report(error);
                    finishRestore(generation, pending, null, error);
                    return;
                }
                finishRestore(generation, pending, result, null);
            });
        }
    }

    private void finishRestore(long generation, OptionsRequest pending,
                               @Nullable VerifiedUpdate result, @Nullable UpdateFailure error) {
        OptionsRequest nextPending;
        synchronized (lock) {
            if (!currentGeneration(generation)) return;
            OptionsRequest latest = current.request(pending.id);
            // The permission callback can replace the request while the same file is checked.
            if (latest == null || latest.update != pending.update
                    || latest.restoredPath != pending.restoredPath) return;
            OptionsScreenState next;
            if (result != null) {
                verified = result;
                next = current.withUpdate(UpdateUiState.ready(result.info));
                if (latest.installPermissionResult == null)
                    next = next.replaceRequest(pending.id, OptionsRequest.install(pending.id, result));
                else
                    next = applyInstallPermission(next, pending.id, result, latest.installPermissionResult);
            } else {
                if (pending.id.equals(pendingInstallSettingsId())) savedState.remove(INSTALL_SETTINGS_ID);
                verified = null;
                String message = texts.text(R.string.error_update_download);
                next = current.withUpdate(UpdateUiState.error(error.kind(), message))
                        .replaceRequest(pending.id, OptionsRequest.error(pending.id, error.kind(), message));
            }
            nextPending = null;
            for (OptionsRequest request : next.requests)
                if (request.needsRevalidation()) { nextPending = request; break; }
            if (nextPending != null) next = next.withUpdate(UpdateUiState.checking());
            publishRequests(next);
        }
        if (nextPending != null) startRestore(nextPending);
    }

    @Nullable String pendingInstallSettingsId() {
        synchronized (lock) {
            return savedState.get(INSTALL_SETTINGS_ID);
        }
    }

    /** Reserve the actual head before Android can synchronously fail or return a result. */
    boolean beginInstallSettings(String id) {
        synchronized (lock) {
            OptionsRequest head = current.firstRequest();
            if (cleared || pendingInstallSettingsId() != null || head == null
                    || !head.id.equals(id) || head.verified == null) return false;
            savedState.set(INSTALL_SETTINGS_ID, id);
            return true;
        }
    }

    private void completeInstallPermission(OptionsAction.InstallPermissionResult action) {
        synchronized (lock) {
            if (cleared || !action.requestId.equals(pendingInstallSettingsId())) return;
            savedState.remove(INSTALL_SETTINGS_ID);
            OptionsRequest request = current.request(action.requestId);
            if (request == null || request.kind != OptionsRequest.Kind.INSTALL_UPDATE) return;
            if (request.needsRevalidation()) {
                // ActivityResult may be delivered before the restored file finishes verification.
                publishRequests(current.replaceRequest(request.id, OptionsRequest.restoredInstall(
                        request.id, request.update, request.restoredPath, action.granted)));
                return;
            }
            publishRequests(applyInstallPermission(current, request.id, request.verified, action.granted));
        }
    }

    private OptionsScreenState applyInstallPermission(OptionsScreenState state, String id,
                                                      @Nullable VerifiedUpdate candidate, boolean granted) {
        OptionsScreenState next = state.acknowledge(id);
        return granted && candidate != null
                ? next.enqueue(OptionsRequest.install(nextRequestId(), candidate)) : next;
    }

    private void failInstaller(String requestId) {
        String message = texts.text(R.string.error_update_install);
        synchronized (lock) {
            OptionsRequest request = current.request(requestId);
            if (cleared || request == null || request.kind != OptionsRequest.Kind.INSTALL_UPDATE
                    || request.verified == null) return;
            if (requestId.equals(pendingInstallSettingsId())) savedState.remove(INSTALL_SETTINGS_ID);
            verified = null;
            publishRequests(current.acknowledge(requestId)
                    .withUpdate(UpdateUiState.error(UpdateFailure.Kind.STORAGE, message))
                    .enqueue(OptionsRequest.error(nextRequestId(), UpdateFailure.Kind.STORAGE, message)));
        }
    }

    private void handleFailure(long generation, UpdateFailure error, int messageResource,
                               boolean silent) {
        updateErrors.report(error);
        String message = texts.text(messageResource);
        synchronized (lock) {
            if (!currentGeneration(generation)) return;
            verified = null;
            OptionsScreenState next = current.withUpdate(UpdateUiState.error(error.kind(), message));
            if (!silent) next = next.enqueue(OptionsRequest.error(nextRequestId(), error.kind(), message));
            publishRequests(next);
        }
    }

    private Appearance loadAppearance(PresentationInvalidation invalidation) {
        LocalTime time = invalidation.getClock() == null
                ? clock.time() : invalidation.getClock().getTime();
        return new Appearance(preferences.displayPreferences(), time);
    }

    private void publishAppearance(Appearance appearance) {
        synchronized (lock) {
            publish(current.withAppearance(palette(appearance.preferences, appearance.time),
                    appearance.preferences.themeMode, appearance.preferences.focusStepLimit,
                    appearance.preferences.restTimerDefaultSeconds,
                    appearance.preferences.comboPolicy));
        }
    }

    private void publishCalendar(CalendarResult result) {
        synchronized (lock) {
            publishedCalendar = result;
            publish(current.withCalendar(CalendarUiState.from(result)));
        }
    }

    private void appearanceReadFailed(Throwable error) {
        logger.error("OptionsViewModel", "Options appearance projection failed", error);
    }

    private void calendarReadFailed(Throwable error) {
        logger.error("OptionsViewModel", "Options calendar projection failed", error);
        publishCalendar(new CalendarResult.Error(error));
    }

    private void publishUpdate(long generation, UpdateUiState value) {
        synchronized (lock) {
            if (!currentGeneration(generation)
                    || current.update.status != UpdateUiState.Status.DOWNLOADING) return;
            publish(current.withUpdate(value));
        }
    }

    private void enqueue(OptionsRequest request) {
        synchronized (lock) { enqueueLocked(request); }
    }

    private void enqueueLocked(OptionsRequest request) {
        OptionsScreenState next = current.enqueue(request);
        if (next == current) return;
        publishRequests(next);
    }

    private void acknowledge(String requestId) {
        synchronized (lock) {
            OptionsRequest request = current.request(requestId);
            if (cleared || request == null || request.needsRevalidation()
                    || request.id.equals(pendingInstallSettingsId())) return;
            publishRequests(current.acknowledge(requestId));
        }
    }

    private String nextRequestId() {
        synchronized (lock) {
            requestSequence++;
            return "options:" + requestSequence;
        }
    }

    private void publishRequests(OptionsScreenState next) {
        savedState.set(SAVED_REQUEST_SEQUENCE, requestSequence);
        savedState.set(SAVED_REQUESTS, requestState.encode(next.requests));
        publish(next);
    }

    private void publish(OptionsScreenState value) {
        current = value;
        state.setValue(value.forHost());
    }

    private boolean currentGeneration(long generation) {
        return !cleared && workflowGeneration == generation;
    }

    private static boolean busy(UpdateUiState value) {
        return value.status == UpdateUiState.Status.CHECKING
                || value.status == UpdateUiState.Status.DOWNLOADING;
    }

    private static DayPalette palette(DisplayPreferences preferences, LocalTime time) {
        return DayPalette.at(time, DayPalette.Mode.valueOf(preferences.themeMode.name()));
    }

    private static long sequenceOf(String id) {
        return RequestSequence.number("options:", id);
    }

    @Override protected void onCleared() {
        synchronized (actionLock) {
            synchronized (lock) {
                cleared = true;
                workflowGeneration++;
            }
            updateWorker.close();
        }
        appearanceReads.close();
        calendarReads.close();
        worker.shutdown();
    }

    private static <T> T required(T value) {
        if (value == null) throw new IllegalArgumentException("Options dependency is required");
        return value;
    }

    private static final class Appearance {
        final DisplayPreferences preferences;
        final LocalTime time;
        Appearance(DisplayPreferences preferences, LocalTime time) {
            this.preferences = preferences;
            this.time = time;
        }
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;
        private final Supplier<ExecutorService> workers;

        public Factory(AppContainer container) {
            this(container, Executors::newSingleThreadExecutor);
        }

        Factory(AppContainer container, Supplier<ExecutorService> workers) {
            this.container = container;
            this.workers = workers;
        }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(OptionsViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new OptionsViewModel(container.uiPreferences, container.calendar,
                    container.clock, container.logger, container.texts, container.updates,
                    container.updatePreferences,
                    failure -> container.logger.error("Updater", failure.getMessage(), failure),
                    container.updateClock, container.updateConfiguration.automaticChecksEnabled,
                    container.calendarInvalidations::materializeExternalChange,
                    SavedStateHandleSupport.createSavedStateHandle(extras), workers.get(),
                    container.updateExecutors.create(), container.presentationInvalidations,
                    null);
        }
    }
}

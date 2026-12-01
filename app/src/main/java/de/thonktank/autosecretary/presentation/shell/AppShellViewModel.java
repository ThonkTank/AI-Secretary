package de.thonktank.autosecretary.presentation.shell;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.SavedStateHandleSupport;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.NavigationDestination;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import de.thonktank.autosecretary.presentation.navigation.AppDestination;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Sole owner of the temporary pre-Navigation-3 shell state. */
public final class AppShellViewModel extends ViewModel {
    private static final String SAVED_NAVIGATION = "shell_navigation";

    private final AppLogger logger;
    private final SavedStateHandle savedState;
    private final ExecutorService worker;
    private final LatestReadPipeline<PresentationInvalidation, AppAppearance.Snapshot> appearanceReads;
    private final MutableStateFlow<AppShellScreenState> state;
    private final MutableStateFlow<AppDestination> editorTarget = StateFlowKt.MutableStateFlow(null);
    private final Object lock = new Object();
    private AppShellScreenState current;

    public AppShellViewModel(AppAppearance appearance, AppLogger logger,
                      SavedStateHandle savedState, ExecutorService worker,
                      @Nullable Executor collectionExecutor) {
        this.logger = required(logger);
        this.savedState = required(savedState);
        this.worker = required(worker);
        AppAppearance.Snapshot initial = appearance.read();
        current = new AppShellScreenState(restoredNavigation(savedState.get(SAVED_NAVIGATION)),
                initial.getPalette(), initial.getEpochMillis());
        state = StateFlowKt.MutableStateFlow(current);
        if (collectionExecutor == null) {
            appearanceReads = LatestReadPipeline.reading(appearance.getEvents(), worker,
                    appearance::read, this::publishAppearance, this::appearanceReadFailed);
        } else {
            appearanceReads = LatestReadPipeline.reading(appearance.getEvents(), worker,
                    collectionExecutor, appearance::read, this::publishAppearance,
                    this::appearanceReadFailed);
        }
    }

    public StateFlow<AppShellScreenState> state() { return state; }

    public StateFlow<AppDestination> editorTarget() { return editorTarget; }

    public void requestEditor(AppDestination destination) {
        editorTarget.compareAndSet(null, destination);
    }

    public boolean consumeEditorTarget(AppDestination destination) {
        return editorTarget.compareAndSet(destination, null);
    }

    public NavigationDestination taskListDestination() {
        synchronized (lock) {
            if (current.navigation.isTaskList()) return current.navigation;
            return NavigationDestination.ALL_TASKS.name().equals(savedState.get("shell_task_list"))
                    ? NavigationDestination.ALL_TASKS : NavigationDestination.TODAY;
        }
    }

    public void dispatch(AppShellAction action) {
        if (!(action instanceof AppShellAction.DestinationSelected))
            throw new IllegalArgumentException("Unsupported shell action");
        NavigationDestination destination =
                ((AppShellAction.DestinationSelected) action).destination;
        synchronized (lock) {
            if (current.navigation.isTaskList()) savedState.set("shell_task_list", current.navigation.name());
            savedState.set(SAVED_NAVIGATION, destination.name());
            publish(current.withNavigation(destination));
        }
    }

    private void publishAppearance(AppAppearance.Snapshot value) {
        synchronized (lock) {
            publish(current.withAppearance(value.getPalette(), value.getEpochMillis()));
        }
    }

    private void publish(AppShellScreenState value) {
        current = value;
        state.setValue(value);
    }

    private void appearanceReadFailed(Throwable error) {
        logger.error("AppShellViewModel", "Shell appearance projection failed", error);
    }

    @Override public void onCleared() {
        appearanceReads.close();
        worker.shutdown();
    }

    private static NavigationDestination restoredNavigation(String stored) {
        if (stored == null) return NavigationDestination.TODAY;
        try {
            return NavigationDestination.valueOf(stored);
        } catch (IllegalArgumentException error) {
            return NavigationDestination.TODAY;
        }
    }

    private static <T> T required(T value) {
        if (value == null) throw new IllegalArgumentException("Shell dependency is required");
        return value;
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
            if (!modelClass.isAssignableFrom(AppShellViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            return (T) new AppShellViewModel(container.appearance, container.logger,
                    SavedStateHandleSupport.createSavedStateHandle(extras), workers.get(), null);
        }
    }
}

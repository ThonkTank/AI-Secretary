package de.thonktank.autosecretary;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.viewmodel.CreationExtras;

import de.thonktank.autosecretary.domain.model.FlowRunSummary;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.observable.LatestReadPipeline;
import de.thonktank.autosecretary.presentation.today.FlowDeadlineScheduler;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.function.LongSupplier;

import kotlinx.coroutines.flow.MutableStateFlow;
import kotlinx.coroutines.flow.StateFlow;
import kotlinx.coroutines.flow.StateFlowKt;

/** Sole state and side-effect owner for the active-flow overview. */
public final class FlowRunsViewModel extends ViewModel {
    @FunctionalInterface
    interface AdjustWait {
        void execute(String runId, String waitId, long readyAt);
    }

    private final AdjustWait adjustWait;
    private final AppLogger logger;
    private final ExecutorService worker;
    @Nullable private final FlowDeadlineScheduler deadlines;
    private final MutableStateFlow<FlowRunsScreenState> state;
    private final MutableStateFlow<Long> refreshes = StateFlowKt.MutableStateFlow(0L);
    private final LatestReadPipeline<Long, List<FlowRunSummary>> reads;
    private final ArrayDeque<FlowRunsAction> pendingWrites = new ArrayDeque<>();
    private long errorSequence;
    private boolean cleared;

    FlowRunsViewModel(Supplier<List<FlowRunSummary>> load, Runnable prepare, AdjustWait adjustWait,
                      AppLogger logger, ExecutorService worker, long initialEpochMillis,
                      @Nullable LongSupplier deadlineClock) {
        this.adjustWait = adjustWait;
        this.logger = logger;
        this.worker = worker;
        state = StateFlowKt.MutableStateFlow(FlowRunsScreenState.idle(initialEpochMillis).withLoading(true));
        deadlines = deadlineClock == null ? null : new FlowDeadlineScheduler(
                new Handler(Looper.getMainLooper()), deadlineClock,
                () -> dispatch(FlowRunsAction.refresh()));
        reads = LatestReadPipeline.prepared(refreshes, worker, ignored -> prepare.run(), ignored -> load.get(),
                this::publishRuns, this::readFailed);
    }

    public StateFlow<FlowRunsScreenState> state() { return state; }

    public synchronized void dispatch(FlowRunsAction action) {
        if (action == null) throw new IllegalArgumentException("Flow-runs action is required");
        if (cleared) return;
        switch (action.kind) {
            case REFRESH:
                refresh();
                return;
            case PRESENT_AT:
                state.setValue(state.getValue().presentAt(action.epochMillis));
                return;
            case READY_AT:
                FlowRunsAction last = pendingWrites.peekLast();
                if (last != null && last.epochMillis == action.epochMillis && last.runId.equals(action.runId)
                        && last.waitId.equals(action.waitId)) return;
                pendingWrites.addLast(action);
                state.setValue(state.getValue().withChanging(true));
                worker.execute(() -> changeWait(action));
                return;
            case ACKNOWLEDGE_ERROR:
                state.setValue(state.getValue().acknowledgeError(action.errorId));
        }
    }

    private void refresh() {
        state.setValue(state.getValue().withLoading(true));
        refreshes.setValue(refreshes.getValue() + 1);
    }

    private synchronized void publishRuns(List<FlowRunSummary> runs) {
        if (cleared) return;
        if (deadlines != null) deadlines.update(runs);
        state.setValue(state.getValue().withRuns(runs));
    }

    private synchronized void readFailed(Throwable error) {
        if (cleared) return;
        logger.error("FlowRuns", "Could not load flow runs", error);
        state.setValue(withError(state.getValue().withLoading(false), "Could not load flow runs", error));
    }

    private void changeWait(FlowRunsAction action) {
        RuntimeException failure = null;
        try {
            adjustWait.execute(action.runId, action.waitId, action.epochMillis);
        } catch (RuntimeException error) {
            logger.error("FlowRuns", "Could not change flow run", error);
            failure = error;
        }
        synchronized (this) {
            pendingWrites.removeFirst();
            if (cleared) return;
            FlowRunsScreenState next = state.getValue().withChanging(!pendingWrites.isEmpty());
            if (failure != null) next = withError(next, "Could not change flow run", failure);
            state.setValue(next);
            refresh();
        }
    }

    private FlowRunsScreenState withError(FlowRunsScreenState current, String operation, Throwable error) {
        String message = error.getMessage();
        if (message == null || message.trim().isEmpty()) message = operation;
        return current.withError(++errorSequence, message);
    }

    public void setFlowForeground(boolean foreground) {
        if (deadlines != null) deadlines.setForeground(foreground);
    }

    @Override protected synchronized void onCleared() {
        cleared = true;
        if (deadlines != null) deadlines.close();
        reads.close();
        worker.shutdown();
    }

    public static final class Factory implements ViewModelProvider.Factory {
        private final AppContainer container;

        public Factory(AppContainer container) { this.container = container; }

        @NonNull @Override @SuppressWarnings("unchecked")
        public <T extends ViewModel> T create(@NonNull Class<T> modelClass,
                                              @NonNull CreationExtras extras) {
            if (!modelClass.isAssignableFrom(FlowRunsViewModel.class))
                throw new IllegalArgumentException("Unsupported ViewModel " + modelClass);
            long nowEpochMillis = container.clock.now().atZone(container.zones.zoneId())
                    .toInstant().toEpochMilli();
            return (T) new FlowRunsViewModel(container.flows.loadFlowRuns::execute,
                    container.currentDay::activateReadyFlows,
                    (runId, waitId, readyAt) -> {
                        container.flows.runtime.adjustWait(runId, waitId, readyAt);
                        container.flowWakeScheduler.reschedule();
                    },
                    container.logger, Executors.newSingleThreadExecutor(), nowEpochMillis,
                    container.moments::nowEpochMillis);
        }
    }
}

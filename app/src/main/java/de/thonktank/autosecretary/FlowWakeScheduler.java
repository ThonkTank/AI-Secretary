package de.thonktank.autosecretary;

import android.content.Context;

import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import de.thonktank.autosecretary.domain.usecase.ActivateReadyFlows;
import de.thonktank.autosecretary.infrastructure.AppLogger;

import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Maintains exactly one best-effort wakeup for the earliest durable flow timestamp. */
public final class FlowWakeScheduler {
    static final String UNIQUE_WORK = "step-flow-earliest-ready";
    private static final String TAG = "FlowWakeScheduler";

    private final Supplier<Long> nextReady;
    private final Consumer<Long> publish;
    private final AppLogger logger;

    public FlowWakeScheduler(Context context, ActivateReadyFlows flows, AppLogger logger) {
        this(flows::nextReadyAtEpochMillis, platformPublisher(context.getApplicationContext()), logger);
    }

    FlowWakeScheduler(WorkManager workManager, ActivateReadyFlows flows, AppLogger logger) {
        this(flows::nextReadyAtEpochMillis, readyAt -> publish(workManager, readyAt), logger);
    }

    FlowWakeScheduler(Supplier<Long> nextReady, Consumer<Long> publish, AppLogger logger) {
        this.nextReady = nextReady;
        this.publish = publish;
        this.logger = logger;
    }

    private static Consumer<Long> platformPublisher(Context context) {
        return readyAt -> publish(WorkManager.getInstance(context), readyAt);
    }

    // Order the durable snapshot and WorkManager submission together on the shared scheduler.
    public synchronized void reschedule() {
        try {
            publish.accept(nextReady.get());
        } catch (RuntimeException error) {
            logger.error(TAG, "Could not schedule the best-effort flow wakeup", error);
        }
    }

    private static void publish(WorkManager manager, Long readyAt) {
        if (readyAt == null) {
            manager.cancelUniqueWork(UNIQUE_WORK);
            return;
        }
        long delay = initialDelay(System.currentTimeMillis(), readyAt);
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(FlowWakeWorker.class)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build();
        manager.enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.REPLACE, request);
    }

    static long initialDelay(long nowEpochMillis, long readyAtEpochMillis) {
        return Math.max(0L, readyAtEpochMillis - nowEpochMillis);
    }
}

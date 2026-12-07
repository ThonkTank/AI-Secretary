package de.thonktank.autosecretary;

import android.app.Instrumentation;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Signal-driven AndroidTest condition wait with a diagnostic hard timeout. */
public final class PresentationAwaiter {
    private static final long TIMEOUT_MILLIS = 5_000L;

    private PresentationAwaiter() { }

    public static void await(Instrumentation instrumentation, String message,
                             BooleanSupplier condition, View... watchedViews) {
        await(instrumentation, message, TIMEOUT_MILLIS, condition, watchedViews);
    }

    static void await(Instrumentation instrumentation, String message, long timeoutMillis,
                      BooleanSupplier condition, View... watchedViews) {
        if (instrumentation == null || condition == null)
            throw new IllegalArgumentException("Instrumentation and condition are required");
        Handler main = new Handler(Looper.getMainLooper());
        CountDownLatch completed = new CountDownLatch(1);
        AtomicBoolean active = new AtomicBoolean(true);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Runnable evaluate = () -> {
            if (!active.get() || completed.getCount() == 0) return;
            try {
                if (condition.getAsBoolean()) completed.countDown();
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
                completed.countDown();
            }
        };
        PresentationTrace.Subscription trace = PresentationTrace.subscribe(
                event -> main.post(evaluate));
        View.OnLayoutChangeListener layout = (view, left, top, right, bottom,
                                              oldLeft, oldTop, oldRight, oldBottom) ->
                evaluate.run();
        // Compose state may change within a fixed-size Android host. A real frame
        // is the signal in that case, rather than a fixed-delay state polling loop.
        ViewTreeObserver.OnPreDrawListener frame = () -> {
            evaluate.run();
            return true;
        };
        View.OnAttachStateChangeListener attachment = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { evaluate.run(); }
            @Override public void onViewDetachedFromWindow(View view) { evaluate.run(); }
        };
        instrumentation.runOnMainSync(() -> {
            for (View view : watchedViews) {
                if (view == null) continue;
                view.addOnLayoutChangeListener(layout);
                view.addOnAttachStateChangeListener(attachment);
                view.getViewTreeObserver().addOnPreDrawListener(frame);
            }
            evaluate.run();
        });

        boolean signaled;
        try {
            signaled = completed.await(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(message + " (test thread interrupted)", interrupted);
        } finally {
            active.set(false);
            trace.close();
            instrumentation.runOnMainSync(() -> {
                for (View view : watchedViews) {
                    if (view == null) continue;
                    view.removeOnLayoutChangeListener(layout);
                    view.removeOnAttachStateChangeListener(attachment);
                    if (view.getViewTreeObserver().isAlive())
                        view.getViewTreeObserver().removeOnPreDrawListener(frame);
                }
            });
        }
        if (failure.get() != null) throw new AssertionError(message, failure.get());
        if (!signaled) throw new AssertionError(message + "\nPresentation trace:\n"
                + PresentationTrace.describe());
    }
}

package de.thonktank.autosecretary;

import android.app.Instrumentation;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PresentationAwaiterTest {
    @Test public void traceSignalRechecksConditionAndFailuresKeepTheirCause() {
        Instrumentation host = InstrumentationRegistry.getInstrumentation();
        AtomicBoolean signaled = new AtomicBoolean();
        PresentationAwaiter.await(host, "signal", () -> {
            if (signaled.getAndSet(true)) return true;
            PresentationTrace.emit("test", "ready", "");
            return false;
        });

        AssertionError cause = new AssertionError("condition failed");
        AssertionError failure = assertThrows(AssertionError.class,
                () -> PresentationAwaiter.await(host, "condition", () -> { throw cause; }));
        assertSame(cause, failure.getCause());
    }

    @Test(timeout = 5000) public void timeoutReportsTheWaitingOperation() {
        AssertionError failure = assertThrows(AssertionError.class, () ->
                PresentationAwaiter.await(InstrumentationRegistry.getInstrumentation(),
                        "missing update", 50, () -> false));
        assertTrue(failure.getMessage().contains("missing update"));
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import de.thonktank.autosecretary.infrastructure.AppLogger;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class FlowWakeSchedulerTest {
    @Test public void wakeDelayUsesDurableEpochAndNeverBecomesNegative() {
        assertEquals(2_000L, FlowWakeScheduler.initialDelay(10_000L, 12_000L));
        assertEquals(0L, FlowWakeScheduler.initialDelay(12_000L, 10_000L));
    }

    @Test public void staleCancellationCannotOverrideNewWakeup() throws Exception {
        assertNewestDeadlineWins(null, 12_000L);
    }

    @Test public void staleLaterDeadlineCannotOverrideNewEarlierDeadline() throws Exception {
        assertNewestDeadlineWins(20_000L, 12_000L);
    }

    private void assertNewestDeadlineWins(Long older, Long newer) throws Exception {
        AtomicReference<Long> deadline = new AtomicReference<>(older);
        AtomicBoolean first = new AtomicBoolean(true);
        CountDownLatch oldRead = new CountDownLatch(1);
        CountDownLatch releaseOld = new CountDownLatch(1);
        List<Long> submitted = new CopyOnWriteArrayList<>();
        FlowWakeScheduler scheduler = new FlowWakeScheduler(() -> {
            Long snapshot = deadline.get();
            if (first.getAndSet(false)) {
                oldRead.countDown();
                await(releaseOld);
            }
            return snapshot;
        }, submitted::add, new AppLogger() {
            @Override public void info(String tag, String message) { }
            @Override public void error(String tag, String message, Throwable error) {
                throw new AssertionError(message, error);
            }
        });

        FutureTask<Void> oldCall = call(scheduler);
        FutureTask<Void> newCall = call(scheduler);
        Thread oldThread = new Thread(oldCall, "old-wakeup");
        Thread newThread = new Thread(newCall, "new-wakeup");
        oldThread.setDaemon(true);
        newThread.setDaemon(true);
        oldThread.start();
        try {
            await(oldRead);
            deadline.set(newer);
            newThread.start();
            // The newer request either publishes independently (the broken path)
            // or waits at the scheduler's ordering boundary. Do not rely on sleep.
            awaitPublicationOrMonitor(newThread, newCall);
        } finally {
            releaseOld.countDown();
        }
        oldCall.get(10, TimeUnit.SECONDS);
        newCall.get(10, TimeUnit.SECONDS);
        assertEquals("Newest durable deadline must be the last submitted update",
                Arrays.asList(older, newer), submitted);
    }

    private static FutureTask<Void> call(FlowWakeScheduler scheduler) {
        return new FutureTask<>(() -> {
            scheduler.reschedule();
            return null;
        });
    }

    private static void awaitPublicationOrMonitor(Thread newer, FutureTask<Void> call) {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            if (call.isDone()) return;
            if (newer.getState() == Thread.State.BLOCKED) {
                StackTraceElement[] frames = newer.getStackTrace();
                if (frames.length > 0
                        && frames[0].getClassName().equals(FlowWakeScheduler.class.getName())
                        && frames[0].getMethodName().equals("reschedule")) return;
            }
            Thread.yield();
        }
        fail("Newer scheduler call neither published nor reached ordering boundary");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue("Scheduler test barrier timed out", latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new AssertionError(error);
        }
    }
}

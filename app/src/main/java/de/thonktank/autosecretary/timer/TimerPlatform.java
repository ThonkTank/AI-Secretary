package de.thonktank.autosecretary.timer;

import de.thonktank.autosecretary.infrastructure.AppLogger;

import java.util.function.BooleanSupplier;

/** Isolates Android service failures from committed timer changes and from each other. */
final class TimerPlatform {
    private final TimerScheduler scheduler;
    private final TimerNotificationPublisher notifications;
    private final AppLogger logger;

    TimerPlatform(TimerScheduler scheduler, TimerNotificationPublisher notifications, AppLogger logger) {
        this.scheduler = scheduler;
        this.notifications = notifications;
        this.logger = logger;
    }

    /** Both exact and inexact alarms count as scheduled. */
    boolean schedule(TimerSession session) {
        return perform("schedule timer alarm", () -> scheduler.schedule(session));
    }

    void cancelAlarm(TimerSession session) {
        perform("cancel timer alarm", () -> scheduler.cancel(session));
    }

    void dismiss(TimerSession session) {
        perform("dismiss timer notification", () -> notifications.cancel(session));
    }

    void notifyFinished(TimerSession session) {
        perform("publish timer notification", () -> notifications.publish(session));
    }

    // A failed check is unknown, not evidence that the user denied a permission.
    Boolean exactAlarmsAvailable() {
        return attempt("check exact alarms", scheduler::exactAlarmsAvailable);
    }

    Boolean notificationsAvailable() {
        return attempt("check notifications", notifications::notificationsAvailable);
    }

    private boolean perform(String operation, Runnable action) {
        return Boolean.TRUE.equals(attempt(operation, () -> {
            action.run();
            return true;
        }));
    }

    private Boolean attempt(String operation, BooleanSupplier action) {
        try {
            return action.getAsBoolean();
        } catch (RuntimeException error) {
            logger.error("TaskTimers", "Could not " + operation, error);
            return null;
        }
    }
}

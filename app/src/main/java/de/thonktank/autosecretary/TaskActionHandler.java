package de.thonktank.autosecretary;

import android.content.Intent;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;

/** Validates and executes the non-destructive task actions allowed directly from widgets. */
final class TaskActionHandler {
    interface Actions {
        void complete(String occurrenceId);
        void defer(String occurrenceId);
        void toggleStep(String stepId);
        void materializeDue();
    }

    private final Actions actions;

    TaskActionHandler(AppContainer container) {
        this(container.today);
    }

    TaskActionHandler(TodayUseCases today) {
        this(new Actions() {
            @Override public void complete(String occurrenceId) {
                today.complete.execute(occurrenceId);
            }
            @Override public void defer(String occurrenceId) {
                today.moveItem.execute(
                        de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.OCCURRENCE,
                        occurrenceId, de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.LATER);
            }
            @Override public void toggleStep(String stepId) {
                today.toggleStep.execute(stepId, null);
            }
            @Override public void materializeDue() {
                today.materializeDue.execute();
            }
        });
    }

    TaskActionHandler(Actions actions) {
        this.actions = actions;
    }

    void handle(Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (TaskActionReceiver.COMPLETE.equals(action)) {
            actions.complete(required(intent, TaskActionReceiver.EXTRA_OCCURRENCE_ID));
        } else if (TaskActionReceiver.LATER.equals(action)) {
            actions.defer(required(intent, TaskActionReceiver.EXTRA_OCCURRENCE_ID));
        } else if (TaskActionReceiver.TOGGLE_STEP.equals(action)) {
            actions.toggleStep(required(intent, TaskActionReceiver.EXTRA_STEP_ID));
        } else {
            throw new IllegalArgumentException("Unsupported widget action: " + action);
        }
        actions.materializeDue();
    }

    private static String required(Intent intent, String key) {
        String value = intent.getStringExtra(key);
        if (value == null || value.trim().isEmpty())
            throw new IllegalArgumentException("Missing widget action extra: " + key);
        return value;
    }
}

package de.thonktank.autosecretary;

import androidx.annotation.Nullable;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.usecase.ToggleStep;
import de.thonktank.autosecretary.timer.TimerManager;

/** The shared user action for Today and the home-screen widget. */
public final class StepToggleCommand {
    private final ToggleStep toggle;
    @Nullable private final TimerManager timers;

    public StepToggleCommand(ToggleStep toggle, @Nullable TimerManager timers) {
        this.toggle = toggle;
        this.timers = timers;
    }

    public RewardReceipt execute(String stepId, Long chosenDelayMillis) {
        if (timers == null) return toggle.execute(stepId, chosenDelayMillis);
        return timers.stopForStep(stepId, () -> toggle.execute(stepId, chosenDelayMillis),
                receipt -> !receipt.bookings.isEmpty());
    }
}

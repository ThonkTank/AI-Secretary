package de.thonktank.autosecretary.editor;

import java.util.Objects;
import java.util.function.UnaryOperator;

import de.thonktank.autosecretary.EditorStepState;
import de.thonktank.autosecretary.StepCadenceMode;
import de.thonktank.autosecretary.domain.model.RestTimerPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepAmountKind;

/**
 * Closed, field-level intentions shared by the wizard and the single-step dialog.
 * Factories capture only input values; sibling fields are read when the owner applies the change.
 */
public final class EditorStepChange {
    private final UnaryOperator<EditorStepState> update;

    private EditorStepChange(UnaryOperator<EditorStepState> update) { this.update = update; }

    public EditorStepState apply(EditorStepState current) {
        return update.apply(Objects.requireNonNull(current, "current"));
    }

    public static EditorStepChange title(String value) {
        return new EditorStepChange(current -> current.withText(value));
    }

    public static EditorStepChange note(String value) {
        return new EditorStepChange(current -> current.withNote(value));
    }

    public static EditorStepChange cadence(StepCadenceMode value) {
        Objects.requireNonNull(value, "cadence");
        return new EditorStepChange(current -> current.withCadenceMode(value));
    }

    public static EditorStepChange toggleWeekday(int bit) {
        if (bit < 1 || bit > 64 || Integer.bitCount(bit) != 1)
            throw new IllegalArgumentException("One weekday bit is required");
        return new EditorStepChange(current -> {
            if (current.cadenceMode != StepCadenceMode.WEEKDAYS) return current;
            int mask = current.weekdayMask ^ bit;
            return mask == 0 ? current : current.withWeekdayMask(mask);
        });
    }

    public static EditorStepChange intervalDays(Integer value) {
        return new EditorStepChange(current -> current.cadenceMode == StepCadenceMode.INTERVAL
                ? current.withIntervalDays(value) : current);
    }

    public static EditorStepChange amountKind(StepAmountKind value) {
        Objects.requireNonNull(value, "amount kind");
        return new EditorStepChange(current -> {
            StepAmount previous = current.prescription.amount;
            StepAmount next = switch (value) {
                case SETS_REPS -> previous instanceof StepAmount.SetsReps
                        ? previous : StepAmount.setsReps(3, 12);
                case REPS -> previous instanceof StepAmount.Repetitions
                        ? previous : StepAmount.repetitions(12);
                case DURATION -> previous instanceof StepAmount.Duration
                        ? previous : StepAmount.duration(45);
                case NONE -> StepAmount.none();
            };
            return current.withAmount(next);
        });
    }

    public static EditorStepChange sets(Integer value) {
        return new EditorStepChange(current -> current.prescription.amount instanceof StepAmount.SetsReps amount
                ? current.withAmount(StepAmount.setsReps(orZero(value), amount.repetitions)) : current);
    }

    public static EditorStepChange setRepetitions(Integer value) {
        return new EditorStepChange(current -> current.prescription.amount instanceof StepAmount.SetsReps amount
                ? current.withAmount(StepAmount.setsReps(amount.sets, orZero(value))) : current);
    }

    public static EditorStepChange repetitions(Integer value) {
        return new EditorStepChange(current -> current.prescription.amount instanceof StepAmount.Repetitions
                ? current.withAmount(StepAmount.repetitions(orZero(value))) : current);
    }

    public static EditorStepChange durationMinutes(Integer value) {
        return new EditorStepChange(current -> current.prescription.amount instanceof StepAmount.Duration amount
                ? current.withAmount(StepAmount.duration(minutes(value) * 60 + amount.seconds % 60)) : current);
    }

    public static EditorStepChange durationSeconds(Integer value) {
        return new EditorStepChange(current -> current.prescription.amount instanceof StepAmount.Duration amount
                ? current.withAmount(StepAmount.duration(amount.seconds / 60 * 60 + seconds(value))) : current);
    }

    public static EditorStepChange restMode(RestTimerPolicy.Mode value) {
        Objects.requireNonNull(value, "rest mode");
        return new EditorStepChange(current -> {
            if (!(current.prescription.amount instanceof StepAmount.SetsReps)) return current;
            return current.withRestTimerPolicy(switch (value) {
                case INHERIT -> RestTimerPolicy.inherit();
                case CUSTOM -> RestTimerPolicy.custom(60);
                case OFF -> RestTimerPolicy.off();
            });
        });
    }

    public static EditorStepChange restMinutes(Integer value) {
        return new EditorStepChange(current -> {
            if (!hasCustomRest(current)) return current;
            int next = minutes(value) * 60 + current.prescription.rest.customSeconds % 60;
            return current.withRestTimerPolicy(RestTimerPolicy.custom(Math.max(1, next)));
        });
    }

    public static EditorStepChange restSeconds(Integer value) {
        return new EditorStepChange(current -> {
            if (!hasCustomRest(current)) return current;
            int next = current.prescription.rest.customSeconds / 60 * 60 + seconds(value);
            return current.withRestTimerPolicy(RestTimerPolicy.custom(Math.max(1, next)));
        });
    }

    private static boolean hasCustomRest(EditorStepState current) {
        return current.prescription.amount instanceof StepAmount.SetsReps
                && current.prescription.rest.mode == RestTimerPolicy.Mode.CUSTOM;
    }

    private static int orZero(Integer value) { return value == null ? 0 : value; }
    private static int minutes(Integer value) { return Math.max(0, orZero(value)); }
    private static int seconds(Integer value) { return Math.max(0, Math.min(59, orZero(value))); }
}

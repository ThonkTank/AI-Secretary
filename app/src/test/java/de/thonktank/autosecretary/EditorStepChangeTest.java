package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import de.thonktank.autosecretary.domain.model.RestTimerPolicy;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepAmountKind;
import de.thonktank.autosecretary.editor.EditorStepChange;
import org.junit.Test;

public final class EditorStepChangeTest {
    @Test public void changingOneAmountFieldKeepsTheLatestSiblingAndRestPolicy() {
        EditorStepState original = EditorStepState.blank(1).withAmount(StepAmount.setsReps(3, 12))
                .withRestTimerPolicy(RestTimerPolicy.custom(90));
        EditorStepState current = EditorStepChange.sets(4).apply(original);
        current = EditorStepChange.setRepetitions(8).apply(current);
        current = EditorStepChange.amountKind(StepAmountKind.SETS_REPS).apply(current);

        assertEquals(StepAmount.setsReps(4, 8), current.prescription.amount);
        assertEquals(RestTimerPolicy.custom(90), current.prescription.rest);
        assertEquals(StepAmount.setsReps(3, 12), original.prescription.amount);
        assertEquals(original.id, current.id);
    }

    @Test public void timeFieldsKeepTheirCurrentSiblingAndExistingInputBounds() {
        EditorStepState current = EditorStepState.blank(1).withAmount(StepAmount.duration(45));
        current = EditorStepChange.durationMinutes(2).apply(current);
        current = EditorStepChange.durationSeconds(10).apply(current);
        assertEquals(StepAmount.duration(130), current.prescription.amount);
        current = EditorStepChange.durationSeconds(80).apply(current);
        assertEquals(StepAmount.duration(179), current.prescription.amount);
        current = EditorStepChange.durationMinutes(-1).apply(current);
        assertEquals(StepAmount.duration(59), current.prescription.amount);
    }

    @Test public void restFieldsMergeAgainstCurrentValueAndNeverProduceAnInvalidTimer() {
        EditorStepState current = EditorStepState.blank(1).withAmount(StepAmount.setsReps(3, 12));
        current = EditorStepChange.restMode(RestTimerPolicy.Mode.CUSTOM).apply(current);
        current = EditorStepChange.restMinutes(2).apply(current);
        current = EditorStepChange.restSeconds(15).apply(current);
        assertEquals(RestTimerPolicy.custom(135), current.prescription.rest);
        current = EditorStepChange.restMinutes(null).apply(current);
        current = EditorStepChange.restSeconds(null).apply(current);
        assertEquals(RestTimerPolicy.custom(1), current.prescription.rest);
    }

    @Test public void lateFieldChangesNeverReenableAnInactiveKindOrMode() {
        EditorStepState duration = EditorStepState.blank(1).withAmount(StepAmount.duration(45));
        assertSame(duration, EditorStepChange.sets(4).apply(duration));
        assertSame(duration, EditorStepChange.setRepetitions(8).apply(duration));
        assertSame(duration, EditorStepChange.repetitions(8).apply(duration));
        assertSame(duration, EditorStepChange.restMode(RestTimerPolicy.Mode.CUSTOM).apply(duration));
        assertSame(duration, EditorStepChange.restMinutes(2).apply(duration));

        EditorStepState sets = EditorStepChange.amountKind(StepAmountKind.SETS_REPS).apply(duration);
        assertSame(sets, EditorStepChange.durationSeconds(10).apply(sets));
        assertSame(sets, EditorStepChange.restSeconds(10).apply(sets));
        assertSame(sets, EditorStepChange.intervalDays(4).apply(sets));
        assertSame(sets, EditorStepChange.toggleWeekday(2).apply(sets));
    }

    @Test public void weekdayEventsAccumulateAndCannotRemoveTheFinalDay() {
        EditorStepState first = EditorStepChange.cadence(StepCadenceMode.WEEKDAYS)
                .apply(EditorStepState.blank(1));
        assertSame(first, EditorStepChange.toggleWeekday(1).apply(first));
        EditorStepState current = EditorStepChange.toggleWeekday(2).apply(first);
        current = EditorStepChange.toggleWeekday(4).apply(current);
        assertEquals(7, current.weekdayMask);
        assertEquals(1, first.weekdayMask);
        assertThrows(IllegalArgumentException.class, () -> EditorStepChange.toggleWeekday(3));
        assertThrows(IllegalArgumentException.class, () -> EditorStepChange.toggleWeekday(128));
    }

    @Test public void invalidEditableValuesRemainDraftsForTheSharedValidator() {
        EditorStepState current = EditorStepChange.cadence(StepCadenceMode.INTERVAL)
                .apply(EditorStepState.blank(1));
        current = EditorStepChange.intervalDays(null).apply(current);
        current = EditorStepChange.amountKind(StepAmountKind.SETS_REPS).apply(current);
        current = EditorStepChange.sets(null).apply(current);
        current = EditorStepChange.title(" ").apply(current);
        current = EditorStepChange.note("Unfertig").apply(current);

        assertNull(current.intervalDays);
        assertEquals(StepAmount.setsReps(0, 12), current.prescription.amount);
        assertEquals("Unfertig", current.note);
        assertEquals(3, StepEditorValidator.issues(current, true).size());
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TimeOfDay;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TaskEditorStateModelRobolectricTest {
    @Test public void sharedStepCodecPreservesAutomaticFollowUpRole() {
        TaskStepTemplate template = de.thonktank.autosecretary.testing.StepTestFixtures.template("hang", TaskId.of("laundry"), 0,
                "Aufhängen", 0, 0, StepAmount.none(), "", StepActivationKind.FOLLOW_UP);

        EditorStepState restored = EditorStepState.fromBundle(
                EditorStepState.from(template).toBundle());

        assertEquals(StepActivationKind.FOLLOW_UP, restored.activationKind);
        assertEquals(StepActivationKind.FOLLOW_UP,
                restored.definition(0, false).activationKind);
        assertEquals(0, restored.definition(0, false).weekdayMask);
        assertEquals(0, restored.definition(0, false).intervalDays);
    }

    @Test public void currentBundleIsVersionedNestedAndRestoresAllThreeStateParts() {
        EditorStepState step = new EditorStepState("draft:1", "Laufen",
                StepCadenceMode.INTERVAL, 0, 3,
                StepPrescription.forAmount(StepAmount.duration(600)), "locker",
                StepActivationKind.SCHEDULED);
        ValidationIssue issue = ValidationIssue.step(ValidationIssue.Field.STEP_AMOUNT, step.id);
        EditorUiState state = EditorUiState.create().draft("Training", TaskSlot.EVENING, 40,
                Recurrence.INTERVAL, 4, 0, TimeOfDay.EVENING.bit, TaskBoundKind.N_TIMES,
                null, null, 8, null, "Plan", Collections.singletonList(step), step.id, 2)
                .withPage(EditorUiState.Page.STEPS, true)
                .withValidationAttempt(EditorUiState.Page.STEPS, step.id,
                        Collections.singleton(issue))
                .withFeedback(Collections.singleton(issue), EditorUiState.Prompt.DISCARD,
                        "Speichern fehlgeschlagen");

        Bundle bundle = state.toBundle();
        assertEquals(4, bundle.getInt("format_version"));
        assertNotNull(bundle.getBundle("draft"));
        assertNotNull(bundle.getBundle("navigation"));
        assertNotNull(bundle.getBundle("feedback"));
        assertFalse(bundle.containsKey("title"));

        EditorUiState restored = EditorUiState.fromBundle(bundle);
        assertEquals(state.draft.snapshot(), restored.draft.snapshot());
        assertEquals(EditorUiState.Page.STEPS, restored.navigation.page);
        assertTrue(restored.navigation.returnToSummary);
        assertEquals(step.id, restored.navigation.expandedStepId);
        assertEquals(state.feedback.issues, restored.feedback.issues);
        assertEquals(state.feedback.attemptedStepIds, restored.feedback.attemptedStepIds);
        assertEquals(EditorUiState.Prompt.DISCARD, restored.feedback.prompt);
        assertEquals("Speichern fehlgeschlagen", restored.feedback.storageError);
        assertTrue(restored.dirty);
    }

}

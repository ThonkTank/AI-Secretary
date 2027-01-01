package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;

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
        EditorUiState state = EditorUiState.create().withDraft(new TaskEditorDraft("Training", TaskSlot.EVENING, 40,
                Recurrence.INTERVAL, 4, 0, TimeOfDay.EVENING.bit,
                TaskBoundKind.N_TIMES, null, null, 8, null,
                "Plan", Collections.singletonList(step), 2), step.id)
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

    @Test public void editorBundleKeepsDirtyExpandedStepsAndErrors() {
        EditorUiState initial = EditorUiState.create();
        EditorStepState step = EditorStepState.blank(1).withText("Bad putzen");
        EditorUiState draft = initial.withDraft(new TaskEditorDraft("Wohnung", TaskSlot.MORNING, 30,
                Recurrence.WEEKDAYS, 1, 1 | 8, TimeOfDay.MORNING.bit,
                TaskBoundKind.FOR_WEEKS, LocalDate.of(2026, 8, 17).plusWeeks(2), 2, null, null,
                "Notiz", Collections.singletonList(step), 2), step.id)
                .withFeedback(Collections.singleton(ValidationIssue.step(
                                ValidationIssue.Field.STEP_AMOUNT, step.id)),
                        EditorUiState.Prompt.DISCARD, "");
        draft = draft.withPage(EditorUiState.Page.SCHEDULE, true);
        draft = draft.withValidationAttempt(EditorUiState.Page.STEPS, step.id, draft.feedback.issues);
        draft = draft.withValidationAttempt(EditorUiState.Page.SCHEDULE, null, draft.feedback.issues);
        EditorUiState restored = EditorUiState.fromBundle(draft.toBundle());
        assertTrue(restored.dirty);
        assertEquals(step.id, restored.navigation.expandedStepId);
        assertEquals(EditorUiState.Prompt.DISCARD, restored.feedback.prompt);
        assertTrue(restored.feedback.issues.contains(ValidationIssue.step(
                ValidationIssue.Field.STEP_AMOUNT, step.id)));
        assertTrue(restored.feedback.attemptedStepIds.contains(step.id));
        assertTrue(restored.feedback.attemptedPages.contains(EditorUiState.Page.SCHEDULE));
        assertEquals(EditorUiState.Page.SCHEDULE, restored.navigation.page);
        assertTrue(restored.navigation.returnToSummary);
    }

    @Test public void feedbackRestoresOnlyValidIssuesWithTheirOriginalScope() {
        ValidationIssue amount = ValidationIssue.step(ValidationIssue.Field.STEP_AMOUNT, "draft:1");
        ValidationIssue bound = ValidationIssue.task(ValidationIssue.Field.BOUND);
        ArrayList<Bundle> issues = new ArrayList<>();
        issues.add(amount.toBundle());
        Bundle unknown = new Bundle();
        unknown.putString("field", "UNKNOWN");
        issues.add(unknown);
        Bundle missing = new Bundle();
        missing.putString("field", "STEP_TITLE");
        issues.add(missing);
        Bundle empty = new Bundle();
        empty.putString("field", "STEP_INTERVAL");
        empty.putString("step_id", "");
        issues.add(empty);
        Bundle task = bound.toBundle();
        task.putString("step_id", "ignored");
        issues.add(task);
        Bundle feedback = new Bundle();
        feedback.putParcelableArrayList("issues", issues);

        TaskEditorFeedback restored = TaskEditorFeedback.fromBundle(feedback);
        assertEquals(2, restored.issues.size());
        assertTrue(restored.issues.contains(amount));
        assertTrue(restored.issues.contains(bound));
        assertEquals(EditorUiState.Page.STEPS, ValidationIssue.Field.STEP_TITLE.page);
        assertTrue(amount.belongsTo(EditorUiState.Page.STEPS));
        assertEquals(EditorUiState.Page.STEPS, ValidationIssue.Field.STEP_INTERVAL.page);
        assertTrue(bound.belongsTo(EditorUiState.Page.TITLE));
    }

    @Test public void stepCadenceBundleKeepsSelectedEmptyInterval() {
        EditorStepState interval = new EditorStepState("step", "Gießen",
                StepCadenceMode.INTERVAL, 0, null,
                StepPrescription.forAmount(StepAmount.none()), "",
                StepActivationKind.SCHEDULED);
        EditorStepState restored = EditorStepState.fromBundle(interval.toBundle());
        assertEquals(StepCadenceMode.INTERVAL, restored.cadenceMode);
        assertEquals(null, restored.intervalDays);
    }
}

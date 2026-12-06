package de.thonktank.autosecretary

import android.os.Bundle
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.domain.model.TimeOfDay
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TaskEditorDraftCopyRobolectricTest {
    @Test fun changingOneFieldRetainsRawInputAndEveryOtherValue() {
        val original = populated()
        val changed = original.copy(title = "  Neuer Titel  ")
        assertEquals("  Neuer Titel  ", changed.title)
        assertEquals("  Training  ", original.title)
        assertEquals(original.snapshot(), changed.copy(title = original.title).snapshot())
        assertEquals(7, changed.nextDraftIdentity)
        assertEquals("draft:6", changed.steps.single().id)
        assertEquals("  Notiz\nzweite Zeile  ", changed.note)
    }

    @Test fun explicitNullClearsOptionalValuesWithoutChangingThePreviousDraft() {
        val original = populated()
        val cleared = original.copy(estimatedMinutes = null, boundUntilOn = null,
            boundWeeks = null, remainingCount = null, deadlineOn = null)
        assertNull(cleared.estimatedMinutes)
        assertNull(cleared.boundUntilOn)
        assertNull(cleared.boundWeeks)
        assertNull(cleared.remainingCount)
        assertNull(cleared.deadlineOn)
        assertEquals(45, original.estimatedMinutes)
        assertEquals(LocalDate.of(2026, 12, 27), original.boundUntilOn)
        assertEquals(3, original.boundWeeks)
        assertEquals(8, original.remainingCount)
        assertEquals(LocalDate.of(2026, 12, 31), original.deadlineOn)
    }

    @Test fun inputListsCannotMutateConstructedOrCopiedDrafts() {
        val first = EditorStepState.blank(1).withText("Erster")
        val second = EditorStepState.blank(2).withText("Zweiter")
        val input = arrayListOf(first)
        val original = populated(input)
        input.clear()
        val replacements = arrayListOf(second)
        val changed = original.copy(steps = replacements)
        replacements.clear()
        val copied = original.copy(title = "Kopie")
        assertEquals(listOf(first), original.steps)
        assertEquals(listOf(first), copied.steps)
        assertEquals(listOf(second), changed.steps)
        for (draft in listOf(original, changed, copied)) {
            assertThrows(UnsupportedOperationException::class.java) {
                (draft.steps as MutableList<EditorStepState>).clear()
            }
        }
    }

    @Test fun nullTextAndEnumsStillUseTheConstructorDefaults() {
        val normalized = populated().copy(title = null, note = null, slot = null,
            recurrence = null, boundKind = null, missedOccurrenceMode = null)
        assertEquals("", normalized.title)
        assertEquals("", normalized.note)
        assertEquals(TaskSlot.MORNING, normalized.slot)
        assertEquals(Recurrence.ONCE, normalized.recurrence)
        assertEquals(TaskBoundKind.FOREVER, normalized.boundKind)
        assertEquals(MissedOccurrenceMode.COLLAPSE, normalized.missedOccurrenceMode)
    }

    @Test fun contentAndExpansionResetFeedbackButKeepValidationHistoryAndBaseline() {
        val state = withRestoredFeedbackAndConflict()
        for (changed in listOf(TaskEditorStateReducer.updateTitle(state, "Geändert"),
            TaskEditorStateReducer.expandStep(state, "draft:6"))) {
            assertTrue(changed.feedback.issues.isEmpty())
            assertEquals(EditorUiState.Prompt.NONE, changed.feedback.prompt)
            assertEquals("", changed.feedback.storageError)
            assertNull(changed.conflict)
            assertEquals(state.feedback.attemptedPages, changed.feedback.attemptedPages)
            assertEquals(state.feedback.attemptedStepIds, changed.feedback.attemptedStepIds)
            assertSame(state.baseline, changed.baseline)
        }
        assertEquals(state.dirty, TaskEditorStateReducer.expandStep(state, "draft:6").dirty)
    }

    @Test fun navigationAndMissedOccurrenceChangesRetainFeedbackAndFeedbackRetainsConflict() {
        val state = withRestoredFeedbackAndConflict()
        val navigated = TaskEditorStateReducer.navigate(state, EditorUiState.Page.SUMMARY, false)
        val missed = TaskEditorStateReducer.updateMissedOccurrenceMode(state, MissedOccurrenceMode.COLLAPSE)
        assertSame(state.feedback, navigated.feedback)
        assertSame(state.feedback, missed.feedback)
        assertEquals(state.draft.snapshot(), navigated.draft.snapshot())
        assertSame(state.baseline, navigated.baseline)
        assertSame(state.baseline, missed.baseline)
        assertNull(navigated.navigation.expandedStepId)
        assertNull(navigated.conflict)
        assertNull(missed.conflict)
        val feedbackOnly = TaskEditorStateReducer.feedback(state, emptySet(), EditorUiState.Prompt.NONE, "")
        assertSame(state.conflict, feedbackOnly.conflict)
    }

    @Test fun versionFourInputUsesTheExistingKeysAndPreservesIncompleteValues() {
        // Literal legacy keys, independent of the current draft encoder.
        val oldDraft = Bundle().apply {
            putString("title", "  Wiederhergestellt  ")
            putString("slot", "EVENING")
            putBoolean("estimated_set", true)
            putInt("estimated", 45)
            putString("recurrence", "INTERVAL")
            putInt("interval", 4)
            putInt("weekdays", 5)
            putInt("times", TimeOfDay.EVENING.bit)
            putString("bound", "N_TIMES")
            putBoolean("count_set", true)
            putInt("count", 8)
            putString("note", "  Mehrzeilig\n  Notiz  ")
            putString("missed_mode", "ACCUMULATE")
            putInt("next_id", 7)
            putParcelableArrayList("steps", arrayListOf(EditorStepState.blank(6)
                .withText("  Schritt  ").withCadenceMode(StepCadenceMode.INTERVAL)
                .withIntervalDays(null).toBundle()))
        }
        val saved = Bundle().apply {
            putInt("format_version", 4)
            putBoolean("open", true)
            putBundle("draft", oldDraft)
            putBundle("navigation", Bundle().apply {
                putString("page", "STEPS")
                putBoolean("return_summary", true)
                putString("expanded", "draft:6")
            })
        }
        val state = EditorUiState.fromBundle(saved)
        assertTrue(state.open)
        assertEquals("  Wiederhergestellt  ", state.draft.title)
        assertEquals(45, state.draft.estimatedMinutes)
        assertEquals(4, state.draft.intervalDays)
        assertEquals(5, state.draft.weekdayMask)
        assertEquals(8, state.draft.remainingCount)
        assertEquals(MissedOccurrenceMode.ACCUMULATE, state.draft.missedOccurrenceMode)
        assertEquals("  Mehrzeilig\n  Notiz  ", state.draft.note)
        assertEquals(7, state.draft.nextDraftIdentity)
        assertNull(state.draft.steps.single().intervalDays)
        assertEquals("  Schritt  ", state.draft.steps.single().text)
        assertEquals(EditorUiState.Page.STEPS, state.navigation.page)
        assertTrue(state.navigation.returnToSummary)
        assertEquals("draft:6", state.navigation.expandedStepId)
        assertEquals(4, state.toBundle().getInt("format_version"))
    }

    private fun withRestoredFeedbackAndConflict(): EditorUiState {
        val issue = ValidationIssue.step(ValidationIssue.Field.STEP_TITLE, "draft:6")
        val state = EditorUiState.create().withDraft(populated(), "draft:6")
            .withValidationAttempt(EditorUiState.Page.TITLE, null, setOf(issue))
            .withValidationAttempt(EditorUiState.Page.STEPS, "draft:6", setOf(issue))
            .withFeedback(setOf(issue), EditorUiState.Prompt.DISCARD, "Speicherfehler")
        val bundle = state.toBundle()
        bundle.putBundle("conflict", Bundle().apply {
            putBundle("current", state.draft.toBundle())
            putBundle("mine", state.draft.toBundle())
            putBundle("stored", state.draft.toBundle())
            putStringArrayList("fields", arrayListOf("TITLE"))
        })
        return EditorUiState.fromBundle(bundle).also { assertNotNull(it.conflict) }
    }

    private fun populated(steps: List<EditorStepState> = listOf(EditorStepState.blank(6)
        .withText("  Schritt  "))): TaskEditorDraft = TaskEditorDraft(
        "  Training  ", TaskSlot.EVENING, 45, Recurrence.INTERVAL, 4, 5,
        TimeOfDay.EVENING.bit, TaskBoundKind.FOR_WEEKS, LocalDate.of(2026, 12, 27),
        3, 8, LocalDate.of(2026, 12, 31), "  Notiz\nzweite Zeile  ",
        MissedOccurrenceMode.ACCUMULATE, steps, 7,
    )
}

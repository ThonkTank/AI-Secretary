package de.thonktank.autosecretary

import android.os.Bundle
import de.thonktank.autosecretary.domain.model.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TaskDraftSnapshotRobolectricTest {
    @Test fun everyUserFieldIncludingInactiveScheduleInputChangesTheBaseline() {
        val original = populated()
        val changes = mapOf(
            "title" to original.copy(title = "Anders"),
            "slot" to original.copy(slot = TaskSlot.MORNING),
            "estimated" to original.copy(estimatedMinutes = null),
            "recurrence" to original.copy(recurrence = Recurrence.DAILY),
            "interval" to original.copy(intervalDays = 5),
            "weekdays" to original.copy(weekdayMask = 6),
            "times" to original.copy(timeOfDayMask = TimeOfDay.MORNING.bit),
            "bound" to original.copy(boundKind = TaskBoundKind.FOREVER),
            "until" to original.copy(boundUntilOn = null),
            "weeks" to original.copy(boundWeeks = null),
            "count" to original.copy(remainingCount = null),
            "deadline" to original.copy(deadlineOn = null),
            "note" to original.copy(note = original.note.trim()),
            "missed mode" to original.copy(missedOccurrenceMode = MissedOccurrenceMode.COLLAPSE),
            "steps" to original.copy(steps = original.steps.reversed()),
            "step text" to original.copy(steps = listOf(original.steps[0].withText("Anders"), original.steps[1])),
        )
        val baseline = original.snapshot()
        for ((field, changed) in changes) {
            assertNotEquals(field, baseline, changed.snapshot())
            assertNotEquals(field, changed.snapshot(), baseline)
            assertEquals(field, baseline, original.copy().snapshot())
        }
        assertFalse(baseline.equals(null))
        assertFalse(baseline.equals(original))
    }

    @Test fun onlyTitleWhitespaceAndAllocationCursorAreIgnored() {
        val original = populated()
        val baseline = original.snapshot()
        val equivalent = original.copy(title = "Training", nextDraftIdentity = 42).snapshot()
        assertEquals(baseline, equivalent)
        assertEquals(equivalent, baseline)
        assertEquals(baseline.hashCode(), equivalent.hashCode())
        assertEquals("  Training  ", original.title)
        assertEquals(7, original.nextDraftIdentity)
        assertNotEquals(baseline, original.copy(title = "Trai ning").snapshot())
    }

    @Test fun snapshotsRetainImmutableInputEvenAfterCallerAndSerializedCopiesChange() {
        val input = arrayListOf(EditorStepState.blank(1).withText("Erster"))
        val original = populated().copy(steps = input)
        val baseline = original.snapshot()
        val hash = baseline.hashCode()
        input.clear()
        val output = baseline.toBundle()
        output.getBundle("draft")!!.apply {
            putString("title", "Mutiert")
            getParcelableArrayList<Bundle>("steps")!!.clear()
        }
        assertEquals(hash, baseline.hashCode())
        assertEquals(baseline, original.snapshot())
        assertEquals("Erster", baseline.definition().steps.single().text)
        assertThrows(UnsupportedOperationException::class.java) {
            (original.steps as MutableList<EditorStepState>).clear()
        }
    }

    @Test fun baselineBundleKeepsNormalizedTitleCursorAndLegacyDifference() {
        val original = populated()
        val stored = original.snapshot().toBundle()
        assertEquals(setOf("draft", "legacy_different"), stored.keySet())
        assertFalse(stored.getBoolean("legacy_different"))
        val fields = stored.getBundle("draft")!!
        assertEquals("Training", fields.getString("title"))
        assertEquals(1, fields.getInt("next_id"))
        assertEquals(original.snapshot(), TaskEditorDraft.fromBundle(fields).snapshot())
        assertEquals(original.snapshot(), TaskDraftSnapshot.fromBundle(stored, original.copy(title = "Fallback")))
        stored.putBoolean("legacy_different", true)
        val legacy = TaskDraftSnapshot.fromBundle(stored, original)
        assertNotEquals(original.snapshot(), legacy)
        assertTrue(legacy.toBundle().getBoolean("legacy_different"))
        assertEquals(legacy, TaskDraftSnapshot.fromBundle(legacy.toBundle(), original))
        assertEquals(legacy.hashCode(), TaskDraftSnapshot.fromBundle(stored, original).hashCode())
        assertEquals(original.snapshot(), TaskDraftSnapshot.fromBundle(null, original))
        assertEquals(original.snapshot(), TaskDraftSnapshot.fromBundle(Bundle().apply {
            putBoolean("legacy_different", true)
        }, original))
    }

    @Test fun snapshotAndRestoreAcceptIncompleteDraftWithoutValidatingIt() {
        val unfinished = populated().copy(title = "  ", estimatedMinutes = 0, intervalDays = 0,
            boundUntilOn = null, boundWeeks = null, remainingCount = -1,
            steps = listOf(EditorStepState.blank(1).withCadenceMode(StepCadenceMode.INTERVAL)
                .withIntervalDays(null).withAmount(StepAmount.setsReps(0, 0))))
        val baseline = unfinished.snapshot()
        assertEquals(baseline, TaskDraftSnapshot.fromBundle(baseline.toBundle(), populated()))
        // Step conversion runs before task validation, preserving its original failure type.
        assertThrows(IllegalStateException::class.java) { baseline.definition() }
        val blankTitle = populated().copy(title = "  ").snapshot()
        assertEquals(blankTitle, TaskDraftSnapshot.fromBundle(blankTitle.toBundle(), populated()))
        assertThrows(IllegalArgumentException::class.java) { blankTitle.definition() }
        assertFalse(baseline.hasExhaustedCount())
        assertTrue(unfinished.copy(boundKind = TaskBoundKind.N_TIMES, remainingCount = 0)
            .snapshot().hasExhaustedCount())
        assertFalse(unfinished.copy(boundKind = TaskBoundKind.N_TIMES, remainingCount = null)
            .snapshot().hasExhaustedCount())
        assertFalse(unfinished.copy(boundKind = TaskBoundKind.FOREVER, remainingCount = 0)
            .snapshot().hasExhaustedCount())
    }

    @Test fun definitionPreservesCanonicalFieldsAndStepsAcrossScheduleKinds() {
        val original = populated()
        val drafts = listOf(original, original.copy(recurrence = Recurrence.ONCE),
            original.copy(boundKind = TaskBoundKind.N_TIMES, remainingCount = 0))
        for (draft in drafts) {
            val expected = draft.copy(title = "Training", nextDraftIdentity = 1).definition()
            val actual = draft.snapshot().definition()
            assertEquals("Training", actual.title)
            assertTrue(expected.sameCalendar(actual))
            assertEquals(expected.estimatedMinutes, actual.estimatedMinutes)
            assertEquals(expected.fallbackSlot, actual.fallbackSlot)
            assertEquals(expected.timeOfDayMask, actual.timeOfDayMask)
            assertEquals(expected.note, actual.note)
            assertEquals(expected.steps, actual.steps)
        }
    }

    private fun populated() = TaskEditorDraft(
        "  Training  ", TaskSlot.EVENING, 45, Recurrence.INTERVAL, 4, 5,
        TimeOfDay.EVENING.bit, TaskBoundKind.FOR_WEEKS, LocalDate.of(2026, 12, 27),
        3, 8, LocalDate.of(2026, 12, 31), "  Notiz\nzweite Zeile  ",
        MissedOccurrenceMode.ACCUMULATE, listOf(EditorStepState.blank(5).withText("Erster"),
            EditorStepState.blank(6).withText("Zweiter")), 7,
    )
}

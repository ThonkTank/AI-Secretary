package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory
import de.thonktank.autosecretary.editor.EditorStepChange
import de.thonktank.autosecretary.editor.TaskEditorEdits
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.editor.TaskWeek
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek.*
import java.time.LocalDate

class TaskEditorSheetTest {
    private val monday = LocalDate.of(2026, 8, 17)
    private val first = EditorStepState.blank(1).withText("Dehnen").withWeekdayMask(9)
    private val draft = EditorUiState.create().draft.copy(title = "Morgenroutine",
        steps = listOf(first), nextDraftIdentity = 2)
    private val edits = TaskEditorEdits()
    private var state = EditorUiState.review("task", draft, draft)

    private fun send(action: TaskEditorAction): TaskEditorStateReducer.Effect {
        val transition = edits.reduce(state, action, monday)
        state = transition.state
        return transition.effect
    }

    private fun totals() = TaskWeek(state.draft, null, monday, 0).totals

    @Test fun moveOneAssignmentAndUndoPreserveThursdayAndTheBaseline() {
        assertEquals(listOf(1, 0, 0, 1, 0, 0, 0), totals())
        send(TaskEditorAction.stepDay(first.id, MONDAY, TUESDAY))
        assertEquals(listOf(0, 1, 0, 1, 0, 0, 0), totals())
        send(TaskEditorAction.stepDay(first.id, MONDAY, FRIDAY))
        send(TaskEditorAction.stepDay(first.id, TUESDAY, THURSDAY))
        assertEquals(listOf(0, 1, 0, 1, 0, 0, 0), totals())
        send(TaskEditorAction.undo())
        assertFalse(state.dirty)
        assertFalse(edits.canUndo)
        assertEquals(listOf(1, 0, 0, 1, 0, 0, 0), totals())
    }

    @Test fun tappingLastDayAndDraggingToUnavailableDaysCannotBroadenCadence() {
        send(TaskEditorAction.stepDay(first.id, null, THURSDAY))
        send(TaskEditorAction.stepDay(first.id, null, MONDAY))
        assertEquals(1, state.draft.steps.single().weekdayMask)
        send(TaskEditorAction.recurrence(Recurrence.WEEKDAYS))
        send(TaskEditorAction.stepDay(first.id, MONDAY, TUESDAY))
        assertEquals(1, state.draft.steps.single().weekdayMask)
        send(TaskEditorAction.changeStep(first.id, EditorStepChange.cadence(StepCadenceMode.INTERVAL)))
        send(TaskEditorAction.stepDay(first.id, null, MONDAY))
        assertEquals(StepCadenceMode.INTERVAL, state.draft.steps.single().cadenceMode)
    }

    @Test fun batchIsOneUndoAndAllocatesStableIdentitiesForSharedSettings() {
        send(TaskEditorAction.beginBatch())
        val id = state.navigation.expandedStepId
        send(TaskEditorAction.changeStep(id, EditorStepChange.title(" A\n\n B ")))
        send(TaskEditorAction.changeStep(id, EditorStepChange.note("Notiz")))
        send(TaskEditorAction.changeStep(id, EditorStepChange.amountKind(StepAmountKind.REPS)))
        send(TaskEditorAction.applyStepDetail())
        assertEquals(listOf("Dehnen", "A", "B"), state.draft.steps.map { it.text })
        val added = state.draft.steps.drop(1)
        assertTrue(added.all { it.note == "Notiz" && it.prescription.amount.kind() == StepAmountKind.REPS })
        assertNotEquals(added.first().id, added.last().id)
        send(TaskEditorAction.moveStep(added.last().id, first.id, false))
        assertEquals("B", state.draft.steps.first().text)
        send(TaskEditorAction.removeStep(added.first().id))
        assertEquals(2, state.draft.steps.size)
        repeat(3) { send(TaskEditorAction.undo()) }
        assertFalse(state.dirty)
        assertFalse(edits.canUndo)
        send(TaskEditorAction.beginBatch())
        assertFalse(added.any { it.id == state.navigation.expandedStepId })
        send(TaskEditorAction.back())
        assertFalse(state.dirty)
    }

    @Test fun newFixedDaysStartOnAnAvailableDayAndIgnoreClosedSlots() {
        state = state.withDraft(draft.copy(recurrence = Recurrence.WEEKDAYS, weekdayMask = 24))
        send(TaskEditorAction.beginBatch())
        val id = state.navigation.expandedStepId
        send(TaskEditorAction.changeStep(id, EditorStepChange.title("A\nB")))
        send(TaskEditorAction.changeStep(id, EditorStepChange.cadence(StepCadenceMode.WEEKDAYS)))
        assertEquals(8, state.draft.steps.last().weekdayMask)
        send(TaskEditorAction.removeStep(first.id))
        assertEquals(listOf("A", "B"), state.draft.steps.map { it.text })
        assertEquals(listOf(0, 0, 0, 2, 0, 0, 0), totals())
    }

    @Test fun saveValidatesBatchAndSplitsEvenWithoutTappingApply() {
        send(TaskEditorAction.beginBatch())
        val id = state.navigation.expandedStepId
        assertEquals(TaskEditorStateReducer.Effect.NONE, send(TaskEditorAction.save()))
        assertTrue(state.navigation.addingSteps)
        assertTrue(state.feedback.issues.isNotEmpty())
        send(TaskEditorAction.changeStep(id, EditorStepChange.title("A\nB")))
        assertEquals(TaskEditorStateReducer.Effect.SAVE, send(TaskEditorAction.save()))
        assertEquals(3, state.draft.definition().steps.size)
        assertFalse(state.navigation.addingSteps)
    }

    @Test fun countBoundsConsumeSlotsEvenWhenNoStepMatchesTheDay() {
        val bounded = draft.copy(timeOfDayMask = 3, boundKind = TaskBoundKind.N_TIMES, remainingCount = 7)
        val week = TaskWeek(bounded, null, monday, 0)
        assertEquals(listOf(2, 2, 2, 1, 0, 0, 0), week.visits)
        assertEquals(listOf(2, 0, 0, 1, 0, 0, 0), week.totals)
        assertEquals(0, TaskWeek(bounded, null, monday, 1).totals.sum())
        val until = bounded.copy(boundKind = TaskBoundKind.UNTIL_DATE, boundUntilOn = monday.plusDays(2))
        assertEquals(listOf(2, 2, 2, 0, 0, 0, 0), TaskWeek(until, null, monday, 0).visits)
    }

    @Test fun weeklyProjectionRetainsSeparateTaskAndStepPhases() {
        val calendar = TaskCalendar(TaskId.of("task"), TaskKind.TASK, Recurrence.INTERVAL, 2, 0,
            monday.plusDays(1), monday.minusDays(3), TaskBoundKind.FOREVER, null, null, null,
            MissedOccurrenceMode.COLLAPSE)
        val plan = draft.copy(recurrence = Recurrence.INTERVAL, intervalDays = 2,
            steps = listOf(first.withIntervalDays(3)))
        assertEquals(listOf(0, 0, 0, 1, 0, 0, 0), TaskWeek(plan, calendar, monday, 0).totals)
        assertEquals(listOf(0, 0, 1, 0, 0, 0, 0), TaskWeek(plan, calendar, monday, 1).totals)
    }

    @Test fun historyCountsAllSlotsAndStepFreeDatesInClosedWeeksOnly() {
        val history = LoadTaskHistory { _, start, end ->
            assertEquals(monday.minusWeeks(4), start)
            assertEquals(monday, end)
            listOf(
                LoadTaskHistory.Entry(start, "MORNING", "a", "Alt", true),
                LoadTaskHistory.Entry(end.minusDays(2), "MORNING", null, null, true),
                LoadTaskHistory.Entry(end.minusDays(1), "MORNING", "a", "Neu", true),
                LoadTaskHistory.Entry(end.minusDays(1), "EVENING", "a", "Neu", false),
            )
        }.load(TaskId.of("task"), monday.plusDays(5))
        assertEquals(LoadTaskHistory.Count(2, 3), history.fourWeeks().days())
        assertEquals(LoadTaskHistory.Count(1, 2), history.lastWeek().days())
        assertEquals(LoadTaskHistory.Count(1, 2), history.lastWeek().weekdays()[6])
        assertEquals("Neu", history.fourWeeks().byStep().single().label())
        assertEquals(LoadTaskHistory.Count(2, 3), history.fourWeeks().steps())
    }
}

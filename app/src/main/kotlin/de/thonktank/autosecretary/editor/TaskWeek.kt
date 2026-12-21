package de.thonktank.autosecretary.editor

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.ScheduleCalculator
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskCalendar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** A recurring template shows a typical week. Variable schedules show a dated projection. */
internal class TaskWeek(
    draft: TaskEditorDraft,
    calendar: TaskCalendar?,
    today: LocalDate,
    offset: Int,
    rows: List<EditorStepState> = draft.steps,
) {
    val dated = draft.recurrence == Recurrence.INTERVAL || draft.boundKind != TaskBoundKind.FOREVER ||
        rows.any { it.cadenceMode == StepCadenceMode.INTERVAL }
    val monday: LocalDate = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .plusWeeks(if (dated) offset.toLong() else 0)
    private val anchor = calendar?.cadenceAnchorOn ?: today
    private val unchanged = calendar != null && calendar.recurrence == draft.recurrence &&
        calendar.intervalDays == draft.intervalDays && calendar.weekdayMask == draft.weekdayMask
    private val cursor = if (unchanged) calendar?.nextDueOn ?: anchor else today
    private val slots = draft.timeOfDayMask.countOneBits()
    val visits = List(7) { index ->
        val date = monday.plusDays(index.toLong())
        when {
            draft.recurrence == Recurrence.ONCE -> 0
            draft.recurrence == Recurrence.WEEKDAYS && (draft.weekdayMask == 0 ||
                !ScheduleCalculator.appliesOn(draft.weekdayMask, date)) -> 0
            draft.recurrence == Recurrence.INTERVAL && (draft.intervalDays < 1 ||
                date < (if (unchanged) anchor else today) ||
                ChronoUnit.DAYS.between(cursor, date) % draft.intervalDays != 0L) -> 0
            draft.boundKind == TaskBoundKind.N_TIMES -> {
                // The stored count is what remains after already materialized dates, across all slots.
                val start = maxOf(cursor, today)
                if (date < start) 0 else {
                    val left = (draft.remainingCount ?: 0) - earlierDates(draft, start, date) * slots
                    left.coerceIn(0L, slots.toLong()).toInt()
                }
            }
            draft.boundKind != TaskBoundKind.FOREVER && draft.boundUntilOn?.let { date <= it } != true -> 0
            else -> slots
        }
    }
    val totals = List(7) { day -> visits[day] * rows.count { selected(it, day) } }

    fun selected(step: EditorStepState, day: Int): Boolean {
        if (visits[day] == 0) return false
        if (step.cadenceMode == StepCadenceMode.INTERVAL && (step.intervalDays ?: 0) < 2) return false
        return ScheduleCalculator.stepAppliesOn(step.weekdayMask, step.intervalDays ?: 0,
            monday.plusDays(day.toLong()), anchor)
    }

    private fun earlierDates(draft: TaskEditorDraft, start: LocalDate, date: LocalDate): Long {
        val span = ChronoUnit.DAYS.between(start, date)
        return when (draft.recurrence) {
            Recurrence.WEEKDAYS -> span / 7 * draft.weekdayMask.countOneBits() +
                (0L until span % 7).count { ScheduleCalculator.appliesOn(draft.weekdayMask, start.plusDays(it)) }
            Recurrence.INTERVAL -> span / draft.intervalDays
            else -> span
        }
    }
}

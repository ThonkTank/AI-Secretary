package de.thonktank.autosecretary

import android.os.Bundle
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.StepActivationKind
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskDefinition
import de.thonktank.autosecretary.domain.model.TaskSlot
import java.time.LocalDate
import java.util.ArrayList
import java.util.Collections

/** Immutable task fields; omitted copy arguments retain their value, explicit nulls do not. */
class TaskEditorDraft(
    title: String?,
    slot: TaskSlot?,
    @JvmField val estimatedMinutes: Int?,
    recurrence: Recurrence?,
    @JvmField val intervalDays: Int,
    @JvmField val weekdayMask: Int,
    @JvmField val timeOfDayMask: Int,
    boundKind: TaskBoundKind?,
    @JvmField val boundUntilOn: LocalDate?,
    @JvmField val boundWeeks: Int?,
    @JvmField val remainingCount: Int?,
    @JvmField val deadlineOn: LocalDate?,
    note: String?,
    missedOccurrenceMode: MissedOccurrenceMode?,
    steps: List<EditorStepState>,
    @JvmField val nextDraftIdentity: Int,
) {
    @JvmField val title: String = title.orEmpty()
    @JvmField val slot: TaskSlot = slot ?: TaskSlot.MORNING
    @JvmField val recurrence: Recurrence = recurrence ?: Recurrence.ONCE
    @JvmField val boundKind: TaskBoundKind = boundKind ?: TaskBoundKind.FOREVER
    @JvmField val note: String = note.orEmpty()
    @JvmField val missedOccurrenceMode: MissedOccurrenceMode =
        missedOccurrenceMode ?: MissedOccurrenceMode.COLLAPSE
    @JvmField val steps: List<EditorStepState> = Collections.unmodifiableList(ArrayList(steps))

    constructor(
        title: String?, slot: TaskSlot?, estimatedMinutes: Int?, recurrence: Recurrence?,
        intervalDays: Int, weekdayMask: Int, timeOfDayMask: Int, boundKind: TaskBoundKind?,
        boundUntilOn: LocalDate?, boundWeeks: Int?, remainingCount: Int?, deadlineOn: LocalDate?,
        note: String?, steps: List<EditorStepState>, nextDraftIdentity: Int,
    ) : this(title, slot, estimatedMinutes, recurrence, intervalDays, weekdayMask,
        timeOfDayMask, boundKind, boundUntilOn, boundWeeks, remainingCount, deadlineOn,
        note, MissedOccurrenceMode.COLLAPSE, steps, nextDraftIdentity)

    fun copy(
        title: String? = this.title,
        slot: TaskSlot? = this.slot,
        estimatedMinutes: Int? = this.estimatedMinutes,
        recurrence: Recurrence? = this.recurrence,
        intervalDays: Int = this.intervalDays,
        weekdayMask: Int = this.weekdayMask,
        timeOfDayMask: Int = this.timeOfDayMask,
        boundKind: TaskBoundKind? = this.boundKind,
        boundUntilOn: LocalDate? = this.boundUntilOn,
        boundWeeks: Int? = this.boundWeeks,
        remainingCount: Int? = this.remainingCount,
        deadlineOn: LocalDate? = this.deadlineOn,
        note: String? = this.note,
        missedOccurrenceMode: MissedOccurrenceMode? = this.missedOccurrenceMode,
        steps: List<EditorStepState> = this.steps,
        nextDraftIdentity: Int = this.nextDraftIdentity,
    ): TaskEditorDraft = TaskEditorDraft(title, slot, estimatedMinutes, recurrence, intervalDays,
        weekdayMask, timeOfDayMask, boundKind, boundUntilOn, boundWeeks, remainingCount,
        deadlineOn, note, missedOccurrenceMode, steps, nextDraftIdentity)

    fun withMissedOccurrenceMode(value: MissedOccurrenceMode?): TaskEditorDraft =
        copy(missedOccurrenceMode = value)

    fun snapshot(): TaskDraftSnapshot = TaskDraftSnapshot.from(this)

    fun definition(): TaskDefinition = TaskDefinition(title, estimatedMinutes, slot, recurrence,
        intervalDays, weekdayMask, timeOfDayMask, boundKind, boundUntilOn, boundWeeks,
        remainingCount, deadlineOn, note, missedOccurrenceMode,
        steps.mapIndexed { index, step ->
            step.definition(index, recurrence == Recurrence.ONCE, StepActivationKind.SCHEDULED)
        })

    fun toBundle(): Bundle = Bundle().apply {
        putString("title", title)
        putString("slot", slot.name)
        BundleValues.putInteger(this, "estimated", estimatedMinutes)
        putString("recurrence", recurrence.name)
        putInt("interval", intervalDays)
        putInt("weekdays", weekdayMask)
        putInt("times", timeOfDayMask)
        putString("bound", boundKind.name)
        BundleValues.putDate(this, "until", boundUntilOn)
        BundleValues.putInteger(this, "weeks", boundWeeks)
        BundleValues.putInteger(this, "count", remainingCount)
        BundleValues.putDate(this, "deadline", deadlineOn)
        putString("note", note)
        putString("missed_mode", missedOccurrenceMode.name)
        putParcelableArrayList("steps", steps.mapTo(ArrayList()) { it.toBundle() })
        putInt("next_id", nextDraftIdentity)
    }

    companion object {
        @JvmStatic
        fun from(definition: TaskDefinition): TaskEditorDraft {
            var nextId = 1
            val steps = definition.steps.map { step ->
                val id = step.id ?: EditorStepState.blank(nextId++).id
                val cadence = when {
                    step.weekdayMask != 0 -> StepCadenceMode.WEEKDAYS
                    step.intervalDays != 0 -> StepCadenceMode.INTERVAL
                    else -> StepCadenceMode.ALWAYS
                }
                EditorStepState(id, step.text, cadence, step.weekdayMask, step.intervalDays,
                    step.prescription, step.note, step.activationKind)
            }
            return TaskEditorDraft(definition.title, definition.fallbackSlot,
                definition.estimatedMinutes, definition.recurrence, definition.intervalDays,
                definition.weekdayMask, definition.timeOfDayMask, definition.boundKind,
                definition.boundUntilOn, definition.boundWeeks, definition.remainingCount,
                definition.deadlineOn, definition.note, definition.missedOccurrenceMode,
                steps, nextId)
        }

        @JvmStatic
        fun fromBundle(bundle: Bundle): TaskEditorDraft {
            val steps = bundle.getParcelableArrayList<Bundle>("steps").orEmpty().map {
                EditorStepState.fromBundle(it).asScheduled()
            }
            return TaskEditorDraft(bundle.getString("title", ""),
                BundleValues.enumValue(TaskSlot::class.java, bundle.getString("slot"), TaskSlot.MORNING),
                BundleValues.integer(bundle, "estimated"),
                BundleValues.enumValue(Recurrence::class.java, bundle.getString("recurrence"), Recurrence.ONCE),
                bundle.getInt("interval", 2), bundle.getInt("weekdays"), bundle.getInt("times"),
                BundleValues.enumValue(TaskBoundKind::class.java, bundle.getString("bound"), TaskBoundKind.FOREVER),
                BundleValues.date(bundle, "until"), BundleValues.integer(bundle, "weeks"),
                BundleValues.integer(bundle, "count"), BundleValues.date(bundle, "deadline"),
                bundle.getString("note", ""), BundleValues.enumValue(MissedOccurrenceMode::class.java,
                    bundle.getString("missed_mode"), MissedOccurrenceMode.COLLAPSE), steps,
                bundle.getInt("next_id", 1))
        }
    }
}

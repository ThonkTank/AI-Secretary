package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.CarryForwardReason;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.SetResult;

import java.time.LocalDate;
import java.util.List;

public final class TaskEntityMapper {
    private static TaskCalendar calendar(String id, String kind, String recurrence, int interval, int weekdays,
                                         String next, String anchor, String bound, String until, Integer weeks,
                                         Integer remaining, String missedMode) {
        return new TaskCalendar(TaskId.of(id), TaskKind.valueOf(kind), Recurrence.fromStorage(recurrence),
                interval, weekdays, date(next), date(anchor), TaskBoundKind.fromStorage(bound),
                date(until), weeks, remaining, MissedOccurrenceMode.valueOf(missedMode));
    }

    TaskCalendar toDomain(CatalogDao.CalendarRow row) {
        return calendar(row.id, row.taskKind, row.recurrence, row.intervalDays, row.weekdayMask,
                row.nextDueOn, row.cadenceAnchorOn, row.boundKind, row.boundUntilOn, row.boundWeeks,
                row.remainingCount, row.missedOccurrenceMode);
    }

    public Task toDomain(TaskEntity entity) {
        var calendar = calendar(entity.id, entity.taskKind, entity.recurrence, entity.intervalDays,
                entity.weekdayMask, entity.nextDueOn, entity.cadenceAnchorOn, entity.boundKind,
                entity.boundUntilOn, entity.boundWeeks, entity.remainingCount, entity.missedOccurrenceMode);
        return new Task(calendar, entity.title, entity.ongoing, entity.conditionText, entity.conditionDone,
                entity.archived, date(entity.lastScheduledOn), date(entity.lastCompletedOn), entity.catalogOrder,
                entity.hasCompletedOccurrence, entity.estimatedMinutes, date(entity.deadlineOn), entity.note,
                TaskPriority.valueOf(entity.priority));
    }

    public TaskEntity toEntity(Task task) {
        var calendar = task.calendar;
        TaskEntity entity = new TaskEntity(task.id.value, task.title, calendar.recurrence.storageCode(),
                calendar.intervalDays, calendar.weekdayMask, task.ongoing,
                task.conditionText, task.conditionDone, task.archived, nextDueText(calendar.nextDueOn),
                nullableText(calendar.cadenceAnchorOn), nullableText(task.lastScheduledOn),
                nullableText(task.lastCompletedOn),
                task.catalogOrder, task.hasCompletedOccurrence, task.estimatedMinutes,
                calendar.boundKind.storageCode(), nullableText(calendar.boundUntilOn), calendar.boundWeeks,
                calendar.remainingCount, nullableText(task.deadlineOn), task.note,
                calendar.missedOccurrenceMode.name());
        entity.taskKind = task.kind.name();
        entity.priority = task.priority.name();
        return entity;
    }

    public Occurrence toDomain(OccurrenceEntity entity) {
        return new Occurrence(entity.id, TaskId.of(entity.taskId), LocalDate.parse(entity.scheduledOn),
                TaskSlot.fromStorage(entity.slot), OccurrenceState.fromStorage(entity.state),
                entity.sortOrder, date(entity.completedOn), OccurrenceKind.fromStorage(entity.kind),
                entity.sourceKey, entity.flowRunId, entity.flowExecutionSequence);
    }

    public OccurrenceEntity toEntity(Occurrence occurrence) {
        return new OccurrenceEntity(occurrence.id, occurrence.taskId.value,
                occurrence.scheduledOn.toString(), occurrence.state.storageCode(),
                occurrence.sortOrder, nullableText(occurrence.completedOn),
                occurrence.slot.storageCode, occurrence.kind.name(), occurrence.sourceKey,
                occurrence.flowRunId, occurrence.flowExecutionSequence);
    }

    public TaskStepTemplate toDomain(TaskStepEntity entity) {
        return new TaskStepTemplate(entity.id, TaskId.of(entity.taskId), entity.position, entity.text,
                entity.weekdayMask, entity.intervalDays,
                StoredPrescription.read(entity.amountKind, entity.plannedSets, entity.plannedReps,
                        entity.plannedDurationSeconds, entity.restTimerMode, entity.restTimerSeconds), entity.note,
                StepActivationKind.fromStorage(entity.activationKind));
    }

    public TaskStepEntity toEntity(TaskStepTemplate step) {
        var amount = new StoredPrescription(step.prescription);
        return new TaskStepEntity(step.id, step.taskId.value, step.position, step.text,
                step.weekdayMask, step.intervalDays, amount.kind, amount.sets,
                amount.repetitions, amount.durationSeconds, amount.restMode,
                amount.restSeconds, step.note,
                step.activationKind.storageCode());
    }

    public TaskScheduleEntry toDomain(TaskScheduleEntity entity) {
        return new TaskScheduleEntry(entity.id, TaskId.of(entity.taskId),
                TaskSlot.fromStorage(entity.slot), entity.displayOrder);
    }

    public TaskScheduleEntity toEntity(TaskScheduleEntry entry) {
        return new TaskScheduleEntity(entry.id, entry.taskId.value,
                entry.slot.storageCode, entry.displayOrder);
    }

    public OccurrenceStep toDomain(OccurrenceStepEntity entity, List<SetResult> results) {
        return OccurrenceStep.rehydrate(entity.id, entity.occurrenceId, entity.position, entity.text,
                entity.done, StoredPrescription.read(entity.amountKind, entity.plannedSets, entity.plannedReps,
                        entity.plannedDurationSeconds, entity.restTimerMode, entity.restTimerSeconds), entity.note,
                results,
                entity.sourceTemplateId, entity.comboOwnerId,
                entity.originOccurrenceId,
                CarryForwardReason.fromStorage(entity.carryForwardReason), entity.flowRunStepId);
    }

    public OccurrenceStepEntity newOccurrenceStep(OccurrenceStep step) {
        var amount = new StoredPrescription(step.prescription);
        OccurrenceStepEntity entity = new OccurrenceStepEntity(step.id, step.occurrenceId, step.position, step.text,
                step.done, amount.kind, amount.sets, amount.repetitions,
                amount.durationSeconds, amount.restMode,
                amount.restSeconds, step.note, "", step.sourceTemplateId,
                step.comboOwnerId, step.originOccurrenceId,
                step.carryForwardReason.storageCode());
        entity.flowRunStepId = step.flowRunStepId;
        return entity;
    }

    private static LocalDate date(String value) {
        return value == null || value.isEmpty() ? null : LocalDate.parse(value);
    }

    static String nextDueText(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    static String nullableText(LocalDate value) {
        return value == null ? null : value.toString();
    }
}

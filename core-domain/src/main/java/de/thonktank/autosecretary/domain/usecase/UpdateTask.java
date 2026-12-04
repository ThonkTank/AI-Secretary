package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskDefinitionMerge;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.TaskScheduleService;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class UpdateTask {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final IdGenerator ids;
    private final Clock clock;

    public UpdateTask(CatalogRepository catalog, StepRepository steps, TodayRepository today,
                      TransactionRunner transactions, IdGenerator ids, Clock clock) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.ids = ids;
        this.clock = clock;
    }

    public void setPriority(TaskId id, TaskPriority priority) {
        transactions.inTransaction(() -> {
            Task task = catalog.findTask(id);
            if (task != null && task.priority != priority) catalog.updateTask(task.withPriority(priority));
            return null;
        });
    }

    public void reorderWithinPriority(TaskId sourceId, TaskId targetId, boolean after) {
        transactions.inTransaction(() -> {
            var ordering = new de.thonktank.autosecretary.domain.model.TaskOrdering();
            for (Task changed : ordering.moveWithinPriority(catalog.allTasks(), sourceId, targetId, after))
                catalog.updateTask(changed);
            return null;
        });
    }

    public void execute(TaskId id, TaskDefinition definition) {
        transactions.inTransaction(() -> {
            executeInsideTransaction(id, definition);
            return null;
        });
    }

    void executeInsideTransaction(TaskId id, TaskDefinition definition) {
        editInsideTransaction(id, null, definition);
    }

    /** The normal editor supplies its loaded definition. The chat has already verified the live fingerprint. */
    void editInsideTransaction(TaskId id, TaskDefinition baseline, TaskDefinition draft) {
        Task current = catalog.findTask(id);
        if (current == null) throw new IllegalArgumentException("Die Aufgabe existiert nicht mehr.");
        if (current.kind == TaskKind.FLOW)
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
        List<TaskStepTemplate> existing = steps.templates(id);
        TaskSchedule schedule = new TaskSchedule(catalog.scheduleEntries(id));
        TaskDefinition live = TaskDefinition.from(current, existing, schedule.placements(id));
        TaskDefinition edited = baseline == null ? draft : TaskDefinitionMerge.merge(baseline, draft, live);
        if (edited.boundKind != current.boundKind || !Objects.equals(edited.remainingCount, current.remainingCount))
            edited.requirePositiveNewLimit();
        LocalDate nextDue = planningCursor(current, edited);
        catalog.updateTask(current.editDefinition(edited, current.catalogOrder, nextDue));
        if (!live.steps.equals(edited.steps)) syncTemplates(id, existing, edited.steps);
        if (!schedule.slots(id).equals(TaskSchedule.desiredSlots(edited)))
            new TaskScheduleService(catalog, today, transactions, ids).sync(current, edited);
    }

    private LocalDate planningCursor(Task current, TaskDefinition edited) {
        boolean cadenceChanged = current.recurrence != edited.recurrence
                || current.weekdayMask != edited.weekdayMask || current.intervalDays != edited.intervalDays;
        boolean extended = current.nextDueOn == null && current.boundKind == TaskBoundKind.N_TIMES
                && current.remainingCount != null && current.remainingCount == 0
                && (edited.boundKind != TaskBoundKind.N_TIMES || edited.remainingCount > 0);
        if (!cadenceChanged && !extended) return current.nextDueOn;
        LocalDate day = clock == null ? current.nextDueOn : clock.today();
        if (day == null) return current.nextDueOn;
        if (extended && !cadenceChanged) {
            LocalDate lastPlanned = today.lastPlannedOn(current.id);
            if (lastPlanned != null && !day.isAfter(lastPlanned)) day = lastPlanned.plusDays(1);
            LocalDate anchor = lastPlanned != null ? lastPlanned : current.cadenceAnchorOn;
            if (edited.recurrence == Recurrence.INTERVAL && anchor != null) {
                if (day.isBefore(anchor)) return anchor;
                long offset = ChronoUnit.DAYS.between(day, anchor);
                return day.plusDays(Math.floorMod(offset, (long) edited.intervalDays));
            }
        }
        return ScheduleCalculator.firstDue(edited.recurrence, edited.weekdayMask, day);
    }

    private void syncTemplates(TaskId taskId, List<TaskStepTemplate> existing, List<TaskStepDefinition> definitions) {
        Set<String> existingIds = new HashSet<>();
        for (TaskStepTemplate value : existing) existingIds.add(value.id);
        Set<String> retained = new HashSet<>();
        List<TaskStepTemplate> updated = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            TaskStepDefinition step = definitions.get(i);
            if (step.id != null && !existingIds.contains(step.id))
                throw new IllegalArgumentException("Schrittvorlage existiert nicht mehr: " + step.id);
            String identity = step.id == null ? ids.nextId() : step.id;
            retained.add(identity);
            updated.add(new TaskStepTemplate(identity, taskId, i, step.text,
                    step.weekdayMask, step.intervalDays, step.prescription, step.note,
                    step.activationKind));
        }
        for (TaskStepTemplate old : existing)
            if (!retained.contains(old.id)) steps.deleteTemplate(old.id);
        steps.upsertTemplates(updated);
    }
}

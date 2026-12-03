package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.schedule.TaskScheduleService;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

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
        Task current = catalog.findTask(id);
        if (current == null) throw new IllegalArgumentException("Die Aufgabe existiert nicht mehr.");
        if (current.kind == de.thonktank.autosecretary.domain.model.TaskKind.FLOW)
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
        LocalDate nextDue = current.nextDueOn;
        if (current.recurrence != definition.recurrence
                || current.weekdayMask != definition.weekdayMask
                || current.intervalDays != definition.intervalDays) {
            LocalDate today = clock == null ? current.nextDueOn : clock.today();
            if (today != null)
                nextDue = ScheduleCalculator.firstDue(definition.recurrence,
                        definition.weekdayMask, today);
        }
        catalog.updateTask(current.editDefinition(definition, current.catalogOrder, nextDue));
        syncTemplates(id, definition.steps);
        new TaskScheduleService(catalog, today, transactions, ids).sync(
                catalog.findTask(id), definition);
    }

    private void syncTemplates(TaskId taskId, List<TaskStepDefinition> definitions) {
        List<TaskStepTemplate> existing = steps.templates(taskId);
        Set<String> existingIds = new HashSet<>();
        for (TaskStepTemplate value : existing) existingIds.add(value.id);
        Set<String> retained = new HashSet<>();
        List<TaskStepTemplate> updated = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            TaskStepDefinition step = definitions.get(i);
            String identity = step.id != null && existingIds.contains(step.id)
                    ? step.id : ids.nextId();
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

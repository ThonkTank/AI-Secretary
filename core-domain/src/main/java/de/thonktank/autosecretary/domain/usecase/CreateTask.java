package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.schedule.TaskScheduleService;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

public final class CreateTask {
    private final CatalogRepository catalog;
    private final StepRepository steps;
    private final TodayRepository today;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final IdGenerator ids;

    public CreateTask(CatalogRepository catalog, StepRepository steps, TodayRepository today,
                      TransactionRunner transactions, Clock clock, IdGenerator ids) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.clock = clock;
        this.ids = ids;
    }

    public TaskId execute(TaskDefinition definition) {
        return transactions.inTransaction(() -> executeInsideTransaction(definition));
    }

    TaskId executeInsideTransaction(TaskDefinition definition) {
        return executeInsideTransaction(definition, clock.today());
    }

    TaskId executeInsideTransaction(TaskDefinition definition, LocalDate day) {
        TaskId taskId = TaskId.of(ids.nextId());
        Task task = Task.create(taskId, definition,
                ScheduleCalculator.firstDue(definition.recurrence,
                        definition.weekdayMask, day),
                TaskOrdering.nextCatalogOrder(catalog.maxCatalogOrder()));
        catalog.insertTask(task);
        steps.insertTemplates(templates(task.id, definition.steps));
        new TaskScheduleService(catalog, today, transactions, ids)
                .sync(task.id, new TaskSchedule(List.of()), definition);
        return taskId;
    }

    private List<TaskStepTemplate> templates(TaskId taskId,
                                             List<TaskStepDefinition> definitions) {
        List<TaskStepTemplate> result = new ArrayList<>();
        for (int i = 0; i < definitions.size(); i++) {
            TaskStepDefinition step = definitions.get(i);
            String id = step.id == null ? ids.nextId() : step.id;
            result.add(new TaskStepTemplate(id, taskId, i, step.text, step.weekdayMask,
                    step.intervalDays, step.prescription, step.note,
                    step.activationKind));
        }
        return result;
    }
}

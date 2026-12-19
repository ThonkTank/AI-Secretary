package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.TaskScheduleService;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.List;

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
        TaskTemplates.insert(steps, task.id, definition.steps, ids);
        new TaskScheduleService(catalog, today, transactions, ids)
                .sync(task.id, List.of(), definition);
        return taskId;
    }
}

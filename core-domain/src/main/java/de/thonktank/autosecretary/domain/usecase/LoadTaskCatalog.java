package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogReader;
import de.thonktank.autosecretary.domain.repository.StepTemplateReader;
import de.thonktank.autosecretary.domain.repository.TaskCatalogQuery;
import de.thonktank.autosecretary.domain.repository.TaskReader;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class LoadTaskCatalog implements TaskCatalogQuery {
    private final CatalogReader catalog;
    private final StepTemplateReader steps;
    private final TransactionRunner transactions;

    public LoadTaskCatalog(CatalogReader catalog, StepTemplateReader steps, TransactionRunner transactions) {
        this.transactions = transactions;
        this.catalog = catalog;
        this.steps = steps;
    }

    @Override public TaskCatalog execute() {
        return transactions.inTransaction(() -> assemble(catalog.allTasks(), steps.allTemplates(), catalog.scheduleEntries()));
    }

    public TaskCatalog.Item find(TaskId id) {
        return transactions.inTransaction(() -> readItem(catalog, steps, id));
    }

    static TaskCatalog.Item readItem(TaskReader catalog, StepTemplateReader steps, TaskId id) {
        Task task = catalog.findTask(id);
        return task == null ? null : new TaskCatalog.Item(task, steps.templates(id),
                new TaskSchedule(catalog.scheduleEntries(id)).placements(id));
    }

    public TaskCatalog forIds(List<TaskId> ids) {
        return transactions.inTransaction(() -> assemble(catalog.tasksFor(ids), steps.templatesFor(ids),
                catalog.scheduleEntriesFor(ids)));
    }

    private TaskCatalog assemble(List<Task> tasks, List<TaskStepTemplate> templates,
                                 List<TaskScheduleEntry> placements) {
        Map<TaskId, List<TaskStepTemplate>> stepsByTask = TaskStepTemplate.byTask(templates);
        TaskSchedule schedule = new TaskSchedule(placements);
        List<TaskCatalog.Item> items = new ArrayList<>();
        for (Task task : tasks)
            items.add(new TaskCatalog.Item(task,
                    stepsByTask.getOrDefault(task.id, java.util.Collections.emptyList()),
                    schedule.placements(task.id)));
        items.sort(Comparator.comparingLong(item -> item.task.catalogOrder));
        return new TaskCatalog(items);
    }
}

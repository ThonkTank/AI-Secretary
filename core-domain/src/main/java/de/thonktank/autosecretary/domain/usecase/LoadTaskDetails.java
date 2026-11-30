package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDetails;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

public final class LoadTaskDetails {
    private final CatalogRepository catalog;
    private final StepRepository steps;

    private final TransactionRunner transactions;

    public LoadTaskDetails(CatalogRepository catalog, StepRepository steps, TransactionRunner transactions) {
        this.transactions = transactions;
        this.catalog = catalog;
        this.steps = steps;
    }

    public TaskDetails execute(TaskId id) {
        return transactions.inTransaction(() -> read(id));
    }

    private TaskDetails read(TaskId id) {
        Task task = catalog.findTask(id);
        return task == null ? null : new TaskDetails(task, steps.templates(id),
                new TaskSchedule(catalog.scheduleEntries(id)));
    }
}

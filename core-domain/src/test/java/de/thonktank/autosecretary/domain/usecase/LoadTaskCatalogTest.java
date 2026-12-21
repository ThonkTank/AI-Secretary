package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.CatalogReader;
import de.thonktank.autosecretary.domain.repository.StepTemplateReader;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.List;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class LoadTaskCatalogTest {
    @Test public void targetedCatalogOrdersItsOwnRowsEvenWhenTheReaderReturnsAnImmutableSnapshot() {
        var first = task("Z", 1);
        var second = task("A", 2);
        var rows = new Snapshot(List.of(second, first));
        var catalog = new LoadTaskCatalog(rows, rows, rows);
        var selected = catalog.forIds(List.of(second.id, first.id));
        assertEquals(List.of(first.id, second.id), selected.items.stream().map(item -> item.task.id).toList());
    }

    private static Task task(String title, long order) {
        return Task.create(TaskId.of(title), TaskDefinition.basic(title, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()), LocalDate.of(2026, 12, 4), order);
    }

    private record Snapshot(List<Task> tasks) implements CatalogReader, StepTemplateReader, TransactionRunner {
        @Override public <T> T inTransaction(Transaction<T> operation) { return operation.execute(); }
        @Override public List<Task> tasksFor(List<TaskId> ids) { return tasks; }
        @Override public List<TaskStepTemplate> templatesFor(List<TaskId> ids) { return List.of(); }
        @Override public List<TaskScheduleEntry> scheduleEntriesFor(List<TaskId> ids) { return List.of(); }

        @Override public Task findTask(TaskId id) { throw new AssertionError(); }
        @Override public List<Task> allTasks() { throw new AssertionError(); }
        @Override public List<Task> dashboardExtras(LocalDate day) { throw new AssertionError(); }
        @Override public List<TaskScheduleEntry> scheduleEntries() { throw new AssertionError(); }
        @Override public List<TaskScheduleEntry> scheduleEntries(TaskId id) { throw new AssertionError(); }
        @Override public List<TaskStepTemplate> templates(TaskId id) { throw new AssertionError(); }
        @Override public List<TaskStepTemplate> allTemplates() { throw new AssertionError(); }
    }
}

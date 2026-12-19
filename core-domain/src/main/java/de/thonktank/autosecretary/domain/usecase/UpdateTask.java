package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskDefinitionMerge;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskKind;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.TaskScheduleService;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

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
            for (Task changed : TaskOrdering.moveWithinPriority(catalog.allTasks(), sourceId, targetId, after))
                catalog.updateTask(changed);
            return null;
        });
    }

    public void execute(TaskId id, TaskDefinition definition) {
        transactions.inTransaction(() -> {
            editInsideTransaction(id, null, definition);
            return null;
        });
    }

    void editInsideTransaction(TaskId id, TaskDefinition baseline, TaskDefinition draft) {
        LocalDate day = clock == null ? null : clock.today();
        TaskCatalog.Item item = LoadTaskCatalog.readItem(catalog, steps, id);
        if (item == null) throw new IllegalArgumentException("Die Aufgabe existiert nicht mehr.");
        if (item.task.kind == TaskKind.FLOW)
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
        TaskDefinition live = item.definition();
        TaskDefinition edited = baseline == null ? draft : TaskDefinitionMerge.merge(baseline, draft, live);
        applyInsideTransaction(item, live, edited, day);
    }

    /** The caller has merged the editor draft or verified the chat fingerprint against this very item. */
    void applyInsideTransaction(TaskCatalog.Item item, TaskDefinition live, TaskDefinition edited, LocalDate day) {
        Task current = item.task;
        if (edited.boundKind != current.boundKind || !Objects.equals(edited.remainingCount, current.remainingCount))
            edited.requirePositiveNewLimit();
        LocalDate nextDue = planningCursor(current, edited, day);
        catalog.updateTask(current.editDefinition(edited, current.catalogOrder, nextDue));
        if (!live.steps.equals(edited.steps))
            TaskTemplates.edit(steps, current.id, item.steps, edited.steps, ids);
        new TaskScheduleService(catalog, today, transactions, ids).sync(current.id, item.schedule, edited);
    }

    private LocalDate planningCursor(Task current, TaskDefinition edited, LocalDate day) {
        boolean cadenceChanged = current.recurrence != edited.recurrence
                || current.weekdayMask != edited.weekdayMask || current.intervalDays != edited.intervalDays;
        boolean extended = current.nextDueOn == null && current.boundKind == TaskBoundKind.N_TIMES
                && current.remainingCount != null && current.remainingCount == 0
                && (edited.boundKind != TaskBoundKind.N_TIMES || edited.remainingCount > 0);
        if (!cadenceChanged && !extended) return current.nextDueOn;
        if (day == null) day = current.nextDueOn;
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
}

package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.ScheduleCalculator;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.DefinitionCatalog;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;
import de.thonktank.autosecretary.domain.repository.OccurrenceReader;
import de.thonktank.autosecretary.domain.schedule.DefinitionOrder;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Writes reusable definitions. Editors and confirmed proposals own their conflict checks and receipts. */
public final class TaskDefinitions {
    private final DefinitionCatalog catalog;
    private final StepTemplateRepository steps;
    private final OccurrenceReader today;
    private final TransactionRunner transactions;
    private final DatedCommands commands;
    private final IdGenerator ids;

    public TaskDefinitions(DefinitionCatalog catalog, StepTemplateRepository steps, OccurrenceReader today,
                           TransactionRunner transactions, Clock clock, IdGenerator ids) {
        this.catalog = catalog;
        this.steps = steps;
        this.today = today;
        this.transactions = transactions;
        this.commands = new DatedCommands(transactions, clock);
        this.ids = ids;
    }

    <T> T onCurrentDay(Function<LocalDate, T> operation) {
        return commands.run(operation);
    }

    public TaskId create(TaskDefinition definition) {
        return onCurrentDay(day -> createInsideTransaction(definition, day));
    }

    TaskId createInsideTransaction(TaskDefinition definition, LocalDate day) {
        return apply(List.of(new Create(definition)), day).get(0);
    }

    public void update(TaskId id, TaskDefinition definition) {
        onCurrentDay(day -> {
            editInsideTransaction(id, null, definition, day);
            return null;
        });
    }

    void editInsideTransaction(TaskId id, TaskDefinition baseline, TaskDefinition draft, LocalDate day) {
        TaskCatalog.Item item = LoadTaskCatalog.readItem(catalog, steps, id);
        if (item == null) throw new IllegalArgumentException("Die Aufgabe existiert nicht mehr.");
        if (item.task.kind == TaskKind.FLOW)
            throw new IllegalArgumentException("Abläufe werden im Ablaufeditor bearbeitet.");
        TaskDefinition live = item.definition();
        TaskDefinition edited = baseline == null ? draft : TaskDefinitionMerge.merge(baseline, draft, live);
        apply(List.of(new Edit(item, live, edited)), day);
    }

    void renameInsideTransaction(Task current, String title) {
        if (!current.title.equals(title)) catalog.renameTask(current.id, title);
    }

    public void delete(TaskId id) {
        onCurrentDay(day -> apply(List.of(new Delete(id)), day));
    }

    sealed interface Change permits Create, Edit, Delete {}

    static final class Create implements Change {
        final TaskDefinition definition;

        Create(TaskDefinition definition) { this.definition = definition; }
    }

    static final class Delete implements Change {
        final TaskId id;

        Delete(TaskId id) { this.id = id; }
    }

    static final class Edit implements Change {
        final TaskCatalog.Item item;
        final TaskDefinition live;
        final TaskDefinition draft;

        Edit(TaskCatalog.Item item, TaskDefinition live, TaskDefinition draft) {
            this.item = item;
            this.live = live;
            this.draft = draft;
        }

        private boolean cadenceChanged() {
            var calendar = item.task.calendar;
            return calendar.recurrence != draft.recurrence || calendar.weekdayMask != draft.weekdayMask
                    || calendar.intervalDays != draft.intervalDays;
        }

        boolean resumesSchedule() {
            var calendar = item.task.calendar;
            return !cadenceChanged() && calendar.nextDueOn == null && calendar.boundKind == TaskBoundKind.N_TIMES
                    && Integer.valueOf(0).equals(calendar.remainingCount)
                    && (draft.boundKind != TaskBoundKind.N_TIMES || draft.remainingCount > 0);
        }

        LocalDate nextDue(LocalDate day, LocalDate lastPlanned) {
            if (cadenceChanged()) return ScheduleCalculator.firstDue(draft.recurrence, draft.weekdayMask, day);
            if (!resumesSchedule()) return item.task.calendar.nextDueOn;
            if (lastPlanned != null && !day.isAfter(lastPlanned)) day = lastPlanned.plusDays(1);
            LocalDate anchor = lastPlanned != null ? lastPlanned : item.task.calendar.cadenceAnchorOn;
            if (draft.recurrence == Recurrence.INTERVAL && anchor != null) {
                if (day.isBefore(anchor)) return anchor;
                long offset = ChronoUnit.DAYS.between(day, anchor);
                return day.plusDays(Math.floorMod(offset, (long) draft.intervalDays));
            }
            return ScheduleCalculator.firstDue(draft.recurrence, draft.weekdayMask, day);
        }
    }

    /** Caller holds the transaction and supplies at most one change per existing task. */
    List<TaskId> apply(List<Change> changes, LocalDate day) {
        List<String> deletions = new ArrayList<>();
        List<TaskId> resumed = new ArrayList<>();
        for (Change change : changes) {
            if (change instanceof Delete deletion) deletions.add(deletion.id.value);
            if (change instanceof Edit edit && edit.resumesSchedule()) resumed.add(edit.item.task.id);
        }
        if (!deletions.isEmpty()) transactions.trackTasks(deletions);
        Map<TaskId, LocalDate> lastPlanned = resumed.isEmpty() ? Map.of() : today.lastPlannedOn(resumed);
        var order = new DefinitionOrder(catalog, ids);
        List<TaskId> created = new ArrayList<>();
        for (Change change : changes) {
            if (change instanceof Create addition) {
                TaskDefinition definition = addition.definition;
                TaskId id = TaskId.of(ids.nextId());
                catalog.insertTask(Task.create(id, definition,
                        ScheduleCalculator.firstDue(definition.recurrence, definition.weekdayMask, day),
                        order.appendTask()));
                TaskTemplates.insert(steps, id, definition.steps, ids);
                order.sync(id, List.of(), definition);
                created.add(id);
            } else if (change instanceof Edit edit) {
                saveEdit(edit, day, lastPlanned.get(edit.item.task.id), order);
            } else if (change instanceof Delete deletion) {
                catalog.deleteTask(deletion.id);
            }
        }
        return created;
    }

    private void saveEdit(Edit edit, LocalDate day, LocalDate lastPlanned, DefinitionOrder order) {
        Task current = edit.item.task;
        TaskDefinition draft = edit.draft;
        if (draft.boundKind != current.calendar.boundKind
                || !Objects.equals(draft.remainingCount, current.calendar.remainingCount))
            draft.requirePositiveNewLimit();

        renameInsideTransaction(current, draft.title);
        if (!current.note.equals(draft.note)) catalog.updateNote(current.id, draft.note);
        if (!Objects.equals(current.estimatedMinutes, draft.estimatedMinutes))
            catalog.updateEstimate(current.id, draft.estimatedMinutes);
        LocalDate next = edit.nextDue(day, lastPlanned);
        if (!edit.live.sameCalendar(draft) || !Objects.equals(current.calendar.nextDueOn, next))
            catalog.updateCalendar(current.calendar.edit(draft, next), draft.deadlineOn);
        if (!edit.live.steps.equals(draft.steps))
            TaskTemplates.edit(steps, current.id, edit.item.steps, draft.steps, ids);
        order.sync(current.id, edit.item.schedule, draft);
    }

    public void setPriority(TaskId id, TaskPriority priority) {
        transactions.inTransaction(() -> {
            catalog.updatePriority(id, priority);
            return null;
        });
    }

    public void reorderWithinPriority(TaskId sourceId, TaskId targetId, boolean after) {
        transactions.inTransaction(() -> {
            for (var changed : TaskOrdering.moveWithinPriority(catalog.catalogOrder(), sourceId, targetId, after))
                catalog.updateCatalogOrder(changed.id, changed.catalogOrder);
            return null;
        });
    }
}

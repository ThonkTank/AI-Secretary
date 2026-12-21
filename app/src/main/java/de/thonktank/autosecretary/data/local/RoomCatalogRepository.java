package de.thonktank.autosecretary.data.local;

import android.util.Pair;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCalendar;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskOrdering;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.CatalogReader;
import de.thonktank.autosecretary.domain.repository.CompletionCatalog;
import de.thonktank.autosecretary.domain.repository.DefinitionCatalog;
import de.thonktank.autosecretary.domain.repository.PlanningCatalog;
import de.thonktank.autosecretary.domain.repository.ScheduleCatalog;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Room adapter for tasks, catalog reads and schedules. */
public final class RoomCatalogRepository implements CatalogReader, DefinitionCatalog, PlanningCatalog,
        CompletionCatalog, ScheduleCatalog {
    private final CatalogDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public RoomCatalogRepository(AppDatabase database) {
        this.dao = database.catalog();
        idQueries = new RoomIdQueries(database);
    }

    @Override public void insertTask(Task task) { dao.insertTask(mapper.toEntity(task)); }

    @Override public void updateNote(TaskId id, String note) { dao.updateNote(id.value, note); }
    @Override public void updateEstimate(TaskId id, Integer minutes) { dao.updateEstimate(id.value, minutes); }
    @Override public void updateCalendar(TaskCalendar calendar, LocalDate deadline) {
        dao.updateCalendar(calendar.id.value, calendar.recurrence.storageCode(), calendar.intervalDays,
                calendar.weekdayMask, TaskEntityMapper.nextDueText(calendar.nextDueOn),
                calendar.boundKind.storageCode(), TaskEntityMapper.nullableText(calendar.boundUntilOn),
                calendar.boundWeeks, calendar.remainingCount, TaskEntityMapper.nullableText(deadline),
                calendar.missedOccurrenceMode.name());
    }

    @Override public void updateCompletion(Task task) {
        dao.updateCompletion(task.id.value, task.conditionDone, task.archived,
                TaskEntityMapper.nullableText(task.lastScheduledOn), TaskEntityMapper.nullableText(task.lastCompletedOn),
                task.hasCompletedOccurrence);
    }

    @Override public void updatePriority(TaskId id, TaskPriority priority) {
        dao.updatePriority(id.value, priority.name());
    }

    @Override public List<TaskOrdering.Entry> catalogOrder() {
        List<TaskOrdering.Entry> result = new ArrayList<>();
        for (var row : dao.catalogOrder())
            result.add(new TaskOrdering.Entry(TaskId.of(row.id), TaskPriority.valueOf(row.priority), row.catalogOrder));
        return result;
    }

    @Override public void updateCatalogOrder(TaskId id, long order) { dao.updateCatalogOrder(id.value, order); }
    @Override public void renameTask(TaskId id, String title) { dao.renameTask(id.value, title); }

    @Override public void updatePlanningProgress(List<TaskCalendar> calendars) {
        Map<Pair<String, Integer>, List<String>> groups = new LinkedHashMap<>();
        for (var calendar : calendars) {
            var progress = Pair.create(TaskEntityMapper.nextDueText(calendar.nextDueOn), calendar.remainingCount);
            groups.computeIfAbsent(progress, ignored -> new ArrayList<>()).add(calendar.id.value);
        }
        groups.forEach((progress, ids) -> RoomIdQueries.write(ids, 2,
                batch -> dao.updatePlanningProgress(batch, progress.first, progress.second)));
    }

    @Override public Task findTask(TaskId id) {
        TaskEntity value = dao.task(id.value);
        return value == null ? null : mapper.toDomain(value);
    }

    @Override public List<TaskCalendar> activeCalendars() {
        List<TaskCalendar> calendars = new ArrayList<>();
        for (var row : dao.activeCalendars()) calendars.add(mapper.toDomain(row));
        return calendars;
    }

    @Override public List<TaskScheduleEntry> activePlacements() {
        return mapScheduleEntries(dao.activePlacements());
    }

    @Override public List<TaskStepTemplate> planningTemplatesFor(List<TaskId> ids) {
        List<TaskStepTemplate> result = new ArrayList<>();
        for (var row : idQueries.byId(keys(ids), dao::planningTemplatesFor)) result.add(mapper.toDomain(row));
        return result;
    }

    @Override public void archiveOnce(List<TaskId> ids) {
        RoomIdQueries.write(keys(ids), 0, dao::archiveOnce);
    }

    @Override public long maxCatalogOrder() { return dao.maxCatalogOrder(); }
    @Override public List<Task> dashboardExtras(LocalDate day) {
        return mapTasks(dao.dashboardExtras(day.toString()));
    }
    @Override public List<Task> allTasks() { return mapTasks(dao.allTasks()); }
    @Override public List<Task> tasksFor(List<TaskId> ids) {
        return mapTasks(idQueries.byId(keys(ids), dao::tasksFor));
    }
    @Override public void deleteTask(TaskId id) { dao.deleteTask(id.value); }

    @Override public void insertScheduleEntries(List<TaskScheduleEntry> entries) {
        List<TaskScheduleEntity> values = new ArrayList<>();
        for (TaskScheduleEntry entry : entries) values.add(mapper.toEntity(entry));
        if (!values.isEmpty()) dao.insertScheduleEntries(values);
    }

    @Override public void moveScheduleEntries(List<TaskScheduleEntry> entries) {
        for (var entry : entries)
            if (dao.moveScheduleEntry(entry.id, entry.taskId.value, entry.slot.storageCode, entry.displayOrder) != 1)
                throw new IllegalStateException("Missing schedule placement: " + entry.id);
    }

    @Override public void deleteScheduleEntry(String id) { dao.deleteScheduleEntry(id); }
    @Override public long maxScheduleOrder(TaskSlot slot) {
        return dao.maxScheduleOrder(slot.storageCode);
    }
    @Override public List<TaskScheduleEntry> scheduleEntries() {
        return mapScheduleEntries(dao.scheduleEntries());
    }
    @Override public List<TaskScheduleEntry> scheduleEntries(TaskId taskId) {
        return mapScheduleEntries(dao.scheduleEntries(taskId.value));
    }
    @Override public List<TaskScheduleEntry> scheduleEntries(TaskSlot slot) {
        return mapScheduleEntries(dao.scheduleEntriesInSlot(slot.storageCode));
    }
    @Override public List<TaskScheduleEntry> scheduleEntriesFor(List<TaskId> taskIds) {
        return mapScheduleEntries(idQueries.read(keys(taskIds), dao::scheduleEntriesFor,
                Comparator.comparing((TaskScheduleEntity row) -> row.slot)
                        .thenComparingLong(row -> row.displayOrder)
                        .thenComparing(row -> row.id, RoomIdQueries::compareText)));
    }
    @Override public TaskScheduleEntry findScheduleEntry(String id) {
        TaskScheduleEntity value = dao.scheduleEntry(id);
        return value == null ? null : mapper.toDomain(value);
    }

    private static List<String> keys(List<TaskId> ids) {
        List<String> values = new ArrayList<>(ids.size());
        for (TaskId id : ids) values.add(id.value);
        return values;
    }

    private List<Task> mapTasks(List<TaskEntity> entities) {
        List<Task> result = new ArrayList<>();
        for (TaskEntity entity : entities) result.add(mapper.toDomain(entity));
        return result;
    }

    private List<TaskScheduleEntry> mapScheduleEntries(List<TaskScheduleEntity> entities) {
        List<TaskScheduleEntry> result = new ArrayList<>();
        for (TaskScheduleEntity entity : entities) result.add(mapper.toDomain(entity));
        return result;
    }
}

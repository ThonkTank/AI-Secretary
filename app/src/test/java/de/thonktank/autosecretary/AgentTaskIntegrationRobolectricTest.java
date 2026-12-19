package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.model.AgentTaskOperation;
import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;

import de.thonktank.autosecretary.domain.usecase.ApplyAgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import de.thonktank.autosecretary.testing.MidnightClock;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class AgentTaskIntegrationRobolectricTest {
    private AppDatabase database;
    private ApplicationUseCaseComposition app;
    private Clock clock;
    private int ids;
    private final List<String> queries = new java.util.concurrent.CopyOnWriteArrayList<>();

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class).allowMainThreadQueries()
                .setQueryCallback((sql, args) -> queries.add(sql.trim()), Runnable::run).build();
        clock = new Clock() {
            @Override public LocalDate today() { return LocalDate.of(2026, 10, 5); }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock,
                () -> "agent-" + ++ids, ComboPolicySource.defaults());
    }

    @After public void close() { database.close(); }

    @Test public void maximumBatchUpdatesReuseTheDefinitionsCheckedForConfirmation() {
        for (int i = 0; i < AgentTaskChangeSet.MAX_OPERATIONS; i++)
            app.catalog.definitions.create(task("Alt " + i));
        List<AgentTaskOperation> operations = new ArrayList<>();
        for (AgentTaskSnapshot snapshot : inventory()) {
            var renamed = new TaskDefinition("Neu " + snapshot.id.value, null, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                    null, null, null, null, "", snapshot.definition.steps);
            operations.add(AgentTaskOperation.update(snapshot.id, snapshot.fingerprint, renamed));
        }
        var proposal = new AgentTaskChangeSet("rename", "Umbenennen", operations);
        queries.clear();
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        assertEquals(0, countReads("MAX("));
        assertEquals(0, countReads("FROM timer_sessions"));
        for (String table : List.of("tasks", "task_steps", "task_schedule_entries"))
            assertEquals(table, 1, queries.stream().filter(sql -> sql.startsWith("SELECT * FROM " + table + " ")).count());
        queries.clear();
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        assertFalse(queries.stream().anyMatch(sql -> sql.startsWith("SELECT * FROM task")));
        var saved = inventory();
        assertEquals(AgentTaskChangeSet.MAX_OPERATIONS, saved.size());
        for (var snapshot : saved) assertEquals("Neu " + snapshot.id.value, snapshot.definition.title);
    }

    @Test public void mixedChangesAllocateEachTailAfterPriorRemovalsAndKeepExistingPlacements() {
        var retained = app.catalog.definitions.create(task("Bleibt"));
        var removed = app.catalog.definitions.create(task("Letzte"));
        var original = app.catalog.loadTaskCatalog.find(retained).schedule.get(0);
        var before = inventory();
        var proposal = new AgentTaskChangeSet("order", "Ändern", List.of(
                AgentTaskOperation.delete(removed, find(before, removed).fingerprint),
                AgentTaskOperation.create(allSlots("Erste")),
                AgentTaskOperation.update(retained, find(before, retained).fingerprint, allSlots("Bleibt")),
                AgentTaskOperation.create(allSlots("Zweite"))));
        queries.clear();
        var result = app.catalog.applyAgentTaskChangeSet.execute(proposal);
        assertEquals(AgentTaskChangeResult.Status.APPLIED, result.status);
        assertEquals(1, countReads("MAX(catalogOrder)"));
        assertEquals(4, countReads("MAX(displayOrder)"));
        var items = app.catalog.loadTaskCatalog.execute().items;
        assertEquals(List.of(retained, result.createdTaskIds.get(0), result.createdTaskIds.get(1)),
                items.stream().map(item -> item.task.id).toList());
        assertEquals(List.of(1024L, 2048L, 3072L), items.stream().map(item -> item.task.catalogOrder).toList());
        assertEquals(original.id, items.get(0).schedule.get(0).id);
        assertEquals(List.of(1024L, 2048L, 2048L, 2048L),
                items.get(0).schedule.stream().map(row -> row.displayOrder).toList());
        assertEquals(List.of(2048L, 1024L, 1024L, 1024L),
                items.get(1).schedule.stream().map(row -> row.displayOrder).toList());
        assertEquals(List.of(3072L, 3072L, 3072L, 3072L),
                items.get(2).schedule.stream().map(row -> row.displayOrder).toList());
    }

    private static TaskDefinition allSlots(String title) {
        return new TaskDefinition(title, null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.ALL_MASK, TaskBoundKind.FOREVER, null, null, null, null, "", List.of());
    }

    @Test public void extendingExhaustedSchedulesReadsActualDatesTogetherAndKeepsEachInterval() {
        for (int interval : List.of(2, 5))
            app.catalog.definitions.create(limited(interval));
        app.today.materializeDue.execute();
        List<AgentTaskOperation> changes = new ArrayList<>();
        for (var snapshot : inventory()) {
            assertEquals(Integer.valueOf(0), snapshot.definition.remainingCount);
            changes.add(AgentTaskOperation.update(snapshot.id, snapshot.fingerprint,
                    limited(snapshot.definition.intervalDays)));
        }
        queries.clear();
        var proposal = new AgentTaskChangeSet("extend", "Verlängern", changes);
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        assertEquals(1, countReads("MAX(scheduledOn)"));
        assertEquals(0, countReads("MAX(displayOrder)"));
        for (var item : app.catalog.loadTaskCatalog.execute().items)
            assertEquals(clock.today().plusDays(item.task.calendar.intervalDays), item.task.calendar.nextDueOn);
    }

    private static TaskDefinition limited(int interval) {
        return new TaskDefinition("Alle " + interval + " Tage", null, TaskSlot.MORNING,
                Recurrence.INTERVAL, interval, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES,
                null, null, 1, null, "", List.of());
    }

    @Test public void oneConfirmationSchedulesAllCreationsAndCadenceChangesOnTheSameDay() {
        TaskId previous = app.catalog.definitions.create(TaskDefinition.basic("Alt", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of("Schritt")));
        LocalDate day = LocalDate.of(2026, 12, 31);
        var writer = new ApplicationUseCaseComposition(database, new MidnightClock(day),
                () -> "agent-" + ++ids, ComboPolicySource.defaults());
        var proposal = new AgentTaskChangeSet("midnight", "Ändern und anlegen", List.of(
                AgentTaskOperation.create(task("Neu")),
                AgentTaskOperation.update(previous, onlySnapshot().fingerprint, task("Täglich"))));
        var result = writer.catalog.applyAgentTaskChangeSet.execute(proposal);
        assertEquals(AgentTaskChangeResult.Status.APPLIED, result.status);
        var items = writer.catalog.loadTaskCatalog.execute().items;
        assertEquals(2, items.size());
        for (var item : items) assertEquals(day, item.task.calendar.nextDueOn);
        var next = writer.catalog.definitions.create(task("Morgen"));
        assertEquals(day.plusDays(1), writer.catalog.loadTaskCatalog.execute().items.stream()
                .filter(item -> item.task.id.equals(next)).findFirst().orElseThrow().task.calendar.nextDueOn);
    }

    @Test public void snapshotIsStableAndChangesWhenDefinitionChanges() {
        TaskId id = app.catalog.definitions.create(task("Alt"));
        AgentTaskSnapshot before = onlySnapshot();
        assertEquals(id, before.id);
        assertEquals("Alt", before.definition.title);
        assertFalse(before.archived);

        app.catalog.definitions.update(id, task("Neu"));
        AgentTaskSnapshot after = onlySnapshot();
        assertEquals("Neu", after.definition.title);
        assertNotEquals(before.fingerprint, after.fingerprint);
    }

    @Test public void confirmedChangeSetAppliesCreateUpdateAndDeleteAtomically() {
        TaskId changed = app.catalog.definitions.create(task("Ändern"));
        TaskId deleted = app.catalog.definitions.create(task("Löschen"));
        List<AgentTaskSnapshot> snapshots = inventory();
        AgentTaskSnapshot changedSnapshot = find(snapshots, changed);
        AgentTaskSnapshot deletedSnapshot = find(snapshots, deleted);

        AgentTaskChangeSet proposal = new AgentTaskChangeSet("proposal", "Drei Änderungen",
                List.of(AgentTaskOperation.update(changed, changedSnapshot.fingerprint,
                                task("Geändert")),
                        AgentTaskOperation.delete(deleted, deletedSnapshot.fingerprint),
                        AgentTaskOperation.create(task("Erstellt"))));
        AgentTaskChangeResult result = app.catalog.applyAgentTaskChangeSet.execute(proposal);

        assertEquals(AgentTaskChangeResult.Status.APPLIED, result.status);
        assertEquals(1, result.createdTaskIds.size());
        List<AgentTaskSnapshot> current = inventory();
        assertEquals(2, current.size());
        assertTrue(current.stream().anyMatch(value -> value.definition.title.equals("Geändert")));
        assertTrue(current.stream().anyMatch(value -> value.definition.title.equals("Erstellt")));
    }

    @Test public void storedUpdatesCanRenameAnExhaustedTaskButCannotSetANewZeroLimit() throws Exception {
        var limited = new TaskDefinition("Lesen", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 1, null, "", List.of());
        TaskId id = app.catalog.definitions.create(limited);
        AgentTaskSnapshot before = onlySnapshot();
        var codec = new AgentJsonCodec();
        var edit = new AgentTaskChangeSet("rename", "Umbenennen",
                List.of(AgentTaskOperation.update(id, before.fingerprint, before.definition)));
        var payload = new JSONObject(codec.proposal(edit));
        var operation = payload.getJSONArray("operations").getJSONObject(0);
        operation.getJSONObject("definition").put("remainingCount", 0).put("title", "Weiterlesen");

        assertEquals(AgentTaskChangeResult.Status.REJECTED,
                app.catalog.applyAgentTaskChangeSet.execute(codec.proposal(payload.toString())).status);
        assertEquals(Integer.valueOf(1), onlySnapshot().definition.remainingCount);
        app.today.materializeDue.execute();
        var exhausted = onlySnapshot();
        assertEquals(Integer.valueOf(0), exhausted.definition.remainingCount);
        operation.put("expectedFingerprint", exhausted.fingerprint);
        assertEquals(AgentTaskChangeResult.Status.APPLIED,
                app.catalog.applyAgentTaskChangeSet.execute(codec.proposal(payload.toString())).status);
        assertEquals("Weiterlesen", onlySnapshot().definition.title);
        assertEquals(Integer.valueOf(0), onlySnapshot().definition.remainingCount);
        assertNull(app.catalog.loadTaskCatalog.execute().items.get(0).task.calendar.nextDueOn);

        operation.put("kind", "CREATE").remove("expectedFingerprint");
        operation.remove("taskId");
        assertThrows(IllegalArgumentException.class, () -> codec.proposal(payload.toString()));
    }

    @Test public void staleOperationRollsBackEveryOperation() {
        TaskId first = app.catalog.definitions.create(task("Erste"));
        TaskId second = app.catalog.definitions.create(task("Zweite"));
        AgentTaskSnapshot stale = find(inventory(), second);
        app.catalog.definitions.update(second, task("Extern geändert"));

        AgentTaskChangeSet proposal = new AgentTaskChangeSet("stale", "Nicht anwenden",
                List.of(AgentTaskOperation.update(first,
                                find(inventory(), first).fingerprint,
                                task("Darf nicht bleiben")),
                        AgentTaskOperation.delete(second, stale.fingerprint)));
        AgentTaskChangeResult result = app.catalog.applyAgentTaskChangeSet.execute(proposal);

        assertEquals(AgentTaskChangeResult.Status.STALE, result.status);
        assertTrue(inventory().stream()
                .anyMatch(value -> value.definition.title.equals("Erste")));
    }

    @Test public void failureBeforeReceiptCommitRollsBackTheWholeProposalAndAllowsRetry() {
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("retry", "Anlegen",
                List.of(AgentTaskOperation.create(task("Erste")), AgentTaskOperation.create(task("Zweite"))));
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER fail_receipt BEFORE INSERT ON task_write_receipts "
                + "BEGIN SELECT RAISE(ABORT, 'test write failure'); END");
        assertEquals(AgentTaskChangeResult.Status.REJECTED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());

        sql.execSQL("DROP TRIGGER fail_receipt");
        AgentTaskChangeResult applied = app.catalog.applyAgentTaskChangeSet.execute(proposal);
        assertEquals(2, applied.createdTaskIds.size());
        assertEquals(applied.createdTaskIds, app.catalog.applyAgentTaskChangeSet.execute(proposal).createdTaskIds);
        assertEquals(2, app.catalog.loadTaskCatalog.execute().items.size());
    }

    @Test public void readsTheCatalogOnceForMaximumBatchAndSkipsItForCreates() {
        RoomRepositoryFixture repository = new RoomRepositoryFixture(database);
        AtomicInteger reads = new AtomicInteger();
        LoadAgentTaskCatalog countedCatalog = new LoadAgentTaskCatalog(ids -> {
            assertTrue(database.inTransaction());
            reads.incrementAndGet();
            return new de.thonktank.autosecretary.domain.usecase.LoadTaskCatalog(repository.catalog, repository.stepTemplates, repository.transactions).forIds(ids);
        });
        ApplyAgentTaskChangeSet apply = new ApplyAgentTaskChangeSet(app.catalog.definitions, countedCatalog,
                new de.thonktank.autosecretary.data.local.RoomTaskWriteReceipts(database.catalog()));

        List<AgentTaskOperation> operations = new ArrayList<>();
        for (int i = 0; i < AgentTaskChangeSet.MAX_OPERATIONS; i++)
            operations.add(AgentTaskOperation.create(task("Aufgabe " + i)));
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("create", "Erstellen", operations);
        queries.clear();
        AgentTaskChangeResult created = apply.execute(proposal);
        assertEquals(AgentTaskChangeResult.Status.APPLIED, created.status);
        assertEquals(AgentTaskChangeSet.MAX_OPERATIONS, created.createdTaskIds.size());
        assertFalse(queries.stream().anyMatch(sql -> sql.equalsIgnoreCase("SELECT * FROM tasks")));
        assertEquals(1, countReads("MAX(catalogOrder)"));
        assertEquals(1, countReads("MAX(displayOrder)"));
        assertEquals(created.createdTaskIds, apply.execute(proposal).createdTaskIds);
        assertEquals(created.createdTaskIds, app.catalog.loadTaskCatalog.execute().items.stream()
                .map(item -> item.task.id).toList());
        assertEquals(0, reads.get());

        operations.clear();
        for (AgentTaskSnapshot snapshot : inventory())
            operations.add(AgentTaskOperation.delete(snapshot.id, snapshot.fingerprint));
        assertEquals(AgentTaskChangeSet.MAX_OPERATIONS, operations.size());
        AgentTaskChangeSet delete = new AgentTaskChangeSet("delete", "Löschen", operations);
        queries.clear();
        assertEquals(AgentTaskChangeResult.Status.APPLIED, apply.execute(delete).status);
        assertEquals(1, countReads("FROM timer_sessions ts"));
        assertEquals(AgentTaskChangeResult.Status.APPLIED, apply.execute(delete).status);
        assertEquals(created.createdTaskIds, apply.execute(proposal).createdTaskIds);
        assertEquals(1, reads.get());
        assertTrue(inventory().isEmpty());
    }

    private long countReads(String fragment) {
        return queries.stream().filter(sql -> sql.startsWith("SELECT") && sql.contains(fragment)).count();
    }

    private List<AgentTaskSnapshot> inventory() {
        return AgentTaskSnapshot.from(app.catalog.loadTaskCatalog.execute());
    }

    private AgentTaskSnapshot onlySnapshot() {
        List<AgentTaskSnapshot> values = inventory();
        assertEquals(1, values.size());
        return values.get(0);
    }

    private static AgentTaskSnapshot find(List<AgentTaskSnapshot> values, TaskId id) {
        return values.stream().filter(value -> value.id.equals(id)).findFirst().orElseThrow();
    }

    private static TaskDefinition task(String title) {
        return TaskDefinition.basic(title, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, List.of("Schritt"));
    }
}

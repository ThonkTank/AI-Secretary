package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.data.local.OccurrenceStepEntity;
import de.thonktank.autosecretary.data.local.RepetitionResultEntity;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class UseCaseRobolectricTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 15);

    private volatile Runnable beforeTemplatesRead;
    private final RoomTrace trace = RoomTrace.allThreads();
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private SequenceIds ids;
    private Clock clock;

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    trace.onQuery(sql, args);
                    if (beforeTemplatesRead != null && sql.startsWith("SELECT * FROM task_steps WHERE taskId =")) {
                        Runnable checkpoint = beforeTemplatesRead;
                        beforeTemplatesRead = null;
                        checkpoint.run();
                    }
                }, Runnable::run)
                .build();
        repository = new RoomRepositoryFixture(database);
        ids = new SequenceIds();
        clock = new Clock() {
            @Override public LocalDate today() { return TODAY; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock, ids, ComboPolicySource.defaults());
    }

    @After public void tearDown() {
        database.close();
    }

    @Test public void createMaterializeAndLoadAreSeparateAndIdempotent() {
        var definitions = app.catalog.definitions;
        MaterializeDueOccurrences materialize = app.today.materializeDue;
        LoadDashboard load = app.today.loadDashboard;
        definitions.create(TaskDefinition.basic("Morgenroutine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Arrays.asList("Duschen", "Anziehen")));

        assertTrue(load.execute(TODAY).tasks.isEmpty());
        assertTrue(repository.today.openOccurrences().isEmpty());

        materialize.execute();
        materialize.execute();
        Dashboard dashboard = load.execute(TODAY);

        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(1, dashboard.tasks.size());
        assertEquals(2, dashboard.tasks.get(0).steps.size());
        assertEquals(1_024L, dashboard.tasks.get(0).task.catalogOrder);
    }

    @Test public void failingTheLastTemplateBatchRollsBackTheEntireEditAndAllowsRetry() {
        var definitions = app.catalog.definitions;
        var id = definitions.create(TaskDefinition.basic("Alt", TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, Collections.nCopies(1001, "Schritt")));
        var cleared = TaskDefinition.basic("Neu", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER fail_last BEFORE DELETE ON task_steps WHEN OLD.position=1000 "
                + "BEGIN SELECT RAISE(ABORT, 'last batch'); END");
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException.class, () -> definitions.update(id, cleared));
        assertEquals(List.of(999, 2), trace.bindCounts("DELETE FROM task_steps WHERE id IN"));
        assertEquals("Alt", repository.catalog.findTask(id).title);
        assertEquals(1001, repository.stepTemplates.templates(id).size());

        sql.execSQL("DROP TRIGGER fail_last");
        trace.clear();
        definitions.update(id, cleared);
        assertEquals(List.of(999, 2), trace.bindCounts("DELETE FROM task_steps WHERE id IN"));
        assertEquals("Neu", repository.catalog.findTask(id).title);
        assertTrue(repository.stepTemplates.templates(id).isEmpty());
    }

    @Test public void editorReadsOneRevisionWhileAnotherThreadSaves() throws Exception {
        TaskId id = app.catalog.definitions.create(TaskDefinition.basic("Alt", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt A")));
        var reader = app.catalog.loadTaskCatalog;
        var reading = new java.util.concurrent.CountDownLatch(1);
        var writerStarted = new java.util.concurrent.CountDownLatch(1);
        var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            beforeTemplatesRead = () -> {
                assertTrue(database.inTransaction());
                reading.countDown();
                try {
                    assertTrue(writerStarted.await(5, java.util.concurrent.TimeUnit.SECONDS));
                } catch (InterruptedException interrupted) {
                    throw new AssertionError(interrupted);
                }
            };
            var snapshot = workers.submit(() -> reader.find(id));
            assertTrue(reading.await(5, java.util.concurrent.TimeUnit.SECONDS));
            var edit = workers.submit(() -> {
                writerStarted.countDown();
                database.runInTransaction(() -> {
                    var sql = database.getOpenHelper().getWritableDatabase();
                    sql.execSQL("UPDATE tasks SET title='Neu' WHERE id=?", new Object[]{id.value});
                    sql.execSQL("UPDATE task_steps SET text='Schritt B' WHERE taskId=?", new Object[]{id.value});
                    sql.execSQL("UPDATE task_schedule_entries SET slot='EVENING' WHERE taskId=?", new Object[]{id.value});
                });
            });
            var old = snapshot.get(5, java.util.concurrent.TimeUnit.SECONDS);
            assertEquals("Alt", old.task.title);
            assertEquals(List.of("Schritt A"), old.steps.stream().map(step -> step.text).toList());
            assertEquals(TaskSlot.MORNING, old.primarySlot());
            edit.get(5, java.util.concurrent.TimeUnit.SECONDS);
            var fresh = reader.find(id);
            assertEquals("Neu", fresh.task.title);
            assertEquals(List.of("Schritt B"), fresh.steps.stream().map(step -> step.text).toList());
            assertEquals(TaskSlot.EVENING, fresh.primarySlot());
        } finally {
            writerStarted.countDown();
            workers.shutdownNow();
        }
    }

    @Test public void creationAndEditReadOnlySlotMaximaAndTheEditedSchedule() {
        var definitions = app.catalog.definitions;
        definitions.create(TaskDefinition.basic("Früh", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        definitions.create(TaskDefinition.basic("Mittags", TaskSlot.MIDDAY, Recurrence.DAILY, 1, 0, List.of()));

        trace.clear();
        TaskId id = definitions.create(routineAt(TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit));
        var queries = trace.readSql();
        assertEquals(2, queries.stream().filter(sql -> sql.contains("FROM task_schedule_entries")).count());
        assertTrue(queries.toString(), queries.stream().filter(sql -> sql.contains("FROM task_schedule_entries"))
                .allMatch(sql -> sql.contains("MAX(displayOrder)")));
        var original = new TaskSchedule(repository.catalog.scheduleEntries(id)).placements(id);
        assertEquals(2_048L, original.get(0).displayOrder);
        assertEquals(1_024L, original.get(1).displayOrder);

        trace.clear();
        definitions.update(id, routineAt(TimeOfDay.MIDDAY.bit | TimeOfDay.EVENING.bit));
        assertEquals(2, trace.readSql().stream().filter(sql -> sql.contains("FROM task_schedule_entries")).count());
        var edited = new TaskSchedule(repository.catalog.scheduleEntries(id)).placements(id);
        assertEquals(2, edited.size());
        assertEquals(TaskSlot.MIDDAY, edited.get(0).slot);
        assertEquals(2_048L, edited.get(0).displayOrder);
        assertEquals(original.get(1).id, edited.get(1).id);
        assertEquals(1_024L, edited.get(1).displayOrder);
    }

    private static TaskDefinition routineAt(int mask) {
        return new TaskDefinition("Routine", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                mask, TaskBoundKind.FOREVER, null, null, null, null, "", List.of());
    }

    @Test public void editorCatalogAndTodayReadTheSameCanonicalSchedule() {
        TaskDefinition definition = new TaskDefinition("Mehrfach", 20, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                TaskBoundKind.FOREVER, null, null, null, null, "", Collections.emptyList());
        app.catalog.definitions.create(definition);
        Task task = repository.catalog.allTasks().get(0);

        assertEquals(Arrays.asList(TaskSlot.MORNING, TaskSlot.EVENING),
                new TaskSchedule(repository.catalog.scheduleEntries(task.id)).slots(task.id).stream()
                        .collect(java.util.stream.Collectors.toList()));
        assertEquals(TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                app.catalog.loadTaskCatalog.find(task.id).timeOfDayMask());
        TaskCatalog.Item catalog = app.catalog.loadTaskCatalog.execute().items.get(0);
        assertEquals(Arrays.asList(TaskSlot.MORNING, TaskSlot.EVENING), catalog.schedule.stream()
                .map(value -> value.slot).collect(java.util.stream.Collectors.toList()));

        app.today.materializeDue.execute();
        assertEquals(Arrays.asList(TaskSlot.MORNING, TaskSlot.EVENING),
                app.today.loadDashboard.execute(TODAY).tasks.stream()
                        .map(value -> value.displaySlot)
                        .collect(java.util.stream.Collectors.toList()));
    }

    @Test public void transactionPortReturnsItsResult() {
        assertEquals("committed", repository.transactions.inTransaction(() -> "committed"));
    }

    @Test public void dashboardScopesCatalogAndCombosButKeepsDatedHistoryAndTransferredOwners() {
        var definitions = app.catalog.definitions;
        TaskId old = definitions.create(TaskDefinition.basic("Archiv", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of()));
        TaskId legacy = definitions.create(TaskDefinition.basic("Ohne Ausführung", TaskSlot.EVENING,
                Recurrence.ONCE, 1, 0, List.of()));
        TaskId current = definitions.create(TaskDefinition.basic("Heute", TaskSlot.MIDDAY,
                Recurrence.DAILY, 1, 0, List.of()));
        LocalDate yesterday = TODAY.minusDays(1);
        repository.catalog.archiveOnce(List.of(old, legacy));
        repository.catalog.updateCompletion(repository.catalog.findTask(old)
                .withOccurrenceState(true, yesterday, yesterday, true));
        repository.catalog.updateCompletion(repository.catalog.findTask(legacy)
                .withOccurrenceState(true, TODAY, TODAY, true));
        repository.today.insertOccurrence(new Occurrence("past", old, yesterday,
                OccurrenceState.COMPLETED, 0, yesterday));
        repository.today.insertOccurrence(new Occurrence("open", current, TODAY, TaskSlot.MIDDAY,
                OccurrenceState.OPEN, 0, null));
        database.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity("moved", "open",
                0, "Transfer", false, "SETS_REPS", 2, 8, null, "", "", null, "step:original")));
        repository.rewards.putCombo(new ComboProgress("step:original", old, ComboProgress.Kind.STEP, 7, yesterday));
        repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(old), old,
                ComboProgress.Kind.TASK, 3, yesterday));

        trace.clear();
        Dashboard now = app.today.loadDashboard.execute(TODAY);
        assertEquals(List.of(current), now.tasks.stream().map(row -> row.task.id).toList());
        assertEquals(legacy, now.history.get(0).task.id);
        assertNull(now.history.get(0).occurrence);
        assertEquals(TaskSlot.EVENING, now.history.get(0).displaySlot);
        var queries = trace.readSql();
        assertFalse(queries.contains("SELECT * FROM tasks"));
        assertTrue(queries.stream().filter(sql -> sql.contains("FROM task_schedule_entries"))
                .allMatch(sql -> sql.contains("taskId IN")));
        assertEquals(java.util.Set.of("step:original"), now.combos.keySet());
        assertEquals(7, now.combos.get("step:original").points);

        // A later completion in the task summary must not hide an older dated history row.
        repository.catalog.updateCompletion(repository.catalog.findTask(old)
                .withOccurrenceState(true, TODAY, TODAY, true));
        Dashboard past = app.today.loadDashboard.execute(yesterday);
        assertEquals("past", past.history.get(0).occurrence.id);
        assertFalse(past.combos.containsKey(ComboProgress.taskOwner(old)));
        assertEquals(3, repository.catalog.allTasks().size());
    }

    @Test public void dashboardUsesAConstantNumberOfBulkSelects() {
        var definitions = app.catalog.definitions;
        for (int i = 0; i < 6; i++)
            definitions.create(TaskDefinition.basic("Aufgabe " + i, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, Arrays.asList("Schritt A", "Schritt B")));
        app.today.materializeDue.execute();
        LoadDashboard load = app.today.loadDashboard;

        trace.clear();
        Dashboard dashboard = load.execute(TODAY);

        assertEquals(6, dashboard.tasks.size());
        var queries = trace.readSql();
        assertFalse(queries.stream().anyMatch(sql -> sql.contains("FROM task_schedule_entries")));
        assertTrue("Dashboard query count was " + queries.size(), queries.size() <= 12);
        assertEquals(1, queries.stream().filter(sql -> sql.contains("occurrence_steps")).count());
        assertEquals(1, queries.stream().filter(sql -> sql.contains("repetition_results")).count());
        // The catalog checks sheet owner IDs, but no start or run details should be fetched.
        assertEquals(1, queries.stream().filter(sql -> sql.contains("flow_candidates")).count());
        assertTrue(queries.stream().filter(sql -> sql.contains("flow_candidates"))
                .allMatch(RoomTrace::isDashboardCatalog));
        assertEquals(0, queries.stream().filter(sql -> sql.contains("flow_task_sheet_placements"))
                .count());
    }

    @Test public void batchedCatalogReadsDeduplicateIdsAndPreserveGlobalPlacementOrder() {
        var definitions = app.catalog.definitions;
        TaskId first = definitions.create(TaskDefinition.basic("Morgen", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        TaskId second = definitions.create(TaskDefinition.basic("Abend", TaskSlot.EVENING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()));
        List<TaskId> requested = new ArrayList<>();
        requested.add(first);
        for (int i = 0; i < 1000; i++) requested.add(TaskId.of(first.value + "-" + i));
        requested.add(second);
        requested.add(first);
        trace.clear();
        var placements = repository.catalog.scheduleEntriesFor(requested);
        assertEquals(List.of(second, first), placements.stream().map(row -> row.taskId)
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(2L, trace.readSql().stream().filter(sql -> sql.contains("FROM task_schedule_entries"))
                .count());
    }

    @Test public void dashboardReadsRepetitionsAcrossSqliteBindBoundaries() {
        var definitions = app.catalog.definitions;
        TaskId task = definitions.create(TaskDefinition.basic("Viele Schritte", TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, Collections.emptyList()));
        app.today.materializeDue.execute();
        String occurrence = repository.today.openOccurrences().get(0).id;
        List<OccurrenceStepEntity> rows = new ArrayList<>();
        List<RepetitionResultEntity> results = new ArrayList<>();
        int previous = 0;
        for (int count : new int[]{0, 999, 1000, 2001}) {
            for (int i = previous; i < count; i++) {
                String id = "step-" + i;
                rows.add(new OccurrenceStepEntity(id, occurrence, i, id, false, "SETS_REPS",
                        2, 8, null, "", "", null, "step:" + id));
                results.add(new RepetitionResultEntity(id, 0, 1 + i % 8));
            }
            database.steps().insertOccurrenceSteps(rows);
            database.steps().putRepetitionResults(results);
            rows.clear();
            results.clear();
            if (count > 0) repository.rewards.putCombo(new ComboProgress("step:step-" + (count - 1),
                    task, ComboProgress.Kind.STEP, 4, TODAY));
            trace.clear();
            Dashboard dashboard = app.today.loadDashboard.execute(TODAY);
            if (count > 0) assertEquals(4, dashboard.combos.get("step:step-" + (count - 1)).points);
            var queries = trace.readSql();
            assertEquals((count + 1 + 998) / 999,
                    queries.stream().filter(sql -> sql.contains("FROM combo_progress")).count());
            var steps = dashboard.tasks.get(0).steps;
            assertEquals(count, steps.size());
            for (int i = 0; i < count; i++) {
                assertEquals("step-" + i, steps.get(i).id);
                assertEquals(List.of(1 + i % 8), steps.get(i).repetitionProgress.repetitions());
            }
            assertEquals((count + 998) / 999,
                    queries.stream().filter(sql -> sql.contains("FROM repetition_results")).count());
            previous = count;
        }
    }

    @Test public void dashboardReadsVisibleRunSummariesInBulk() {
        ApplicationUseCaseComposition app = new ApplicationUseCaseComposition(database, clock, () -> 1000L,
                ids, ComboPolicySource.defaults());
        TaskId task = app.flows.saveGraph.execute(FlowEditorDraft.empty().rename("Ablauf")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Weiter", FlowDelayPolicy.fixed(100)).edit());
        String root = repository.transactions.inTransaction(() -> repository.graphDefinitions.find(task).graph.roots().get(0));
        List<String> runIds = new ArrayList<>();
        for (int count : List.of(0, 1, 10)) {
            while (runIds.size() < count) {
                String id = ids.nextId();
                repository.flows.insertFlowCandidate(new FlowCandidate(id, task, root, "source-" + id,
                        TODAY, TaskSlot.MORNING, runIds.size(), 1000L));
                runIds.add(app.flows.runtime.start(id, null).runId);
            }
            trace.clear();
            Dashboard dashboard = app.today.loadDashboard.execute(TODAY);
            var queries = trace.readSql();
            long runReads = queries.stream().filter(sql -> !RoomTrace.isDashboardCatalog(sql))
                    .filter(sql -> sql.contains(" FROM step_flow_runs")
                    || sql.contains(" FROM flow_run_steps")
                    || sql.contains(" FROM flow_run_edges") || sql.contains(" FROM flow_run_resources")).count();
            assertEquals(count == 0 ? 0 : 1,
                    queries.stream().filter(sql -> sql.startsWith("SELECT s.* FROM occurrence_steps s")).count());
            assertEquals(runIds, dashboard.flowRuns.stream().map(run -> run.id).toList());
            assertEquals(count == 0 ? 0 : 1, dashboard.flowTaskSheets.size());
            assertFalse(queries.stream().anyMatch(sql -> sql.contains("FROM capacity_resources")));
            assertEquals(count == 0 ? 0 : 1, queries.stream()
                    .filter(sql -> sql.contains("FROM flow_task_sheet_placements WHERE taskId IN")).count());
            if (count == 0) assertFalse(queries.stream()
                    .anyMatch(sql -> sql.contains("FROM flow_task_sheet_placements")));
            if (count > 0) {
                List<FlowTaskSheet.Entry> entries = dashboard.flowTaskSheets.get(0).entries;
                assertEquals(count, entries.size());
                assertTrue(entries.stream().allMatch(entry -> entry.kind == FlowTaskSheet.Entry.Kind.RUN_STEP));
                assertEquals(count, entries.stream().map(entry -> entry.targetId).distinct().count());
            }
            assertEquals(count == 0 ? 0 : 3, runReads);
            assertFalse(queries.stream().anyMatch(sql -> sql.startsWith("SELECT * FROM flow_run_")
                    || sql.contains("sourceLeaseId")));
        }
    }

    @Test public void idlePlanningLeavesArchivedHistoryAndStepPayloadsInRoom() {
        assertIdlePlanningReads(Recurrence.DAILY);
        assertIdlePlanningReads(Recurrence.ONCE);
    }

    private void assertIdlePlanningReads(Recurrence recurrence) {
        var definitions = app.catalog.definitions;
        TaskId task = definitions.create(TaskDefinition.basic("Aktiv", TaskSlot.MORNING, recurrence,
                1, 0, List.of("Tun")));
        MaterializeDueOccurrences plan = app.today.materializeDue;
        plan.execute();
        String open = repository.today.openOccurrence(task).id;
        for (int i = 1; i <= 500; i++) {
            LocalDate date = TODAY.minusDays(i);
            repository.today.insertOccurrence(new Occurrence("old-" + i, task, date, TaskSlot.MORNING,
                    OccurrenceState.COMPLETED, 0, date));
            if (i != 100 && i != 500) continue;
            assertEquals(List.of(open), repository.today.planningOccurrences(TODAY).stream()
                    .map(row -> row.id).toList());
            trace.clear();
            assertFalse(plan.execute());
            var queries = trace.readSql();
            assertTrue(queries.stream().noneMatch(sql -> sql.startsWith("SELECT * FROM occurrence_steps")));
            assertTrue(queries.stream().noneMatch(sql -> sql.contains("FROM task_steps ")));
            assertEquals(open, repository.today.openOccurrence(task).id);
        }
        repository.catalog.deleteTask(task);
    }

    @Test public void planningReadsOnlyCalendarsAndKeepsActiveRanksAcrossTheBindLimit() {
        var daily = TaskDefinition.basic("Später", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var due = TaskId.of("calendar-1002");
        database.runInTransaction(() -> {
            List<TaskScheduleEntry> placements = new ArrayList<>();
            for (int i = 0; i <= 1002; i++) {
                var id = TaskId.of("calendar-" + i);
                var task = Task.create(id, daily, id.equals(due) ? TODAY : TODAY.plusDays(1), i);
                if (i == 0) task = task.withOccurrenceState(true, TODAY, TODAY, true);
                if (i == 1) task = task.closeCondition(TODAY);
                repository.catalog.insertTask(task);
                placements.add(new TaskScheduleEntry("entry-" + i, id, TaskSlot.MORNING, i));
            }
            repository.catalog.insertScheduleEntries(placements);
        });
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        var queries = trace.readSql();
        assertEquals(1, queries.stream().filter(q -> q.contains("FROM task_schedule_entries")).count());
        assertTrue(queries.toString(), queries.stream().noneMatch(q -> q.contains("SELECT * FROM tasks")
                || q.contains("SELECT t.* FROM tasks") || q.contains("title") || q.contains("note")));
        assertEquals(1001, repository.today.openOccurrence(due).sortOrder);
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(due).calendar.nextDueOn);
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void progressGroupsUseBothCursorFieldsAndRespectTheSqliteBindLimit() {
        var daily = TaskDefinition.basic("Tag", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var limited = new TaskDefinition("Begrenzt", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 3, null, "", List.of());
        var interval = TaskDefinition.basic("Intervall", TaskSlot.MORNING, Recurrence.INTERVAL, 3, 0, List.of());
        database.runInTransaction(() -> {
            List<TaskScheduleEntry> placements = new ArrayList<>();
            for (int i = 0; i < 1003; i++) {
                var id = TaskId.of("plan-" + i);
                var definition = i == 1001 ? limited : i == 1002 ? interval : daily;
                repository.catalog.insertTask(Task.create(id, definition, TODAY, i));
                placements.add(new TaskScheduleEntry("entry-" + i, id, TaskSlot.MORNING, i));
            }
            repository.catalog.insertScheduleEntries(placements);
        });
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        assertEquals(List.of(999, 6, 3, 3), trace.bindCounts("UPDATE tasks SET nextDueOn"));
        assertEquals(1003, repository.today.openOccurrences().size());
        for (var task : repository.catalog.activeCalendars()) {
            assertEquals(TODAY.plusDays(task.recurrence == Recurrence.INTERVAL ? 3 : 1), task.nextDueOn);
            assertEquals(task.id.value.equals("plan-1001") ? Integer.valueOf(2) : null, task.remainingCount);
        }
        trace.clear();
        assertFalse(app.today.materializeDue.execute());
        assertTrue(trace.writesTo("tasks").isEmpty());
    }

    @Test public void failedCursorWriteRollsBackRolloverAndArchivingAcrossTasks() {
        var once = TaskDefinition.basic("Einmal", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of());
        var daily = TaskDefinition.basic("Tag", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var definitions = app.catalog.definitions;
        var first = definitions.create(daily);
        var spent = definitions.create(once);
        var second = definitions.create(daily);
        var other = definitions.create(once);
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE tasks SET nextDueOn='' WHERE id IN (?,?)", new Object[]{spent.value, other.value});
        for (var task : List.of(first, second))
            repository.today.insertOccurrence(new Occurrence("old-" + task.value, task, TODAY.minusDays(1),
                    OccurrenceState.OPEN, 1, null));
        db.execSQL("CREATE TRIGGER reject_progress BEFORE UPDATE OF remainingCount ON tasks "
                + "BEGIN SELECT RAISE(ABORT,'cursor'); END");
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException.class,
                app.today.materializeDue::execute);
        assertEquals(4, repository.catalog.activeCalendars().size());
        assertTrue(repository.rewards.openComboObligations().isEmpty());
        for (var task : List.of(first, second)) {
            assertEquals(1, repository.occurrences(task).size());
            assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence("old-" + task.value).state);
        }
        db.execSQL("DROP TRIGGER reject_progress");
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        assertEquals(List.of(2), trace.bindCounts("UPDATE tasks SET archived"));
        assertEquals(List.of(2), trace.bindCounts("UPDATE occurrences SET state"));
        assertEquals(2, repository.catalog.activeCalendars().size());
        for (var task : List.of(first, second)) {
            assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence("old-" + task.value).state);
            assertEquals(TODAY, repository.today.openOccurrence(task).scheduledOn);
        }
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void planningArchivesSpentSingleTasksWithoutRewritingTheirDefinitionsOrHistory() {
        var id = app.catalog.definitions.create(TaskDefinition.basic("Einmalig", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of()));
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE tasks SET nextDueOn='', note='Behalten', lastScheduledOn='2026-07-01' WHERE id=?",
                new Object[]{id.value});
        db.execSQL("CREATE TRIGGER protect_definition BEFORE UPDATE OF title, note, catalogOrder, "
                + "lastScheduledOn, lastCompletedOn, remainingCount, cadenceAnchorOn ON tasks "
                + "BEGIN SELECT RAISE(ABORT,'unrelated write'); END");
        assertTrue(app.today.materializeDue.execute());
        var task = repository.catalog.findTask(id);
        assertTrue(task.archived);
        assertNull(task.calendar.nextDueOn);
        assertEquals("Behalten", task.note);
        assertEquals(LocalDate.of(2026, 7, 1), task.lastScheduledOn);
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void orderingPriorityCompletionAndUndoNeverWriteTheCalendar() {
        var definitions = app.catalog.definitions;
        var daily = TaskDefinition.basic("Täglich", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var first = definitions.create(daily);
        var second = definitions.create(daily);
        assertTrue(app.today.materializeDue.execute());
        var occurrence = repository.today.openOccurrence(first);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER protect_calendar BEFORE UPDATE OF nextDueOn, remainingCount, cadenceAnchorOn, "
                        + "recurrence, missedOccurrenceMode, title, note ON tasks "
                        + "BEGIN SELECT RAISE(ABORT,'calendar write'); END");
        trace.clear();
        definitions.reorderWithinPriority(first, second, true);
        definitions.setPriority(first, TaskPriority.HIGH);
        var queries = trace.readSql();
        assertEquals(1, queries.stream().filter(q -> q.contains("FROM tasks")).count());
        assertTrue(queries.stream().noneMatch(q -> q.contains("SELECT * FROM tasks")));
        app.today.occurrences.completeOccurrence(occurrence.id);
        assertEquals(TODAY, repository.catalog.findTask(first).lastCompletedOn);
        app.today.occurrences.undoOccurrence(occurrence.id);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        Task task = repository.catalog.findTask(first);
        assertEquals(TaskPriority.HIGH, task.priority);
        assertTrue(task.catalogOrder > repository.catalog.findTask(second).catalogOrder);
        assertEquals(TODAY.plusDays(1), task.calendar.nextDueOn);
    }

    @Test public void planningRequestsOnlyNewDatesAndKeepsTheCompleteSlotRanking() {
        var app = new ApplicationUseCaseComposition(database, clock, () -> 0L, ids, ComboPolicySource.defaults());
        var definitions = app.catalog.definitions;
        for (int i = 0; i < 100; i++)
            definitions.create(TaskDefinition.basic("Bestand " + i, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, List.of("A", "B")));
        assertTrue(app.today.materializeDue.execute());

        TaskId collision = definitions.create(TaskDefinition.basic("Vorhanden", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schon erledigt")));
        repository.today.insertOccurrence(new Occurrence("existing", collision, TODAY, TaskSlot.MORNING,
                OccurrenceState.COMPLETED, 101, TODAY));
        TaskId due = definitions.create(TaskDefinition.basic("Neu", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Nur dieser Schritt")));
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        assertEquals(1, trace.readSql().stream().filter(sql -> sql.contains("FROM task_steps ")).count());
        assertEquals(List.of(due.value), trace.bindings("SELECT s.* FROM task_steps s JOIN tasks t ON t.id=s.taskId WHERE s.taskId IN"));
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(collision).calendar.nextDueOn);
        var created = repository.today.openOccurrence(due);
        assertEquals(102, created.sortOrder);
        assertEquals("Nur dieser Schritt", repository.steps.occurrenceSteps(created.id).get(0).text);
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void rolloverWithoutANewDueDateUsesOnlyTheFrozenSteps() {
        var definitions = app.catalog.definitions;
        TaskId task = definitions.create(TaskDefinition.basic("Einmal", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of("Ursprünglich")));
        assertTrue(app.today.materializeDue.execute());
        String original = repository.today.openOccurrence(task).id;
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE task_steps SET text='Geändert' WHERE taskId=?", new Object[]{task.value});
        Clock tomorrow = new Clock() {
            @Override public LocalDate today() { return TODAY.plusDays(1); }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        var next = new ApplicationUseCaseComposition(database, tomorrow, ids, ComboPolicySource.defaults());
        trace.clear();
        assertTrue(next.today.materializeDue.execute());
        assertTrue(trace.readSql().stream().noneMatch(sql -> sql.contains("FROM task_steps ")));
        var carried = repository.today.openOccurrence(task);
        assertEquals(tomorrow.today(), carried.scheduledOn);
        var step = repository.steps.occurrenceSteps(carried.id).get(0);
        assertEquals("Ursprünglich", step.text);
        assertEquals(original, step.originOccurrenceId);
        assertFalse(next.today.materializeDue.execute());
    }

    @Test public void collapsedBacklogRollsBackItsOwnerWhenTheLastObligationFails() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        var db = database.getOpenHelper().getWritableDatabase();
        LocalDate first = TODAY.minusDays(999);
        db.execSQL("UPDATE tasks SET nextDueOn=?, cadenceAnchorOn=? WHERE id=?",
                new Object[]{first.toString(), first.toString(), task.value});
        db.execSQL("CREATE TRIGGER reject_last BEFORE INSERT ON combo_obligations WHEN NEW.scheduledOn='"
                + TODAY + "' BEGIN SELECT RAISE(ABORT,'last date'); END");
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException.class,
                app.today.materializeDue::execute);
        assertTrue(repository.occurrences(task).isEmpty());
        assertTrue(repository.rewards.openComboObligations().isEmpty());
        assertEquals(first, repository.catalog.findTask(task).calendar.nextDueOn);
        db.execSQL("DROP TRIGGER reject_last");
        assertTrue(app.today.materializeDue.execute());
        assertFalse(app.today.materializeDue.execute());
        assertEquals(1, repository.occurrences(task).size());
        var owner = repository.today.openOccurrence(task);
        assertEquals(1, repository.steps.occurrenceSteps(owner.id).size());
        var obligations = repository.rewards.openComboObligations();
        assertEquals(2000, obligations.size());
        assertTrue(obligations.stream().allMatch(row -> owner.id.equals(row.occurrenceId)));
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(task).calendar.nextDueOn);
    }

    @Test public void accumulatedBacklogRollsBackEarlierBatchesAndReplaysOnce() {
        var definition = TaskDefinition.basic("Rückstand", TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, List.of("Schritt"));
        TaskId task = app.catalog.definitions.create(new TaskDefinition(definition.title, null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES,
                null, null, 300, null, "", MissedOccurrenceMode.ACCUMULATE, definition.steps));
        var db = database.getOpenHelper().getWritableDatabase();
        LocalDate first = TODAY.minusDays(299);
        db.execSQL("UPDATE tasks SET nextDueOn=?, cadenceAnchorOn=? WHERE id=?",
                new Object[]{first.toString(), first.toString(), task.value});
        db.execSQL("CREATE TRIGGER reject_last BEFORE INSERT ON occurrences WHEN NEW.scheduledOn='"
                + TODAY + "' BEGIN SELECT RAISE(ABORT,'last execution'); END");
        org.junit.Assert.assertThrows(android.database.sqlite.SQLiteConstraintException.class,
                app.today.materializeDue::execute);
        assertTrue(repository.occurrences(task).isEmpty());
        assertTrue(repository.rewards.openComboObligations().isEmpty());
        assertEquals(first, repository.catalog.findTask(task).calendar.nextDueOn);
        assertEquals(Integer.valueOf(300), repository.catalog.findTask(task).calendar.remainingCount);
        db.execSQL("DROP TRIGGER reject_last");
        assertTrue(app.today.materializeDue.execute());
        assertFalse(app.today.materializeDue.execute());
        var rows = repository.occurrences(task);
        assertEquals(300, rows.size());
        assertEquals(300, rows.stream().map(row -> row.scheduledOn).distinct().count());
        assertEquals(300, repository.steps.occurrenceStepsFor(rows.stream().map(row -> row.id).toList()).size());
        assertEquals(600, repository.rewards.openComboObligations().size());
        assertEquals(Integer.valueOf(0), repository.catalog.findTask(task).calendar.remainingCount);
    }

    @Test public void planningSummarizesBacklogsWithoutLosingCollisionsOrArchivingOpenWork() {
        TaskId task = app.catalog.definitions.create(new TaskDefinition("Einmalig", null, TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of()));
        var rows = new ArrayList<Occurrence>();
        for (int i = 0; i <= 1000; i++)
            rows.add(new Occurrence("past-" + i, task, TODAY.minusDays(i),
                    OccurrenceState.OPEN, i == 500 ? 7000 : i, null));
        repository.today.insertOccurrences(rows);
        assertEquals(List.of("past-0"), repository.today.planningOccurrences(TODAY).stream()
                .map(row -> row.id).toList());
        assertTrue(app.today.materializeDue.execute());
        assertNull(repository.catalog.findTask(task).calendar.nextDueOn);
        assertTrue(repository.today.planningOccurrences(TODAY).isEmpty());
        assertEquals(1, database.occurrences().openWork().size());
        var open = repository.today.openWork();
        assertTrue(open.startedBefore(TODAY.minusDays(999)));
        assertFalse(open.startedBefore(TODAY.minusDays(1000)));
        assertEquals(7000, open.lastOrder(TaskSlot.MORNING));
        assertEquals(0, open.lastOrder(TaskSlot.EVENING));
        assertFalse(app.today.materializeDue.execute());
        assertFalse(repository.catalog.findTask(task).archived);
        assertEquals(1001, repository.occurrences(task).size());
        assertTrue(repository.rewards.openComboObligations().isEmpty());
    }

    @Test public void collapseKeepsLatestOpenInStorageOrderAlongsideNewerHistory() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        for (String key : List.of("z", "a"))
            repository.today.insertOccurrence(new Occurrence(key, task, TODAY.minusDays(2), TaskSlot.MORNING,
                    OccurrenceState.OPEN, 1, null, OccurrenceKind.SCHEDULED, "carry:" + key, null, 0));
        repository.today.insertOccurrence(new Occurrence("older", task, TODAY.minusDays(3),
                OccurrenceState.OPEN, 20, null));
        repository.today.insertOccurrence(new Occurrence("closed", task, TODAY.minusDays(1),
                OccurrenceState.COMPLETED, 2, TODAY.minusDays(1)));
        assertEquals(List.of("z", "a", "closed"), repository.today.planningOccurrences(TODAY).stream()
                .map(row -> row.id).toList());
        assertTrue(app.today.materializeDue.execute());
        assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence("z").state);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence("a").state);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence("older").state);
    }

    @Test public void rolloverReadsResultsOnlyForUnfinishedStepsAndKeepsTheirOrigin() {
        String source = partialRoutine(1001);
        var task = repository.today.findOccurrence(source).taskId;
        var rows = database.steps().occurrenceSteps(source);
        for (int i = 0; i < 999; i++) database.steps().setDone(List.of(rows.get(i).id), true);
        // Full results override the stale open flag of a historical step.
        database.steps().putRepetitionResult(new RepetitionResultEntity(rows.get(999).id, 1, 0));
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        assertEquals(List.of(rows.get(1000).id), trace.bindings("SELECT * FROM repetition_results WHERE stepId IN"));
        var target = repository.today.openOccurrence(task);
        assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence(source).state);
        var carried = repository.steps.occurrenceSteps(target.id);
        assertEquals(1, carried.size());
        assertEquals(source, carried.get(0).originOccurrenceId);
        assertEquals(rows.get(1000).comboOwnerId, carried.get(0).comboOwnerId);
        assertEquals(List.of(5), carried.get(0).repetitionProgress.repetitions());
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void rolloverDistinguishesStepFreeFromFinishedAcrossSqliteBatches() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of()));
        var sources = new ArrayList<Occurrence>();
        for (int i = 1; i <= 1000; i++)
            sources.add(new Occurrence("past-" + i, task, TODAY.minusDays(i), OccurrenceState.OPEN, 1, null));
        repository.today.insertOccurrences(sources);
        database.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity("done", "past-1", 0,
                "Fertig", true, "SETS_REPS", 2, 10, null, "", "", null, "step:done")));
        trace.clear();
        var remaining = repository.steps.carrySources(sources.stream().map(row -> row.id).toList());
        assertEquals(999, remaining.size());
        assertFalse(remaining.containsKey("past-1"));
        assertTrue(remaining.values().stream().allMatch(List::isEmpty));
        assertEquals(2, trace.readSql().stream().filter(sql -> sql.contains("LEFT JOIN occurrence_steps")).count());
        assertTrue(trace.bindings("SELECT * FROM repetition_results WHERE stepId IN").isEmpty());
    }

    @Test public void heldOccurrenceUsesOnlyPositionsWhenAppendingAndNoStepsOnReplay() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Verschoben", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Neu")));
        var source = new Occurrence("held", task, TODAY.minusDays(1), OccurrenceState.OPEN, 1, null);
        repository.today.insertOccurrence(source);
        database.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity("held-step", source.id, 9,
                "Sätze", false, "SETS_REPS", 2, 10, null, "", "", null, "step:held")));
        database.steps().putRepetitionResult(new RepetitionResultEntity("held-step", 0, 5));
        repository.placements.putResumption(TaskResumption.deferUntil(
                TodayPlacement.Kind.OCCURRENCE, source.id, "", TODAY.plusDays(2)), TODAY);
        trace.clear();
        assertTrue(app.today.materializeDue.execute());
        var queries = trace.readSql();
        assertEquals(1, queries.stream().filter(sql -> sql.contains("FROM occurrence_steps")).count());
        assertTrue(queries.stream().noneMatch(sql -> sql.contains("repetition_results")));
        trace.clear();
        assertFalse(app.today.materializeDue.execute());
        assertTrue(trace.readSql().stream().noneMatch(sql -> sql.contains("FROM occurrence_steps")
                || sql.contains("repetition_results")));
        var retained = repository.steps.occurrenceSteps(source.id);
        assertEquals(List.of(9, 10), retained.stream().map(step -> step.position).toList());
        assertEquals(List.of(5), retained.get(0).repetitionProgress.repetitions());
    }

    @Test public void idlePlanningStillRejectsStepIntervalsWithoutAnAnchor() {
        var definitions = app.catalog.definitions;
        TaskId task = definitions.create(TaskDefinition.basic("Intervall", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Schritt")));
        var plan = app.today.materializeDue;
        assertTrue(plan.execute());
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE tasks SET cadenceAnchorOn=NULL WHERE id=?", new Object[]{task.value});
        db.execSQL("UPDATE task_steps SET intervalDays=2 WHERE taskId=?", new Object[]{task.value});
        var error = org.junit.Assert.assertThrows(IllegalStateException.class, plan::execute);
        assertTrue(error.getMessage().contains("cadence anchor"));
    }

    @Test public void materializationLoadsOpenTasksAndTemplatesInBulk() {
        var definitions = app.catalog.definitions;
        for (int i = 0; i < 6; i++)
            definitions.create(TaskDefinition.basic("Aufgabe " + i, TaskSlot.MORNING,
                    Recurrence.DAILY, 1, 0, Arrays.asList("Schritt A", "Schritt B")));
        MaterializeDueOccurrences materialize = app.today.materializeDue;

        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER protect_definition BEFORE UPDATE OF title, note, catalogOrder ON tasks "
                        + "BEGIN SELECT RAISE(ABORT,'definition write during planning'); END");
        trace.clear();
        materialize.execute();

        var queries = trace.readSql();
        assertTrue(queries.toString(), queries.size() <= 5);
        assertEquals(1, queries.stream().filter(sql -> sql.contains("task_steps")).count());
        assertEquals(6, repository.today.openOccurrences().size());
    }

    @Test public void updateMoveAndDeleteAreIndependentCommands() {
        var definitions = app.catalog.definitions;
        TaskId first = definitions.create(TaskDefinition.basic("Erste", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        TaskId second = definitions.create(TaskDefinition.basic("Zweite", TaskSlot.EVENING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));

        definitions.update(first, new TaskDefinition("Umbenannt", null, TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, 0, TaskBoundKind.FOREVER, null, null, null,
                null, "", Collections.emptyList()));
        app.catalog.moveScheduleEntry.moveToEnd(first, null, TaskSlot.EVENING);
        definitions.delete(second);

        assertEquals(1, repository.catalog.allTasks().size());
        assertEquals("Umbenannt", repository.catalog.findTask(first).title);
        assertEquals(TaskSlot.EVENING, repository.catalog.scheduleEntries(first).get(0).slot);
        assertNull(repository.catalog.findTask(second));
    }

    @Test public void updateCanReplaceTheCompleteEditableDefinition() {
        var definitions = app.catalog.definitions;
        definitions.create(TaskDefinition.basic("Alt", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.singletonList("Alter Schritt")));
        Task task = repository.catalog.allTasks().get(0);

        List<TaskStepDefinition> replacements = Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 0, "Erster Schritt", 0,
                        StepAmount.none(), ""),
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(null, 1, "Zweiter Schritt", 0,
                        StepAmount.none(), ""));
        definitions.update(task.id,
                new TaskDefinition("Neu", 25, TaskSlot.EVENING,
                        Recurrence.WEEKDAYS, 1, 1 << 0 | 1 << 4,
                        TimeOfDay.EVENING.bit, TaskBoundKind.FOREVER, null, null, null,
                        null, "Notiz", replacements));

        Task updated = repository.catalog.findTask(task.id);
        assertEquals("Neu", updated.title);
        assertEquals(TaskSlot.EVENING, repository.catalog.scheduleEntries(task.id).get(0).slot);
        assertEquals(Recurrence.WEEKDAYS, updated.calendar.recurrence);
        assertEquals(TODAY, updated.calendar.cadenceAnchorOn);
        assertEquals(1, updated.calendar.intervalDays);
        assertEquals(17, updated.calendar.weekdayMask);
        assertEquals(Integer.valueOf(25), updated.estimatedMinutes);
        assertEquals("Notiz", updated.note);
        assertEquals(2, repository.stepTemplates.templates(task.id).size());
        assertEquals("Erster Schritt", repository.stepTemplates.templates(task.id).get(0).text);
    }

    @Test public void editingArchivedDefinitionKeepsItArchived() {
        app.catalog.definitions.create(TaskDefinition.basic(
                "Archiv", TaskSlot.MORNING, Recurrence.ONCE, 1, 0,
                Collections.singletonList("Alt")));
        Task task = repository.catalog.allTasks().get(0);
        repository.catalog.updateCompletion(task.withOccurrenceState(true,
                task.lastScheduledOn, TODAY, task.hasCompletedOccurrence));

        app.catalog.definitions.update(task.id,
                TaskDefinition.basic("Archiv geändert", TaskSlot.EVENING,
                        Recurrence.ONCE, 1, 0, Collections.singletonList("Neu")));

        Task updated = repository.catalog.findTask(task.id);
        assertTrue(updated.archived);
        assertEquals("Archiv geändert", updated.title);
        assertEquals(TaskSlot.EVENING, repository.catalog.scheduleEntries(task.id).get(0).slot);
        assertEquals("Neu", repository.stepTemplates.templates(task.id).get(0).text);
    }

    @Test public void toggleAndCompleteAreIdempotentCommandsWithIsolatedXpPolicy() {
        app.catalog.definitions.create(TaskDefinition.basic(
                "Routine", TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                Collections.singletonList("Schritt")));
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        String stepId = repository.steps.occurrenceSteps(occurrence.id).get(0).id;

        app.today.steps.toggleStep(stepId);
        assertTrue(repository.steps.findOccurrenceStep(stepId).done);

        var complete = app.today.occurrences;
        complete.completeOccurrence(occurrence.id);
        complete.completeOccurrence(occurrence.id);

        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(10, repository.rewards.xp());
        assertEquals(2, repository.rewards.combo("task:" + occurrence.taskId.value).points);
        assertEquals(2, repository.rewards.combo(repository.steps.findOccurrenceStep(stepId).comboOwnerId).points);
    }

    @Test public void deferMovesSelectedTaskToSectionEnd() {
        var definitions = app.catalog.definitions;
        definitions.create(TaskDefinition.basic("Erste", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        definitions.create(TaskDefinition.basic("Zweite", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, Collections.emptyList()));
        app.today.materializeDue.execute();
        LoadDashboard load = app.today.loadDashboard;
        Dashboard before = load.execute(TODAY);
        TaskId first = before.tasks.get(0).task.id;
        String occurrenceId = before.tasks.get(0).occurrence.id;

        app.today.moveItem.execute(TodayPlacement.Kind.OCCURRENCE, occurrenceId, MoveTodayItem.Action.LATER);
        Dashboard after = load.execute(TODAY);

        assertNotEquals(first, TodayQueue.visible(after, TODAY).get(0).task.task.id);
        assertEquals(first, TodayQueue.visible(after, TODAY).get(1).task.task.id);
    }

    @Test public void conditionHarvestConvertsTheOpenExecutionAndUndoKeepsItsIdentity() {
        Task task = Task.restore(TaskId.of("ongoing"), "Praktikum", Recurrence.ONCE,
                1, 0, true, "Vertrag unterschrieben", false, false, null, null, null,
                null, 1_024L, false, null, TaskBoundKind.FOREVER, null, null, null, null, "");
        repository.catalog.insertTask(task);
        var open = new Occurrence("existing", task.id, TODAY.minusDays(1), TaskSlot.EVENING,
                OccurrenceState.OPEN, 73, null);
        repository.today.insertOccurrence(open);
        var commands = app.today.occurrences;
        commands.closeCondition(task.id);
        var closed = repository.today.findOccurrence(open.id);
        assertEquals(OccurrenceKind.CONDITION, closed.kind);
        assertEquals("condition:ongoing", closed.sourceKey);
        assertEquals(OccurrenceState.COMPLETED, closed.state);
        assertEquals(TODAY, closed.completedOn);
        commands.undoOccurrence(open.id);
        var restored = repository.today.findOccurrence(open.id);
        assertEquals(OccurrenceState.OPEN, restored.state);
        assertEquals(closed.sourceKey, restored.sourceKey);
        assertEquals(OccurrenceKind.CONDITION, restored.kind);
        assertEquals(open.scheduledOn, restored.scheduledOn);
        assertEquals(open.slot, restored.slot);
        assertEquals(open.sortOrder, restored.sortOrder);
    }

    @Test public void closingOngoingTaskCreatesAReceiptAndCanBeFullyUndoneToday() {
        Task ongoing = Task.restore(TaskId.of("ongoing"), "Praktikum", Recurrence.ONCE,
                1, 0, true, "Vertrag unterschrieben", false, false, null, null, null,
                null, 1_024L, false, null, TaskBoundKind.FOREVER, null, null, null, null, "");
        repository.catalog.insertTask(ongoing);
        repository.catalog.insertScheduleEntries(Collections.singletonList(
                new de.thonktank.autosecretary.domain.model.TaskScheduleEntry(
                        "ongoing-schedule", ongoing.id, TaskSlot.LATER, 1_024L)));
        var close = app.today.occurrences;

        var reader = app.today.loadDashboard;
        var condition = reader.focus(TODAY).first;
        assertTrue(condition.terminal);
        assertEquals("TASK:ongoing", condition.key);
        assertTrue(condition.steps.isEmpty());
        close.closeCondition(ongoing.id);
        close.closeCondition(ongoing.id);

        assertTrue(reader.agenda(TODAY).items.isEmpty());
        assertNull(reader.focus(TODAY).first);
        assertTrue(repository.catalog.findTask(ongoing.id).archived);
        assertTrue(repository.catalog.findTask(ongoing.id).conditionDone);
        assertEquals(10, repository.rewards.xp());

        Occurrence completion = repository.occurrences(ongoing.id).get(0);
        assertEquals(OccurrenceKind.CONDITION, completion.kind);
        assertEquals(RewardBooking.Kind.CONDITION_COMPLETION,
                repository.rewards.rewardBookings(completion.id).get(0).kind);
        assertEquals(10, repository.rewards.rewardBookings(completion.id).stream()
                .filter(value -> value.target
                        == de.thonktank.autosecretary.domain.model.RewardBooking.Target.HEAD)
                .mapToInt(value -> value.xpDelta).sum());
        app.today.occurrences.undoOccurrence(completion.id);

        assertEquals("OCCURRENCE:" + completion.id, reader.focus(TODAY).first.key);
        assertFalse(repository.catalog.findTask(ongoing.id).archived);
        assertFalse(repository.catalog.findTask(ongoing.id).conditionDone);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(completion.id).state);
        assertEquals(0, repository.rewards.xp());
    }

    @Test public void lastTrimBatchFailureRollsBackFilledResultsFlagsAndHarvest() {
        var occurrence = partialRoutine(999);
        var db = database.getOpenHelper().getWritableDatabase();
        // An old non-contiguous suffix on the final step must be removed even after filling slot 1.
        var last = database.steps().occurrenceSteps(occurrence).get(998).id;
        database.steps().putRepetitionResult(new RepetitionResultEntity(last, 7, 42));
        db.execSQL("CREATE TRIGGER reject_tail BEFORE DELETE ON repetition_results "
                + "WHEN OLD.slotIndex=7 BEGIN SELECT RAISE(ABORT,'last suffix'); END");
        var commands = app.today.occurrences;
        org.junit.Assert.assertThrows(RuntimeException.class, () -> commands.completeOccurrence(occurrence));
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence).state);
        assertEquals(0, repository.rewards.xp());
        assertTrue(repository.rewards.rewardBookings(occurrence).isEmpty());
        assertEquals(2, database.steps().repetitionResults(last).size());
        for (var step : repository.steps.occurrenceSteps(occurrence)) {
            assertFalse(step.done);
            assertEquals(List.of(5), step.repetitionProgress.repetitions());
        }

        db.execSQL("DROP TRIGGER reject_tail");
        trace.clear();
        assertEquals(1000, commands.completeOccurrence(occurrence).bookings.size());
        assertEquals(List.of(999, 4), trace.bindCounts("UPDATE occurrence_steps SET done"));
        assertEquals(List.of(999, 2), trace.bindCounts("DELETE FROM repetition_results"));
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence).state);
        assertEquals(2, database.steps().repetitionResults(last).size());
        for (var step : repository.steps.occurrenceSteps(occurrence)) {
            assertTrue(step.done);
            assertEquals(List.of(5, 10), step.repetitionProgress.repetitions());
        }
        assertTrue(commands.completeOccurrence(occurrence).bookings.isEmpty());
    }

    @Test public void settlementWritesProgressAcrossExecutionsInOneGroup() {
        var task = app.catalog.definitions.create(TaskDefinition.basic(
                "Training", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        for (int day = 1; day <= 40; day++) addPastResult(task, day, 5);
        var settlement = app.today.settlePreviousPartialOccurrences;
        assertTrue(settlement.execute());
        assertEquals(1, trace.bindCounts("UPDATE occurrence_steps SET done").size());
        assertEquals(1, trace.bindCounts("DELETE FROM repetition_results").size());
        for (int day = 1; day <= 40; day++) {
            var step = repository.steps.findOccurrenceStep("step-" + day);
            assertTrue(step.done);
            assertEquals(List.of(5), step.repetitionProgress.repetitions());
        }
        assertFalse(settlement.execute());
        assertEquals(1, trace.bindCounts("UPDATE occurrence_steps SET done").size());
        assertEquals(1, trace.bindCounts("DELETE FROM repetition_results").size());
    }

    @Test public void rolloverReadsOneExecutionRegardlessOfPartialStepCount() {
        for (int count : List.of(1, 40)) {
            var occurrence = partialRoutine(count);
            var settlement = app.today.settlePreviousPartialOccurrences;
            trace.clear();
            assertTrue(settlement.execute());
            var queries = trace.readSql();
            assertTrue(count + " steps used " + queries.size() + " reads", queries.size() <= 20);
            var bookings = repository.rewards.rewardBookings(occurrence);
            assertEquals(count + 1, bookings.size());
            assertEquals(count + 1, bookings.stream().map(row -> row.transactionId).distinct().count());
            assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence).state);
            for (var step : repository.steps.occurrenceSteps(occurrence)) {
                assertTrue(step.done);
                assertEquals(List.of(5), step.repetitionProgress.repetitions());
            }
            assertFalse(settlement.execute());
        }
    }

    @Test public void userCommandsReadOneSnapshotAndKeepSeparateCompletionPolicies() {
        var commands = app.today.occurrences;
        var widget = partialRoutine(40);
        trace.clear();
        var receipt = commands.completeOccurrence(widget);
        assertCompletionReads();
        assertEquals(320, receipt.xp);
        assertEquals(41, receipt.bookings.size());
        assertEquals(1, receipt.bookings.stream().map(row -> row.transactionId).distinct().count());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(widget).state);

        var fill = partialRoutine(40);
        trace.clear();
        assertEquals(320, commands.completeRemainingSteps(fill).xp);
        assertCompletionReads();
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(fill).state);
        assertEquals(320, repository.rewards.xp());
        for (var step : repository.steps.occurrenceSteps(fill))
            assertEquals(List.of(5, 10), step.repetitionProgress.repetitions());

        var end = partialRoutine(40);
        trace.clear();
        assertEquals(120, commands.endForToday(end, TODAY).xp);
        assertCompletionReads();
        assertEquals(OccurrenceState.ENDED_FOR_TODAY, repository.today.findOccurrence(end).state);
        for (var step : repository.steps.occurrenceSteps(end))
            assertEquals(List.of(5), step.repetitionProgress.repetitions());
    }

    private void assertCompletionReads() {
        var queries = trace.readSql();
        assertTrue("Read count " + queries.size(), queries.size() <= 20);
        for (String table : List.of("occurrence_steps", "repetition_results", "timer_sessions"))
            assertEquals(table, 1, queries.stream().filter(sql -> sql.contains(" FROM " + table)).count());
        assertEquals(1, queries.stream().filter(sql -> sql.contains(" AS activeDay")).count());
        assertFalse(queries.stream().anyMatch(sql -> sql.startsWith("SELECT * FROM reward_bookings")));
    }

    @Test public void assignmentWritesReserveBindingsAcrossBothBatchBoundaries() {
        assertAssignmentBatches(null, 994, 7);
        assertAssignmentBatches(TaskSlot.MORNING, 997, 4);
    }

    private void assertAssignmentBatches(TaskSlot slot, int count, int lastBindings) {
        var occurrence = partialRoutine(1);
        var task = repository.today.findOccurrence(occurrence).taskId;
        List<String> owners = new ArrayList<>();
        for (int i = 0; i < count; i++) owners.add(occurrence + "-owner-" + i);
        var obligations = List.of(owners.get(0), owners.get(count - 1)).stream().map(owner ->
                ComboObligation.open(owner, task,
                        ComboProgress.Kind.STEP, TaskSlot.MORNING, TODAY, occurrence)).toList();
        repository.today.insertComboObligations(obligations);
        trace.clear();
        repository.transactions.inTransaction(() -> {
            repository.rewards.resolveAssignedObligations(owners, occurrence, slot, TODAY);
            return null;
        });
        assertEquals(List.of(999, lastBindings), trace.bindCounts("UPDATE combo_obligations"));
        for (var row : obligations)
            assertEquals(row.id, repository.resolvedComboObligations(row.ownerId,
                    row.slot, occurrence, TODAY).get(0).id);
    }

    private String partialRoutine(int count) {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                "Training", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        String occurrence = ids.nextId();
        repository.today.insertOccurrence(new Occurrence(occurrence, task, TODAY.minusDays(1),
                OccurrenceState.OPEN, 1, null));
        List<OccurrenceStepEntity> rows = new ArrayList<>();
        List<RepetitionResultEntity> results = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String id = ids.nextId();
            rows.add(new OccurrenceStepEntity(id, occurrence, i, "Training", false, "SETS_REPS",
                    2, 10, null, "", "", null, "step:" + id));
            results.add(new RepetitionResultEntity(id, 0, 5));
        }
        database.steps().insertOccurrenceSteps(rows);
        database.steps().putRepetitionResults(results);
        return occurrence;
    }

    @Test public void rolloverReadsCandidateGroupsInsteadOfRereadingEachZeroResult() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                "Rückstand", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        var settlement = app.today.settlePreviousPartialOccurrences;
        List<Integer> reads = new ArrayList<>();
        for (int day = 1; day <= 1000; day++) {
            addPastResult(task, day, 0);
            if (day != 1 && day != 40 && day != 1000) continue;
            trace.clear();
            assertFalse(settlement.execute());
            reads.add(trace.readSql().size());
        }
        assertEquals(List.of(6, 6, 10), reads);
        assertEquals(1000, repository.today.openOccurrences().size());
        assertEquals(0, repository.rewards.xp());
    }

    @Test public void rolloverPostsEveryBookingButOnlyFinalAccountBalances() {
        var task = app.catalog.definitions.create(TaskDefinition.basic(
                "Training", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        var owner = ComboProgress.taskOwner(task);
        repository.rewards.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 3, TODAY.minusDays(50)));
        for (int day = 1; day <= 40; day++) addPastResult(task, day, 5);
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("CREATE TEMP TRIGGER no_replacement BEFORE INSERT ON combo_progress "
                + "WHEN EXISTS(SELECT 1 FROM combo_progress WHERE ownerId=NEW.ownerId) "
                + "BEGIN SELECT RAISE(ABORT,'account replacement'); END");
        db.execSQL("CREATE TEMP TRIGGER no_transfer BEFORE UPDATE OF ownerId, taskId, kind ON combo_progress "
                + "BEGIN SELECT RAISE(ABORT,'account transfer'); END");
        db.execSQL("CREATE TEMP TABLE writes (account TEXT)");
        for (String action : List.of("INSERT", "UPDATE")) {
            db.execSQL("CREATE TEMP TRIGGER combo_" + action + " AFTER " + action + " ON combo_progress "
                    + "BEGIN INSERT INTO writes VALUES(NEW.ownerId); END");
            db.execSQL("CREATE TEMP TRIGGER xp_" + action + " AFTER " + action + " ON stats "
                    + "BEGIN INSERT INTO writes VALUES('xp'); END");
        }
        var settlement = app.today.settlePreviousPartialOccurrences;
        assertTrue(settlement.execute());
        assertFalse(settlement.execute());
        try (var rows = db.query("SELECT COUNT(*), COUNT(DISTINCT transactionId), "
                + "SUM(CASE WHEN target='HEAD' THEN xpDelta ELSE 0 END) FROM reward_bookings")) {
            assertTrue(rows.moveToFirst());
            assertEquals(80, rows.getInt(0));
            assertEquals(80, rows.getInt(1));
            assertEquals(repository.rewards.xp(), rows.getInt(2));
        }
        assertEquals(83, repository.rewards.combo(owner).points);
        assertEquals(80, repository.rewards.combo("step:shared").points);
        try (var rows = db.query("SELECT COUNT(*), COUNT(DISTINCT account) FROM writes")) {
            assertTrue(rows.moveToFirst());
            assertEquals(3, rows.getInt(0));
            assertEquals(3, rows.getInt(1));
        }
    }

    @Test public void rolloverReadsSharedAccountsAndFinalScheduleOnceAcrossPositiveExecutions() {
        var settlement = app.today.settlePreviousPartialOccurrences;
        List<Integer> reads = new ArrayList<>();
        for (int count : List.of(1, 40)) {
            TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                    "Training", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
            for (int day = 1; day <= count; day++) addPastResult(task, count + day, 5);
            trace.clear();
            assertTrue(settlement.execute());
            // Room asks for changes() after each update. This counts reads of application data.
            reads.add((int) trace.readSql().stream().filter(sql -> !sql.equals("SELECT changes()")).count());
            assertEquals(TODAY.minusDays(count + 1), repository.catalog.findTask(task).lastScheduledOn);
            assertEquals(2 * count, repository.rewards.combo(ComboProgress.taskOwner(task)).points);
            assertNull(repository.today.openOccurrence(task));
        }
        assertEquals(List.of(9, 9), reads);
        assertEquals(82, repository.rewards.combo("step:shared").points);
        assertFalse(settlement.execute());
    }

    @Test public void settlementSharesOriginsAcrossStepsAndHarvestAndProjectsOnlyAfterAllWrites() {
        var sql = database.getOpenHelper().getWritableDatabase();
        List<TaskId> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            var id = partialRoutine(1);
            var row = repository.today.findOccurrence(id);
            tasks.add(row.taskId);
            String origin = "source-" + i;
            sql.execSQL("UPDATE occurrences SET sourceKey=? WHERE id=?", new Object[]{"carry:" + origin, id});
            repository.today.insertOccurrence(new Occurrence(origin, row.taskId, row.scheduledOn,
                    OccurrenceState.ENDED_FOR_TODAY, i, row.scheduledOn));
            var step = repository.steps.occurrenceSteps(id).get(0);
            repository.today.insertComboObligations(List.of(
                    ComboObligation.open(step.comboOwnerId, row.taskId, ComboProgress.Kind.STEP,
                            row.slot, row.scheduledOn, origin),
                    ComboObligation.open(ComboProgress.taskOwner(row.taskId), row.taskId,
                            ComboProgress.Kind.TASK, row.slot, row.scheduledOn, origin)));
        }
        var settlement = app.today.settlePreviousPartialOccurrences;
        sql.execSQL("CREATE TRIGGER reject_projection BEFORE UPDATE ON tasks "
                + "WHEN NEW.id='" + tasks.get(39).value + "' BEGIN SELECT RAISE(ABORT,'projection'); END");
        org.junit.Assert.assertThrows(RuntimeException.class, () -> settlement.execute());
        assertEquals(0, repository.rewards.xp());
        assertEquals(80, repository.rewards.openComboObligations().size());
        assertEquals(40, repository.today.openOccurrences().size());
        assertNull(repository.catalog.findTask(tasks.get(0)).lastCompletedOn);

        sql.execSQL("DROP TRIGGER reject_projection");
        trace.clear();
        assertTrue(settlement.execute());
        assertEquals(10, trace.readSql().stream().filter(query -> !query.equals("SELECT changes()")).count());
        assertEquals(120, repository.rewards.xp());
        assertTrue(repository.rewards.openComboObligations().isEmpty());
        for (TaskId id : tasks) assertEquals(TODAY, repository.catalog.findTask(id).lastCompletedOn);
        assertFalse(settlement.execute());
    }

    @Test public void scheduleInputsRespectBindLimitAndPairDatesFromOneNonFlowHarvest() {
        var task = app.catalog.definitions.create(TaskDefinition.basic(
                "Projektion", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of()));
        var latest = TODAY.minusDays(5);
        repository.today.insertOccurrences(List.of(
                new Occurrence("recent", task, latest, OccurrenceState.HARVESTED_WITH_MISSED_STEPS, 1, TODAY),
                new Occurrence("old", task, TODAY.minusDays(2), OccurrenceState.COMPLETED, 2, TODAY.minusDays(1)),
                new Occurrence("ended", task, TODAY, OccurrenceState.ENDED_FOR_TODAY, 3, TODAY),
                Occurrence.flowStep("open-flow", task, TODAY, TaskSlot.MORNING, 1, "flow", 0),
                Occurrence.flowStep("done-flow", task, TODAY, TaskSlot.MORNING, 2, "flow", 1).complete(TODAY)));
        List<TaskId> keys = new ArrayList<>();
        for (int i = 0; i < 997; i++) keys.add(TaskId.of("absent-" + i));
        keys.add(task);
        trace.clear();
        var input = repository.today.scheduleInputs(keys).get(task);
        assertEquals(2, trace.readSql().size());
        assertFalse(input.hasOpen);
        assertEquals(latest, input.scheduledOn);
        assertEquals(TODAY, input.completedOn);
    }

    @Test public void rolloverKeepsCandidateOrderAndRollsBackEarlierWorkOnLaterFailure() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                "Training", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        // Insertion order differs from both ID and due-date order. Both combo accounts are shared.
        addPastResult(task, 2, 5);
        addPastResult(task, 3, 5);
        addPastResult(task, 10, 5);
        repository.placements.putResumption(TaskResumption.deferUntil(
                TodayPlacement.Kind.OCCURRENCE, "past-3", "step-3", TODAY), TODAY);
        var settlement = app.today.settlePreviousPartialOccurrences;
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("CREATE TRIGGER reject_second BEFORE INSERT ON reward_bookings "
                + "WHEN NEW.effectiveOccurrenceId='past-10' AND NEW.target='HEAD' "
                + "BEGIN SELECT RAISE(ABORT,'second harvest'); END");
        org.junit.Assert.assertThrows(RuntimeException.class, () -> settlement.execute());
        assertEquals(0, repository.rewards.xp());
        assertNull(repository.rewards.combo("step:shared"));
        assertNull(repository.rewards.combo(ComboProgress.taskOwner(task)));
        for (int day : List.of(2, 10)) {
            assertFalse(repository.steps.findOccurrenceStep("step-" + day).done);
            assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence("past-" + day).state);
            assertTrue(repository.rewards.rewardBookings("past-" + day).isEmpty());
        }

        db.execSQL("DROP TRIGGER reject_second");
        trace.clear();
        assertTrue(settlement.execute());
        var queries = trace.readSql();
        assertEquals(1, queries.stream().filter(sql -> sql.contains(" AS activeDay")).count());
        assertFalse(queries.stream().anyMatch(sql -> sql.startsWith("SELECT * FROM reward_bookings")));
        assertFalse(repository.steps.findOccurrenceStep("step-3").done);
        assertTrue(repository.rewards.rewardBookings("past-3").isEmpty());
        assertEquals(3, earnedHeadXp("past-2"));
        assertEquals(6, earnedHeadXp("past-10"));
        assertEquals(9, repository.rewards.xp());
        assertEquals(4, repository.rewards.combo("step:shared").points);
        assertEquals(4, repository.rewards.combo(ComboProgress.taskOwner(task)).points);
        assertEquals(TODAY.minusDays(2), repository.catalog.findTask(task).lastScheduledOn);
        assertFalse(settlement.execute());
        assertEquals(9, repository.rewards.xp());
    }

    private int earnedHeadXp(String occurrence) {
        return repository.rewards.rewardBookings(occurrence).stream()
                .filter(row -> row.target == RewardBooking.Target.HEAD).mapToInt(row -> row.xpDelta).sum();
    }

    private void addPastResult(TaskId task, int day, int actual) {
        String occurrence = "past-" + day;
        String step = "step-" + day;
        repository.today.insertOccurrence(new Occurrence(occurrence, task, TODAY.minusDays(day),
                OccurrenceState.OPEN, day, null));
        database.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity(
                step, occurrence, 0, "Training", false, "SETS_REPS", 2, 10, null,
                "", "", null, "step:shared")));
        database.steps().putRepetitionResult(new RepetitionResultEntity(step, 0, actual));
    }

    @Test public void untouchedBacklogNeedsOnlyOneSettlementRead() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                "Rückstand", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        var settlement = app.today.settlePreviousPartialOccurrences;
        for (int day = 1; day <= 40; day++) {
            String id = "old-" + day;
            repository.today.insertOccurrence(new Occurrence(id, task, TODAY.minusDays(day),
                    OccurrenceState.OPEN, day, null));
            database.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity(
                    "step-" + day, id, 0, "Training", false, "SETS_REPS", 2, 8, null,
                    "", "", null, "step:" + day)));
        }
        trace.clear();
        assertFalse(settlement.execute());
        assertEquals(1, trace.readSql().size());
        assertEquals(40, repository.today.openOccurrences().size());

        // Either source alone must cause a recheck, including a transferred booking.
        database.steps().putRepetitionResult(new RepetitionResultEntity("step-1", 0, 5));
        repository.insertBookingRow(new RewardBooking("booking", "transaction", "origin",
                "old-2", "step-2", "step:2", RewardBooking.Kind.STEP_EARNED,
                RewardBooking.Target.VESSEL, 10, 0, TODAY.minusDays(2), null, null));
        assertEquals(List.of("old-1", "old-2"), repository.today.settlementCandidates(TODAY)
                .stream().map(row -> row.occurrence.id).toList());
    }

    @Test public void undoEndForTodayChecksOnlyOpenSlotIncludingFlow() {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic(
                "Beendet", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        Occurrence ended = new Occurrence("ended", task, TODAY, OccurrenceState.OPEN, 1, null)
                .endForToday(TODAY);
        repository.today.insertOccurrence(ended);
        repository.today.insertOccurrence(Occurrence.flowStep("same", task, TODAY,
                TaskSlot.MORNING, 2, "run", 1));
        repository.today.insertOccurrence(Occurrence.flowStep("other", task, TODAY,
                TaskSlot.EVENING, 3, "run", 2));
        var commands = app.today.occurrences;
        assertFalse(app.today.loadDashboard.execute(TODAY).history.get(0).undoAvailable);
        trace.clear();
        commands.undoOccurrence(ended.id);
        assertTrue(trace.readSql().stream().anyMatch(sql -> sql.startsWith("SELECT EXISTS(SELECT 1 FROM occurrences")
                && sql.contains("slot=") && sql.contains("state='OPEN'")));
        assertEquals(OccurrenceState.ENDED_FOR_TODAY, repository.today.findOccurrence(ended.id).state);

        database.occurrences().deleteOccurrence("same");
        assertTrue(app.today.loadDashboard.execute(TODAY).history.get(0).undoAvailable);
        commands.undoOccurrence(ended.id);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(ended.id).state);
    }

    @Test public void arbitraryTodayUndoUsesTargetedScheduleProjectionAndExactBooking() {
        Task task = Task.restore(TaskId.of("multi"), "Mehrfach", Recurrence.DAILY,
                1, 0, false, "", false, false, TODAY.plusDays(1), null, null,
                TODAY, 1_024L, false, null, TaskBoundKind.FOREVER, null, null, null,
                null, "");
        repository.catalog.insertTask(task);
        Occurrence older = new Occurrence("older", task.id, TODAY.minusDays(1),
                TaskSlot.MORNING, OccurrenceState.OPEN, 1, null);
        Occurrence newer = new Occurrence("newer", task.id, TODAY,
                TaskSlot.MORNING, OccurrenceState.OPEN, 2, null);
        repository.today.insertOccurrence(older); repository.today.insertOccurrence(newer);
        var complete = app.today.occurrences;
        complete.completeOccurrence(older.id); complete.completeOccurrence(newer.id);
        assertEquals(30, repository.rewards.xp());
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(task.id).calendar.nextDueOn);

        trace.clear();
        RewardReceipt undo = app.today.occurrences.undoOccurrence(older.id);

        assertEquals(-15, undo.xp);
        assertEquals(15, repository.rewards.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(older.id).state);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(newer.id).state);
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(task.id).calendar.nextDueOn);
        var queries = trace.readSql();
        assertEquals(0, queries.stream().filter(sql -> sql.matches(
                "(?s).*FROM occurrences WHERE taskId = \\?.*") && !sql.contains("LIMIT 1")).count());
        assertTrue(queries.stream().filter(sql -> sql.contains("FROM occurrences")
                && sql.contains("LIMIT 1")).count() >= 2);
    }

    private static final class SequenceIds implements IdGenerator {
        private int value;
        @Override public String nextId() { return "id-" + ++value; }
    }
}

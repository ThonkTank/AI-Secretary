package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import static org.junit.Assert.*;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.data.local.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.*;
import de.thonktank.autosecretary.domain.usecase.*;
import de.thonktank.autosecretary.domain.today.StepExecutionResult;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.testing.MidnightClock;
import de.thonktank.autosecretary.testing.StepTestFixtures;
import java.time.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Actual shared SQLite transactions, including the existing step and HEAD reward ledger. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class GraphFlowRuntimePersistenceTest {
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private FlowGraphDefinitionRepository definitions;
    private FlowGraphRunRepository runs;
    private GraphFlowRuntime runtime;
    private Clock clock;
    private SaveFlowGraph save;
    private long now = 1_000;
    private final AtomicInteger nextId = new AtomicInteger();
    private final RoomTrace trace = RoomTrace.scoped();
    private final IdGenerator ids = () -> "graph-runtime-" + nextId.incrementAndGet();
    private static final LocalDate DATE = LocalDate.of(2026, 9, 11);

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        definitions = repository.graphDefinitions;
        runs = repository.graphRuns;
        clock = new Clock() {
            @Override public LocalDate today() { return DATE; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock, () -> now, ids, ComboPolicySource.defaults());
        save = app.flows.saveGraph;
        runtime = app.flows.runtime;
    }

    @After public void close() { database.close(); }

    @Test public void flowPlacementOfferStepAndAutoCollectionUseOneDayInsideTheWriter() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Ein Ablauf")
                .addStep("Start", FlowDelayPolicy.fixed(0)).edit());
        var midnight = new MidnightClock(DATE);
        Clock writerClock = new Clock() {
            @Override public LocalDate today() {
                assertTrue(database.inTransaction());
                return midnight.today();
            }
            @Override public LocalTime time() { return LocalTime.MIDNIGHT; }
        };
        var app = new ApplicationUseCaseComposition(database, writerClock, () -> now, ids,
                ComboPolicySource.defaults());
        var result = app.flows.runtime.start(candidate(task, "Start"), null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, result.status);
        var closed = repository.allOccurrences().get(0);
        assertEquals(DATE, repository.flows.flowTaskSheetPlacementsFor(Set.of(task)).get(0).displayOn);
        assertEquals(DATE, closed.scheduledOn);
        assertEquals(DATE, closed.completedOn);
        var ledger = repository.rewards.rewardBookings(closed.id);
        assertEquals(2, ledger.size());
        for (var booking : ledger) assertEquals(DATE, booking.bookedOn);
        assertEquals(DATE, result.reward.bookings.get(0).bookedOn);
    }

    @Test public void finalRecordedSetPassesItsDayToTheGraphAndCollection() {
        TaskId task = training();
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        var offer = repository.today.openOccurrences().get(0);
        var step = repository.steps.occurrenceSteps(offer.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 8);
        var last = new ApplicationUseCaseComposition(database, new MidnightClock(DATE),
                () -> now, ids, ComboPolicySource.defaults());
        assertEquals(StepExecutionResult.Status.COMPLETED,
                last.today.steps.recordRepetitionResult(step.id, 10).status);
        assertEquals(DATE, repository.today.findOccurrence(offer.id).completedOn);
        var payment = repository.rewards.findRewardBooking(run(runId).collectionKey());
        assertEquals(DATE, payment.bookedOn);
        assertEquals(payment.xpDelta, repository.rewards.xp());
    }

    @Test public void explicitCollectionUsesItsOwnDayAfterTheWait() {
        var task = save.execute(FlowEditorDraft.empty().rename("Warten")
                .addStep("Start", FlowDelayPolicy.fixed(100)).edit());
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        now += 100;
        assertTrue(runtime.activateReady());
        LocalDate paymentDay = DATE.plusDays(1);
        var app = new ApplicationUseCaseComposition(database, new MidnightClock(paymentDay),
                () -> now, ids, ComboPolicySource.defaults());
        var payment = app.flows.runtime.collect(runId).reward.bookings.get(0);
        var closed = repository.today.findOccurrence(payment.originOccurrenceId);
        assertEquals(paymentDay, closed.scheduledOn);
        assertEquals(paymentDay, payment.bookedOn);
        assertEquals(paymentDay, closed.completedOn);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, app.flows.runtime.collect(runId).status);
        assertEquals(payment.xpDelta, repository.rewards.xp());
    }

    @Test public void sheetReadsExcludeIdleDefinitionsAndFutureOffersEvenWithAnActiveRun() {
        var reader = app.today.loadDashboard;
        TaskId waiting = save.execute(FlowEditorDraft.empty().rename("Warten")
                .addStep("Start", FlowDelayPolicy.fixed(300)).edit());
        TaskId later = save.execute(FlowEditorDraft.empty().rename("Morgen")
                .addStep("Start", FlowDelayPolicy.fixed(0)).edit());
        var tomorrow = DATE.plusDays(1);
        String seed = repository.stepTemplates.templates(later).get(0).id;
        assertTrue(repository.flows.insertFlowCandidate(new FlowCandidate("later", later, seed,
                "future", tomorrow, TaskSlot.MORNING, 0, now)));
        assertTrue(repository.catalog.dashboardExtras(DATE).isEmpty());
        assertTrue(trace.measure(this::projection).flowRuns.isEmpty());
        assertTrue(trace.readSql().stream().filter(sql -> sql.contains("flow_candidates")
                || sql.contains("step_flow_runs")).allMatch(RoomTrace::isDashboardCatalog));
        assertTrue(repository.flows.actionableFlows(DATE).isEmpty());

        String runId = runtime.start(candidate(waiting, "Start"), null).runId;
        assertEquals(List.of(runId), projection().flowRuns.stream().map(run -> run.id).toList());
        assertEquals(Long.valueOf(now + 300), reader.focus(DATE).nextDeadline);
        String next = candidate(waiting, "Start");
        TaskId archived = save.execute(FlowEditorDraft.empty().rename("Archiv")
                .addStep("Start", FlowDelayPolicy.fixed(0)).edit());
        String archivedId = candidate(archived, "Start");
        repository.catalog.archiveOnce(List.of(archived));

        assertEquals(List.of(waiting), repository.catalog.dashboardExtras(DATE).stream().map(t -> t.id).toList());
        assertEquals(List.of(next), repository.flows.dueCandidates(DATE).stream().map(c -> c.id).toList());
        var dashboard = projection();
        assertEquals(List.of(runId), dashboard.flowRuns.stream().map(run -> run.id).toList());
        assertEquals(List.of(next), dashboard.flowTaskSheets.stream().flatMap(sheet -> sheet.entries.stream())
                .map(entry -> entry.targetId).toList());
        assertEquals(List.of(next), reader.agenda(DATE).items.stream().flatMap(row -> row.steps.stream())
                .map(step -> step.id).toList());
        var focus = reader.focus(DATE);
        assertEquals(Long.valueOf(now + 300), focus.nextDeadline);
        assertEquals(next, focus.first.steps.get(0).id);
        assertEquals(List.of(next, "later"), reader.agenda(tomorrow).items.stream().flatMap(row -> row.steps.stream())
                .map(step -> step.id).toList());
        assertNotNull(repository.flows.findFlowCandidate(archivedId));
        assertNotNull(repository.flows.findFlowCandidate("later"));
    }

    @Test public void onlyDueOffersCrossTheRoomBoundaryForEachProjection() {
        var task = save.execute(FlowEditorDraft.empty().rename("Plan")
                .addStep("Start", FlowDelayPolicy.fixed(0)).edit());
        String current = candidate(task, "Start");
        // Future offers for the very same owner must not travel with its current sheet.
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<1000) "
                + "INSERT INTO flow_candidates(id,taskId,seedStepId,sourceKey,scheduledOn,slot,queueOrder,createdAtEpochMillis) "
                + "SELECT 'future-'||n, ?, 'root-'||n, 'future-'||n, ?, 'MORNING', n, 0 FROM seq",
                new Object[]{task.value, DATE.plusDays(1).toString()});
        var reader = app.today.loadDashboard;
        trace.run(() -> {
            assertEquals(current, projection().flowTaskSheets.get(0).entries.get(0).targetId);
            assertEquals(current, reader.agenda(DATE).items.get(0).steps.get(0).id);
            assertEquals(current, reader.focus(DATE).first.steps.get(0).id);
        });
        var offers = trace.reads().stream().filter(q -> q.sql().contains("FROM flow_candidates")
                && !RoomTrace.isDashboardCatalog(q.sql()) && !RoomTrace.isSheetCatalog(q.sql())).toList();
        assertEquals(3, offers.size());
        for (var query : offers) try (var rows = db.query(query.query())) {
            assertEquals(1, rows.getCount());
            assertTrue(rows.moveToFirst());
            assertEquals(current, rows.getString(rows.getColumnIndexOrThrow("id")));
        }
        assertEquals(1001, repository.flows.dueCandidates(DATE.plusDays(1)).size());
    }

    @Test public void planningAndDashboardReadOnlyFlowRoots() {
        List<TaskId> tasks = new ArrayList<>();
        for (int i = 0; i < 12; i++)
            tasks.add(save.execute(FlowEditorDraft.empty().rename("Ablauf " + i)
                    .appendStep("Start " + i, FlowDelayPolicy.fixed(i))
                    .appendStep("Ende " + i, FlowDelayPolicy.fixed(0)).edit()));

        List<String> planning = readsDuring(() -> assertTrue(app.today.materializeDue.execute()));
        List<String> idle = readsDuring(() -> assertFalse(app.today.materializeDue.execute()));
        List<String> dashboard = readsDuring(() -> {
            List<FlowTaskSheet> sheets = projection().flowTaskSheets;
            assertEquals(tasks.size(), sheets.size());
            for (FlowTaskSheet sheet : sheets) {
                int i = tasks.indexOf(sheet.task.id);
                assertEquals(1, sheet.entries.size());
                var start = sheet.entries.get(0);
                assertEquals("Start " + i, start.title);
                assertEquals(i, start.waitAfter.defaultDelayMillis);
                assertEquals(sheet.task.id, start.candidateTemplate.taskId);
                assertNull(start.finalTau);
            }
        });
        assertEquals("planning / idle / dashboard", List.of(1L, 0L, 1L),
                List.of(planning, idle, dashboard).stream().map(sql -> sql.stream()
                        .filter(q -> q.contains("FROM task_steps ")).count()).toList());
        assertFalse(planning.stream().anyMatch(q -> q.contains("flow_step_waits") || q.contains("step_resource_leases")));
        for (String table : List.of("flow_step_waits", "step_resource_leases"))
            assertEquals(table, 1, dashboard.stream().filter(q -> q.contains(table)).count());
        assertEquals(2, planning.stream().filter(q -> q.startsWith("SELECT sourceKey FROM")).count());
        assertFalse(idle.stream().anyMatch(q -> q.contains("flow_step_waits") || q.startsWith("SELECT sourceKey FROM")));
    }

    @Test public void longBacklogOffersOnlyTheFirstUnusedSourcePerRootAndSlot() {
        var task = save.execute(FlowEditorDraft.empty().rename("Rückstand")
                .addStep("Start", FlowDelayPolicy.fixed(0)).edit());
        var root = repository.stepTemplates.templates(task).get(0).id;
        var first = DATE.minusDays(2000);
        String prefix = "flow:" + task.value + ":" + root + ":";
        var started = new FlowCandidate("started", task, root, prefix + first + ":MORNING",
                first, TaskSlot.MORNING, 1, now);
        assertTrue(repository.flows.insertFlowCandidate(started));
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(started.id, null).status);
        repository.catalog.insertScheduleEntries(List.of(new TaskScheduleEntry("evening", task, TaskSlot.EVENING, 1)));
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE tasks SET nextDueOn=?, cadenceAnchorOn=? WHERE id=?",
                new Object[]{first.toString(), first.toString(), task.value});
        int before = nextId.get();
        var reads = readsDuring(() -> assertTrue(app.today.materializeDue.execute()));
        assertEquals(2, nextId.get() - before);
        assertEquals(2, reads.stream().filter(q -> q.startsWith("SELECT sourceKey FROM")).count());
        var candidates = repository.flows.flowCandidates(task);
        assertEquals(List.of(prefix + first + ":EVENING", prefix + first.plusDays(1) + ":MORNING"),
                candidates.stream().map(row -> row.sourceKey).toList());
        assertEquals(DATE.plusDays(1), repository.catalog.findTask(task).calendar.nextDueOn);
        assertFalse(app.today.materializeDue.execute());
    }

    @Test public void descendantIntervalsStillRequireAnAnchorBeforePlanning() {
        var task = save.execute(FlowEditorDraft.empty().rename("Altbestand")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Folge", FlowDelayPolicy.fixed(0)).edit());
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("UPDATE tasks SET cadenceAnchorOn=NULL WHERE id=?", new Object[]{task.value});
        db.execSQL("UPDATE task_steps SET intervalDays=2 WHERE taskId=? AND position=1", new Object[]{task.value});
        var error = assertThrows(IllegalStateException.class, app.today.materializeDue::execute);
        assertTrue(error.getMessage().contains("cadence anchor"));
        assertTrue(repository.flows.flowCandidates(task).isEmpty());
        assertEquals(DATE, repository.catalog.findTask(task).calendar.nextDueOn);
    }

    @Test public void planningAndPreviewFollowEdgesEvenWithStaleActivationAndManyDescendants() {
        var task = save.execute(FlowEditorDraft.empty().rename("Kette")
                .appendStep("Start", FlowDelayPolicy.rememberLast(100))
                .appendStep("Folge", FlowDelayPolicy.fixed(0)).edit());
        var root = repository.stepTemplates.templates(task).get(0).id;
        var db = database.getOpenHelper().getWritableDatabase();
        database.runInTransaction(() -> {
            db.execSQL("UPDATE task_steps SET activationKind='SCHEDULED'");
            db.execSQL("UPDATE flow_step_waits SET lastUsedDelayMillis=300 WHERE stepId=?", new Object[]{root});
            for (int i = 0; i < 250; i++) {
                String child = "child-" + i;
                database.stepTemplates().insertTemplates(List.of(new TaskStepEntity(child, task.value, i + 2, "Teil")));
                db.execSQL("INSERT INTO flow_step_waits(stepId,mode,defaultDelayMillis) VALUES (?,'FIXED',0)",
                        new Object[]{child});
                db.execSQL("INSERT INTO step_transitions VALUES (?,?)", new Object[]{root, child});
            }
        });
        var graph = repository.transactions.inTransaction(() -> definitions.find(task));
        assertEquals(252, graph.nodes.size());
        assertEquals(graph.graph.roots(), repository.catalog.planningTemplatesFor(List.of(task)).stream()
                .map(row -> row.id).toList());
        assertTrue(app.today.materializeDue.execute());
        assertEquals(1, repository.flows.flowCandidates(task).size());
        candidate(task, "Folge");
        var entry = projection().flowTaskSheets.get(0).entries;
        assertEquals(1, entry.size());
        assertEquals(root, entry.get(0).candidateTemplate.id);
        assertEquals(300, entry.get(0).waitAfter.proposedDelayMillis());
        assertFlowAgenda();
        trace.run(() -> app.today.loadDashboard.focus(DATE));
        var reads = trace.reads();
        var roots = reads.stream().filter(q -> q.sql().contains("flow_step_waits")).toList();
        var demands = reads.stream().filter(q -> q.sql().contains("step_resource_leases")).toList();
        assertEquals(1, roots.size());
        assertEquals(2, roots.get(0).bindCount());
        assertEquals(1, demands.size());
        assertEquals(1, demands.get(0).bindCount());
        var plan = roots.get(0).plan(database);
        for (String key : List.of("id=?", "targetStepId=?", "sourceStepId=?"))
            assertTrue(plan.toString(), plan.stream().anyMatch(line -> line.contains("SEARCH ") && line.contains(key)));
    }

    @Test public void startBatchesKeepTheLastTaskBeyondTheBindLimit() {
        save.execute(FlowEditorDraft.empty().rename("Muster").appendStep("Start", FlowDelayPolicy.fixed(0)).edit());
        TaskEntity task = database.catalog().allTasks().get(0);
        List<TaskId> requested = new ArrayList<>();
        var db = database.getOpenHelper().getWritableDatabase();
        database.runInTransaction(() -> {
            for (int i = 0; i < 1000; i++) {
                task.id = "task-" + i;
                requested.add(TaskId.of(task.id));
                database.catalog().insertTask(task);
                String step = "step-" + i;
                database.stepTemplates().insertTemplates(List.of(new TaskStepEntity(step, task.id, 0, "Start")));
                db.execSQL("INSERT INTO flow_step_waits(stepId,mode,defaultDelayMillis) VALUES (?,'FIXED',?)",
                        new Object[]{step, i});
            }
        });
        var sql = readsDuring(() -> database.runInTransaction(() -> {
            var templates = repository.catalog.planningTemplatesFor(requested);
            assertEquals(1000, templates.size());
            Set<String> seeds = new HashSet<>();
            for (var template : templates) seeds.add(template.id);
            var result = repository.flows.startsFor(seeds);
            assertEquals(1000, result.size());
            for (int i = 0; i < requested.size(); i++) {
                var start = result.get("step-" + i);
                assertEquals(requested.get(i), start.template.taskId);
                assertEquals(i, start.waitAfter.defaultDelayMillis);
                assertTrue(start.terminal);
            }
        }));
        for (String table : List.of("flow_step_waits", "step_resource_leases"))
            assertEquals(table, 2, sql.stream().filter(q -> q.contains(table)).count());
    }

    @Test public void sourceLookupKeepsCompletedRunsAndPendingCandidatesAndPreservesSavedPlacement() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Einmal")
                .appendStep("Los", FlowDelayPolicy.fixed(0)).edit());
        var saved = new FlowTaskSheetPlacement("saved", task, TaskSlot.MORNING, DATE.plusDays(1), 4711);
        repository.flows.insertPlacementIfAbsent(saved);
        String started = candidate(task, "Los");
        String runId = runtime.start(started, null).runId;
        assertTrue(run(runId).collected);
        String pending = candidate(task, "Los");
        var placement = repository.flows.flowTaskSheetPlacementsFor(Set.of(task)).get(0);
        assertEquals(saved.slot, placement.slot);
        assertEquals(saved.sortOrder, repository.allOccurrences().get(0).sortOrder);
        assertEquals(saved.id, placement.id);
        assertEquals(saved.displayOn, placement.displayOn);
        assertEquals(saved.sortOrder, placement.sortOrder);
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < 1000; i++) keys.add("unused-" + i);
        keys.add("source:" + started);
        keys.add("source:" + pending);
        keys.add("source:" + started);
        assertEquals(Set.of("source:" + started, "source:" + pending),
                repository.transactions.inTransaction(() -> repository.flows.existingFlowSources(keys)));
    }

    @Test public void idleActivationSkipsIntactOffersAndTheirBlockedDescendants() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Aktiv")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Mitte", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        for (int i = 0; i < 12; i++)
            assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(candidate(task, "Start"), null).status);
        assertIdleActivation();
        var missing = repository.today.openOccurrences().get(6);
        String action = repository.steps.occurrenceSteps(missing.id).get(0).flowRunStepId;
        database.occurrences().deleteOccurrence(missing.id);
        var selected = repository.transactions.inTransaction(() -> runs.activationCandidates(now));
        assertEquals(List.of(missing.flowRunId), selected.stream().map(row -> row.run.id).toList());
        assertTrue(runtime.activateReady());
        assertEquals(12, repository.today.openOccurrences().size());
        var repaired = repository.steps.openFlowOffers(List.of(action)).get(action);
        assertNotEquals(missing.id, repaired.occurrenceId);
        assertEquals(missing.flowRunId, repository.today.findOccurrence(repaired.occurrenceId).flowRunId);
        assertIdleActivation();
    }

    @Test public void activationRejectsAmbiguousOffersEvenWithoutADueWait() {
        var task = save.execute(FlowEditorDraft.empty().rename("Doppelt")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String id = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(id, "Ende").id;
        var offer = repository.steps.openFlowOffers(List.of(action)).get(action);
        var duplicate = database.steps().occurrenceStep(offer.id);
        duplicate.id = "duplicate";
        database.steps().insertOccurrenceSteps(List.of(duplicate));
        assertThrows(IllegalStateException.class, () -> app.today.loadDashboard.agenda(DATE));
        assertThrows(IllegalStateException.class, runtime::activateReady);
        assertEquals(FlowGraphRun.State.AVAILABLE, step(id, "Ende").state);
    }

    private void assertIdleActivation() {
        var reads = readsDuring(() -> assertFalse(runtime.activateReady()));
        assertEquals(reads.toString(), 1, reads.size());
        assertTrue(reads.get(0).contains("FROM step_flow_runs"));
        assertTrue(repository.transactions.inTransaction(() -> runs.activationCandidates(now)).isEmpty());
    }

    @Test public void simultaneousForksReconcileOnceAndAllocateAsOneBatch() {
        var draft = FlowEditorDraft.empty().rename("Gemeinsamer Wecker")
                .addStep("Start", FlowDelayPolicy.fixed(100))
                .addStep("Links", FlowDelayPolicy.fixed(0))
                .addStep("Rechts", FlowDelayPolicy.fixed(0));
        var keys = draft.graph.stepIds;
        var task = save.execute(draft.withGraph(new FlowTileGraph(keys, List.of(
                new FlowTileGraph.Link(keys.get(0), keys.get(1)),
                new FlowTileGraph.Link(keys.get(0), keys.get(2))))).edit());
        for (int i = 0; i < 12; i++) runtime.start(candidate(task, "Start"), null);
        now += 100;
        var sql = readsDuring(() -> assertTrue(runtime.activateReady()));
        var open = repository.today.openOccurrences();
        assertEquals(24, open.size());
        for (var record : repository.transactions.inTransaction(runs::active)) {
            assertEquals(4, record.nextExecutionSequence);
            for (int i = 0; i < 2; i++) {
                int sequence = i + 2;
                var row = open.stream().filter(o -> o.flowRunId.equals(record.run.id)
                        && o.flowExecutionSequence == sequence).findFirst().orElseThrow();
                assertEquals(record.run.availableSteps().get(i).id,
                        repository.steps.occurrenceSteps(row.id).get(0).flowRunStepId);
            }
        }
        assertFalse(runtime.activateReady());
        // One active snapshot (four queries), one identity check, one allocation read and one key check.
        // Each run changes three steps, its header and one execution counter.
        assertReadBudget(sql, 7, 12 * 5);
    }

    @Test public void failedOfferBatchRollsBackWaitsCountersAndAllSiblings() {
        var task = save.execute(FlowEditorDraft.empty().rename("Wiederholen")
                .appendStep("Start", FlowDelayPolicy.fixed(100))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        for (int i = 0; i < 2; i++) runtime.start(candidate(task, "Start"), null);
        now += 100;
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_second_offer BEFORE INSERT ON occurrence_steps "
                + "WHEN EXISTS(SELECT 1 FROM occurrence_steps WHERE done=0) "
                + "BEGIN SELECT RAISE(ABORT, 'offer failure'); END");
        assertThrows(RuntimeException.class, runtime::activateReady);
        assertTrue(repository.today.openOccurrences().isEmpty());
        for (var record : repository.transactions.inTransaction(runs::active)) {
            assertEquals(2, record.nextExecutionSequence);
            assertEquals(FlowGraphRun.State.WAITING_TIME, record.run.steps.get(record.run.startStepId).state);
        }
        sql.execSQL("DROP TRIGGER reject_second_offer");
        assertTrue(runtime.activateReady());
        assertEquals(2, repository.today.openOccurrences().size());
        assertFalse(runtime.activateReady());
    }

    private static void assertReadBudget(List<String> queries, int dataReads, int checkedWrites) {
        // Room checks affected rows on this connection without loading any application table.
        assertEquals(checkedWrites, Collections.frequency(queries, "SELECT changes()"));
        assertEquals(dataReads + checkedWrites, queries.size());
    }

    private List<String> readsDuring(Runnable action) {
        trace.run(action);
        return trace.readSql();
    }


    @Test public void executionIdentitiesSelectTheHeaderDirectlyAndReorderingNeedsNoSnapshot() {
        TaskId task = training();
        String id = runtime.start(candidate(task, "Start"), null).runId;
        var record = repository.transactions.inTransaction(() -> runs.find(id));
        String step = step(id, "Sätze").id;
        database.runInTransaction(() -> {
            // Header, ordered steps, edges and claims. No preliminary ID query.
            assertEquals(4, readsDuring(() -> assertEquals(id, runs.findByStepId(step).run.id)).size());
            assertEquals(4, readsDuring(() -> assertEquals(id, runs.findBySourceKey(record.sourceKey).run.id)).size());
            assertEquals(1, readsDuring(() -> assertNull(runs.findByStepId("missing"))).size());
            assertReadBudget(readsDuring(() -> assertTrue(runs.reorder(id, record.queueOrder + 1, now))), 0, 1);
        });
    }

    @Test public void todayToggleSettlesTheFlowOnceEvenWhenRetriedWithFreshUseCases() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Zwei Schritte")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(runId, "Ende").id;
        OccurrenceStep offer = repository.steps.openFlowOffers(List.of(action)).get(action);

        app.today.steps.toggleStep(offer.id);
        assertTrue(run(runId).collected);
        var payment = repository.rewards.findRewardBooking(run(runId).collectionKey());
        assertNotNull(payment);
        assertTrue(payment.xpDelta > 0);
        assertEquals(payment.xpDelta, repository.rewards.xp());

        var fresh = new ApplicationUseCaseComposition(database, clock, () -> now, ids,
                ComboPolicySource.defaults());
        fresh.today.occurrences.undoOccurrence(offer.occurrenceId);
        fresh.today.steps.toggleStep(offer.id);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, fresh.flows.runtime.complete(action, null).status);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(offer.occurrenceId).state);
        assertTrue(repository.steps.findOccurrenceStep(offer.id).done);
        assertTrue(run(runId).collected);
        assertEquals(payment.xpDelta, repository.rewards.xp());
    }

    @Test public void startAndFinalActionUseTheirOwnSnapshotAndReturnTheCommittedBooking() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Zwei Schritte")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String candidate = candidate(task, "Start");
        var startReads = readsDuring(() ->
                assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(candidate, null).status));
        String id = repository.transactions.inTransaction(runs::active).get(0).run.id;
        String last = step(id, "Ende").id;
        var finalReads = readsDuring(() -> {
            var result = runtime.complete(last, null);
            assertEquals(GraphFlowRuntime.Status.CHANGED, result.status);
            assertEquals(id, result.runId);
            assertEquals(RewardReceipt.Target.HEAD, result.reward.target);
            assertEquals("flow-collection:" + id, result.reward.bookings.get(0).id);
        });
        assertTrue(run(id).collected);
        assertEquals(repository.rewards.findRewardBooking(run(id).collectionKey()).xpDelta, repository.rewards.xp());
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.complete(last, null).status);
        // Admission already holds its graph. The last action needs only its direct lookup.
        for (String table : List.of("flow_run_steps", "flow_run_edges", "flow_run_resources")) {
            String children = "FROM " + table + " WHERE runId IN";
            assertFalse(table, startReads.stream().anyMatch(q -> q.contains(children)));
            assertEquals(table, 1, finalReads.stream().filter(q -> q.contains(children)).count());
        }
        assertEquals(1, startReads.stream().filter(q -> q.startsWith("SELECT s.flowRunStepId FROM occurrence_steps")).count());
        assertFalse(startReads.stream().anyMatch(q -> q.contains("FROM repetition_results")));
        assertEquals(1, finalReads.stream().filter(q -> q.contains("FROM reward_bookings WHERE id")).count());
    }

    @Test public void missingOfferIsRebuiltFromItsFrozenStepAndPaidOnlyOnce() {
        var task = save.execute(FlowEditorDraft.empty().rename("Wiederanlauf")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String id = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(id, "Ende").id;
        var missing = repository.today.openOccurrences().get(0);
        database.occurrences().deleteOccurrence(missing.id);
        assertFlowAgenda();

        var result = runtime.complete(action, null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, result.status);
        var replacement = repository.today.findOccurrence(result.reward.bookings.get(0).originOccurrenceId);
        assertEquals(id, replacement.flowRunId);
        assertTrue(replacement.flowExecutionSequence > missing.flowExecutionSequence);
        assertEquals(OccurrenceState.COMPLETED, replacement.state);
        var completed = repository.steps.occurrenceSteps(replacement.id).get(0);
        assertEquals(action, completed.flowRunStepId);
        assertTrue(completed.done);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.complete(action, null).status);
        assertEquals(result.reward.xp, repository.rewards.xp());
    }

    @Test public void existingCollectionKeyReturnsTheOriginalReceiptWithoutPayingAgain() {
        var task = save.execute(FlowEditorDraft.empty().rename("Auszahlung")
                .appendStep("Start", FlowDelayPolicy.fixed(0)).edit());
        var paid = runtime.start(candidate(task, "Start"), null);
        var original = paid.reward.bookings.get(0);
        // Historical run metadata lags behind the durable payment.
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE step_flow_runs SET collected=0, alreadyPaidTau=0 WHERE id=?", new Object[]{paid.runId});
        var replay = runtime.collect(paid.runId);
        assertEquals(GraphFlowRuntime.Status.CHANGED, replay.status);
        assertEquals(original.id, replay.reward.bookings.get(0).id);
        assertEquals(original.originOccurrenceId, replay.reward.bookings.get(0).originOccurrenceId);
        assertEquals(original.xpDelta, repository.rewards.xp());
        assertTrue(run(paid.runId).collected);
    }

    @Test public void simultaneousDeadlinesUseOneActiveSnapshotIncludingTheStabilityPass() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wartend")
                .appendStep("Start", FlowDelayPolicy.fixed(100)).edit());
        List<String> waiting = new ArrayList<>();
        for (int i = 0; i < 30; i++) waiting.add(runtime.start(candidate(task, "Start"), null).runId);
        now += 100;
        var reads = readsDuring(() -> assertTrue(runtime.activateReady()));
        // One step and the header per completed wait.
        assertReadBudget(reads, 4, waiting.size() * 2);
        for (String id : waiting) assertTrue(run(id).collectionAvailable());
        assertIdleActivation();
    }

    @Test public void idleActivationBatchesWaitingRuns() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wartend")
                .appendStep("Start", FlowDelayPolicy.fixed(60_000L)).edit());
        int started = 0;
        for (int count : List.of(1, 10, 30)) {
            while (started < count) {
                assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(candidate(task, "Start"), null).status);
                started++;
            }
            assertIdleActivation();
        }
    }

    @Test public void savingAFlowOnlyReadsUsedOrEditedCapacitiesAndNewNames() {
        for (int i = 0; i < 50; i++)
            repository.putCapacityResource(new CapacityResource("unused-" + i, "Frei " + i, 1));
        var setup = app.flows.loadGraph;
        var draft = FlowEditorDraft.from(setup.execute(null)).rename("Start")
                .addStep("Schritt", FlowDelayPolicy.fixed(0));
        var unrelated = readsDuring(() -> save.execute(draft.edit(), "first"));
        assertTrue(unrelated.toString(), unrelated.stream().noneMatch(sql -> sql.contains("FROM capacity_resources")));

        var loaded = FlowEditorDraft.from(setup.execute(save.execute(draft.edit(), "first")));
        String step = loaded.steps.get(0).id;
        var caps = loaded.capacities.addLease("unused-0", step, step, 1)
                .updateResource("unused-1", "Anderer Name", 2);
        trace.run(() -> save.execute(loaded.withCapacities(caps).edit()));
        var queries = trace.reads().stream().filter(q -> q.sql().contains("FROM capacity_resources")).toList();
        assertEquals(2, queries.size());
        assertEquals(2, queries.get(0).bindCount());
        assertEquals(1, queries.get(1).bindCount());
        assertEquals("Anderer Name", repository.findCapacityResource("unused-1").name);
    }

    @Test public void draftSaveAndAdmissionSumBindingsAtTheSameStepAgainstLiveLimits() {
        var draft = FlowEditorDraft.empty().rename("Mehrere Bindungen")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0));
        var keys = draft.graph.stepIds;
        var caps = draft.capacities.addResource("Plätze", 2).addResource("Werkzeug", 1);
        String seats = caps.resources.get(0).key;
        String tool = caps.resources.get(1).key;
        caps = caps.addLease(seats, keys.get(0), keys.get(0), 1)
                .addLease(seats, keys.get(0), keys.get(1), 1)
                .addLease(tool, keys.get(1), keys.get(1), 1);
        var invalid = draft.withCapacities(caps.updateResource(seats, "Plätze", 1));
        assertEquals(caps.leases.get(1).key, assertThrows(FlowEditorDraft.Problem.class, invalid::edit).elementId);

        var edit = draft.withCapacities(caps).edit();
        var reads = readsDuring(() -> save.execute(edit, "create"));
        assertEquals(1, reads.stream().filter(q -> q.contains("FROM capacity_resources")).count());
        TaskId task = save.execute(edit, "create");
        var loaded = FlowEditorDraft.from(app.flows.loadGraph.execute(task));
        String resource = loaded.capacities.resources.stream().filter(r -> r.name.equals("Plätze"))
                .findFirst().orElseThrow().persistedId;
        String start = candidate(task, "Start");
        trace.run(() -> assertEquals(List.of(start), projectedStarts()));
        var lookups = trace.reads().stream().filter(q -> q.sql().contains("FROM capacity_resources")).toList();
        assertEquals(1, lookups.size());
        assertEquals(1, lookups.get(0).bindCount());

        repository.putCapacityResource(new CapacityResource(resource, "Plätze", 1));
        var stale = loaded.rename("Nicht übernehmen").edit();
        var problem = assertThrows(FlowGraphEditProblem.class, () -> save.execute(stale));
        assertEquals(stale.bindings.stream().map(b -> b.lease).filter(l -> l.resourceKey.equals(resource))
                .skip(1).findFirst().orElseThrow().key, problem.key);
        assertEquals("Mehrere Bindungen", repository.catalog.findTask(task).title);
        assertTrue(projectedStarts().isEmpty());
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(start, null).status);

        var staleCorrection = loaded.withCapacities(loaded.capacities.updateResource(resource, "Plätze", 2));
        assertEquals("conflict", assertThrows(FlowGraphEditProblem.class,
                () -> save.execute(staleCorrection.edit())).kind);
        assertEquals(1, repository.findCapacityResource(resource).capacity);
        var refreshed = FlowEditorDraft.from(app.flows.loadGraph.execute(task));
        var corrected = refreshed.withCapacities(refreshed.capacities.updateResource(resource, "Plätze", 2));
        save.execute(corrected.edit());
        assertEquals(List.of(start), projectedStarts());
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(start, null).status);
    }

    @Test public void previewsAgreeWithStartingAlternativeRootsAndOnlyImmediateActionsShowTau() {
        var draft = FlowEditorDraft.empty().rename("Alternative Starts")
                .addStep("A", FlowDelayPolicy.fixed(0)).addStep("B", FlowDelayPolicy.fixed(0))
                .appendStep("Gemeinsam", FlowDelayPolicy.fixed(0))
                .addStep("Sofort", FlowDelayPolicy.fixed(0))
                .addStep("Nachfrage", FlowDelayPolicy.rememberLast(0))
                .addStep("Warten", FlowDelayPolicy.fixed(1));
        TaskId task = save.execute(draft.edit());
        var starts = List.of(candidate(task, "A"), candidate(task, "B"), candidate(task, "Sofort"),
                candidate(task, "Nachfrage"), candidate(task, "Warten"));
        candidate(task, "Gemeinsam"); // stale offer for a non-root
        var entries = projection().flowTaskSheets.get(0).entries;
        assertEquals(starts, entries.stream().map(entry -> entry.targetId).toList());
        for (var entry : entries) {
            var result = runtime.start(entry.targetId, null);
            if (entry.title.equals("Nachfrage")) {
                assertEquals(GraphFlowRuntime.Status.DURATION_REQUIRED, result.status);
                assertNull(entry.finalTau);
            } else {
                assertEquals(GraphFlowRuntime.Status.CHANGED, result.status);
                assertEquals(entry.title.equals("Sofort"), run(result.runId).collected);
                assertEquals(run(result.runId).collected, entry.finalTau != null);
            }
        }
    }

    @Test public void reservedStartBlocksBothPreviewsWithoutLoadingItsGraphForDisplay() {
        TaskId task = training();
        var offer = repository.flows.findFlowCandidate(candidate(task, "Start"));
        var engine = new FlowGraphExecution(ids);
        repository.transactions.inTransaction(() -> {
            var definition = definitions.find(task);
            var resource = definition.leases.get(0).resourceId;
            var capacity = new FlowGraphExecution.Capacity(Map.of(resource, 1), Map.of());
            var run = engine.settle(engine.snapshot(definition, offer.seedStepId), now, capacity);
            assertEquals(FlowResourceState.RESERVED, run.leases.get(0).state);
            runs.insert(offer, run, now);
            repository.flows.deleteFlowCandidate(offer.id);
            return null;
        });
        String pending = candidate(task, "Start", TaskSlot.EVENING);
        var reads = readsDuring(() -> {
            var dashboard = projection();
            assertTrue(dashboard.flowRuns.isEmpty());
            assertTrue(dashboard.flowTaskSheets.isEmpty());
            assertTrue(app.today.loadDashboard.agenda(DATE).items.isEmpty());
        });
        assertEquals(2, reads.stream().filter(sql -> sql.contains("SUM(units)")).count());
        assertFalse(reads.stream().anyMatch(sql -> sql.contains("flow_run_edges") || sql.contains("sourceTemplateId")));
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(pending, null).status);
    }

    @Test public void repeatedStartsStayDistinctAndRecheckSharedCapacityAfterEveryCommit() {
        TaskId task = training();
        List<String> ids = new ArrayList<>();
        for (TaskSlot slot : TaskSlot.values()) ids.add(candidate(task, "Start", slot));
        for (int i = 0; i < 30; i++)
            repository.putCapacityResource(new CapacityResource("unused-" + i, "Frei " + i, 1));
        assertEquals(ids, projectedStarts());
        assertTrue(repository.transactions.inTransaction(runs::active).isEmpty());

        String chosen = ids.remove(1);
        String run = trace.measure(() -> runtime.start(chosen, null).runId);
        var queries = trace.reads();
        for (String fragment : List.of("FROM capacity_resources", "SUM(units)")) {
            var reads = queries.stream().filter(q -> q.sql().contains(fragment)).toList();
            assertFalse(fragment, reads.isEmpty());
            for (var read : reads) assertEquals(read.sql(), 1, read.bindCount());
        }
        assertTrue(projectedStarts().isEmpty());
        assertFlowAgenda();
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(ids.get(0), null).status);
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.complete(step(run, "Sätze").id, null).status);
        assertEquals(ids, projectedStarts());
        assertFlowAgenda();
    }

    private List<String> projectedStarts() {
        return projection().flowTaskSheets.stream().flatMap(sheet -> sheet.entries.stream())
                .filter(entry -> entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE)
                .map(entry -> entry.targetId).toList();
    }

    @Test public void elapsedWaitReusesItsOwnUnitWithoutBorrowingAnotherRunsUnit() {
        var draft = FlowEditorDraft.empty().rename("Zwei Durchgänge")
                .appendStep("Start", FlowDelayPolicy.fixed(100L))
                .appendStep("Weiter", FlowDelayPolicy.fixed(0));
        String first = draft.graph.stepIds.get(0);
        String next = draft.graph.stepIds.get(1);
        var capacities = draft.capacities.addResource("Maschine", 2);
        String resource = capacities.resources.get(0).key;
        capacities = capacities.addLease(resource, first, first, 1)
                .addLease(resource, next, next, 1);
        TaskId task = save.execute(draft.withCapacities(capacities)
                .releaseAfter(capacities.leases.get(0).key, true).edit());
        String earlier = runtime.start(candidate(task, "Start"), null).runId;
        now += 50;
        String later = runtime.start(candidate(task, "Start"), null).runId;
        now += 50;
        assertTrue(runtime.activateReady());
        assertEquals(FlowGraphRun.State.AVAILABLE, step(earlier, "Weiter").state);
        assertEquals(FlowGraphRun.State.WAITING_TIME, step(later, "Start").state);
        String pending = candidate(task, "Start");
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(pending, null).status);
        runtime.complete(step(earlier, "Weiter").id, null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(pending, null).status);
    }

    @Test public void laterReleaseAllowsExactlyOneEarlierWaitingRunToReserve() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Gemeinsamer Platz")
                .appendStep("Start", FlowDelayPolicy.fixed(100L))
                .appendStep("Platz nutzen", FlowDelayPolicy.fixed(100L));
        String useStep = draft.graph.stepIds.get(1);
        FlowEditorCapacities capacities = draft.capacities.addResource("Platz", 1);
        capacities = capacities.addLease(capacities.resources.get(0).key, useStep, useStep, 1);
        TaskId task = save.execute(draft.withCapacities(capacities)
                .releaseAfter(capacities.leases.get(0).key, true).edit());
        String first = runtime.start(candidate(task, "Start"), null).runId;
        String second = runtime.start(candidate(task, "Start"), null).runId;
        String third = runtime.start(candidate(task, "Start"), null).runId;

        now += 100;
        assertTrue(runtime.activateReady());
        assertEquals(FlowGraphRun.State.AVAILABLE, step(first, "Platz nutzen").state);
        var waiting = repository.transactions.inTransaction(() -> runs.activationCandidates(now));
        assertEquals(List.of(second, third), waiting.stream().map(row -> row.run.id).toList());
        assertFalse("The unselected first run still owns the unit", runtime.activateReady());
        assertEquals(FlowGraphRun.State.WAITING_RESOURCE, step(second, "Platz nutzen").state);
        assertEquals(FlowGraphRun.State.WAITING_RESOURCE, step(third, "Platz nutzen").state);
        assertFlowAgenda();
        runtime.complete(step(first, "Platz nutzen").id, null);
        repository.transactions.inTransaction(() -> runs.reorder(first, Long.MAX_VALUE, now));

        now += 100;
        assertTrue(runtime.activateReady());
        assertEquals(FlowGraphRun.State.DONE, step(first, "Platz nutzen").state);
        assertEquals(FlowGraphRun.State.AVAILABLE, step(second, "Platz nutzen").state);
        assertEquals(FlowGraphRun.State.WAITING_RESOURCE, step(third, "Platz nutzen").state);
        assertFlowAgenda();
        assertFalse(runtime.activateReady());
    }

    @Test public void deferringAnActiveFlowOfferReadsItsIdentityWithoutLoadingStepResultsOrRewards() {
        TaskId task = app.flows.saveGraph.execute(FlowEditorDraft.empty().rename("Zwei Schritte")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String run = runtime.start(candidate(task, "Start"), null).runId;
        String stepId = step(run, "Ende").id;
        String sheet = app.today.loadDashboard.execute(DATE).flowTaskSheets.get(0).placement.id;

        trace.run(() -> assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet, stepId)));
        List<String> sql = trace.reads().stream().map(query -> query.sql().toLowerCase(Locale.ROOT)).toList();
        assertNoRunSnapshots(sql);
        assertTrue(sql.toString(), sql.stream().anyMatch(query -> query.startsWith("select s.flowrunstepid from occurrence_steps")));
        assertFalse(sql.toString(), sql.stream().anyMatch(query -> query.contains("repetition_results")
                || query.contains("reward_bookings") || query.contains("combo_progress")
                || query.startsWith("select s.* from occurrence_steps")));
    }

    @Test public void openOffersAndRunRewardsReturnSameQueryAndRowCountsWithArchivedHistory() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Zwei Schritte")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String archived = runtime.start(candidate(task, "Start"), null).runId;
        runtime.complete(step(archived, "Ende").id, null);
        String active = runtime.start(candidate(task, "Start"), null).runId;
        var available = step(active, "Ende");
        String owner = ComboProgress.stepOwner(step(active, "Start").source.id);
        int[] baseline = readBudget(active, available.id, owner);

        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<1000) "
                + "INSERT INTO occurrences(id,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,sourceKey,flowRunId,flowExecutionSequence) "
                + "SELECT 'old-o-'||i,?,'2020-01-01','COMPLETED',0,'2020-01-01','MORNING','FLOW_STEP','fixture-'||i,?,i+100 FROM n",
                new Object[]{task.value, archived});
        sql.execSQL("INSERT INTO reward_bookings(id,transactionId,occurrenceId,effectiveOccurrenceId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn) "
                + "SELECT 'old-r-'||id,'old-t-'||id,id,id,?,'STEP_EARNED','VESSEL',1,0,'2020-01-01' "
                + "FROM occurrences WHERE id LIKE 'old-o-%'", new Object[]{owner});

        assertArrayEquals(baseline, readBudget(active, available.id, owner));
    }

    private int[] readBudget(String runId, String offeredStep, String rewardOwner) {
        trace.run(() -> {
            assertFalse(runtime.activateReady());
            assertTrue(projection().flowTaskSheets.stream().flatMap(sheet -> sheet.entries.stream())
                    .anyMatch(entry -> entry.targetId.equals(offeredStep)));
            assertTrue(repository.rewards.vesselXpForFlowStep(runId, rewardOwner) > 0);
        });
        var queries = trace.reads();
        assertTrue(queries.stream().anyMatch(query -> query.sql().contains("s.flowRunStepId IN")));
        assertTrue(queries.stream().anyMatch(query -> query.sql().contains("SUM(xpDelta)")));
        int returnedRows = 0;
        var sql = database.getOpenHelper().getReadableDatabase();
        for (var query : queries) try (var cursor = sql.query(query.query())) {
            returnedRows += cursor.getCount();
        }
        for (var query : queries) if (query.sql().contains("SUM(xpDelta)")) {
            var plan = query.plan(database);
            assertTrue(plan.toString(), plan.toString().contains("index_occurrences_flowRunId"));
            assertTrue(plan.toString(), plan.toString().contains("index_reward_bookings_effectiveOccurrenceId"));
        }
        return new int[]{queries.size(), returnedRows};
    }

    @Test public void resizedStackRoundTripsAndReleasesOnlyTheDisplayedSuccessor() {
        for (boolean narrow : List.of(false, true)) {
            FlowEditorDraft draft = FlowEditorDraft.empty().rename("Stapel " + narrow);
            for (String name : List.of("A", "B", "D", "C"))
                draft = draft.appendStep(name, FlowDelayPolicy.fixed(name.equals("B") ? 100 : 0));
            List<String> keys = draft.graph.stepIds;
            FlowTileGraph graph = draft.graph.place(keys.get(3), keys.get(1), FlowTileGraph.Placement.RIGHT, false);
            if (narrow) graph = graph.after(keys.get(2), List.of(keys.get(1)));
            TaskId task = save.execute(draft.withGraph(graph).edit());
            FlowEditorDraft loaded = FlowEditorDraft.from(app.flows.loadGraph.execute(task));
            String d = loaded.steps.stream().filter(s -> s.text.equals("D")).findFirst().orElseThrow().id;
            assertEquals(narrow ? 1 : 2, loaded.graph.predecessors(d).size());
            String id = runtime.start(candidate(task, "A"), null).runId;
            assertEquals(Set.of("B", "C"), new HashSet<>(run(id).availableSteps().stream()
                    .map(s -> s.source.title).toList()));
            runtime.complete(step(id, "B").id, null);
            assertEquals(List.of("C"), run(id).availableSteps().stream().map(s -> s.source.title).toList());
            now += 100; runtime.activateReady();
            assertEquals(narrow, run(id).availableSteps().stream().anyMatch(s -> s.source.title.equals("D")));
            runtime.complete(step(id, "C").id, null);
            assertTrue(run(id).availableSteps().stream().anyMatch(s -> s.source.title.equals("D")));
            runtime.complete(step(id, "D").id, null);
            assertTrue(run(id).collected);
        }
    }

    @Test public void nativeProjectionPreservesStepComboAndMovesCollectionToHeader() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wäsche")
                .addStep("Buntwäsche", FlowDelayPolicy.fixed(100)).edit());
        String candidateId = candidate(task, "Buntwäsche");
        FlowTaskSheet initial = projection().flowTaskSheets.get(0);
        assertNull(initial.entries.get(0).finalTau);
        String template = initial.entries.get(0).candidateTemplate.id;
        ComboProgress combo = new ComboProgress(ComboProgress.stepOwner(template), task,
                ComboProgress.Kind.STEP, 6, DATE);
        repository.rewards.putCombo(combo);
        var mapper =
                de.thonktank.autosecretary.presentation.DashboardTexts.projection(
                        new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(ApplicationProvider.getApplicationContext()));
        Dashboard before = projection();
        var candidateModel = mapper.mapOverview(before, DATE).openTasks.get(0).detail;
        assertEquals(3, candidateModel.steps.get(0).grainLevel);
        assertEquals(template, candidateModel.steps.get(0).noteTargetId);
        assertEquals(0, candidateModel.steps.get(0).reward.resultXp);
        assertTrue(candidateModel.chains.isEmpty());
        String runId = runtime.start(candidateId, null).runId;
        assertTrue(projection().flowTaskSheets.isEmpty());
        now += 100; runtime.activateReady();
        Dashboard after = projection();
        var ready = mapper.mapOverview(after, DATE).openTasks.get(0).detail;
        assertNotNull(ready); assertTrue(ready.steps.isEmpty()); assertEquals(1, ready.chains.size());
        assertEquals(runId, ready.chains.get(0).runId); assertTrue(ready.chains.get(0).vessel.ready);
        assertEquals(0, repository.rewards.xp());
        runtime.collect(runId); int paid = repository.rewards.xp();
        runtime.collect(runId); assertEquals(paid, repository.rewards.xp()); assertTrue(projection().flowTaskSheets.isEmpty());
    }

    @Test public void postponingOneReadyRunKeepsItsSiblingCollectable() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wäsche")
                .addStep("Start", FlowDelayPolicy.fixed(100)).edit());
        String first = runtime.start(candidate(task, "Start"), null).runId;
        String second = runtime.start(candidate(task, "Start"), null).runId;
        now += 100;
        runtime.activateReady();
        var mapper = de.thonktank.autosecretary.presentation.DashboardTexts.projection((key, args) -> "Text");
        var dashboard = app.today.loadDashboard.execute(DATE);
        var details = mapper.mapOverview(dashboard, DATE).openTasks.get(0).detail;
        assertEquals(Set.of(first, second), new HashSet<>(details.steps.stream()
                .map(step -> step.activeAction.stepId).toList()));
        String sheetId = dashboard.flowTaskSheets.get(0).placement.id;
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.FLOW_TASK_SHEET, sheetId, second));
        var today = mapper.mapOverview(app.today.loadDashboard.execute(DATE), DATE);
        assertEquals(List.of(first), today.openTasks.get(0).detail.chains.stream().map(run -> run.runId).toList());
        assertEquals(2, today.execution(today.openTasks.get(0).key(), TaskListScope.ALL).detail.steps.size());
        assertTrue(runtime.collect(first).reward.xp > 0);
        assertTrue(mapper.mapOverview(app.today.loadDashboard.execute(DATE), DATE).openTasks.isEmpty());
        LocalDate tomorrow = DATE.plusDays(1);
        var resumed = mapper.mapOverview(app.today.loadDashboard.execute(tomorrow), tomorrow);
        assertEquals(second, resumed.openTasks.get(0).detail.chains.get(0).runId);
        assertTrue(runtime.collect(second).reward.xp > 0);
    }

    @Test public void oneStepCollectsThroughTheRealLedgerOnceAndLeavesNoOpenExecution() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Ein Ablauf").addStep("Beginnen", FlowDelayPolicy.fixed(0)).edit());
        String candidate = candidate(task, "Beginnen");
        assertEquals(Long.valueOf(10), projection().flowTaskSheets.get(0).entries.get(0).finalTau);
        GraphFlowRuntime.Result first = runtime.start(candidate, null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, first.status);
        assertEquals(RewardReceipt.Target.HEAD, first.reward.target);
        assertTrue(first.reward.xp > 0);
        int paid = repository.rewards.xp();
        assertEquals(first.reward.xp, paid);
        assertTrue(run(first.runId).collected);
        assertTrue(repository.today.openOccurrences().isEmpty());
        assertTrue(repository.flows.flowCandidates(task).isEmpty());
        assertEquals(GraphFlowRuntime.Status.NOT_FOUND, runtime.start(candidate, null).status);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.collect(first.runId).status);
        assertEquals(paid, repository.rewards.xp());
    }

    @Test public void olderRenameRetainsRuntimeChoiceAndExplicitConfigurationChangesResetIt() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Original")
                .appendStep("Start", FlowDelayPolicy.rememberLast(60_000L)).edit());
        LoadFlowGraph reader = app.flows.loadGraph;
        FlowEditorDraft oldEditor = FlowEditorDraft.from(reader.execute(task));
        String stepId = oldEditor.steps.get(0).id;
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(candidate(task, "Start"), 120_000L).status);
        String secondCandidate = candidate(task, "Start");
        assertEquals(120_000L, nextStartWait().proposedDelayMillis());

        save.execute(oldEditor.rename("Neuer Titel").edit());
        assertEquals(120_000L, nextStartWait().proposedDelayMillis());

        FlowEditorDraft renamed = FlowEditorDraft.from(reader.execute(task));
        save.execute(renamed.editStep(stepId, "Start", FlowDelayPolicy.rememberLast(180_000L)).edit());
        assertEquals(180_000L, nextStartWait().proposedDelayMillis());
        assertNull(nextStartWait().lastUsedDelayMillis);
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(secondCandidate, 240_000L).status);
        candidate(task, "Start");
        assertEquals(240_000L, nextStartWait().proposedDelayMillis());

        FlowEditorDraft edited = FlowEditorDraft.from(reader.execute(task));
        save.execute(edited.editStep(stepId, "Start", FlowDelayPolicy.fixed(180_000L)).edit());
        assertEquals(FlowDelayPolicy.fixed(180_000L), nextStartWait());
    }

    private FlowDelayPolicy nextStartWait() {
        return projection().flowTaskSheets.stream().flatMap(sheet -> sheet.entries.stream())
                .filter(entry -> entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE)
                .findFirst().orElseThrow().waitAfter;
    }

    @Test public void rememberingDurationUpdatesOnlyTheStillMatchingTemplateWait() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wartezeit")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Warten", FlowDelayPolicy.rememberLast(100)).edit());
        String first = runtime.start(candidate(task, "Start"), null).runId;
        String next = runtime.start(candidate(task, "Start"), null).runId;
        var wait = step(first, "Warten");
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER keep_waits BEFORE DELETE ON flow_step_waits "
                + "BEGIN SELECT RAISE(ABORT,'remembering a wait replaced a graph'); END");
        sql.execSQL("CREATE TRIGGER keep_other_waits BEFORE UPDATE ON flow_step_waits "
                + "WHEN OLD.mode='FIXED' BEGIN SELECT RAISE(ABORT,'unrelated wait changed'); END");
        runtime.complete(wait.id, 200L);
        assertEquals(Long.valueOf(200), repository.transactions.inTransaction(() -> definitions.find(task))
                .nodes.get(wait.source.id).waitAfter.lastUsedDelayMillis);
        sql.execSQL("UPDATE flow_step_waits SET defaultDelayMillis=300,lastUsedDelayMillis=350 WHERE stepId=?",
                new Object[]{wait.source.id});
        runtime.complete(step(next, "Warten").id, 250L);
        var retained = repository.transactions.inTransaction(() -> definitions.find(task))
                .nodes.get(wait.source.id).waitAfter;
        assertEquals(300L, retained.defaultDelayMillis);
        assertEquals(Long.valueOf(350), retained.lastUsedDelayMillis);
    }

    @Test public void cancelledDurationQuestionCreatesNoRunOccurrenceClaimOrReward() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Nachfragen").addStep("Start", FlowDelayPolicy.rememberLast(100)).edit());
        String candidate = candidate(task, "Start");
        assertEquals(GraphFlowRuntime.Status.DURATION_REQUIRED, runtime.start(candidate, null).status);
        assertTrue(repository.transactions.inTransaction(runs::active).isEmpty());
        assertTrue(repository.allOccurrences().isEmpty());
        assertEquals(0, repository.rewards.xp());
        assertNotNull(repository.flows.findFlowCandidate(candidate));
        GraphFlowRuntime.Result started = runtime.start(candidate, 200L);
        assertEquals(Long.valueOf(now + 200), runtime.nextReadyAtEpochMillis());
        assertEquals(Long.valueOf(200), repository.transactions.inTransaction(() -> definitions.find(task))
                .nodes.values().iterator().next().waitAfter.lastUsedDelayMillis);
        assertEquals(0, repository.rewards.xp());
        now += 200;
        assertTrue(runtime.activateReady());
        assertTrue(run(started.runId).collectionAvailable());
        assertTrue(repository.today.openOccurrences().isEmpty());
        assertEquals(RewardReceipt.Target.HEAD, runtime.collect(started.runId).reward.target);
        assertFalse(runtime.activateReady());
    }

    @Test public void unequalParallelBranchesHaveSeparateOccurrencesAndOnlyTheirJoinWaitsForBoth() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Parallel");
        for (String title : List.of("Start", "Kurz", "Lang", "Ende"))
            draft = draft.addStep(title, FlowDelayPolicy.fixed(title.equals("Kurz") ? 100 : title.equals("Lang") ? 300 : 0));
        List<String> keys = draft.graph.stepIds;
        draft = draft.withGraph(new FlowTileGraph(keys, List.of(new FlowTileGraph.Link(keys.get(0), keys.get(1)),
                new FlowTileGraph.Link(keys.get(0), keys.get(2)), new FlowTileGraph.Link(keys.get(1), keys.get(3)),
                new FlowTileGraph.Link(keys.get(2), keys.get(3)))));
        TaskId task = save.execute(draft.edit());
        String id = runtime.start(candidate(task, "Start"), null).runId;
        assertEquals(2, run(id).availableSteps().size());
        assertEquals(2, repository.today.openOccurrences().size());
        Dashboard available = projection();
        assertEquals(1, available.flowTaskSheets.size());
        assertEquals(2, available.flowTaskSheets.get(0).entries.size());
        assertEquals(Set.of(step(id, "Kurz").id, step(id, "Lang").id), new HashSet<>(
                available.flowTaskSheets.get(0).entries.stream().map(entry -> entry.targetId).toList()));
        assertFlowAgenda();
        assertEquals(RewardReceipt.Target.NONE, runtime.complete(step(id, "Kurz").id, null).reward.target);
        assertFlowAgenda();
        assertEquals(RewardReceipt.Target.NONE, runtime.complete(step(id, "Lang").id, null).reward.target);
        assertFlowAgenda();
        assertTrue(repository.today.openOccurrences().isEmpty());
        assertTrue(projection().flowTaskSheets.isEmpty());
        assertEquals(2, projection().flowRuns.get(0).steps.stream()
                .filter(step -> step.state == FlowGraphRun.State.WAITING_TIME).count());
        now += 100;
        runtime.activateReady();
        assertTrue(run(id).availableSteps().isEmpty());
        assertTrue(runtime.adjustWait(id, step(id, "Lang").waitId(), now + 500));
        assertEquals(FlowGraphRun.State.DONE, step(id, "Kurz").state);
        now += 500;
        runtime.activateReady();
        assertEquals("Ende", run(id).availableSteps().get(0).source.title);
        GraphFlowRuntime.Result collected = runtime.complete(step(id, "Ende").id, null);
        assertEquals(RewardReceipt.Target.HEAD, collected.reward.target);
        assertEquals(collected.reward.xp, repository.rewards.xp());
        assertTrue(repository.today.openOccurrences().isEmpty());
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.complete(step(id, "Ende").id, null).status);
        assertEquals(collected.reward.xp, repository.rewards.xp());
    }

    @Test public void laundryReservesThreeDryingPlacesButOnlyOneMachine() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Wäsche");
        for (String title : List.of("Bunt", "Weiß", "Handtücher", "Bett"))
            draft = draft.addStep(title, FlowDelayPolicy.fixed(100));
        draft = draft.addStep("Aufhängen", FlowDelayPolicy.fixed(1_000));
        draft = draft.addStep("Abhängen", FlowDelayPolicy.fixed(0));
        draft = draft.addStep("Wegräumen", FlowDelayPolicy.fixed(0));
        List<String> keys = draft.graph.stepIds;
        draft = draft.withGraph(draft.graph.join(keys.subList(0, 4), keys.get(4))
                .join(List.of(keys.get(4)), keys.get(5)).join(List.of(keys.get(5)), keys.get(6)));
        FlowEditorCapacities capacities = draft.capacities.addResource("Waschmaschine", 1).addResource("Wäscheständer", 3);
        List<String> machineLeases = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            capacities = capacities.addLease(capacities.resources.get(0).key, keys.get(i), keys.get(i), 1);
            machineLeases.add(capacities.leases.get(capacities.leases.size() - 1).key);
            capacities = capacities.addLease(capacities.resources.get(1).key, keys.get(i), keys.get(5), 1);
        }
        draft = draft.withCapacities(capacities);
        for (String lease : machineLeases) draft = draft.releaseAfter(lease, true);
        TaskId task = save.execute(draft.edit());
        String first = runtime.start(candidate(task, "Bunt"), null).runId;
        assertEquals(4, run(first).steps.size()); // Other roots are alternatives, not prerequisites.
        String secondCandidate = candidate(task, "Weiß");
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(secondCandidate, null).status);
        now += 100; runtime.activateReady();
        String second = runtime.start(secondCandidate, null).runId;
        now += 100; runtime.activateReady();
        String third = runtime.start(candidate(task, "Handtücher"), null).runId;
        String fourth = candidate(task, "Bett");
        now += 100; runtime.activateReady();
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(fourth, null).status);
        assertEquals(3, repository.transactions.inTransaction(runs::active).size());
        for (String id : List.of(first, second, third)) runtime.complete(step(id, "Aufhängen").id, null);
        now += 1_000; runtime.activateReady();
        assertEquals(GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE, runtime.start(fourth, null).status);
        runtime.complete(step(first, "Abhängen").id, null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(fourth, null).status);
    }

    @Test public void competingStartsRespectCapacityEvenAfterTheCapacityIsReduced() throws Exception {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Trocknen");
        List<String> loads = List.of("Bunt", "Weiß", "Bett", "Bad", "Küche", "Sport");
        for (String load : loads) draft = draft.addStep(load, FlowDelayPolicy.fixed(0));
        draft = draft.addStep("Abhängen", FlowDelayPolicy.fixed(0));
        List<String> starts = draft.graph.stepIds.subList(0, loads.size());
        String finish = draft.graph.stepIds.get(loads.size());
        FlowEditorCapacities capacities = draft.capacities.addResource("Ständer", 3);
        for (String start : starts)
            capacities = capacities.addLease(capacities.resources.get(0).key, start, finish, 1);
        TaskId task = save.execute(draft.withGraph(draft.graph.join(starts, finish)).withCapacities(capacities).edit());
        List<String> candidates = new ArrayList<>();
        for (String load : loads) candidates.add(candidate(task, load));

        List<GraphFlowRuntime.Result> attempts = compete(candidates.size(), i -> runtime.start(candidates.get(i), null));
        assertEquals(3, attempts.stream().filter(r -> r.status == GraphFlowRuntime.Status.CHANGED).count());
        assertEquals(3, attempts.stream().filter(r -> r.status == GraphFlowRuntime.Status.CAPACITY_UNAVAILABLE).count());
        var active = repository.transactions.inTransaction(runs::active);
        assertEquals(3, active.size());
        CapacityResource rack = repository.capacities.capacityResources().get(0);
        repository.putCapacityResource(new CapacityResource(rack.id, rack.name, 1));
        String pending = repository.flows.flowCandidates(task).get(0).id;
        assertEquals(StartFlowCandidateResult.Status.CAPACITY_CHANGED,
                new StartFlowCandidate(runtime).execute(pending, null).status);
        runtime.activateReady();
        assertEquals(Long.valueOf(3), repository.transactions.inTransaction(() ->
                runs.consumingUnitsFor(Set.of(rack.id))).get(rack.id));
        for (FlowGraphRunRecord record : active)
            runtime.complete(step(record.run.id, "Abhängen").id, null);
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.start(pending, null).status);
    }

    @Test public void concurrentRetriesConsumeOneCandidateAndPayTheLastBranchesOnce() throws Exception {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Parallel")
                .addStep("Start", FlowDelayPolicy.fixed(0)).addStep("A", FlowDelayPolicy.fixed(0))
                .addStep("B", FlowDelayPolicy.fixed(0));
        List<String> keys = draft.graph.stepIds;
        TaskId task = save.execute(draft.withGraph(new FlowTileGraph(keys, List.of(
                new FlowTileGraph.Link(keys.get(0), keys.get(1)), new FlowTileGraph.Link(keys.get(0), keys.get(2))))).edit());
        String offer = candidate(task, "Start");

        var started = compete(4, i -> runtime.start(offer, null));
        assertEquals(1, started.stream().filter(r -> r.status == GraphFlowRuntime.Status.CHANGED).count());
        assertEquals(3, started.stream().filter(r -> r.status == GraphFlowRuntime.Status.NOT_FOUND).count());
        var active = repository.transactions.inTransaction(runs::active);
        assertEquals(1, active.size());
        String id = active.get(0).run.id;
        String a = step(id, "A").id;
        String b = step(id, "B").id;
        var completed = compete(4, i -> runtime.complete(i % 2 == 0 ? a : b, null));

        assertEquals(2, completed.stream().filter(r -> r.status == GraphFlowRuntime.Status.CHANGED).count());
        assertEquals(2, completed.stream().filter(r -> r.status == GraphFlowRuntime.Status.UNCHANGED).count());
        assertSingleCollection(id, completed);
    }

    @Test public void competingCollectionsAfterRuntimeRecreationCreditTheTrailingWaitOnce() throws Exception {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Wartezeit")
                .appendStep("Start", FlowDelayPolicy.fixed(100)).edit());
        String id = runtime.start(candidate(task, "Start"), null).runId;
        now += 100;
        var recreated = new ApplicationUseCaseComposition(database, clock, () -> now, ids,
                ComboPolicySource.defaults()).flows.runtime;
        assertTrue(recreated.activateReady());
        assertTrue(run(id).collectionAvailable());
        assertEquals(0, repository.rewards.xp());

        var attempts = compete(4, i -> recreated.collect(id));
        assertEquals(1, attempts.stream().filter(r -> r.status == GraphFlowRuntime.Status.CHANGED).count());
        assertEquals(3, attempts.stream().filter(r -> r.status == GraphFlowRuntime.Status.UNCHANGED).count());
        assertSingleCollection(id, attempts);
    }

    private void assertSingleCollection(String runId, List<GraphFlowRuntime.Result> results) {
        var paid = results.stream().filter(r -> r.reward.target == RewardReceipt.Target.HEAD).toList();
        assertEquals(1, paid.size());
        assertTrue(paid.get(0).reward.xp > 0);
        assertEquals(paid.get(0).reward.xp, repository.rewards.xp());
        FlowGraphRun run = run(runId);
        assertTrue(run.collected);
        assertNotNull(repository.rewards.findRewardBooking(run.collectionKey()));
    }

    private static <T> List<T> compete(int count, IntFunction<T> action) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                int index = i;
                futures.add(workers.submit(() -> {
                    ready.countDown();
                    start.await();
                    return action.apply(index);
                }));
            }
            assertTrue("Workers did not reach the start barrier", ready.await(30, TimeUnit.SECONDS));
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> result : futures) results.add(result.get(30, TimeUnit.SECONDS));
            return results;
        } finally {
            start.countDown();
            workers.shutdownNow();
            assertTrue("Workers did not finish their transactions", workers.awaitTermination(30, TimeUnit.SECONDS));
        }
    }

    @Test public void admissionUsesTheCurrentRootsAndTheirLatestWaits() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Aufnahme")
                .addStep("Zuerst", FlowDelayPolicy.fixed(0)).addStep("Später", FlowDelayPolicy.fixed(0)).edit());
        String first = candidate(task, "Zuerst");
        String second = candidate(task, "Später");
        FlowEditorDraft loaded = FlowEditorDraft.from(app.flows.loadGraph.execute(task));
        List<String> keys = loaded.graph.stepIds;
        save.execute(loaded.withGraph(loaded.graph.join(List.of(keys.get(0)), keys.get(1)))
                .editStep(keys.get(0), "Zuerst", FlowDelayPolicy.rememberLast(100)).edit());
        StartFlowCandidate admission = new StartFlowCandidate(runtime);
        FlowCandidate offered = repository.flows.findFlowCandidate(first);
        assertEquals(StartFlowCandidateResult.Status.NOT_FOUND, admission.execute(second, null).status);
        assertEquals(StartFlowCandidateResult.Status.DURATION_REQUIRED, admission.execute(first, null).status);
        assertTrue(repository.transactions.inTransaction(runs::active).isEmpty());
        var started = admission.execute(first, 200L);
        assertEquals(StartFlowCandidateResult.Status.STARTED, started.status);
        assertEquals(StartFlowCandidateResult.Status.NOT_FOUND, admission.execute(first, 200L).status);
        // A stale offer with an already admitted source must never create a second run.
        assertTrue(repository.flows.insertFlowCandidate(offered));
        assertEquals(StartFlowCandidateResult.Status.STALE_CANDIDATE, admission.execute(first, 200L).status);
        assertEquals(List.of(started.runId), repository.transactions.inTransaction(runs::active)
                .stream().map(record -> record.run.id).toList());
    }

    @Test public void collectingAZeroRewardRunSkipsTheLedgerBooking() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Ohne Ertrag")
                .appendStep("Start", FlowDelayPolicy.fixed(100)).edit());
        FlowCandidate offer = repository.flows.findFlowCandidate(candidate(task, "Start"));
        // Supply zero earned Tau at the reducer boundary and persist the waiting run in Room.
        FlowGraphExecution engine = new FlowGraphExecution(ids);
        var capacity = new FlowGraphExecution.Capacity(Map.of(), Map.of());
        FlowGraphRun waiting = repository.transactions.inTransaction(() -> {
            FlowGraphRun ready = engine.settle(engine.snapshot(definitions.find(task), offer.seedStepId), now, capacity);
            FlowGraphRun run = engine.complete(ready, ready.startStepId, null, 0, now, capacity).run;
            runs.insert(offer, run, now);
            repository.flows.deleteFlowCandidate(offer.id);
            return run;
        });
        now += 100;
        assertTrue(runtime.activateReady());
        var result = runtime.collect(waiting.id);
        assertEquals(GraphFlowRuntime.Status.CHANGED, result.status);
        assertEquals(RewardReceipt.Target.NONE, result.reward.target);
        assertTrue(run(waiting.id).collected);
        assertNull(repository.rewards.findRewardBooking(waiting.collectionKey()));
        assertEquals(0, repository.rewards.xp());
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.collect(waiting.id).status);
    }

    @Test public void failedFinalBookingRollsBackTheWholeStartAndCanBeRetried() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Atomar")
                .addStep("Start", FlowDelayPolicy.fixed(0));
        String root = draft.graph.stepIds.get(0);
        FlowEditorCapacities capacities = draft.capacities.addResource("Platz", 1);
        draft = draft.withCapacities(capacities.addLease(capacities.resources.get(0).key, root, root, 1));
        TaskId task = save.execute(draft.edit());
        String candidate = candidate(task, "Start");
        rejectHeadBooking();
        assertThrows(RuntimeException.class, () -> runtime.start(candidate, null));
        assertEquals(0, repository.rewards.xp());
        assertTrue(repository.allOccurrences().isEmpty());
        assertTrue(repository.transactions.inTransaction(runs::active).isEmpty());
        assertTrue(database.rewards().allCombos().stream().allMatch(combo -> combo.points == 0));
        assertNotNull(repository.flows.findFlowCandidate(candidate));
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_graph_head");
        assertEquals(RewardReceipt.Target.HEAD, runtime.start(candidate, null).reward.target);
    }

    @Test public void elapsedDryingWaitCanHideItsOfferAgainWithoutLosingTheRackOrActionIdentity() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Trocknen")
                .addStep("Aufhängen", FlowDelayPolicy.fixed(100))
                .addStep("Abhängen", FlowDelayPolicy.fixed(0));
        String first = draft.graph.stepIds.get(0), last = draft.graph.stepIds.get(1);
        draft = draft.withGraph(draft.graph.join(List.of(first), last));
        FlowEditorCapacities capacity = draft.capacities.addResource("Ständer", 1);
        draft = draft.withCapacities(capacity.addLease(capacity.resources.get(0).key, first, last, 1));
        TaskId task = save.execute(draft.edit());
        String id = runtime.start(candidate(task, "Aufhängen"), null).runId;
        now += 100; runtime.activateReady();
        String actionId = step(id, "Abhängen").id;
        String occurrenceId = repository.today.openOccurrences().get(0).id;
        assertTrue(run(id).canAdjustWait(step(id, "Aufhängen").id));
        assertTrue(runtime.adjustWait(id, step(id, "Aufhängen").waitId(), now + 500));
        assertTrue(projection().flowTaskSheets.isEmpty());
        assertEquals(FlowResourceState.ACTIVE, run(id).leases.get(0).state);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.complete(actionId, null).status);
        assertEquals(0, repository.rewards.xp());
        now += 500; runtime.activateReady();
        assertEquals(actionId, run(id).availableSteps().get(0).id);
        assertEquals(occurrenceId, repository.today.openOccurrences().get(0).id);
        runtime.complete(actionId, null);
        assertFalse(runtime.adjustWait(id, step(id, "Aufhängen").waitId(), now + 500));
    }

    @Test public void elapsedWaitCannotReclaimCapacityAlreadyTakenByAnotherChain() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Kapazität")
                .addStep("Start", FlowDelayPolicy.fixed(100))
                .addStep("Ende", FlowDelayPolicy.fixed(0));
        String first = draft.graph.stepIds.get(0), last = draft.graph.stepIds.get(1);
        draft = draft.withGraph(draft.graph.join(List.of(first), last));
        FlowEditorCapacities capacity = draft.capacities.addResource("Platz", 1);
        capacity = capacity.addLease(capacity.resources.get(0).key, first, first, 1);
        draft = draft.withCapacities(capacity).releaseAfter(capacity.leases.get(0).key, true);
        TaskId task = save.execute(draft.edit());
        String id = runtime.start(candidate(task, "Start"), null).runId;
        now += 100; runtime.activateReady();
        String other = runtime.start(candidate(task, "Start"), null).runId;
        assertNotEquals(id, other);
        assertThrows(IllegalArgumentException.class,
                () -> runtime.adjustWait(id, step(id, "Start").waitId(), now + 500));
        assertEquals(FlowGraphRun.State.AVAILABLE, step(id, "Ende").state);
        now += 100; runtime.activateReady();
        assertTrue(runtime.adjustWait(id, step(id, "Start").waitId(), now + 500));
        assertEquals(FlowResourceState.ACTIVE, run(id).leases.get(0).state);
    }

    @Test public void completingAnOfferRemovesOnlyTheTimerOfItsRuntimeStep() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Zwei Durchläufe")
                .appendStep("Start", FlowDelayPolicy.fixed(0)).appendStep("Ende", FlowDelayPolicy.fixed(0));
        TaskId task = save.execute(draft.edit());
        String firstRun = runtime.start(candidate(task, "Start"), null).runId;
        String secondRun = runtime.start(candidate(task, "Start"), null).runId;
        String firstRuntimeStep = step(firstRun, "Ende").id;
        String secondRuntimeStep = step(secondRun, "Ende").id;
        var offers = repository.steps.openFlowOffers(List.of(firstRuntimeStep, secondRuntimeStep));
        var store = new de.thonktank.autosecretary.timer.RoomTimerSessionStore(database);
        int notificationId = 100;
        for (String runtimeId : List.of(firstRuntimeStep, secondRuntimeStep)) {
            String occurrenceStep = offers.get(runtimeId).id;
            assertTrue(store.canStartForStep(occurrenceStep));
            database.timers().put(new de.thonktank.autosecretary.data.local.TimerSessionEntity(
                    "timer:" + runtimeId, occurrenceStep, "Ende", "DURATION", "RUNNING",
                    1, 1000, now + 1000, now + 1000, notificationId++, false, 7));
        }
        assertEquals(GraphFlowRuntime.Status.NOT_FOUND, runtime.complete(offers.get(firstRuntimeStep).id, null).status);
        assertNotNull(database.timers().find("timer:" + firstRuntimeStep));
        assertEquals(GraphFlowRuntime.Status.CHANGED, runtime.complete(firstRuntimeStep, null).status);
        assertNull(database.timers().find("timer:" + firstRuntimeStep));
        assertNotNull(database.timers().find("timer:" + secondRuntimeStep));
        assertFalse(store.canStartForStep(offers.get(firstRuntimeStep).id));
        assertTrue(store.canStartForStep(offers.get(secondRuntimeStep).id));
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE step_flow_runs SET cancelled=1 WHERE id=?", new Object[]{secondRun});
        assertFalse(store.canStartForStep(offers.get(secondRuntimeStep).id));
    }

    @Test public void failedFinalActionRetainsItsOfferAndPreviouslyEarnedTau() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Atomarer Abschluss")
                .addStep("Start", FlowDelayPolicy.fixed(0)).addStep("Ende", FlowDelayPolicy.fixed(0));
        draft = draft.withGraph(draft.graph.join(List.of(draft.graph.stepIds.get(0)), draft.graph.stepIds.get(1)));
        TaskId task = save.execute(draft.edit());
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        String finalStep = step(runId, "Ende").id;
        long earned = run(runId).earnedTau();
        rejectHeadBooking();
        assertThrows(RuntimeException.class, () -> runtime.complete(finalStep, null));
        assertEquals(FlowGraphRun.State.AVAILABLE, step(runId, "Ende").state);
        assertEquals(earned, run(runId).earnedTau());
        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(0, repository.rewards.xp());
        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_graph_head");
        assertEquals(RewardReceipt.Target.HEAD, runtime.complete(finalStep, null).reward.target);
    }

    @Test public void emptySetsPreviewShowsZeroAndStartRecordsNoInventedResults() {
        TaskId task = save.execute(new FlowGraphEdit(null, "Training",
                new FlowTileGraph(List.of("sets"), List.of()),
                List.of(StepTestFixtures.definition(null, 0, "Sätze", 0, 0, StepAmount.setsReps(2, 10),
                        "", StepActivationKind.SCHEDULED)),
                Map.of("sets", FlowDelayPolicy.fixed(0)), List.of(), List.of()));
        String id = candidate(task, "Sätze");
        Dashboard dashboard = projection();
        var entry = dashboard.flowTaskSheets.get(0).entries.get(0);
        assertTrue(previewLabel(dashboard).endsWith("0 Tau"));
        var started = runtime.start(id, null);
        assertTrue(run(started.runId).collected);
        assertEquals(0, started.reward.xp);
        assertNull(repository.rewards.findRewardBooking(run(started.runId).collectionKey()));
        assertEquals(Long.valueOf(started.reward.xp), entry.finalTau);
    }

    @Test public void correctedSetsPreviewMatchesActualCompletionWithFrozenPlan() {
        TaskId task = training();
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(runId, "Sätze").id;
        OccurrenceStep offer = repository.steps.openFlowOffers(List.of(action)).get(action);
        assertEquals(StepExecutionResult.Status.RECORDED,
                app.today.steps.recordSetResult(offer.id, new SetResult(8)).status);
        assertEquals(StepExecutionResult.Status.CORRECTED,
                app.today.steps.correctSetResult(offer.id, 0, new SetResult(9)).status);
        repository.rewards.putCombo(new ComboProgress(offer.comboOwnerId, task, ComboProgress.Kind.STEP, 6, DATE));
        var entry = projection().flowTaskSheets.get(0).entries.get(0);
        var completed = runtime.complete(action, null);
        assertEquals(List.of(9), repository.steps.findOccurrenceStep(offer.id).repetitionProgress.repetitions());
        assertEquals(5, step(runId, "Sätze").earnedTau);
        assertEquals(15, completed.reward.xp);
        assertEquals(GraphFlowRuntime.Status.UNCHANGED, runtime.complete(action, null).status);
        assertEquals(15, repository.rewards.xp());
        assertEquals(Long.valueOf(completed.reward.xp), entry.finalTau);
    }

    private String previewLabel(Dashboard dashboard) {
        return de.thonktank.autosecretary.presentation.DashboardTexts.projection(
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(
                        ApplicationProvider.getApplicationContext())).mapOverview(dashboard, DATE).openTasks.get(0).detail.steps.get(0).amountLabel;
    }

    @Test public void overTargetPreviewReplacesLegacyStepAndSubtractsPaidPrincipalBeforeApplyingTaskCombo() {
        TaskId task = training();
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(runId, "Sätze").id;
        OccurrenceStep offer = repository.steps.openFlowOffers(List.of(action)).get(action);
        app.today.steps.recordSetResult(offer.id, new SetResult(25));
        // Synthetic migrated run: 4 XP for the same owner on an earlier occurrence,
        // already included in the graph. The old payout exceeds the snapshot's 10 + 4.
        Occurrence earlier = repository.occurrences(task).stream()
                .filter(o -> o.state == OccurrenceState.COMPLETED).findFirst().orElseThrow();
        repository.insertBookingRow(new RewardBooking("legacy", "legacy", earlier.id, null,
                offer.comboOwnerId, RewardBooking.Kind.LEGACY_STEP, RewardBooking.Target.VESSEL, 4, 0, DATE, null));
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("UPDATE flow_run_steps SET earnedTau=4 WHERE id=?", new Object[]{action});
        sql.execSQL("UPDATE step_flow_runs SET alreadyPaidTau=16 WHERE id=?", new Object[]{runId});
        repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(task), task, ComboProgress.Kind.TASK, 1, DATE));

        Dashboard dashboard = projection();
        // 10 + (4 + ceil(10 * 25/20)) - 16 = 11, then the task multiplier is 1.5.
        assertEquals(Long.valueOf(11), dashboard.flowTaskSheets.get(0).entries.get(0).finalTau);
        assertTrue(previewLabel(dashboard).endsWith("17 Tau"));
        assertEquals(17, runtime.complete(action, null).reward.xp);
        assertEquals(17, step(runId, "Sätze").earnedTau);
        assertEquals(17, repository.rewards.findRewardBooking(run(runId).collectionKey()).xpDelta);
    }

    @Test public void idleMonitorOnlyChecksForActiveRuns() {
        TaskId pending = save.execute(FlowEditorDraft.empty().rename("Kandidat")
                .appendStep("Start", FlowDelayPolicy.fixed(60_000L)).edit());
        candidate(pending, "Start");

        assertTrue(trace.measure(app.flows.loadFlowRuns::execute).isEmpty());
        assertEquals(1, trace.reads().size());
        assertTrue(trace.reads().get(0).sql().contains("FROM step_flow_runs"));
    }

    @Test public void monitorReadsOnlyRunningTasksAndTheirResourcesDespitePendingStarts() {
        TaskId pending = save.execute(FlowEditorDraft.empty().rename("Kandidat")
                .appendStep("Start", FlowDelayPolicy.fixed(60_000L)).edit());
        candidate(pending, "Start");
        TaskId active = training();
        String runId = runtime.start(candidate(active, "Start"), null).runId;
        assertEquals(2, projection().flowTaskSheets.size());

        var monitor = trace.measure(app.flows.loadFlowRuns::execute);
        var queries = trace.reads();

        assertEquals(1, monitor.size());
        assertEquals(runId, monitor.get(0).id);
        assertEquals("Training", monitor.get(0).taskTitle);
        assertEquals("Bank", monitor.get(0).resources.get(0).name);
        assertEquals(3, queries.size());
        for (var query : queries) {
            String sql = query.sql();
            assertFalse(sql, sql.contains("flow_candidates") || sql.contains("flow_task_sheet_placements"));
            assertFalse(sql, sql.contains("SELECT *") || sql.contains("sourceLeaseId")
                    || sql.contains("note") || sql.contains("plannedReps"));
        }
        assertEquals(1, queries.get(1).bindCount());
        assertEquals(1, queries.get(2).bindCount());
    }

    @Test public void dashboardReadsCandidateAndFutureRunCombosAndOnlyReferencedResources() {
        TaskId task = training();
        String id = candidate(task, "Start");
        String root = repository.flows.findFlowCandidate(id).seedStepId;
        String startOwner = ComboProgress.stepOwner(root);
        repository.rewards.putCombo(new ComboProgress(startOwner, task, ComboProgress.Kind.STEP, 2, DATE));
        Dashboard before = trace.measure(this::projection);
        var reads = trace.reads();
        assertEquals(2, before.combos.get(startOwner).points);
        var resources = reads.stream().filter(q -> q.sql().contains("FROM capacity_resources")).toList();
        assertEquals(1, resources.size());
        assertEquals(1, resources.get(0).bindCount());

        TaskId chain = save.execute(FlowEditorDraft.empty().rename("Kette")
                .appendStep("Start", FlowDelayPolicy.fixed(60_000L))
                .appendStep("Später", FlowDelayPolicy.fixed(0)).edit());
        String runId = runtime.start(candidate(chain, "Start"), null).runId;
        String future = ComboProgress.stepOwner(step(runId, "Später").source.id);
        repository.rewards.putCombo(new ComboProgress(future, chain, ComboProgress.Kind.STEP, 6, DATE));
        assertEquals(6, projection().combos.get(future).points);
    }

    @Test public void nonFinalOffersNeedNoLedgerReadsAndFinalPreviewRequiresAnUnbookedStep() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Kette")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Mitte", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        String runId = runtime.start(candidate(task, "Start"), null).runId;
        var reads = readsDuring(() -> assertNull(projection().flowTaskSheets.get(0).entries.get(0).finalTau));
        assertFalse(reads.stream().anyMatch(sql -> sql.contains("reward_bookings")));
        runtime.complete(step(runId, "Mitte").id, null);
        String action = step(runId, "Ende").id;
        OccurrenceStep offer = repository.steps.openFlowOffers(List.of(action)).get(action);
        var original = new RewardBooking("z", "tx", offer.occurrenceId, offer.id, offer.comboOwnerId,
                RewardBooking.Kind.STEP_EARNED, RewardBooking.Target.VESSEL, 10, 0, DATE, null);
        repository.insertBookingRow(original);
        assertNull(projection().flowTaskSheets.get(0).entries.get(0).finalTau);
        repository.insertBookingRow(original.reverse("a", "undo", DATE));
        var preview = projection().flowTaskSheets.get(0).entries.get(0).finalTau;
        assertNotNull(preview);
        assertEquals(preview.longValue(), runtime.complete(action, null).reward.xp);
    }

    @Test public void queueReadsOneActionEvenWithAThousandFrozenSuccessors() {
        var task = training();
        String run = runtime.start(candidate(task, "Start"), null).runId;
        String action = step(run, "Sätze").id;
        var db = database.getOpenHelper().getWritableDatabase();
        db.execSQL("WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<1000) "
                + "INSERT INTO flow_run_steps(id,runId,position,sourceTemplateId,text,amountKind,restTimerMode,"
                + "note,delayMode,defaultDelayMillis,state,earnedTau) "
                + "SELECT 'future-'||i,runId,position+i+1,'source-'||i,'Später',amountKind,restTimerMode,"
                + "'Notiz',delayMode,0,'BLOCKED',0 FROM n,flow_run_steps WHERE id=?",
                new Object[]{step(run, "Start").id});
        db.execSQL("INSERT INTO flow_run_edges(runId,sourceStepId,targetStepId) "
                + "SELECT runId,?,id FROM flow_run_steps WHERE id LIKE 'future-%'", new Object[]{action});
        assertEquals(1002, run(run).steps.size());
        var rows = repository.flows.flowRows();
        assertEquals(1, rows.size());
        assertEquals(action, rows.get(0).stepId);
        assertFlowAgenda();
        var reader = app.today.loadDashboard;
        var queries = readsDuring(() -> {
            assertEquals(StepAmount.setsReps(2, 10), reader.focus(DATE).first.steps.get(0).amount);
            assertEquals("Start: Sätze", reader.agenda(DATE).items.get(0).steps.get(0).title);
        });
        assertNoRunSnapshots(queries);
        assertFalse(queries.stream().anyMatch(q -> q.contains("flow_run_resources") || q.contains("capacity_resources")));
        var queueReads = trace.reads().stream().filter(q -> q.sql().contains("seed.actionAtEpochMillis")).toList();
        assertEquals(2, queueReads.size());
        var plan = queueReads.get(0).plan(database);
        for (String alias : List.of("s", "u"))
            assertTrue(plan.toString(), plan.stream().anyMatch(line ->
                    line.contains("SEARCH " + alias + " ") && line.contains("runId=?")));
    }

    private static void assertNoRunSnapshots(List<String> queries) {
        for (String query : queries) {
            String sql = query.toLowerCase(Locale.ROOT);
            assertFalse(sql, sql.contains("flow_run_edges") || sql.contains("select * from flow_run_steps")
                    || sql.contains("alreadypaidtau") || sql.contains("sourceleaseid"));
        }
    }

    private void assertFlowAgenda() {
        var reader = app.today.loadDashboard;
        var dashboard = reader.execute(DATE);
        var expected = AgendaReference.all(dashboard, DATE).items;
        var actual = reader.agenda(DATE).items;
        assertEquals(expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) assertItem(expected.get(i), actual.get(i));
        var reference = AgendaReference.focus(dashboard, DATE);
        var focus = reader.focus(DATE);
        assertEquals(reference.nextDeadline, focus.nextDeadline);
        assertEquals(reference.afterTitle, focus.afterTitle);
        if (reference.first == null) assertNull(focus.first);
        else assertItem(reference.first, focus.first);
    }

    private static void assertItem(TodayAgenda.Item expected, TodayAgenda.Item actual) {
        assertEquals(expected.key, actual.key);
        assertEquals(expected.title, actual.title);
        assertEquals(expected.steps.size(), actual.steps.size());
        for (int i = 0; i < expected.steps.size(); i++) {
            var step = expected.steps.get(i);
            var value = actual.steps.get(i);
            assertEquals(step.id, value.id);
            assertEquals(step.title, value.title);
            assertEquals(step.amount, value.amount);
            assertEquals(step.note, value.note);
        }
    }

    @Test public void focusLoadsOnlyVisibleRuntimeOffersButKeepsOtherRunsDeadline() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Parallel")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.MORNING, TaskSlot.EVENING))
            runtime.start(candidate(task, "Start", slot), null);
        TaskId waiting = save.execute(FlowEditorDraft.empty().rename("Warten")
                .addStep("Start", FlowDelayPolicy.fixed(300)).edit());
        runtime.start(candidate(waiting, "Start"), null);
        var reader = app.today.loadDashboard;
        var first = AgendaReference.focus(reader.execute(DATE), DATE).first;
        assertEquals(2, first.steps.size());
        assertTrue(app.today.moveItem.tomorrow(first.kind, first.id, first.steps.get(0).id));
        var expected = AgendaReference.all(reader.execute(DATE), DATE);
        assertEquals(2, expected.items.size());
        assertFlowAgenda();

        var focus = trace.measure(() -> reader.focus(DATE));
        assertEquals(Long.valueOf(now + 300), focus.nextDeadline);
        assertEquals(expected.items.get(1).title, focus.afterTitle);
        assertEquals(List.of(first.steps.get(1).id), focus.first.steps.stream().map(s -> s.id).toList());
        assertEquals(List.of(1), offerDetailBatchSizes());
        var agenda = trace.measure(() -> reader.agenda(DATE));
        assertEquals(expected.items.stream().flatMap(item -> item.steps.stream()).map(step -> step.id).toList(),
                agenda.items.stream().flatMap(item -> item.steps.stream()).map(step -> step.id).toList());
        assertEquals(List.of(2), offerDetailBatchSizes());
    }

    private List<Integer> offerDetailBatchSizes() {
        return trace.bindCounts("SELECT s.* FROM occurrence_steps s");
    }

    @Test public void parallelFinalOffersShareOneBalanceReadAndMonitorLoadsNoRewards() {
        TaskId task = save.execute(FlowEditorDraft.empty().rename("Parallel")
                .appendStep("Start", FlowDelayPolicy.fixed(0))
                .appendStep("Ende", FlowDelayPolicy.fixed(0)).edit());
        for (int i = 0; i < 10; i++) runtime.start(candidate(task, "Start"), null);
        assertEquals(10, trace.measure(app.flows.loadFlowRuns::execute).size());
        var monitorReads = trace.reads();
        assertEquals(3, monitorReads.size());
        assertTrue(monitorReads.get(0).sql().contains("JOIN tasks"));
        assertEquals(0, monitorReads.get(0).bindCount());
        assertEquals(10, monitorReads.get(1).bindCount());
        assertEquals(10, monitorReads.get(2).bindCount());
        assertFalse(monitorReads.stream().anyMatch(q -> q.sql().contains("reward_bookings")
                || q.sql().contains("combo_progress") || q.sql().contains("repetition_results")));
        var entries = trace.measure(() -> projection().flowTaskSheets.get(0).entries);
        assertEquals(10, entries.size());
        var sheetReads = trace.reads();
        assertEquals(1, sheetReads.stream().filter(q -> q.sql().contains("SUM(xpDelta)")).count());
        var previews = sheetReads.stream().filter(q -> q.sql().contains("FROM reward_bookings b")).toList();
        assertEquals(1, previews.size());
        assertEquals(10, previews.get(0).bindCount());
        assertEquals(1, sheetReads.stream().filter(q -> q.sql().contains("FROM combo_progress")).count());
        assertEquals(1, sheetReads.stream().filter(q -> q.sql().contains("FROM occurrence_steps")).count());
        assertEquals(1, sheetReads.stream().filter(q -> q.sql().contains("FROM repetition_results")).count());
        var expected = entries.stream().map(entry -> entry.targetId).toList();
        trace.run(() -> {
            var focus = app.today.loadDashboard.focus(DATE);
            assertEquals(expected, focus.first.steps.stream().map(step -> step.id).toList());
            var agenda = app.today.loadDashboard.agenda(DATE);
            assertEquals(expected, agenda.items.get(0).steps.stream().map(step -> step.id).toList());
        });
        assertFalse(trace.reads().stream().anyMatch(q -> q.sql().contains("reward_bookings")
                || q.sql().contains("combo_progress") || q.sql().contains("FROM stats")));
        for (var entry : entries) assertEquals(Long.valueOf(entry.run.uncollectedTau + 10), entry.finalTau);
    }

    private TaskId training() {
        return save.execute(new FlowGraphEdit(null, "Training",
                new FlowTileGraph(List.of("start", "sets"), List.of(new FlowTileGraph.Link("start", "sets"))),
                List.of(StepTestFixtures.definition(null, 0, "Start", 0, 0, StepAmount.none(),
                                "", StepActivationKind.SCHEDULED),
                        StepTestFixtures.definition(null, 1, "Sätze", 0, 0, StepAmount.setsReps(2, 10),
                                "", StepActivationKind.FOLLOW_UP)),
                new LinkedHashMap<>(Map.of("start", FlowDelayPolicy.fixed(0), "sets", FlowDelayPolicy.fixed(0))),
                List.of(new FlowGraphEdit.Resource("bench", null, "Bank", 1, true)),
                List.of(new FlowGraphEdit.Binding(new FlowGraphEdit.Lease(
                        "lease", null, "bench", "start", "sets", 1), false))));
    }

    @Test public void failedFinalSetPreservesProgressLedgerAndCapacityAcrossRetry() {
        TaskId task = training();
        String runId = app.flows.runtime.start(candidate(task, "Start"), null).runId;
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        assertEquals(StepExecutionResult.Status.RECORDED,
                app.today.steps.recordSetResult(step.id, new SetResult(8)).status);
        assertEquals(StepExecutionResult.Status.CORRECTED,
                app.today.steps.correctSetResult(step.id, 0, new SetResult(9)).status);
        List<String> ledgerBefore = repository.rewards.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).toList();
        long tauBefore = run(runId).earnedTau();
        assertEquals(FlowResourceState.ACTIVE, run(runId).leases.get(0).state);

        rejectHeadBooking();
        assertThrows(RuntimeException.class,
                () -> app.today.steps.recordSetResult(step.id, new SetResult(10)));
        assertEquals(List.of(9), repository.steps.findOccurrenceStep(step.id).repetitionProgress.repetitions());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(FlowGraphRun.State.AVAILABLE, step(runId, "Sätze").state);
        assertEquals(tauBefore, run(runId).earnedTau());
        assertEquals(FlowResourceState.ACTIVE, run(runId).leases.get(0).state);
        assertEquals(ledgerBefore, repository.rewards.rewardBookings(occurrence.id).stream()
                .map(booking -> booking.id).toList());
        assertEquals(0, repository.rewards.xp());

        database.getOpenHelper().getWritableDatabase().execSQL("DROP TRIGGER reject_graph_head");
        assertEquals(StepExecutionResult.Status.COMPLETED,
                app.today.steps.recordSetResult(step.id, new SetResult(10)).status);
        assertEquals(List.of(9, 10), repository.steps.findOccurrenceStep(step.id).repetitionProgress.repetitions());
        assertEquals(FlowResourceState.RELEASED, run(runId).leases.get(0).state);
        int paid = repository.rewards.xp();
        assertTrue(paid > 0);
        assertEquals(StepExecutionResult.Status.OCCURRENCE_CLOSED,
                app.today.steps.recordSetResult(step.id, new SetResult(10)).status);
        assertEquals(paid, repository.rewards.xp());
    }

    private void rejectHeadBooking() {
        database.getOpenHelper().getWritableDatabase().execSQL("CREATE TRIGGER reject_graph_head "
                + "BEFORE INSERT ON reward_bookings WHEN NEW.target = 'HEAD' "
                + "BEGIN SELECT RAISE(ABORT, 'injected reward failure'); END");
    }

    @Test public void productionCompositionMaterializesOneStepFlowsWithoutOrdinaryOrGhostSheets() {
        TaskId task = app.flows.saveGraph.execute(FlowEditorDraft.empty().rename("Ein Schritt")
                .addStep("Los", FlowDelayPolicy.fixed(100)).edit());
        assertEquals(TaskKind.FLOW, repository.catalog.findTask(task).kind);
        assertTrue(app.today.materializeDue.execute());
        Dashboard before = app.today.loadDashboard.execute(DATE);
        assertTrue(before.tasks.isEmpty());
        assertTrue(before.flowRuns.isEmpty());
        assertEquals(1, before.flowTaskSheets.size());
        assertEquals(1, before.flowTaskSheets.get(0).entries.size());
        assertFalse(app.today.materializeDue.execute());
        String sheetId = before.flowTaskSheets.get(0).placement.id;
        assertTrue(app.today.moveItem.execute(TodayPlacement.Kind.FLOW_TASK_SHEET, sheetId, MoveTodayItem.Action.LATER));
        String candidate = before.flowTaskSheets.get(0).entries.get(0).targetId;
        assertEquals(StartFlowCandidateResult.Status.STARTED, app.flows.startFlowCandidate.execute(candidate, null).status);
        Dashboard waiting = app.today.loadDashboard.execute(DATE);
        assertTrue(waiting.tasks.isEmpty());
        assertTrue(waiting.flowTaskSheets.isEmpty());
        assertEquals(1, waiting.flowRuns.size());
        assertFalse(app.today.moveItem.execute(TodayPlacement.Kind.FLOW_TASK_SHEET, sheetId, MoveTodayItem.Action.FIRST));
        assertFalse(app.today.moveItem.tomorrow(TodayPlacement.Kind.FLOW_TASK_SHEET, sheetId, null));
        assertTrue(repository.placements.todayPlacements().stream().anyMatch(p -> p.id.equals(sheetId)));
        assertFalse(app.today.materializeDue.execute());
        now += 100;
        assertTrue(app.flows.activateReadyFlows.execute());
        FlowTaskSheet sheet = app.today.loadDashboard.execute(DATE).flowTaskSheets.get(0);
        assertEquals(FlowTaskSheet.Entry.Kind.COLLECTION, sheet.entries.get(0).kind);
        assertFlowAgenda();
        assertTrue(app.today.moveItem.execute(TodayPlacement.Kind.FLOW_TASK_SHEET, sheetId, MoveTodayItem.Action.FIRST));
        assertEquals(RewardReceipt.Target.HEAD, app.flows.runtime.collect(sheet.entries.get(0).targetId).reward.target);
        assertTrue(app.today.loadDashboard.execute(DATE).flowTaskSheets.isEmpty());
        assertFalse(app.today.materializeDue.execute());
    }

    private Dashboard projection() {
        return app.today.loadDashboard.execute(DATE);
    }

    private String candidate(TaskId task, String title) {
        return candidate(task, title, TaskSlot.MORNING);
    }

    private String candidate(TaskId task, String title, TaskSlot slot) {
        String seed = repository.transactions.inTransaction(() -> definitions.find(task)).nodes.values().stream()
                .filter(node -> node.title.equals(title)).findFirst().orElseThrow().id;
        String id = ids.nextId();
        assertTrue(repository.flows.insertFlowCandidate(new FlowCandidate(id, task, seed, "source:" + id,
                DATE, slot, nextId.get() * 1000L, now)));
        return id;
    }

    private FlowGraphRun run(String id) { return repository.transactions.inTransaction(() -> runs.find(id).run); }
    private FlowGraphRun.Step step(String id, String title) {
        return run(id).steps.values().stream().filter(step -> step.source.title.equals(title)).findFirst().orElseThrow();
    }
}

package de.thonktank.autosecretary.data.local;

import static org.junit.Assert.*;
import android.content.Context;
import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;
import androidx.room.Room;
import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Demand;
import de.thonktank.autosecretary.domain.usecase.FlowGraphExecution;
import java.time.LocalDate;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public final class GraphPersistenceContractTest {
    private AppDatabase room;
    private SupportSQLiteDatabase db;
    private static final LocalDate DATE = LocalDate.of(2026, 9, 11);

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        room = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().build();
        db = room.getOpenHelper().getWritableDatabase();
        task("task"); task("normal");
        for (int i = 0; i < 3; i++) {
            TaskStepEntity step = new TaskStepEntity("template" + i, "task", i, "Schritt " + i);
            step.activationKind = i == 0 ? "SCHEDULED" : "FOLLOW_UP";
            step.intervalDays = i == 0 ? 5 : 0;
            room.stepTemplates().insertTemplates(List.of(step));
        }
        room.capacities().insert(List.of(new CapacityResourceEntity("rack", "Wäscheständer", "wäscheständer", 3)));
        room.runInTransaction(() -> {
            TaskId taskId = TaskId.of("task");
            var templates = new RoomStepTemplateRepository(room);
            var nodes = templates.templates(taskId).stream().map(step -> new FlowGraphDefinition.Node(
                    step.id, step.text, step.prescription, step.note, step.position == 0
                            ? FlowDelayPolicy.rememberLast(25).remember(50) : FlowDelayPolicy.fixed(0))).toList();
            var graph = new FlowTileGraph(nodes.stream().map(node -> node.id).toList(), List.of(
                    new FlowTileGraph.Link("template0", "template1"), new FlowTileGraph.Link("template1", "template2")));
            new RoomFlowGraphDefinitionRepository(room, templates).save(null, new FlowGraphDefinition(taskId, graph,
                    nodes, List.of(new FlowGraphDefinition.Lease("definition-lease", "rack", "template0", "template2", 1, false))));
        });
        room.flowOffers().insertFlowCandidate(new FlowCandidateEntity("candidate", "task", "template0", "not-started", DATE.toString(), "MORNING", 456, 123));
        room.flowOffers().insertPlacementIfAbsent(new FlowTaskSheetPlacementEntity("placement", "task", "MORNING", DATE.plusDays(1).toString(), 987));
    }

    @After public void tearDown() { room.close(); }

    @Test public void activationIncludesRestoredReadyStepsAndOnlyElapsedWaits() {
        run("ready", FlowGraphRun.State.BLOCKED, 1, FlowResourceState.ACTIVE, 0);
        run("waiting", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
        run("cancelled", FlowGraphRun.State.AVAILABLE, 2, FlowResourceState.RELEASED, 0);
        inTransaction(() -> {
            assertEquals(List.of("ready"), repository().activationCandidates(998).stream()
                    .map(row -> row.run.id).toList());
            assertEquals(List.of("ready", "waiting"), repository().activationCandidates(999).stream()
                    .map(row -> row.run.id).toList());
        });
    }

    @Test public void selectedSnapshotsKeepQueueOrderAndChildrenAcrossTheBindLimit() {
        inTransaction(() -> {
            for (int i = 0; i <= RoomIdQueries.LIMIT; i++)
                run("batch-" + i, FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
            db.execSQL("UPDATE step_flow_runs SET queueOrder=0 WHERE id='batch-9'");
            var selected = repository().activationCandidates(999);
            assertEquals(RoomIdQueries.LIMIT + 1, selected.size());
            assertEquals("batch-9", selected.get(0).run.id);
            var expected = new TreeSet<String>();
            for (int i = 0; i <= RoomIdQueries.LIMIT; i++) expected.add("batch-" + i);
            expected.remove("batch-9");
            assertEquals(new ArrayList<>(expected), selected.stream().skip(1).map(row -> row.run.id).toList());
            var summaries = repository().visibleRuns();
            assertEquals(selected.size(), summaries.size());
            for (int i = 0; i < selected.size(); i++) {
                var run = selected.get(i).run;
                assertMatchesRun(run, summaries.get(i));
                assertEquals(3, run.steps.size());
                assertEquals(2, run.graph.links.size());
                assertEquals(run.id + "-lease", run.leases.get(0).id);
            }
        });
    }

    private static void assertMatchesRun(FlowGraphRun run, FlowRunSummary summary) {
        assertEquals(run.id, summary.id);
        assertEquals(run.taskId, summary.taskId);
        assertEquals(run.steps.get(run.startStepId).source.title, summary.seedTitle);
        assertEquals(run.graph.stepIds, summary.steps.stream().map(s -> s.id).toList());
        assertEquals(run.availableSteps().stream().map(s -> s.id).toList(),
                summary.available.stream().map(s -> s.id).toList());
        assertEquals(run.collectionAvailable(), summary.collectionAvailable);
        assertEquals(run.uncollectedTau(), summary.uncollectedTau);
        assertEquals(run.nextReadyAt(), summary.readyAtEpochMillis);
        for (var step : summary.steps) {
            var frozen = run.steps.get(step.id);
            assertEquals(frozen.source.title, step.title);
            assertEquals(frozen.source.id, step.sourceTemplateId);
            assertEquals(frozen.source.waitAfter, step.waitAfter);
            assertEquals(frozen.state, step.state);
            assertEquals(frozen.earnedTau, step.earnedTau);
            assertEquals(frozen.waitId(), step.waitId);
            assertEquals(frozen.actionAtEpochMillis, step.actionAtEpochMillis);
            assertEquals(frozen.readyAtEpochMillis, step.readyAtEpochMillis);
            assertEquals(run.canAdjustWait(step.id), step.canAdjustWait);
        }
        assertEquals(run.leases.size(), summary.resources.size());
        for (int i = 0; i < run.leases.size(); i++) {
            var lease = run.leases.get(i);
            var claim = summary.resources.get(i);
            assertEquals(lease.resourceId, claim.id);
            assertEquals(lease.state, claim.state);
            assertEquals(lease.units, claim.units);
        }
    }

    @Test public void displayKeepsElapsedWaitOnlyUntilASuccessorActsAndExcludesHiddenRuns() {
        run("running", FlowGraphRun.State.AVAILABLE, 2, FlowResourceState.ACTIVE, 0);
        run("unstarted", FlowGraphRun.State.AVAILABLE, 0, FlowResourceState.RESERVED, 0);
        run("cancelled", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.RELEASED, 0);
        run("collected", FlowGraphRun.State.DONE, 2, FlowResourceState.RELEASED, 0);
        inTransaction(() -> {
            db.execSQL("UPDATE flow_run_steps SET earnedTau=8 WHERE id='running-s1'");
            db.execSQL("UPDATE step_flow_runs SET alreadyPaidTau=5 WHERE id='running'");
            var visible = repository().visibleRuns();
            assertEquals(1, visible.size());
            var summary = visible.get(0);
            assertMatchesRun(repository().find("running").run, summary);
            assertEquals(3L, summary.uncollectedTau);
            assertFalse(summary.steps.get(0).canAdjustWait);
            assertTrue(summary.steps.get(1).canAdjustWait);
            db.execSQL("UPDATE tasks SET archived=1 WHERE id='task'");
            assertTrue(repository().visibleRuns().isEmpty());
            db.execSQL("UPDATE tasks SET archived=0, conditionDone=1 WHERE id='task'");
            assertTrue(repository().visibleRuns().isEmpty());
            assertEquals(Map.of("rack", 2L), repository().activeUnitsFor(Set.of("rack")));
        });
    }

    @Test public void savedWaitCanBeExtendedAndSavedWithoutRewritingResourceHistory() {
        run("run", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
        FlowGraphRun original = read("run");
        FlowGraphRun extended = engine().adjustWait(original, "flow-wait:run-s0", 2500, 500, capacity()).run;
        db.execSQL("CREATE TRIGGER protect_other_steps BEFORE UPDATE ON flow_run_steps "
                + "WHEN OLD.id != 'run-s0' BEGIN SELECT RAISE(ABORT, 'unrelated step'); END");
        write(extended, 500);
        FlowGraphRun loaded = read("run");
        assertEquals(Long.valueOf(2500), loaded.steps.get("run-s0").readyAtEpochMillis);
        assertEquals(Long.valueOf(50), loaded.steps.get("run-s0").chosenDelayMillis);
        assertEquals("110", scalar("SELECT activatedAtEpochMillis FROM flow_run_resources"));
        assertEquals("7", scalar("SELECT capacityAtCreation FROM flow_run_resources"));
        assertEquals("Wäscheständer zur Startzeit", scalar("SELECT resourceName FROM flow_run_resources"));
    }

    @Test public void outdatedWaitCannotOverwriteAnotherEditWithTheSameTimestamp() {
        run("run", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
        FlowGraphRun before = read("run");
        FlowGraphRun stale = engine().adjustWait(before, "flow-wait:run-s0", 3000, 500, capacity()).run;
        write(engine().adjustWait(before, "flow-wait:run-s0", 2500, 500, capacity()).run, 500);
        assertThrows(IllegalStateException.class, () -> inTransaction(() ->
                repository().update(new FlowRunTransition(before, stale), 500)));
        assertEquals(Long.valueOf(2500), read("run").steps.get("run-s0").readyAtEpochMillis);
    }

    @Test public void changedPaymentRollsBackTheEntireTransitionIncludingStepsAndClaims() {
        run("run", FlowGraphRun.State.AVAILABLE, 2, FlowResourceState.ACTIVE, 0);
        FlowGraphRun before = read("run");
        FlowGraphRun after = engine().complete(before, "run-s2", null, 4, 1000, capacity()).run;
        db.execSQL("UPDATE step_flow_runs SET alreadyPaidTau=1 WHERE id='run'");
        assertThrows(IllegalStateException.class, () -> inTransaction(() ->
                repository().update(new FlowRunTransition(before, after), 1000)));
        FlowGraphRun kept = read("run");
        assertEquals(1, kept.alreadyPaidTau);
        assertFalse(kept.collected);
        assertEquals(FlowGraphRun.State.AVAILABLE, kept.steps.get("run-s2").state);
        assertEquals(FlowResourceState.ACTIVE, kept.leases.get(0).state);
    }

    @Test public void missingResourceRollsBackTheEntireNewSnapshot() {
        FlowGraphRun run = newParallelRun();
        db.execSQL("DELETE FROM step_resource_leases WHERE resourceId='rack'");
        db.execSQL("DELETE FROM capacity_resources WHERE id='rack'");
        assertThrows(IllegalStateException.class, () -> insertRun(run));
        assertEquals("0", scalar("SELECT COUNT(*) FROM step_flow_runs"));
        assertEquals("0", scalar("SELECT COUNT(*) FROM flow_run_steps"));
    }

    @Test public void newParallelSnapshotRoundTripsAndWaitsRemainIndependentlyAddressable() {
        FlowGraphRun run = newParallelRun();
        insertRun(run);
        assertEquals("3", scalar("SELECT capacityAtCreation FROM flow_run_resources"));
        assertEquals("Wäscheständer", scalar("SELECT resourceName FROM flow_run_resources"));
        FlowGraphRun loaded = read(run.id);
        assertEquals(2, loaded.availableSteps().size());
        assertEquals(new HashSet<>(run.graph.links), new HashSet<>(loaded.graph.links));
        String first = loaded.availableSteps().get(0).id;
        String second = loaded.availableSteps().get(1).id;
        loaded = engine().complete(loaded, first, null, 2, 100, capacity()).run;
        write(loaded, 100);
        loaded = engine().complete(read(run.id), second, null, 3, 100, capacity()).run;
        write(loaded, 100);
        loaded = engine().adjustWait(read(run.id), "flow-wait:" + first, 900, 150, capacity()).run;
        write(loaded, 150);
        assertEquals(Long.valueOf(900), read(run.id).steps.get(first).readyAtEpochMillis);
        assertEquals(Long.valueOf(300), read(run.id).steps.get(second).readyAtEpochMillis);
        loaded = engine().settle(read(run.id), 900, capacity());
        assertEquals(1, loaded.availableSteps().size());
        FlowGraphExecution.Change completed = engine().complete(loaded, loaded.availableSteps().get(0).id,
                null, 4, 900, capacity());
        assertEquals(10, completed.paymentTau);
        write(completed.run, 900);
        assertTrue(read(run.id).collected);
        assertFalse(engine().collect(read(run.id)).changed);
        assertEquals("900", scalar("SELECT releasedAtEpochMillis FROM flow_run_resources"));
        assertEquals("100", scalar("SELECT activatedAtEpochMillis FROM flow_run_resources"));
        assertEquals("3", scalar("SELECT capacityAtCreation FROM flow_run_resources"));
    }

    @Test public void snapshotUpdatesRejectDefinitionEditsAndLeaveTheFrozenPayloadUntouched() {
        FlowGraphRun run = newParallelRun(); insertRun(run);
        List<FlowGraphRun.Step> changedSteps = new ArrayList<>();
        for (FlowGraphRun.Step step : run.steps.values()) {
            FlowGraphDefinition.Node edited = new FlowGraphDefinition.Node(step.source.id,
                    "Edit during run", step.source.prescription, step.source.note, step.source.waitAfter);
            changedSteps.add(new FlowGraphRun.Step(step.id, edited, step.state, step.chosenDelayMillis,
                    step.readyAtEpochMillis, step.actionAtEpochMillis, step.earnedTau));
        }
        FlowGraphRun edited = new FlowGraphRun(run.id, run.taskId, run.startStepId, run.graph, changedSteps,
                run.leases, run.alreadyPaidTau, run.collected);
        assertThrows(IllegalArgumentException.class, () -> write(edited, 200));
        assertEquals("Start", read(run.id).steps.get(run.startStepId).source.title);
    }

    @Test public void duplicateSourceCannotReplaceAnExistingRunOrAnyOfItsSteps() {
        FlowGraphRun first = newParallelRun(); insertRun(first);
        FlowGraphRun duplicate = newParallelRun();
        assertThrows(android.database.SQLException.class, () -> insertRun(duplicate));
        assertEquals("1", scalar("SELECT COUNT(*) FROM step_flow_runs"));
        assertEquals("4", scalar("SELECT COUNT(*) FROM flow_run_steps"));
        assertNotNull(read(first.id));
        assertNull(read(duplicate.id));
    }

    @Test public void failedPaymentTransactionRestoresStepClaimsAndCollectionMarkerTogether() {
        run("run", FlowGraphRun.State.AVAILABLE, 2, FlowResourceState.ACTIVE, 0);
        FlowGraphRun before = read("run");
        FlowGraphExecution.Change completed = engine().complete(before, "run-s2", null, 4, 1000, capacity());
        assertTrue(completed.run.collected);
        assertThrows(IllegalStateException.class, () -> {
            db.beginTransaction();
            try {
                repository().update(new FlowRunTransition(before, completed.run), 1000);
                throw new IllegalStateException("Simulated ledger write failure");
            } finally { db.endTransaction(); }
        });
        assertFalse(read("run").collected);
        assertEquals(FlowGraphRun.State.AVAILABLE, read("run").steps.get("run-s2").state);
        assertEquals("ACTIVE", scalar("SELECT state FROM flow_run_resources"));
        assertEquals("110", scalar("SELECT activatedAtEpochMillis FROM flow_run_resources"));
    }

    @Test public void newSnapshotsPreserveAllAmountKindsNotesAndRememberedWaits() {
        int index = 0;
        for (StepAmount amount : Arrays.asList(StepAmount.none(), StepAmount.repetitions(12),
                StepAmount.duration(120), StepAmount.setsReps(3, 8))) {
            StepPrescription prescription = amount instanceof StepAmount.SetsReps
                    ? new StepPrescription(amount, RestTimerPolicy.fromStorage("CUSTOM", 75))
                    : StepPrescription.forAmount(amount);
            FlowGraphDefinition.Node node = new FlowGraphDefinition.Node("template0", "Payload " + index,
                    prescription, "Preserved note", new FlowDelayPolicy(FlowDelayPolicy.Mode.REMEMBER_LAST, 300, 600L));
            FlowGraphDefinition definition = new FlowGraphDefinition(TaskId.of("task"),
                    new FlowTileGraph(Collections.singletonList("template0"), Collections.emptyList()),
                    Collections.singletonList(node), Collections.emptyList());
            FlowGraphRun run = engine().settle(engine().snapshot(definition, "template0"), 100, capacity());
            run = engine().complete(run, run.startStepId, 900L, 1, 100, capacity()).run;
            db.beginTransaction();
            try {
                repository().insert(new FlowCandidate("candidate-" + index, TaskId.of("task"),
                        "template0", "source-" + index++, DATE, TaskSlot.MORNING, 123, 100), run, 100);
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
            FlowGraphRun.Step restored = read(run.id).steps.get(run.startStepId);
            assertEquals(prescription, restored.source.prescription);
            assertEquals("Preserved note", restored.source.note);
            assertEquals(300, restored.source.waitAfter.defaultDelayMillis);
            assertEquals(Long.valueOf(600), restored.source.waitAfter.lastUsedDelayMillis);
            assertEquals(Long.valueOf(900), restored.chosenDelayMillis);
        }
    }

    @Test public void executionRepositoryFindsRuntimeIdentitiesButNeverProjectsAnUnstartedCandidate() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        run("other", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
        run("cancelled", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.RELEASED, 0);
        run("collected", FlowGraphRun.State.DONE, 2, FlowResourceState.RELEASED, 0);
        inTransaction(() -> {
            RoomFlowGraphRunRepository repository = repository();
            for (List<FlowGraphRunRecord> active : List.of(repository.active(), repository.active(TaskId.of("task")))) {
                assertEquals(List.of("other", "run"), active.stream().map(record -> record.run.id).toList());
                for (FlowGraphRunRecord record : active) {
                    String id = record.run.id;
                    assertEquals("source-" + id, record.sourceKey);
                    assertEquals(List.of(id + "-s0", id + "-s1", id + "-s2"), record.run.graph.stepIds);
                    assertEquals(List.of(id + "-s1"), record.run.graph.successors(id + "-s0"));
                    assertEquals(id + "-lease", record.run.leases.get(0).id);
                    assertEquals("Frozen 1", record.run.steps.get(id + "-s1").source.title);
                }
            }
            assertTrue(repository.active(TaskId.of("normal")).isEmpty());
            assertNull(repository.findBySourceKey("not-started"));
            assertNull(repository.findByStepId("template1"));
            FlowGraphRunRecord record = repository.findByStepId("run-s1");
            assertEquals("run", record.run.id);
            assertEquals("source-run", record.sourceKey);
            assertEquals(DATE, record.scheduledOn);
            assertEquals(TaskSlot.MORNING, record.slot);
            assertEquals(1234, record.queueOrder);
            assertEquals(7, record.nextExecutionSequence);
            assertEquals(100, record.createdAtEpochMillis);
            assertEquals(200, record.updatedAtEpochMillis);
            assertEquals(record.run.id, repository.findBySourceKey(record.sourceKey).run.id);
            assertNotNull(repository.find("cancelled"));
            assertNotNull(repository.find("collected"));
        });
        assertEquals("1", scalar("SELECT COUNT(*) FROM flow_candidates"));
    }

    private int allocateOne(long now) {
        return repository().allocateExecutions(Map.of("run", new Demand(1, now))).get("run").sequences.get(0);
    }

    @Test public void batchSkipsLegacyKeysWithoutLosingFreeSequencesAcrossTheBindLimit() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        run("other", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        for (int n : List.of(9, 12, 1007)) {
            occurrence("old" + n, "run", "COMPLETED", "template0", true);
            db.execSQL("UPDATE occurrences SET sourceKey=?,flowExecutionSequence=7 WHERE id=?",
                    new Object[]{"flow-step:run:" + n, "old" + n});
        }
        var history = unchangedRows();
        inTransaction(() -> {
            var batch = repository().allocateExecutions(Map.of(
                    "run", new Demand(1001, 501), "other", new Demand(2, 502)));
            assertEquals(Integer.valueOf(987), batch.get("run").placementOrder);
            List<Integer> expected = new ArrayList<>();
            for (int i = 8; i < 1012; i++) if (i != 9 && i != 12 && i != 1007) expected.add(i);
            assertEquals(expected, batch.get("run").sequences);
            assertEquals(List.of(7, 8), batch.get("other").sequences);
            assertEquals(1012, repository().find("run").nextExecutionSequence);
            assertEquals(9, repository().find("other").nextExecutionSequence);
            assertEquals(502, repository().find("other").updatedAtEpochMillis);
        });
        assertEquals(history, unchangedRows());
    }

    @Test public void missingRunAndOverflowRejectTheWholeReservationBeforeWriting() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        run("other", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        db.execSQL("UPDATE step_flow_runs SET nextExecutionSequence=2147483646 WHERE id='other'");
        inTransaction(() -> {
            var one = new Demand(1, 1000);
            assertThrows(IllegalStateException.class, () -> repository().allocateExecutions(
                    Map.of("run", one, "missing", one)));
            assertThrows(ArithmeticException.class, () -> repository().allocateExecutions(
                    Map.of("run", one, "other", new Demand(2, 1000))));
            assertEquals(7, repository().find("run").nextExecutionSequence);
            assertEquals(Integer.MAX_VALUE - 1, repository().find("other").nextExecutionSequence);
        });
    }

    @Test public void executionAllocationRespectsReservedKeysEvenWithOlderSequenceMetadata() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        occurrence("history", "run", "COMPLETED", "template0", true);
        db.execSQL("UPDATE occurrences SET sourceKey='flow-step:run:10',flowExecutionSequence=1 WHERE id='history'");
        db.execSQL("UPDATE step_flow_runs SET nextExecutionSequence=10 WHERE id='run'");
        Map<String, String> history = unchangedRows();
        inTransaction(() -> {
            assertEquals(11, allocateOne(1000));
            assertEquals(12, allocateOne(1001));
        });
        assertEquals(history, unchangedRows());
        assertEquals("13", scalar("SELECT nextExecutionSequence FROM step_flow_runs WHERE id='run'"));
    }

    @Test public void executionRepositoryCountsLiveClaimsEvenWhenCapacityIsReducedOrDeleted() {
        run("active", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        run("reserved", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.RESERVED, 1);
        run("planned", FlowGraphRun.State.WAITING_RESOURCE, 1, FlowResourceState.PLANNED, 1);
        run("released", FlowGraphRun.State.DONE, 2, FlowResourceState.RELEASED, 0);
        inTransaction(() -> {
            assertEquals(Map.of("rack", 2L), repository().consumingUnitsFor(Set.of("rack")));
            assertTrue(repository().consumingUnitsFor(Set.of("other")).isEmpty());
            Set<String> ids = new LinkedHashSet<>();
            for (int i = 0; i < 1000; i++) ids.add("unused-" + i);
            ids.add("rack");
            assertEquals(Map.of("rack", 2L), repository().consumingUnitsFor(ids));
            assertEquals(Map.of("rack", 2L), repository().activeUnitsFor(ids));
            db.execSQL("UPDATE capacity_resources SET capacity=1 WHERE id='rack'");
            assertEquals(Map.of("rack", 2L), repository().consumingUnitsFor(Set.of("rack")));
            db.execSQL("DELETE FROM step_resource_leases WHERE resourceId='rack'");
            db.execSQL("DELETE FROM capacity_resources WHERE id='rack'");
            assertEquals(Map.of("rack", 2L), repository().consumingUnitsFor(Set.of("rack")));
            assertEquals(FlowResourceState.ACTIVE, repository().find("active").run.leases.get(0).state);
            assertEquals("Entfernte Kapazität", repository().visibleRuns().get(0).resources.get(0).name);
            // Preview follows active() even if an old terminal run retained a claim.
            db.execSQL("UPDATE step_flow_runs SET cancelled=1 WHERE id='reserved'");
            assertEquals(Map.of("rack", 1L), repository().activeUnitsFor(ids));
            assertEquals(Map.of("rack", 2L), repository().consumingUnitsFor(ids));
        });
    }

    @Test public void executionRepositorySelectsTheEarliestParallelWait() {
        FlowGraphRun run = newParallelRun(); insertRun(run);
        String first = run.availableSteps().get(0).id;
        String second = run.availableSteps().get(1).id;
        run = engine().complete(run, first, null, 2, 100, capacity()).run;
        run = engine().complete(run, second, null, 3, 100, capacity()).run;
        write(run, 100);
        inTransaction(() -> assertEquals(Long.valueOf(200), repository().nextReadyAtEpochMillis()));
        run = engine().adjustWait(run, "flow-wait:" + first, 900, 150, capacity()).run;
        write(run, 150);
        inTransaction(() -> assertEquals(Long.valueOf(300), repository().nextReadyAtEpochMillis()));
        run = engine().settle(run, 900, capacity());
        run = engine().complete(run, run.availableSteps().get(0).id, null, 4, 900, capacity()).run;
        write(run, 900);
        inTransaction(() -> {
            assertNull(repository().nextReadyAtEpochMillis());
            assertTrue(repository().active().isEmpty());
        });
    }

    @Test public void executionRepositoryRetainsOnePendingCollectionAfterATerminalWait() {
        FlowGraphDefinition.Node node = new FlowGraphDefinition.Node("template0", "Start",
                StepPrescription.forAmount(StepAmount.none()), "", FlowDelayPolicy.fixed(10));
        FlowGraphDefinition definition = new FlowGraphDefinition(TaskId.of("task"),
                new FlowTileGraph(List.of("template0"), List.of()), List.of(node), List.of());
        FlowGraphRun run = engine().settle(engine().snapshot(definition, "template0"), 100, capacity());
        run = engine().complete(run, run.startStepId, null, 4, 100, capacity()).run;
        insertRun(run);
        run = engine().settle(run, 110, capacity());
        write(run, 110);
        inTransaction(() -> {
            assertNull(repository().nextReadyAtEpochMillis());
            assertEquals(1, repository().active().size());
            assertTrue(repository().active().get(0).run.collectionAvailable());
            assertTrue(repository().active().get(0).run.availableSteps().isEmpty());
        });
        db.execSQL("CREATE TRIGGER protect_finished_steps BEFORE UPDATE ON flow_run_steps "
                + "BEGIN SELECT RAISE(ABORT, 'step changed during collection'); END");
        write(engine().collect(run).run, 110);
        inTransaction(() -> assertTrue(repository().active().isEmpty()));
    }

    @Test public void storedIntegersCannotWrapIntoValidAmountsOrExecutionNumbers() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        db.execSQL("UPDATE flow_run_steps SET plannedSets=4294967299 WHERE id='run-s0'");
        assertThrows(ArithmeticException.class, () -> read("run"));
        db.execSQL("UPDATE flow_run_steps SET plannedSets=3 WHERE id='run-s0'");
        db.execSQL("UPDATE step_flow_runs SET nextExecutionSequence=4294967303");
        assertThrows(ArithmeticException.class, () -> read("run"));
        assertThrows(ArithmeticException.class, () -> inTransaction(() -> allocateOne(400)));
        assertEquals("4294967303", scalar("SELECT nextExecutionSequence FROM step_flow_runs"));
    }

    @Test public void terminalRunsKeepTheirOrderAndTimestamp() {
        run("cancelled", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.RELEASED, 0);
        run("collected", FlowGraphRun.State.DONE, 2, FlowResourceState.RELEASED, 0);
        inTransaction(() -> {
            for (String id : List.of("cancelled", "collected")) {
                assertFalse(repository().reorder(id, 9876, 401));
                var record = repository().find(id);
                assertEquals(1234, record.queueOrder);
                assertEquals(200, record.updatedAtEpochMillis);
            }
        });
    }

    @Test public void executionRepositoryReordersMetadataWithoutChangingStepsClaimsWaitsOrSheetPlacement() {
        run("run", FlowGraphRun.State.WAITING_TIME, 1, FlowResourceState.ACTIVE, 0);
        Map<String, String> untouched = unchangedRows();
        FlowGraphRun before = read("run");
        inTransaction(() -> {
            assertTrue(repository().reorder("run", 9876, 400));
            assertFalse(repository().reorder("run", 9876, 401));
            assertFalse(repository().reorder("missing", 9876, 401));
            FlowGraphRunRecord after = repository().find("run");
            assertEquals(9876, after.queueOrder);
            assertEquals(400, after.updatedAtEpochMillis);
            assertEquals(before.steps.get("run-s0").readyAtEpochMillis, after.run.steps.get("run-s0").readyAtEpochMillis);
            assertEquals(before.steps.get("run-s0").chosenDelayMillis, after.run.steps.get("run-s0").chosenDelayMillis);
            assertEquals(before.leases.get(0).state, after.run.leases.get(0).state);
            assertEquals(before.alreadyPaidTau, after.run.alreadyPaidTau);
        });
        assertEquals(untouched, unchangedRows());
        assertEquals("100", scalar("SELECT reservedAtEpochMillis FROM flow_run_resources"));
        assertEquals("110", scalar("SELECT activatedAtEpochMillis FROM flow_run_resources"));
    }

    @Test public void executionSequenceAllocationIsAtomicAndPreservesStoredSequence() {
        run("run", FlowGraphRun.State.AVAILABLE, 1, FlowResourceState.ACTIVE, 0);
        assertThrows(IllegalStateException.class, () -> inTransaction(() -> {
            assertEquals(7, allocateOne(400));
            throw new IllegalStateException("Occurrence insertion failed");
        }));
        inTransaction(() -> {
            assertEquals(7, allocateOne(500));
            assertEquals(8, allocateOne(500));
            assertEquals(9, repository().find("run").nextExecutionSequence);
            db.execSQL("UPDATE step_flow_runs SET nextExecutionSequence=? WHERE id='run'", new Object[]{Integer.MAX_VALUE});
            assertThrows(ArithmeticException.class, () -> allocateOne(600));
            assertEquals(Integer.MAX_VALUE, repository().find("run").nextExecutionSequence);
        });
    }

    @Test public void executionRepositoryRequiresATransactionForAllReadWriteEntryPoints() {
        RoomFlowGraphRunRepository repository = repository();
        assertThrows(IllegalStateException.class, () -> repository.find("missing"));
        assertThrows(IllegalStateException.class, () -> repository.findByStepId("missing"));
        assertThrows(IllegalStateException.class, () -> repository.findBySourceKey("missing"));
        assertThrows(IllegalStateException.class, repository::active);
        assertThrows(IllegalStateException.class, repository::visibleRuns);
        assertThrows(IllegalStateException.class, () -> repository.activeUnitsFor(Set.of("rack")));
        assertThrows(IllegalStateException.class, () -> repository.active(TaskId.of("task")));
        assertThrows(IllegalStateException.class, repository::nextReadyAtEpochMillis);
        assertThrows(IllegalStateException.class, () -> repository.consumingUnitsFor(Set.of("rack")));
        assertThrows(IllegalStateException.class, () -> repository.reorder("run", 1, 100));
        assertThrows(IllegalStateException.class, () -> repository.allocateExecutions(Map.of("run", new Demand(1, 100))));
    }

    private RoomFlowGraphRunRepository repository() { return new RoomFlowGraphRunRepository(room); }
    private void inTransaction(Runnable operation) {
        db.beginTransaction();
        try { operation.run(); db.setTransactionSuccessful(); }
        finally { db.endTransaction(); }
    }

    private FlowGraphRun newParallelRun() {
        List<String> ids = Arrays.asList("template0", "template1", "template2", "join");
        List<FlowTileGraph.Link> edges = Arrays.asList(new FlowTileGraph.Link("template0", "template1"),
                new FlowTileGraph.Link("template0", "template2"), new FlowTileGraph.Link("template1", "join"),
                new FlowTileGraph.Link("template2", "join"));
        List<FlowGraphDefinition.Node> nodes = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) nodes.add(new FlowGraphDefinition.Node(ids.get(i),
                i == 0 ? "Start" : "Step " + i, StepPrescription.forAmount(StepAmount.none()), "",
                FlowDelayPolicy.fixed(i == 1 ? 100 : i == 2 ? 200 : 0)));
        FlowGraphDefinition definition = new FlowGraphDefinition(TaskId.of("task"), new FlowTileGraph(ids, edges), nodes,
                Collections.singletonList(new FlowGraphDefinition.Lease("binding", "rack", "template0", "join", 1, false)));
        FlowGraphRun run = engine().snapshot(definition, "template0");
        run = engine().settle(run, 100, capacity());
        return engine().complete(run, run.startStepId, null, 1, 100, capacity()).run;
    }

    private static FlowGraphExecution engine() { return new FlowGraphExecution(() -> UUID.randomUUID().toString()); }
    private static FlowGraphExecution.Capacity capacity() {
        return new FlowGraphExecution.Capacity(Map.of("rack", 3), Collections.emptyMap());
    }
    private void insertRun(FlowGraphRun run) {
        db.beginTransaction();
        try {
            repository().insert(new FlowCandidate("candidate", TaskId.of("task"), "template0",
                    "not-started", DATE, TaskSlot.MORNING, 456, 123), run, 100);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
    private void write(FlowGraphRun run, long now) {
        db.beginTransaction();
        try {
            FlowGraphRun current = repository().find(run.id).run;
            repository().update(new FlowRunTransition(current, run), now);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    private void task(String id) {
        Task task = Task.create(TaskId.of(id), TaskDefinition.basic("Aufgabe " + id, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.emptyList()), DATE, 45);
        room.catalog().insertTask(new TaskEntityMapper().toEntity(task));
    }


    private void run(String id, FlowGraphRun.State activeState, int position, FlowResourceState leaseState, int acquire) {
        List<String> ids = List.of(id + "-s0", id + "-s1", id + "-s2");
        List<FlowGraphRun.Step> steps = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            FlowGraphRun.State state = i < position || activeState == FlowGraphRun.State.DONE
                    ? FlowGraphRun.State.DONE : i == position ? activeState : FlowGraphRun.State.BLOCKED;
            if (activeState == FlowGraphRun.State.WAITING_TIME) {
                if (i == position - 1) state = FlowGraphRun.State.WAITING_TIME;
                if (i == position) state = FlowGraphRun.State.BLOCKED;
            }
            boolean acted = state == FlowGraphRun.State.DONE || state == FlowGraphRun.State.WAITING_TIME;
            var node = new FlowGraphDefinition.Node("template" + i, "Frozen " + i,
                    StepPrescription.forAmount(StepAmount.setsReps(3, 10)), "Frozen note " + i,
                    i == 2 ? FlowDelayPolicy.fixed(0) : FlowDelayPolicy.rememberLast(25));
            steps.add(new FlowGraphRun.Step(ids.get(i), node, state, acted ? 50L : null,
                    state == FlowGraphRun.State.WAITING_TIME ? 999L : null, acted ? 110L : null, 0));
        }
        var graph = new FlowTileGraph(ids, List.of(new FlowTileGraph.Link(ids.get(0), ids.get(1)),
                new FlowTileGraph.Link(ids.get(1), ids.get(2))));
        var lease = new FlowGraphRun.Lease(id + "-lease", "definition-lease", "rack", ids.get(acquire),
                ids.get(2), 1, false, leaseState);
        var run = new FlowGraphRun(id, TaskId.of("task"), ids.get(0), graph, steps, List.of(lease),
                0, activeState == FlowGraphRun.State.DONE,
                leaseState == FlowResourceState.RELEASED && activeState != FlowGraphRun.State.DONE);
        inTransaction(() -> {
            var candidate = new FlowCandidate("candidate-" + id, TaskId.of("task"), "template0",
                    "source-" + id, DATE, TaskSlot.MORNING, 1234, 100);
            repository().insert(candidate, run, 100);
            db.execSQL("UPDATE step_flow_runs SET updatedAtEpochMillis=200,nextExecutionSequence=7 WHERE id=?", new Object[]{id});
            db.execSQL("UPDATE flow_run_resources SET capacityAtCreation=7,resourceName='Wäscheständer zur Startzeit',"
                    + "activatedAtEpochMillis=CASE WHEN activatedAtEpochMillis IS NOT NULL THEN 110 END WHERE runId=?",
                    new Object[]{id});
        });
    }

    private void occurrence(String id, String runId, String state, String template, boolean done) {
        room.occurrences().insertOccurrence(new OccurrenceEntity(id, "task", DATE.toString(), state, 51,
                state.equals("OPEN") ? null : DATE.toString(), "MORNING", "FLOW_STEP", "occ-" + id, runId, 1));
        room.steps().insertOccurrenceSteps(List.of(new OccurrenceStepEntity(id + "-step", id, 0, "Ausführung", done,
                "NONE", null, null, null, "Notiz", "", template, "step:" + template)));
    }

    private FlowGraphRun read(String id) {
        db.beginTransaction();
        try {
            var record = repository().find(id);
            return record == null ? null : record.run;
        } finally { db.endTransaction(); }
    }

    private String scalar(String query) {
        try (Cursor cursor = db.query(query)) { assertTrue(query, cursor.moveToFirst()); return cursor.getString(0); }
    }

    private Map<String, String> unchangedRows() {
        Map<String, String> rows = new LinkedHashMap<>();
        for (String table : Arrays.asList("tasks", "task_steps", "occurrences", "occurrence_steps", "reward_bookings",
                "capacity_resources", "flow_candidates", "flow_task_sheet_placements")) {
            StringBuilder values = new StringBuilder();
            try (Cursor cursor = db.query("SELECT * FROM " + table + " ORDER BY 1")) {
                while (cursor.moveToNext()) {
                    for (int i = 0; i < cursor.getColumnCount(); i++) values.append(cursor.getString(i)).append('|');
                    values.append('\n');
                }
            }
            rows.put(table, values.toString());
        }
        return rows;
    }

}

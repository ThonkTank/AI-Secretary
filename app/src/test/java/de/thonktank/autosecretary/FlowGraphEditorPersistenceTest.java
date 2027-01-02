package de.thonktank.autosecretary;

import static org.junit.Assert.*;
import android.content.Context;
import android.database.Cursor;
import androidx.room.Room;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.data.local.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.usecase.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Real catalog/step/capacity adapters against the prepared graph schema, not a production upgrade. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class FlowGraphEditorPersistenceTest {
    private AppDatabase database;
    private final RoomTrace trace = RoomTrace.scoped();
    private SupportSQLiteDatabase sql;
    private RoomRepositoryFixture repository;
    private FlowGraphDefinitionRepository graphs;
    private SaveFlowGraph save;
    private LoadFlowGraph load;
    private Clock clock;
    private int nextId;
    private final IdGenerator ids = () -> "editor-id-" + ++nextId;
    private static final LocalDate DATE = LocalDate.of(2026, 9, 11);

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().setQueryCallback(trace, Runnable::run).build();
        sql = database.getOpenHelper().getWritableDatabase();
        repository = new RoomRepositoryFixture(database);
        graphs = repository.graphDefinitions;
        clock = new Clock() {
            @Override public LocalDate today() { return DATE; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        var app = composition();
        save = app.flows.saveGraph;
        load = app.flows.loadGraph;
    }

    @After public void tearDown() { database.close(); }

    @Test public void extendingAnExistingGraphUsesTheNewTemplateIdForLinksAndWaits() {
        TaskId id = save.execute(twoSteps().edit());
        FlowEditorDraft draft = FlowEditorDraft.from(load.execute(id)).addStep("Danach", FlowDelayPolicy.fixed(5000));
        var keys = draft.graph.stepIds;
        var links = new ArrayList<>(draft.graph.links);
        links.add(new FlowTileGraph.Link(keys.get(1), keys.get(2)));
        save.execute(draft.withGraph(new FlowTileGraph(keys, links)).edit());
        var saved = load.execute(id);
        String added = saved.steps.get(2).id;
        assertNotEquals(keys.get(2), added);
        assertEquals(keys.subList(0, 2), saved.definition.graph.stepIds.subList(0, 2));
        assertTrue(saved.definition.graph.reaches(keys.get(1), added));
        assertEquals(5000L, saved.definition.nodes.get(added).waitAfter.defaultDelayMillis);
        assertEquals(StepActivationKind.FOLLOW_UP, saved.steps.get(2).activationKind);
    }

    @Test public void renamingAFlowLeavesTemplatesWaitsEdgesAndLeasesUntouched() {
        TaskId id = save.execute(withRack(twoSteps()).edit());
        FlowEditorDraft draft = FlowEditorDraft.from(load.execute(id));
        trackDefinitionWrites();
        save.execute(draft.rename("Neuer Name").edit());
        assertEquals("tasks UPDATE", writes());
        assertEquals("Neuer Name", load.execute(id).task.title);
        assertEquals(draft.graph.stepIds, FlowEditorDraft.from(load.execute(id)).graph.stepIds);
    }

    @Test public void aWaitEditInALargeGraphWritesOneRowAndPreservesTheLatestRuntimeChoice() {
        var seed = twoSteps().edit().steps.get(0);
        List<TaskStepDefinition> steps = new ArrayList<>();
        Map<String, FlowDelayPolicy> waits = new LinkedHashMap<>();
        List<FlowTileGraph.Link> links = new ArrayList<>();
        for (int i = 0; i < 1001; i++) {
            steps.add(seed.withIdentity(null, i));
            waits.put("s" + i, FlowDelayPolicy.rememberLast(100));
            if (i > 0) links.add(new FlowTileGraph.Link("s" + (i - 1), "s" + i));
        }
        var graph = new FlowTileGraph(new ArrayList<>(waits.keySet()), links);
        TaskId id = save.execute(new FlowGraphEdit(null, "Lang", graph, steps, waits, List.of(), List.of()));
        var draft = FlowEditorDraft.from(load.execute(id));
        String first = draft.steps.get(0).id, last = draft.steps.get(1000).id;
        repository.transactions.inTransaction(() -> {
            graphs.rememberDelay(id, first, 100, 500L);
            graphs.rememberDelay(id, last, 100, 400L);
            return null;
        });
        trackDefinitionWrites();
        var input = draft.editStep(last, draft.step(last).text, FlowDelayPolicy.rememberLast(200)).edit();
        save.execute(input);
        assertEquals("flow_step_waits UPDATE", writes());
        var saved = load.execute(id).definition;
        assertEquals(500, saved.nodes.get(first).waitAfter.proposedDelayMillis());
        assertEquals(FlowDelayPolicy.rememberLast(200), saved.nodes.get(last).waitAfter);
        sql.execSQL("DELETE FROM writes");
        save.execute(input);
        assertEquals("", writes());
    }

    @Test public void changingOneEdgeAndOneLeaseKeepsTheirNeighboursAndSupportsRemoval() {
        var original = withRack(twoSteps()).appendStep("Dritter", FlowDelayPolicy.fixed(0));
        TaskId id = save.execute(original.edit());
        var draft = FlowEditorDraft.from(load.execute(id));
        var keys = draft.graph.stepIds;
        var lease = draft.capacities.leases.get(0);
        var fork = new FlowTileGraph(keys, List.of(draft.graph.links.get(0),
                new FlowTileGraph.Link(keys.get(0), keys.get(2))));
        var changed = draft.capacities.updateLease(lease.key, lease.resourceKey, keys.get(0), keys.get(2), 2);
        trackDefinitionWrites();
        save.execute(draft.withGraph(fork).withCapacities(changed).edit());
        assertEquals("step_resource_leases UPDATE,step_transitions DELETE,step_transitions INSERT", writes());
        var saved = load.execute(id).definition;
        assertEquals(new HashSet<>(fork.links), new HashSet<>(saved.graph.links));
        assertEquals(List.of(new FlowGraphDefinition.Lease(lease.persistedId, lease.resourceKey,
                keys.get(0), keys.get(2), 2, false)), saved.leases);
        sql.execSQL("DELETE FROM writes");
        save.execute(FlowEditorDraft.from(load.execute(id)).withCapacities(FlowEditorCapacities.empty()).edit());
        assertEquals("step_resource_leases DELETE", writes());
        assertTrue(load.execute(id).definition.leases.isEmpty());
    }

    @Test public void retargetingALeaseSurvivesDeletionOfItsFormerEndpoint() {
        TaskId id = save.execute(withRack(twoSteps()).edit());
        var draft = FlowEditorDraft.from(load.execute(id));
        String keep = draft.steps.get(0).id;
        var lease = draft.capacities.leases.get(0);
        var changed = draft.capacities.updateLease(lease.key, lease.resourceKey, keep, keep, 1);
        var reduced = new FlowEditorDraft(id.value, draft.name, List.of(draft.steps.get(0)),
                draft.graph.remove(draft.steps.get(1).id), Collections.singletonMap(keep, draft.waits.get(keep)),
                changed, draft.releaseAfterWait, draft.nextIdentity).withBaseline(draft.baseline);
        save.execute(reduced.edit());
        var saved = load.execute(id).definition;
        assertEquals(List.of(keep), saved.graph.stepIds);
        assertTrue(saved.graph.links.isEmpty());
        assertEquals("1", scalar("SELECT COUNT(*) FROM flow_step_waits"));
        assertEquals(List.of(new FlowGraphDefinition.Lease(lease.persistedId, lease.resourceKey,
                keep, keep, 1, false)), saved.leases);
    }

    private void trackDefinitionWrites() {
        sql.execSQL("CREATE TEMP TABLE writes (change TEXT)");
        for (String table : List.of("tasks", "task_steps", "flow_step_waits", "step_transitions",
                "step_resource_leases", "capacity_resources")) {
            for (String action : List.of("INSERT", "UPDATE", "DELETE"))
                sql.execSQL("CREATE TEMP TRIGGER track_" + table + action + " AFTER " + action + " ON " + table
                        + " BEGIN INSERT INTO writes VALUES ('" + table + " " + action + "'); END");
        }
    }

    private String writes() {
        return scalar("SELECT COALESCE(group_concat(change),'') FROM (SELECT change FROM writes ORDER BY change)");
    }

    @Test public void aSingleStepPersistsAsAFlowIncludingCadenceWaitAndCapacity() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Ein Ablauf").addStep("Beginnen", FlowDelayPolicy.rememberLast(7_200_000));
        String step = draft.steps.get(0).id;
        draft = draft.cadence(step, 5);
        FlowEditorCapacities capacities = draft.capacities.addResource("Waschmaschine", 1);
        capacities = capacities.addLease(capacities.resources.get(0).key, step, step, 1);
        draft = draft.withCapacities(capacities).releaseAfter(capacities.leases.get(0).key, true);
        TaskId id = save.execute(draft.edit());
        assertEquals(TaskKind.FLOW, load.execute(id).task.kind);
        FlowEditorDraft restored = FlowEditorDraft.from(load.execute(id));
        assertEquals("Ein Ablauf", restored.name);
        assertEquals(1, restored.steps.size());
        assertFalse(restored.steps.get(0).isDraftIdentity());
        assertEquals(Integer.valueOf(5), restored.steps.get(0).intervalDays);
        assertEquals(FlowDelayPolicy.Mode.REMEMBER_LAST, restored.waits.get(restored.steps.get(0).id).mode);
        assertTrue(restored.releaseAfterWait.get(restored.capacities.leases.get(0).key));
        assertEquals("0", scalar("SELECT COUNT(*) FROM step_flow_runs"));
        assertEquals("0", scalar("SELECT COUNT(*) FROM flow_candidates"));
        assertTrue(repository.today.openOccurrences().isEmpty());
    }

    @Test public void laundryRootsAndSharedFollowUpsRoundTripWithStableIdentities() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Wäsche");
        for (String title : Arrays.asList("Bunt", "Weiß", "Handtuch", "Bett", "Aufhängen", "Abhängen", "Wegräumen"))
            draft = draft.addStep(title, FlowDelayPolicy.fixed(0));
        List<String> keys = draft.graph.stepIds;
        List<FlowTileGraph.Link> edges = new ArrayList<>();
        for (int i = 0; i < 4; i++) edges.add(new FlowTileGraph.Link(keys.get(i), keys.get(4)));
        edges.add(new FlowTileGraph.Link(keys.get(4), keys.get(5)));
        edges.add(new FlowTileGraph.Link(keys.get(5), keys.get(6)));
        draft = draft.withGraph(new FlowTileGraph(keys, edges));
        draft = draft.cadence(keys.get(0), 5).cadence(keys.get(1), 5).cadence(keys.get(2), 7).cadence(keys.get(3), 20);
        FlowEditorCapacities capacities = draft.capacities.addResource("Waschmaschine", 1).addResource("Wäscheständer", 3);
        for (int i = 0; i < 4; i++) {
            draft = draft.editStep(keys.get(i), draft.step(keys.get(i)).text, FlowDelayPolicy.rememberLast(7_200_000));
            capacities = capacities.addLease(capacities.resources.get(0).key, keys.get(i), keys.get(i), 1)
                    .addLease(capacities.resources.get(1).key, keys.get(i), keys.get(5), 1);
        }
        draft = draft.withCapacities(capacities).editStep(keys.get(4), "Aufhängen", FlowDelayPolicy.fixed(86_400_000));
        for (int i = 0; i < capacities.leases.size(); i += 2) draft = draft.releaseAfter(capacities.leases.get(i).key, true);
        TaskId taskId = save.execute(draft.edit());
        FlowEditorDraft loaded = FlowEditorDraft.from(load.execute(taskId));
        assertEquals(4, loaded.graph.roots().size());
        assertEquals(6, loaded.graph.links.size());
        assertEquals(8, loaded.capacities.leases.size());
        List<String> firstIds = loaded.graph.stepIds;
        List<String> leaseIds = new ArrayList<>(); loaded.capacities.leases.forEach(lease -> leaseIds.add(lease.persistedId));
        save.execute(loaded.rename("Wäsche neu").edit());
        FlowEditorDraft again = FlowEditorDraft.from(load.execute(taskId));
        assertEquals(firstIds, again.graph.stepIds);
        assertEquals(leaseIds, again.capacities.leases.stream().map(lease -> lease.persistedId).collect(java.util.stream.Collectors.toList()));
        FlowGraphRun run = new FlowGraphExecution(ids).snapshot(load.execute(taskId).definition, firstIds.get(0));
        assertEquals(4, run.steps.size());
        assertEquals(2, run.leases.size());
        assertEquals(FlowDelayPolicy.Mode.REMEMBER_LAST, run.steps.get(run.startStepId).source.waitAfter.mode);
    }

    @Test public void globalCapacityNameCollisionRollsBackTheNewTaskAndAllItsSteps() {
        repository.putCapacityResource(new CapacityResource("existing", "Waschmaschine", 1));
        FlowEditorDraft draft = twoSteps();
        draft = draft.withCapacities(draft.capacities.addResource("  WASCHMASCHINE  ", 2));
        FlowGraphEdit input = draft.edit();
        assertThrows(IllegalArgumentException.class, () -> save.execute(input));
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertEquals("0", scalar("SELECT COUNT(*) FROM task_steps"));
        assertEquals("0", scalar("SELECT COUNT(*) FROM task_schedule_entries"));
        assertEquals(1, repository.capacities.capacityResources().size());
        assertEquals(1, repository.findCapacityResource("existing").capacity);
    }

    @Test public void failedGraphSaveRollsBackTaskNameDefinitionAndCapacityChanges() {
        TaskId id = save.execute(withRack(twoSteps()).edit());
        FlowEditorDraft before = FlowEditorDraft.from(load.execute(id));
        String resource = before.capacities.resources.get(0).key;
        FlowEditorDraft edit = before.rename("Muss zurückrollen").withCapacities(before.capacities.updateResource(resource, "Neu", 2));
        edit = edit.editStep(before.steps.get(0).id, "Neu", FlowDelayPolicy.fixed(9000));
        sql.execSQL("CREATE TEMP TRIGGER fail_save BEFORE INSERT ON flow_editor_saves "
                + "BEGIN SELECT RAISE(ABORT, 'Save failed'); END");
        var input = edit.edit();
        assertThrows(android.database.sqlite.SQLiteConstraintException.class, () -> save.execute(input, "retry"));
        assertEquals("0", scalar("SELECT COUNT(*) FROM flow_editor_saves WHERE requestKey='retry'"));
        FlowEditorDraft after = FlowEditorDraft.from(load.execute(id));
        assertEquals(before.name, after.name);
        assertEquals(before.waits, after.waits);
        assertEquals("Start", after.steps.get(0).text);
        assertEquals(before.graph.links, after.graph.links);
        assertEquals("Ständer", after.capacities.resources.get(0).name);
        assertEquals(3, after.capacities.resources.get(0).capacity);
        sql.execSQL("DROP TRIGGER fail_save");
        assertEquals(id, save.execute(input, "retry"));
        assertEquals(9000L, load.execute(id).definition.nodes.get(before.steps.get(0).id).waitAfter.defaultDelayMillis);
    }

    @Test public void exchangingCapacityNamesIsAtomicAndKeepsTheirIdentitiesAndAmounts() {
        repository.putCapacityResource(new CapacityResource("one", "Maschine", 1));
        repository.putCapacityResource(new CapacityResource("two", "Ständer", 3));
        FlowEditorDraft draft = FlowEditorDraft.from(load.execute(null)).rename("Tausch")
                .addStep("Schritt", FlowDelayPolicy.fixed(0));
        String first = draft.capacities.resources.stream().filter(r -> "one".equals(r.persistedId)).findFirst().get().key;
        String second = draft.capacities.resources.stream().filter(r -> "two".equals(r.persistedId)).findFirst().get().key;
        // A temporary distinct editor name permits an intentional exchange without duplicate draft names.
        FlowEditorCapacities edited = draft.capacities.updateResource(first, "Zwischenname", 1)
                .updateResource(second, "Maschine", 3).updateResource(first, "Ständer", 1);
        var input = draft.withCapacities(edited).edit();
        sql.execSQL("CREATE TEMP TRIGGER fail_swap BEFORE UPDATE OF name ON capacity_resources "
                + "WHEN NEW.id='two' BEGIN SELECT RAISE(ABORT, 'Swap failed'); END");
        assertThrows(android.database.sqlite.SQLiteConstraintException.class, () -> save.execute(input, "swap"));
        assertEquals(Map.of("maschine", "one", "ständer", "two"),
                repository.capacities.nameOwners(Set.of("maschine", "ständer")));
        assertTrue(repository.catalog.allTasks().isEmpty());
        sql.execSQL("DROP TRIGGER fail_swap");
        save.execute(input, "swap");
        assertEquals("Ständer", repository.findCapacityResource("one").name);
        assertEquals(1, repository.findCapacityResource("one").capacity);
        assertEquals("Maschine", repository.findCapacityResource("two").name);
        assertEquals(3, repository.findCapacityResource("two").capacity);
        assertEquals(2, repository.capacities.capacityResources().size());
    }

    @Test public void capacityNamesAndIdsAreCheckedAcrossTheSqliteBindingLimit() {
        var draft = twoSteps();
        var rows = new ArrayList<FlowGraphEdit.Resource>();
        for (int i = 0; i < 1001; i++)
            rows.add(new FlowGraphEdit.Resource("key-" + i, null, "Platz " + i, 1, true));
        var input = draft.withCapacities(new FlowEditorCapacities(rows, List.of(), 1, 1)).edit();
        repository.putCapacityResource(new CapacityResource("other", "ＰLATZ 999", 1));
        var conflict = assertThrows(FlowGraphEditProblem.class, () -> save.execute(input, "create"));
        assertEquals("key-999", conflict.key);
        assertEquals("1", scalar("SELECT COUNT(*) FROM capacity_resources"));
        sql.execSQL("DELETE FROM capacity_resources WHERE id='other'");
        TaskId task = save.execute(input, "create");
        var loaded = FlowEditorDraft.from(load.execute(task));
        List<FlowGraphEdit.Resource> renamed = new ArrayList<>();
        for (var resource : loaded.capacities.resources)
            renamed.add(new FlowGraphEdit.Resource(resource.key, resource.persistedId, "Neu " + resource.name, 2, true));
        save.execute(loaded.withCapacities(new FlowEditorCapacities(renamed, List.of(), 1, 1)).edit());
        assertEquals("1001", scalar("SELECT COUNT(*) FROM capacity_resources WHERE capacity=2 AND name LIKE 'Neu %'"));
    }

    @Test public void ordinaryRenameWritesOnlyOnceAndRetryWritesNothing() {
        TaskId task = save.execute(withRack(twoSteps()).edit());
        var draft = FlowEditorDraft.from(load.execute(task));
        var resource = draft.capacities.resources.get(0);
        var edit = draft.withCapacities(draft.capacities.updateResource(resource.key, "Neu", 3)).edit();
        trackDefinitionWrites();
        save.execute(edit);
        assertEquals("capacity_resources UPDATE", writes());
        sql.execSQL("DELETE FROM writes");
        save.execute(edit);
        assertEquals("", writes());
    }

    @Test public void aDeletedUnusedCapacityDoesNotBlockSavingAnUnrelatedFlow() {
        repository.putCapacityResource(new CapacityResource("unused", "Werkzeug", 1));
        TaskId taskId = save.execute(twoSteps().edit());
        FlowEditorDraft editing = FlowEditorDraft.from(load.execute(taskId));
        sql.execSQL("DELETE FROM capacity_resources WHERE id='unused'");
        save.execute(editing.rename("Neuer Name").edit());
        assertEquals("Neuer Name", repository.catalog.findTask(taskId).title);
        assertNull(repository.findCapacityResource("unused"));
    }

    @Test public void renameDoesNotResetAnExhaustedBoundOrAnyExistingSchedulePlacement() {
        TaskId id = save.execute(twoSteps().edit());
        Task old = repository.catalog.findTask(id);
        TaskDefinition bound = new TaskDefinition(old.title, 17, TaskSlot.MORNING, Recurrence.INTERVAL,
                7, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 1, null,
                "Notiz außerhalb des Schrittdialogs", MissedOccurrenceMode.ACCUMULATE, Collections.emptyList());
        var exhausted = old.calendar.edit(bound, old.calendar.nextDueOn).afterPlanning(DATE.plusDays(10), 1);
        repository.catalog.updateCalendar(exhausted, bound.deadlineOn);
        repository.catalog.updateEstimate(id, bound.estimatedMinutes);
        repository.catalog.updateNote(id, bound.note);
        repository.catalog.updateCatalogOrder(id, 456);
        repository.catalog.insertScheduleEntries(Collections.singletonList(new TaskScheduleEntry("extra", id, TaskSlot.EVENING, 901)));
        List<TaskScheduleEntry> placements = repository.catalog.scheduleEntries(id);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER protect_calendar BEFORE UPDATE OF nextDueOn, remainingCount, cadenceAnchorOn, "
                        + "recurrence, note, catalogOrder ON tasks BEGIN SELECT RAISE(ABORT,'calendar write'); END");
        save.execute(FlowEditorDraft.from(load.execute(id)).rename("Umbenannt").edit());
        Task changed = repository.catalog.findTask(id);
        assertEquals("Umbenannt", changed.title);
        assertEquals(Integer.valueOf(0), changed.calendar.remainingCount);
        assertEquals(Recurrence.INTERVAL, changed.calendar.recurrence);
        assertEquals(7, changed.calendar.intervalDays);
        assertEquals(DATE.plusDays(10), changed.calendar.nextDueOn);
        assertEquals(17, changed.estimatedMinutes.intValue());
        assertEquals(bound.note, changed.note);
        assertEquals(MissedOccurrenceMode.ACCUMULATE, changed.calendar.missedOccurrenceMode);
        List<TaskScheduleEntry> kept = repository.catalog.scheduleEntries(id);
        assertEquals(placements.size(), kept.size());
        for (int i = 0; i < placements.size(); i++) {
            assertEquals(placements.get(i).id, kept.get(i).id);
            assertEquals(placements.get(i).slot, kept.get(i).slot);
            assertEquals(placements.get(i).displayOrder, kept.get(i).displayOrder);
        }
    }

    @Test public void livePrescriptionAndUntouchedCapacityAreNotOverwrittenByAnOlderEditor() {
        TaskId id = save.execute(withRack(twoSteps()).edit());
        FlowEditorDraft editing = FlowEditorDraft.from(load.execute(id));
        TaskStepTemplate old = repository.stepTemplates.templates(id).get(0);
        StepPrescription changed = new StepPrescription(StepAmount.setsReps(3, 8), RestTimerPolicy.inherit());
        repository.stepTemplates.updateTemplates(Collections.singletonList(new TaskStepTemplate(old.id, id, old.position,
                old.text, old.weekdayMask, old.intervalDays, changed, "Neue Notiz", old.activationKind)));
        String resourceId = editing.capacities.resources.get(0).persistedId;
        repository.putCapacityResource(new CapacityResource(resourceId, "Live-Name", 2));
        save.execute(editing.rename("Editorname").edit());
        LoadFlowGraph.Setup loaded = load.execute(id);
        assertEquals(changed, loaded.steps.get(0).prescription);
        assertEquals("Neue Notiz", loaded.steps.get(0).note);
        assertEquals("Live-Name", loaded.resources.get(0).name);
        assertEquals(2, loaded.resources.get(0).capacity);
    }

    @Test public void editingTheDefinitionNeverChangesAnAlreadyStartedSnapshotOrClaim() {
        TaskId id = save.execute(withRack(twoSteps()).edit());
        LoadFlowGraph.Setup original = load.execute(id);
        FlowGraphExecution execution = new FlowGraphExecution(ids);
        FlowGraphExecution.Capacity capacity = new FlowGraphExecution.Capacity(
                Map.of(original.resources.get(0).id, 3), Collections.emptyMap());
        FlowGraphRun started = execution.settle(execution.snapshot(original.definition, original.definition.graph.roots().get(0)), 100, capacity);
        started = execution.complete(started, started.startStepId, null, 4, 100, capacity).run;
        FlowGraphRun snapshot = started;
        repository.transactions.inTransaction(() -> {
            repository.graphRuns.insert(new FlowCandidate("candidate", id, snapshot.steps.get(snapshot.startStepId).source.id,
                    "started", DATE, TaskSlot.MORNING, 45, 100), snapshot, 100); return null;
        });
        FlowEditorDraft editing = FlowEditorDraft.from(original);
        save.execute(editing.editStep(editing.steps.get(0).id, "Späterer Name", FlowDelayPolicy.fixed(9000)).edit());
        FlowGraphRun kept = repository.transactions.inTransaction(() -> repository.graphRuns.find(snapshot.id).run);
        assertEquals("Start", kept.steps.get(kept.startStepId).source.title);
        assertEquals(Long.valueOf(1000), kept.steps.get(kept.startStepId).chosenDelayMillis);
        assertEquals(Long.valueOf(1100), kept.steps.get(kept.startStepId).readyAtEpochMillis);
        assertEquals(FlowResourceState.ACTIVE, kept.leases.get(0).state);
    }

    @Test public void deletedOrForeignPersistedStepIsRejectedWithoutRecreatingIt() {
        TaskId id = save.execute(twoSteps().edit());
        FlowEditorDraft editing = FlowEditorDraft.from(load.execute(id));
        repository.stepTemplates.deleteTemplates(List.of(editing.steps.get(0).id));
        assertThrows(IllegalArgumentException.class, () -> save.execute(editing.rename("Nicht speichern").edit()));
        assertEquals("Ablauf", repository.catalog.findTask(id).title);
        assertEquals(1, repository.stepTemplates.templates(id).size());
    }

    @Test public void recoveringTheSameSaveAttemptDoesNotCreateAnotherTaskOrResurrectADeletedOne() {
        FlowGraphEdit input = withRack(twoSteps()).edit();
        TaskId first = save.execute(input, "one-save-attempt");
        TaskId recovered = composition().flows.saveGraph.execute(input, "one-save-attempt");
        assertEquals(first, recovered);
        assertEquals(1, repository.catalog.allTasks().size());
        assertEquals(1, repository.capacities.capacityResources().size());
        repository.catalog.deleteTask(first);
        assertEquals(first, composition().flows.saveGraph.execute(input, "one-save-attempt"));
        assertTrue(repository.catalog.allTasks().isEmpty());
    }

    @Test public void anOlderGraphEditorCannotReplaceAnotherEditorsCommittedStructure() {
        TaskId id = save.execute(twoSteps().edit());
        var older = FlowEditorDraft.from(load.execute(id));
        save.execute(FlowEditorDraft.from(load.execute(id)).appendStep("Neu", FlowDelayPolicy.fixed(0)).edit());
        trackDefinitionWrites();
        assertThrows(IllegalArgumentException.class,
                () -> save.execute(older.rename("Alter Entwurf").edit(), "stale-graph"));
        assertEquals("", writes());
        assertEquals(3, load.execute(id).steps.size());
        assertEquals("Ablauf", load.execute(id).task.title);
        assertEquals("0", scalar("SELECT COUNT(*) FROM flow_editor_saves WHERE requestKey='stale-graph'"));
    }

    @Test public void aDirectStepRenameSurvivesSavingAnOlderGraphEditor() {
        TaskId id = save.execute(twoSteps().edit());
        var older = FlowEditorDraft.from(load.execute(id));
        var step = repository.stepTemplates.templates(id).get(0);
        repository.stepTemplates.updateTemplates(List.of(new TaskStepTemplate(step.id, id, step.position,
                "Direkt geändert", step.weekdayMask, step.intervalDays, step.prescription, step.note, step.activationKind)));
        trackDefinitionWrites();
        assertThrows(IllegalArgumentException.class, () -> save.execute(older.rename("Alt").edit()));
        assertEquals("", writes());
        assertEquals("Direkt geändert", load.execute(id).steps.get(0).text);
    }

    @Test public void aResourceEditFromAnotherFlowCannotBeOverwrittenByAnOlderNewFlow() {
        repository.putCapacityResource(new CapacityResource("shared", "Gemeinsam", 3));
        var older = FlowEditorDraft.from(load.execute(null)).rename("Neu").addStep("Start", FlowDelayPolicy.fixed(0));
        var changed = older.withCapacities(older.capacities.updateResource("shared", "Alter Wunsch", 4));
        repository.putCapacityResource(new CapacityResource("shared", "Neuer Stand", 5));
        trackDefinitionWrites();
        assertThrows(IllegalArgumentException.class, () -> save.execute(changed.edit(), "stale-resource"));
        assertEquals("", writes());
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertEquals("Neuer Stand", repository.findCapacityResource("shared").name);
        assertEquals(5, repository.findCapacityResource("shared").capacity);
    }

    @Test public void aCommittedSaveReceiptWinsAfterAnotherEditorChangesTheGraph() {
        TaskId id = save.execute(twoSteps().edit());
        var first = FlowEditorDraft.from(load.execute(id)).rename("Erster Stand").edit();
        save.execute(first, "committed");
        save.execute(FlowEditorDraft.from(load.execute(id)).rename("Zweiter Stand").edit());
        trackDefinitionWrites();
        assertEquals(id, composition().flows.saveGraph.execute(first, "committed"));
        assertEquals("", writes());
        assertEquals("Zweiter Stand", load.execute(id).task.title);
    }

    @Test public void renameReadCostDoesNotGrowWithGraphSize() {
        for (int count : List.of(2, 100)) {
            var draft = FlowEditorDraft.empty().rename("Messung " + count);
            for (int i = 0; i < count; i++) draft = draft.appendStep("Schritt " + i, FlowDelayPolicy.fixed(0));
            TaskId id = save.execute(draft.edit());
            var edit = FlowEditorDraft.from(load.execute(id)).rename("Umbenannt " + count).edit();
            trace.run(() -> save.execute(edit));
            System.out.println("FLOW_SAVE_METRIC steps=" + count + " reads=" + trace.reads().size()
                    + " taskWrites=" + trace.writesTo("tasks").size());
            assertTrue("Reads must stay bounded independent of graph size", trace.reads().size() <= 10);
            assertEquals(1, trace.writesTo("tasks").size());
        }
    }

    @Test public void legacyDraftCannotAcquireAFreshBaselineButCommittedReceiptStillRecovers() {
        TaskId id = save.execute(twoSteps().edit());
        var loaded = FlowEditorDraft.from(load.execute(id));
        var saved = loaded.rename("Gespeichert");
        save.execute(saved.edit(), "legacy-committed");
        var legacy = saved.withBaseline(null);
        assertEquals(id, composition().flows.saveGraph.execute(legacy.edit(), "legacy-committed"));
        trackDefinitionWrites();
        assertThrows(IllegalArgumentException.class, () -> save.execute(legacy.rename("Unbekannt").edit()));
        assertEquals("", writes());
        assertEquals("Gespeichert", load.execute(id).task.title);
    }

    private ApplicationUseCaseComposition composition() {
        return new ApplicationUseCaseComposition(database, clock, ids, ComboPolicySource.defaults());
    }

    private FlowEditorDraft twoSteps() {
        FlowEditorDraft draft = FlowEditorDraft.empty().rename("Ablauf").addStep("Start", FlowDelayPolicy.fixed(1000))
                .addStep("Ende", FlowDelayPolicy.fixed(0));
        return draft.withGraph(new FlowTileGraph(draft.graph.stepIds,
                Collections.singletonList(new FlowTileGraph.Link(draft.steps.get(0).id, draft.steps.get(1).id))));
    }
    private FlowEditorDraft withRack(FlowEditorDraft draft) {
        FlowEditorCapacities capacities = draft.capacities.addResource("Ständer", 3);
        return draft.withCapacities(capacities.addLease(capacities.resources.get(0).key,
                draft.steps.get(0).id, draft.steps.get(1).id, 1));
    }
    private String scalar(String query) {
        try (Cursor cursor = sql.query(query)) { assertTrue(cursor.moveToFirst()); return cursor.getString(0); }
    }
}

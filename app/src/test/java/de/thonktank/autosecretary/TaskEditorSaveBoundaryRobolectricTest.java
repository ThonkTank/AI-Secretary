package de.thonktank.autosecretary;

import static org.junit.Assert.*;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import java.time.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Replaces the retired embedded-flow editor contract with explicit task/flow ownership. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class TaskEditorSaveBoundaryRobolectricTest {
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private int ids;

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        Clock clock = new Clock() {
            public LocalDate today() { return LocalDate.of(2026, 9, 11); }
            public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock, () -> "boundary-" + ++ids, ComboPolicySource.defaults());
    }
    @After public void close() { database.close(); }

    @Test public void normalEditorCannotCreateAFollowUpStep() {
        TaskStepDefinition step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "B", 0, 0, StepAmount.none(), "", StepActivationKind.FOLLOW_UP);
        TaskDefinition task = new TaskDefinition("Alt", null, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null,
                "", List.of(step));
        assertThrows(IllegalArgumentException.class,
                () -> app.catalog.saveTaskConfiguration.createOnce("create", task));
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertTrue(repository.flows.capacityResources().isEmpty());
    }

    @Test public void staleNormalEditorCannotOverwriteAnExplicitFlow() {
        TaskId id = app.flows.saveGraph.execute(FlowEditorDraft.empty().rename("Ablauf")
                .addStep("Start", FlowDelayPolicy.rememberLast(100)).edit());
        TaskDefinition replacement = TaskDefinition.basic("Veraltet", TaskSlot.EVENING, Recurrence.DAILY,
                1, 0, List.of("Ersatz"));
        assertThrows(IllegalArgumentException.class, () ->
                app.catalog.saveTaskConfiguration.updateOnce("stale", id, replacement, replacement));
        assertEquals("Ablauf", app.flows.loadGraph.execute(id).task.title);
        assertEquals("Start", repository.steps.templates(id).get(0).text);
    }

    @Test public void titleOnlySavePreservesConcurrentStepsAndExistingPlacementsWithoutRewritingThem() {
        TaskId id = app.catalog.create.execute(TaskDefinition.basic(
                "Lesen", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Buch holen")));
        AgentTaskSnapshot opened = app.catalog.loadAgentTaskCatalog.execute(List.of(id)).get(0);
        List<TaskStepDefinition> appended = new ArrayList<>(opened.definition.steps);
        appended.add(new TaskStepDefinition(null, 1, "Kapitel lesen", 0, 0,
                StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED));
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("append", "Schritt ergänzen", List.of(
                AgentTaskOperation.update(id, opened.fingerprint, daily(opened.definition.title, appended))));
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        List<String> stepIds = repository.steps.templates(id).stream().map(step -> step.id).toList();
        String placementId = repository.catalog.scheduleEntries(id).get(0).id;

        // A metadata-only edit must succeed even if SQLite refuses every template or placement mutation.
        var sqlite = database.getOpenHelper().getWritableDatabase();
        for (String table : List.of("task_steps", "task_schedule_entries")) {
            for (String operation : List.of("INSERT", "UPDATE", "DELETE")) {
                sqlite.execSQL("CREATE TRIGGER reject_" + table + "_" + operation + " BEFORE " + operation
                        + " ON " + table + " BEGIN SELECT RAISE(ABORT,'unexpected write'); END");
            }
        }
        app.catalog.saveTaskConfiguration.updateOnce("title-edit", id, opened.definition,
                daily("Abends lesen", opened.definition.steps));
        assertEquals("Abends lesen", repository.catalog.findTask(id).title);
        assertEquals(stepIds, repository.steps.templates(id).stream().map(step -> step.id).toList());
        assertEquals(2, stepIds.size());
        assertEquals(placementId, repository.catalog.scheduleEntries(id).get(0).id);
        assertTrue(app.catalog.saveTaskConfiguration.alreadyUpdated("title-edit"));
    }

    private static TaskDefinition daily(String title, List<TaskStepDefinition> steps) {
        return new TaskDefinition(title, null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null, "", steps);
    }

    @Test public void unrelatedNormalTaskCanBeSavedWhileAParallelFlowExists() {
        FlowEditorDraft flow = FlowEditorDraft.empty().rename("Parallel")
                .addStep("Start", FlowDelayPolicy.fixed(0)).addStep("Links", FlowDelayPolicy.fixed(0))
                .addStep("Rechts", FlowDelayPolicy.fixed(0));
        List<String> keys = flow.graph.stepIds;
        flow = flow.withGraph(new FlowTileGraph(keys, List.of(new FlowTileGraph.Link(keys.get(0), keys.get(1)),
                new FlowTileGraph.Link(keys.get(0), keys.get(2)))));
        TaskId flowId = app.flows.saveGraph.execute(flow.edit());
        TaskDefinition task = TaskDefinition.basic("Normal", TaskSlot.EVENING, Recurrence.DAILY, 1, 0, List.of("Tun"));
        TaskId normal = app.catalog.saveTaskConfiguration.createOnce("create", task);
        assertEquals(TaskKind.TASK, repository.catalog.findTask(normal).kind);
        assertEquals(2, app.flows.loadGraph.execute(flowId).definition.graph.links.size());
    }
}

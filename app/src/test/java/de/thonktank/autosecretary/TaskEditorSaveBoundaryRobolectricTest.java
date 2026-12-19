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
    private LocalDate day = LocalDate.of(2026, 9, 11);
    private Clock clock;
    @Rule public org.junit.rules.TemporaryFolder sessions = new org.junit.rules.TemporaryFolder();

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        clock = new Clock() {
            public LocalDate today() { return day; }
            public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock, () -> "boundary-" + ++ids, ComboPolicySource.defaults());
    }
    @After public void close() { database.close(); }

    @Test public void editorSavePreparesDayBeforeRetiringEarnedWork() throws Exception {
        checkEditorRefresh(false);
    }

    @Test public void editorSaveRemainsCommittedWhenDayRefreshFails() throws Exception {
        checkEditorRefresh(true);
    }

    private void checkEditorRefresh(boolean failRefresh) throws Exception {
        TaskId source = app.catalog.definitions.create(TaskDefinition.basic("Vortag", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Erster Schritt", "Zweiter Schritt")));
        app.currentDay(() -> { }).prepare();
        Occurrence before = repository.today.openOccurrence(source);
        var originalSteps = repository.steps.occurrenceSteps(before.id);
        String step = originalSteps.get(0).id;
        String unfinishedStep = originalSteps.get(1).id;
        app.today.steps.toggleStep(step);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(before.id).state);
        assertTrue(repository.rewards.rewardBookings(before.id).stream().anyMatch(
                booking -> booking.target == RewardBooking.Target.VESSEL && booking.xpDelta > 0));
        assertEquals(0, repository.rewards.xp());

        day = day.plusDays(1);
        var wakes = new java.util.concurrent.atomic.AtomicInteger();
        var refreshFailures = new java.util.concurrent.atomic.AtomicInteger();
        var worker = java.util.concurrent.Executors.newSingleThreadExecutor();
        var preparation = app.currentDay(() -> {
            wakes.incrementAndGet();
            if (failRefresh) throw new IllegalStateException("refresh failure");
        });
        var logger = new de.thonktank.autosecretary.infrastructure.AppLogger() {
            @Override public void info(String tag, String message) { }
            @Override public void error(String tag, String message, Throwable error) {
                if ("Task saved but current day refresh failed".equals(message))
                    refreshFailures.incrementAndGet();
            }
        };
        var editor = new TaskEditorViewModel(app.catalog, preparation, clock, logger,
                new de.thonktank.autosecretary.presentation.AndroidUiTextProvider(
                        ApplicationProvider.getApplicationContext()),
                new androidx.lifecycle.SavedStateHandle(), worker, sessions.newFolder());
        try {
            editor.dispatch(TaskEditorAction.openNew());
            long generation = editor.state().getValue().inputGeneration;
            editor.dispatch(TaskEditorAction.input(generation, TaskEditorAction.title("Neue Aufgabe")));
            editor.dispatch(TaskEditorAction.input(generation, TaskEditorAction.recurrence(Recurrence.ONCE)));
            editor.dispatch(TaskEditorAction.input(generation, TaskEditorAction.save()));
            worker.submit(() -> { }).get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertFalse(editor.state().getValue().content.open);
            assertEquals(1, wakes.get());
            assertEquals(failRefresh ? 1 : 0, refreshFailures.get());
            assertEquals(1L, repository.catalog.allTasks().stream()
                    .filter(task -> task.title.equals("Neue Aufgabe")).count());
            assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS,
                    repository.today.findOccurrence(before.id).state);
            assertTrue(repository.steps.findOccurrenceStep(step).done);
            assertFalse(repository.steps.findOccurrenceStep(unfinishedStep).done);
            var head = repository.rewards.rewardBookings(before.id).stream()
                    .filter(booking -> booking.target == RewardBooking.Target.HEAD).toList();
            assertEquals(1, head.size());
            assertTrue(head.get(0).xpDelta > 0);
            assertEquals(head.get(0).xpDelta, repository.rewards.xp());
            app.currentDay(() -> { }).prepare();
            assertEquals(1L, repository.catalog.allTasks().stream()
                    .filter(task -> task.title.equals("Neue Aufgabe")).count());
            assertEquals(head.get(0).xpDelta, repository.rewards.xp());
        } finally {
            editor.onCleared();
            assertTrue(worker.awaitTermination(10, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    @Test public void normalEditorCannotCreateAFollowUpStep() {
        TaskStepDefinition step = de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                null, 0, "B", 0, 0, StepAmount.none(), "", StepActivationKind.FOLLOW_UP);
        TaskDefinition task = new TaskDefinition("Alt", null, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null,
                "", List.of(step));
        assertThrows(IllegalArgumentException.class,
                () -> app.catalog.saveTaskConfiguration.createOnce("create", task));
        assertTrue(repository.catalog.allTasks().isEmpty());
        assertTrue(repository.capacities.capacityResources().isEmpty());
    }

    @Test public void staleNormalEditorCannotOverwriteAnExplicitFlow() {
        TaskId id = app.flows.saveGraph.execute(FlowEditorDraft.empty().rename("Ablauf")
                .addStep("Start", FlowDelayPolicy.rememberLast(100)).edit());
        TaskDefinition replacement = TaskDefinition.basic("Veraltet", TaskSlot.EVENING, Recurrence.DAILY,
                1, 0, List.of("Ersatz"));
        assertThrows(IllegalArgumentException.class, () ->
                app.catalog.saveTaskConfiguration.updateOnce("stale", id, replacement, replacement));
        assertEquals("Ablauf", app.flows.loadGraph.execute(id).task.title);
        assertEquals("Start", repository.stepTemplates.templates(id).get(0).text);
    }

    @Test public void titleOnlySavePreservesConcurrentStepsAndExistingPlacementsWithoutRewritingThem() {
        TaskId id = app.catalog.definitions.create(TaskDefinition.basic(
                "Lesen", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Buch holen")));
        AgentTaskSnapshot opened = app.catalog.loadAgentTaskCatalog.execute(List.of(id)).get(0);
        List<TaskStepDefinition> appended = new ArrayList<>(opened.definition.steps);
        appended.add(new TaskStepDefinition(null, 1, "Kapitel lesen", 0, 0,
                StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED));
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("append", "Schritt ergänzen", List.of(
                AgentTaskOperation.update(id, opened.fingerprint, daily(opened.definition.title, appended))));
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(proposal).status);
        List<String> stepIds = repository.stepTemplates.templates(id).stream().map(step -> step.id).toList();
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
        assertEquals(stepIds, repository.stepTemplates.templates(id).stream().map(step -> step.id).toList());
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

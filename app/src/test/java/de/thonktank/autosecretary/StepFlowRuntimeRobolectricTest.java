package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.StartFlowCandidateResult;
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider;
import de.thonktank.autosecretary.presentation.DashboardTexts;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.widget.WidgetDashboardMapper;
import de.thonktank.autosecretary.widget.WidgetDashboardUiModel;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class StepFlowRuntimeRobolectricTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 25);
    private static final long TWO_HOURS = 7_200_000L;
    private static final long ONE_DAY = 86_400_000L;
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private SequenceIds ids;
    private MutableMoment moments;
    private ApplicationUseCaseComposition useCases;
    private Task task;
    private Clock clock;

    @Before public void setUp() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class)
                .allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        ids = new SequenceIds();
        moments = new MutableMoment(1_000_000L);
        clock = new Clock() {
            @Override public LocalDate today() { return TODAY; }
            @Override public LocalTime time() { return LocalTime.NOON; }
        };
        useCases = new ApplicationUseCaseComposition(database, clock, moments, ids,
                de.thonktank.autosecretary.domain.repository.ComboPolicySource.defaults());
        useCases.catalog.definitions.create(laundryTask());
        task = repository.catalog.allTasks().get(0);
        useCases.flows.saveGraph.execute(LaundryFlowFixture.graph(task, laundryTask().steps, 3, repository));
        assertTrue(useCases.today.materializeDue.execute());
    }

    @After public void tearDown() { database.close(); }

    @Test public void dueLaundryCreatesOnlyCandidatesAndOneNonEmptySheet() {
        assertEquals(4, repository.flows.flowCandidates(task.id).size());
        assertTrue(activeRuns().isEmpty());
        assertTrue(consumingResources().isEmpty());
        assertTrue(repository.today.openOccurrences().isEmpty());
        Dashboard dashboard = useCases.today.loadDashboard.execute(TODAY);
        assertEquals(1, dashboard.flowTaskSheets.size());
        assertEquals(4, dashboard.flowTaskSheets.get(0).entries.size());
        assertTrue(dashboard.flowRuns.isEmpty());
        assertFalse(useCases.today.materializeDue.execute());
    }

    @Test public void foregroundAndWidgetExposeAppOwnedDurationAction() {
        Dashboard dashboard = useCases.today.loadDashboard.execute(TODAY);
        var detail = mapper().mapOverview(dashboard, TODAY).openTasks.get(0).detail;
        assertEquals("Wäsche waschen", detail.title());
        assertEquals("Buntwäsche", detail.steps.get(0).title);
        assertEquals(StepExecutionUiAction.Kind.START_FLOW_CANDIDATE_WITH_DELAY,
                detail.steps.get(0).activeAction.kind);
        assertEquals(TWO_HOURS, detail.steps.get(0).activeAction.proposedDelayMillis);
        assertFalse(detail.allowBulkComplete);
        WidgetDashboardUiModel widget = new WidgetDashboardMapper(texts()).map(useCases.today.loadDashboard.focus(TODAY));
        assertTrue(widget.focus.requiresApp);
        assertTrue(widget.focus.steps.get(0).requiresApp);
    }

    @Test public void atomicStartCreatesRunAndSnapshotsChosenDuration() {
        FlowCandidate colors = candidate("colors");
        StartFlowCandidateResult result = useCases.flows.startFlowCandidate.execute(
                colors.id, TWO_HOURS);
        assertEquals(StartFlowCandidateResult.Status.STARTED, result.status);
        assertNull(repository.flows.findFlowCandidate(colors.id));
        FlowGraphRun run = run(result.runId);
        assertEquals(FlowGraphRun.State.WAITING_TIME, run.steps.get(run.startStepId).state);
        assertEquals(1, run.steps.values().stream().filter(step -> step.actionAtEpochMillis != null).count());
        assertEquals(Long.valueOf(moments.nowEpochMillis() + TWO_HOURS), run.nextReadyAt());
        assertEquals(Long.valueOf(TWO_HOURS), run.steps.get(run.startStepId).chosenDelayMillis);
        assertEquals(1, consumingUnits("washer"));
        assertEquals(1, consumingUnits("dry"));
    }

    @Test public void compactReadsKeepWakeupWithoutACardAndFollowFrozenOffers() {
        var reader = useCases.today.loadDashboard;
        start("colors", TWO_HOURS);
        var wait = reader.focus(TODAY);
        assertNull(wait.first);
        assertEquals(Long.valueOf(moments.nowEpochMillis() + TWO_HOURS), wait.nextDeadline);
        moments.advance(TWO_HOURS);
        useCases.flows.activateReadyFlows.execute();
        var expected = AgendaReference.focus(reader.execute(TODAY), TODAY);
        var actual = reader.focus(TODAY);
        assertEquals(expected.nextDeadline, actual.nextDeadline);
        assertEquals(expected.first.key, actual.first.key);
        assertEquals(expected.first.steps.get(0).id, actual.first.steps.get(0).id);
        assertEquals("Buntwäsche: Aufhängen", reader.agenda(TODAY).items.get(0).steps.get(0).title);
    }

    @Test public void washerAndDryingCapacityRejectCompetingStartsWithoutLosingCandidates() {
        FlowGraphRun first = start("colors", TWO_HOURS);
        assertTrue(useCases.today.loadDashboard.execute(TODAY).flowTaskSheets.isEmpty());

        FlowCandidate whites = candidate("whites");
        StartFlowCandidateResult washerRejected = useCases.flows.startFlowCandidate.execute(
                whites.id, TWO_HOURS);
        assertEquals(StartFlowCandidateResult.Status.CAPACITY_CHANGED, washerRejected.status);
        assertNotNull(repository.flows.findFlowCandidate(whites.id));
        assertEquals(1, activeRuns().size());
        assertEquals(1, consumingUnits("washer"));

        hang(first);
        for (String seed : Arrays.asList("whites", "sheets")) startAndHang(seed);
        assertEquals(3, consumingUnits("dry"));
        assertEquals(0, consumingUnits("washer"));
        Dashboard dashboard = useCases.today.loadDashboard.execute(TODAY);
        assertTrue(dashboard.flowTaskSheets.isEmpty());
        FlowCandidate towels = candidate("towels");
        StartFlowCandidateResult dryingRejected = useCases.flows.startFlowCandidate.execute(
                towels.id, TWO_HOURS);
        assertEquals(StartFlowCandidateResult.Status.CAPACITY_CHANGED, dryingRejected.status);
        assertNotNull(repository.flows.findFlowCandidate(towels.id));
        assertEquals(3, activeRuns().size());
    }

    @Test @Config(sdk = 35)
    public void staleExecutionCounterDoesNotReuseHistoryKeyOrBreakDashboard() {
        FlowGraphRun active = start("colors", TWO_HOURS);
        List<Occurrence> history = repository.occurrences(task.id);
        assertEquals(1, history.size());
        Occurrence previous = history.get(0);
        int earnedXp = repository.rewards.xp();
        database.getOpenHelper().getWritableDatabase().execSQL(
                "UPDATE step_flow_runs SET nextExecutionSequence=? WHERE id=?",
                new Object[]{previous.flowExecutionSequence, active.id});
        moments.advance(TWO_HOURS);
        assertTrue(useCases.flows.activateReadyFlows.execute());
        TodayUiModel dashboard = overview();
        assertEquals("Buntwäsche: Aufhängen", dashboard.openTasks.get(0).detail.steps.get(0).title);
        List<Occurrence> after = repository.occurrences(task.id);
        assertEquals(2, after.size());
        Occurrence retained = after.stream().filter(value -> value.id.equals(previous.id)).findFirst().orElseThrow();
        assertEquals(previous.sourceKey, retained.sourceKey);
        assertEquals(previous.state, retained.state);
        assertEquals(earnedXp, repository.rewards.xp());
        Occurrence offered = after.stream().filter(value -> value.state == OccurrenceState.OPEN).findFirst().orElseThrow();
        assertTrue(offered.flowExecutionSequence > previous.flowExecutionSequence);
        assertEquals(1, repository.steps.occurrenceSteps(offered.id).size());
        assertFalse(useCases.flows.activateReadyFlows.execute());
        assertEquals(2, repository.occurrences(task.id).size());
    }

    @Test public void followUpsShareSheetAndKeepOriginTitle() {
        FlowGraphRun run = start("colors", TWO_HOURS);
        moments.advance(TWO_HOURS);
        useCases.flows.activateReadyFlows.execute();
        TodayUiModel hanging = overview();
        assertEquals("Buntwäsche: Aufhängen", hanging.openTasks.get(0).detail.steps.get(0).title);
        assertEquals(1, hanging.openTasks.get(0).detail.steps.size());
        var headerAction = hanging.openTasks.get(0).row.singleFlowAction;
        assertSame(hanging.openTasks.get(0).detail.steps.get(0).activeAction, headerAction);
        assertEquals(openStep(run).id, headerAction.stepId);
        useCases.flows.runtime.complete(openStep(run).id, ONE_DAY);
        assertEquals(3, useCases.today.loadDashboard.execute(TODAY)
                .flowTaskSheets.get(0).entries.size());
        moments.advance(ONE_DAY);
        useCases.flows.activateReadyFlows.execute();
        run = run(run.id);
        assertEquals("Buntwäsche: Abhängen", overview().openTasks.get(0).detail.steps.get(0).title);
        useCases.flows.runtime.complete(openStep(run).id, null);
        run = run(run.id);
        assertEquals("Buntwäsche: Wegräumen", overview().openTasks.get(0).detail.steps.get(0).title);
        useCases.flows.runtime.complete(openStep(run).id, null);
        assertTrue(run(run.id).collected);
        assertEquals(3, useCases.today.loadDashboard.execute(TODAY)
                .flowTaskSheets.get(0).entries.size());
    }

    @Test public void notReadyKeepsDryingPlaceAndHidesRunStep() {
        FlowGraphRun run = startAndHang("colors");
        moments.advance(ONE_DAY);
        useCases.flows.activateReadyFlows.execute();
        run = run(run.id);
        String stepId = openStep(run).id;
        String waitId = run.steps.values().stream().filter(step -> step.source.id.equals("hang"))
                .findFirst().orElseThrow().waitId();
        assertTrue(useCases.flows.runtime.adjustWait(run.id, waitId, moments.nowEpochMillis() + ONE_DAY));
        assertEquals(1, consumingUnits("dry"));
        assertTrue(useCases.today.loadDashboard.execute(TODAY).flowTaskSheets.get(0).entries
                .stream().noneMatch(value -> value.targetId.equals(stepId)));
        moments.advance(ONE_DAY);
        useCases.flows.activateReadyFlows.execute();
        assertEquals(stepId, openStep(run(run.id)).id);
    }

    @Test public void deferMovesOnlySheetBehindNormalWork() {
        useCases.catalog.definitions.create(TaskDefinition.basic("Abwasch", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.singletonList("Spülen")));
        useCases.today.materializeDue.execute();
        String sheetId = useCases.today.loadDashboard.execute(TODAY)
                .flowTaskSheets.get(0).placement.id;
        assertTrue(useCases.today.moveItem.execute(
                de.thonktank.autosecretary.domain.model.TodayPlacement.Kind.FLOW_TASK_SHEET,
                sheetId, de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.LATER));
        TodayUiModel mapped = overview();
        assertEquals("Abwasch", mapped.openTasks.get(0).detail.title());
        assertEquals(4, repository.flows.flowCandidates(task.id).size());
        assertTrue(activeRuns().isEmpty());
        assertTrue(consumingResources().isEmpty());
    }

    @Test public void normalAndFlowCardsShareLaterAndTitleOrderingWithoutStartingWork() {
        useCases.catalog.definitions.create(TaskDefinition.basic("Abwasch", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, Collections.singletonList("Spülen")));
        useCases.today.materializeDue.execute();
        String normal = repository.today.openOccurrences().get(0).id;
        String sheet = useCases.today.loadDashboard.execute(TODAY).flowTaskSheets.get(0).placement.id;
        useCases.today.moveItem.execute(TodayPlacement.Kind.OCCURRENCE, normal,
                de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.FIRST);
        useCases.today.moveItem.execute(TodayPlacement.Kind.OCCURRENCE, normal,
                de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.LATER);
        assertEquals(sheet, overview().openTasks.get(0).detail.itemId());
        useCases.today.moveItem.execute(TodayPlacement.Kind.OCCURRENCE, normal,
                de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.LATER);
        assertEquals(TaskSlot.MIDDAY, overview()
                .openTasks.get(1).row.slot);
        useCases.today.moveItem.execute(TodayPlacement.Kind.OCCURRENCE, normal,
                de.thonktank.autosecretary.domain.usecase.MoveTodayItem.Action.FIRST);
        assertEquals(normal, overview().openTasks.get(0).detail.itemId());
        assertEquals(4, repository.flows.flowCandidates(task.id).size());
        assertTrue(activeRuns().isEmpty());
        assertTrue(consumingResources().isEmpty());
    }

    @Test public void mixedQueueUsesCanonicalRanksWithPartiallyAndFullyDeferredSteps() {
        TaskId fullTask = useCases.catalog.definitions.create(TaskDefinition.basic("Ganz zurückgestellt",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Einzelschritt")));
        TaskId partialTask = useCases.catalog.definitions.create(TaskDefinition.basic("Teilweise zurückgestellt",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Erster", "Zweiter")));
        useCases.today.materializeDue.execute();
        var full = repository.today.openOccurrence(fullTask);
        var partial = repository.today.openOccurrence(partialTask);
        var fullStep = repository.steps.occurrenceSteps(full.id).get(0);
        var partialSteps = repository.steps.occurrenceSteps(partial.id);
        String sheet = useCases.today.loadDashboard.execute(TODAY).flowTaskSheets.get(0).placement.id;
        String fk = "OCCURRENCE:" + full.id, pk = "OCCURRENCE:" + partial.id;
        String sk = "FLOW_TASK_SHEET:" + sheet;
        repository.placements.putTodayPlacements(List.of(
                new TodayPlacement(TodayPlacement.Kind.OCCURRENCE, full.id, TODAY, TaskSlot.MORNING, 0),
                new TodayPlacement(TodayPlacement.Kind.OCCURRENCE, partial.id, TODAY, TaskSlot.MORNING, 1),
                new TodayPlacement(TodayPlacement.Kind.FLOW_TASK_SHEET, sheet, TODAY, TaskSlot.MORNING, 2)));
        var move = useCases.today.moveItem;
        assertTrue(move.tomorrow(TodayPlacement.Kind.OCCURRENCE, full.id, fullStep.id));
        assertTrue(move.tomorrow(TodayPlacement.Kind.OCCURRENCE, partial.id, partialSteps.get(1).id));
        assertFalse(move.drop(fk, sk, false));
        assertTrue(move.drop(sk, pk, false));
        var data = useCases.today.loadDashboard.execute(TODAY);
        var visible = de.thonktank.autosecretary.domain.today.TodayQueue.visible(data, TODAY);
        assertEquals(List.of(sk, pk), visible.stream().map(e -> e.key()).toList());
        assertEquals(List.of(partialSteps.get(0).id),
                visible.get(1).task.steps.stream().map(step -> step.id).toList());
        var saved = de.thonktank.autosecretary.domain.today.TodayQueue.placementsByKey(
                repository.placements.todayPlacements());
        assertEquals(0, saved.get(fk).position);
        assertEquals(1, saved.get(sk).position);
        assertEquals(2, saved.get(pk).position);
        assertTrue(move.drop(pk, sk, false));
        data = useCases.today.loadDashboard.execute(TODAY);
        assertEquals(partial.id, mapper().mapOverview(data, TODAY).openTasks.get(0).detail.itemId());
        assertEquals(partial.id, new WidgetDashboardMapper((id, args) -> "text").map(useCases.today.loadDashboard.focus(TODAY)).focus.itemId);
        var agenda = useCases.today.loadDashboard.agenda(TODAY);
        assertEquals(List.of(pk, sk), agenda.items.stream().map(item -> item.key).toList());
        assertEquals(List.of(partialSteps.get(0).id), agenda.items.get(0).steps.stream().map(step -> step.id).toList());
        assertEquals(2, repository.placements.resumptions().size());
        assertEquals(4, repository.flows.flowCandidates(task.id).size());
        assertTrue(activeRuns().isEmpty());
        assertTrue(consumingResources().isEmpty());
        assertEquals(0, repository.rewards.xp());
    }

    @Test public void recompositionPreservesCandidatesAndStartedRuns() {
        FlowGraphRun run = start("colors", TWO_HOURS);
        ApplicationUseCaseComposition reloaded = new ApplicationUseCaseComposition(database,
                clock, moments, ids,
                de.thonktank.autosecretary.domain.repository.ComboPolicySource.defaults());
        assertNotNull(run(run.id));
        assertEquals(3, repository.flows.flowCandidates(task.id).size());
        Dashboard dashboard = reloaded.today.loadDashboard.execute(TODAY);
        assertEquals(1, dashboard.flowRuns.size());
        assertTrue(dashboard.flowTaskSheets.isEmpty());
    }

    private FlowGraphRun startAndHang(String seed) {
        return hang(start(seed, TWO_HOURS));
    }

    private FlowGraphRun hang(FlowGraphRun run) {
        moments.advance(TWO_HOURS);
        useCases.flows.activateReadyFlows.execute();
        run = run(run.id);
        useCases.flows.runtime.complete(openStep(run).id, ONE_DAY);
        return run(run.id);
    }

    private FlowGraphRun start(String seed, long delay) {
        StartFlowCandidateResult result = useCases.flows.startFlowCandidate.execute(
                candidate(seed).id, delay);
        assertEquals(StartFlowCandidateResult.Status.STARTED, result.status);
        return run(result.runId);
    }

    private FlowCandidate candidate(String seed) {
        return repository.flows.flowCandidates(task.id).stream()
                .filter(value -> value.seedStepId.equals(seed)).findFirst()
                .orElseThrow(AssertionError::new);
    }

    private FlowGraphRun.Step openStep(FlowGraphRun run) {
        List<FlowGraphRun.Step> open = run(run.id).availableSteps();
        assertEquals(1, open.size());
        return open.get(0);
    }

    private int consumingUnits(String resourceId) {
        int result = 0;
        String name = resourceId.equals("washer") ? "Waschmaschine" : "Trockenplatz";
        String id = repository.capacities.capacityResources().stream().filter(value -> value.name.equals(name))
                .findFirst().orElseThrow().id;
        for (FlowGraphRun.Lease value : consumingResources())
            if (id.equals(value.resourceId)) result += value.units;
        return result;
    }

    private FlowGraphRun run(String id) {
        return repository.transactions.inTransaction(() -> repository.graphRuns.find(id).run);
    }

    private List<FlowGraphRunRecord> activeRuns() {
        return repository.transactions.inTransaction(repository.graphRuns::active);
    }

    private List<FlowGraphRun.Lease> consumingResources() {
        return activeRuns().stream().flatMap(record -> record.run.leases.stream())
                .filter(lease -> lease.state.consumesCapacity()).toList();
    }

    private TodayUiModel overview() {
        return mapper().mapOverview(useCases.today.loadDashboard.execute(TODAY), TODAY);
    }

    private DashboardProjection mapper() { return DashboardTexts.projection(texts()); }
    private AndroidUiTextProvider texts() {
        return new AndroidUiTextProvider(ApplicationProvider.getApplicationContext());
    }

    private static TaskDefinition laundryTask() {
        List<TaskStepDefinition> steps = new ArrayList<>();
        steps.add(step("colors", "Buntwäsche", StepActivationKind.SCHEDULED, 0));
        steps.add(step("whites", "Weißwäsche", StepActivationKind.SCHEDULED, 1));
        steps.add(step("sheets", "Bettwäsche", StepActivationKind.SCHEDULED, 2));
        steps.add(step("towels", "Handtücher", StepActivationKind.SCHEDULED, 3));
        steps.add(step("hang", "Aufhängen", StepActivationKind.FOLLOW_UP, 4));
        steps.add(step("take-down", "Abhängen", StepActivationKind.FOLLOW_UP, 5));
        steps.add(step("put-away", "Wegräumen", StepActivationKind.FOLLOW_UP, 6));
        return new TaskDefinition("Wäsche waschen", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", steps);
    }

    private static TaskStepDefinition step(String id, String text, StepActivationKind kind,
                                           int position) {
        StepAmount amount = kind == StepActivationKind.SCHEDULED
                ? StepAmount.duration(2 * 60 * 60) : StepAmount.none();
        return de.thonktank.autosecretary.testing.StepTestFixtures.definition(id, position, text,
                0, 0, amount, "Notiz:" + id, kind);
    }

    private static final class SequenceIds implements IdGenerator {
        private int next;
        @Override public String nextId() { return "runtime-" + ++next; }
    }

    private static final class MutableMoment implements MomentSource {
        private long now;
        MutableMoment(long now) { this.now = now; }
        @Override public long nowEpochMillis() { return now; }
        void advance(long millis) { now += millis; }
    }
}

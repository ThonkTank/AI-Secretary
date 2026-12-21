package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import static org.junit.Assert.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.DashboardRow;
import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.testing.ReferenceLedger;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.presentation.DashboardTexts;
import de.thonktank.autosecretary.presentation.UiTextProvider;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction;
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.testing.StepTestFixtures;

import org.junit.Test;

public final class DashboardRewardProjectionTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 21);

    @Test public void stepDewAndRoutineVesselExposeTheirMultipliedResults() {
        TaskId taskId = TaskId.of("routine");
        Task task = Task.restore(taskId, "Routine", Recurrence.DAILY, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, 1, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
        Occurrence occurrence = new Occurrence("today", taskId, TODAY, TaskSlot.MORNING,
                OccurrenceState.OPEN, 1, null);
        OccurrenceStep done = StepTestFixtures.occurrence("done", occurrence.id, 0, "Fertig", true,
                StepAmount.none(), "",
                Collections.emptyList(), "template-done", "step:done");
        OccurrenceStep open = StepTestFixtures.occurrence("open", occurrence.id, 1, "Offen", false,
                StepAmount.none(), "",
                Collections.emptyList(), "template-open", "step:open");
        ReferenceLedger earned = new ReferenceLedger(List.of(new RewardBooking("step", "tx-step",
                occurrence.id, done.id, done.comboOwnerId, RewardBooking.Kind.STEP_EARNED,
                RewardBooking.Target.VESSEL, 15, 0, TODAY, null)));
        DashboardTask item = new DashboardTask(task, occurrence,
                java.util.Arrays.asList(done, open), earned.display(), 0);
        Map<String, ComboProgress> combos = new HashMap<>();
        combos.put(done.comboOwnerId, new ComboProgress(done.comboOwnerId, taskId,
                ComboProgress.Kind.STEP, 1, TODAY));
        combos.put(open.comboOwnerId, new ComboProgress(open.comboOwnerId, taskId,
                ComboProgress.Kind.STEP, 1, TODAY));
        combos.put(ComboProgress.taskOwner(taskId), new ComboProgress(
                ComboProgress.taskOwner(taskId), taskId, ComboProgress.Kind.TASK, 1, TODAY));
        Occurrence completedOccurrence = new Occurrence("completed", taskId, TODAY,
                TaskSlot.MORNING, OccurrenceState.COMPLETED, 0, TODAY);
        var completed = new DashboardRow.History(task, completedOccurrence, 23, false);
        DashboardTask sameOccurrenceDifferentObject = new DashboardTask(task, occurrence,
                java.util.Arrays.asList(done, open), earned.display(), 0);

        TodayUiModel model = DashboardTexts.projection(new ResourceNames()).mapOverview(
                new Dashboard(0, List.of(item, sameOccurrenceDifferentObject), combos, List.of(), List.of(),
                        List.of(), Set.of(), List.of(), List.of(), List.of(completed)), TODAY);

        FocusTaskUiModel focus = model.select(model.openTasks.get(0).key()).focus;
        var header = model.openTasks.get(0).row;
        assertTrue(focus.harvestReady);
        assertFalse(header.vessel.ready);
        assertEquals(1, header.done);
        assertEquals(2, header.total);
        assertTrue(header.canEndDay());
        assertSame(focus.actionTarget, ((TodayAction.RequestEndDay) header.swipeRight(false)).target);
        assertEquals("today", ((TodayAction.EndDayHint) header.vesselTap()).occurrenceId);
        assertEquals(15, focus.reward.baseXp);
        assertEquals(23, focus.reward.resultXp);
        assertEquals(1.5d, focus.reward.multiplier, 0d);
        assertEquals(15, focus.steps.get(1).reward.resultXp);
        assertEquals("today", focus.itemId());
        assertEquals(1, model.completedToday.size());
        assertEquals(23, model.completedToday.get(0).awardedXp);
        assertEquals("completed", model.completedToday.get(0).occurrenceId);
        assertFalse(model.completedToday.get(0).undoAvailable);
        assertEquals(1, model.openTasks.size());
    }

    @Test public void overviewFormatsEachStepOnceForItsRowAndDetail() {
        var items = new ArrayList<DashboardTask>();
        var resumptions = new ArrayList<TaskResumption>();
        for (int i = 0; i < 128; i++) {
            TaskId id = TaskId.of("task-" + i);
            var task = Task.restore(id, "Routine", Recurrence.DAILY, 1, 0,
                    false, "", false, false, TODAY, null, null, TODAY, i, false,
                    null, TaskBoundKind.FOREVER, null, null, null, null, "");
            var occurrence = new Occurrence("work-" + i, id, TODAY, TaskSlot.MORNING,
                    OccurrenceState.OPEN, i, null);
            var steps = new ArrayList<OccurrenceStep>();
            for (int j = 0; j < 8; j++) {
                String key = occurrence.id + "-" + j;
                steps.add(StepTestFixtures.occurrence(key, occurrence.id, j,
                        "Schritt", false, StepAmount.repetitions(5),
                        "", Collections.emptyList(), "source-" + key, "step-" + key));
                resumptions.add(TaskResumption.deferUntil(
                        TodayPlacement.Kind.OCCURRENCE,
                        occurrence.id, key, j == 0 ? TODAY.plusDays(1) : TODAY));
            }
            items.add(new DashboardTask(task, occurrence, steps));
        }
        var formatted = new AtomicInteger();
        var mapper = DashboardTexts.projection((resource, arguments) -> {
            if (resource == R.string.step_amount_reps_summary) formatted.incrementAndGet();
            return Integer.toString(resource);
        });
        var day = mapper.mapOverview(new Dashboard(0, items, Map.of(), List.of(),
                List.of(), List.of(), Set.of(), List.of(), resumptions, List.of()), TODAY);
        assertEquals(128, day.openTasks.size());
        for (var entry : day.openTasks) {
            assertEquals(7, entry.detail.steps.size());
            assertEquals(7, entry.row.total);
            assertSame(entry.row.actionTarget, entry.detail.actionTarget);
            assertSame(entry.row.reward, entry.detail.reward);
        }
        var complete = day.select(null, TaskListScope.ALL).executions;
        assertEquals(128, complete.size());
        for (int i = 0; i < complete.size(); i++) {
            var entry = complete.get(i);
            var visible = day.openTasks.get(i);
            assertEquals(visible.key(), entry.key());
            assertSame(visible.detail.steps.get(0), entry.detail.steps.get(1));
            assertEquals(8, entry.detail.steps.size());
            assertEquals(8, entry.row.total);
        }
        assertEquals(128 * 8, formatted.get());
    }

    @Test public void visibleAndDeferredFlowCandidatesShareTheSameProjectedStep() {
        TaskId id = TaskId.of("flow");
        Task task = Task.restore(id, "Ablauf", Recurrence.DAILY, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, 0, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
        var placement = new FlowTaskSheetPlacement("sheet", id, TaskSlot.MORNING, TODAY, 0);
        var entries = new ArrayList<FlowTaskSheet.Entry>();
        for (String name : List.of("Jetzt", "Morgen")) {
            var template = StepTestFixtures.template("template-" + name, id, entries.size(),
                    name, 0, StepAmount.repetitions(5), "");
            var candidate = new FlowCandidate(name, id, template.id, name, TODAY,
                    TaskSlot.MORNING, entries.size(), 0);
            entries.add(FlowTaskSheet.Entry.candidate(candidate, template, FlowDelayPolicy.fixed(0), null));
        }
        var sheet = new FlowTaskSheet(placement, task, entries);
        var tomorrow = TaskResumption.deferUntil(TodayPlacement.Kind.FLOW_TASK_SHEET,
                placement.id, "Morgen", TODAY.plusDays(1));
        var day = DashboardTexts.projection(new ResourceNames()).mapOverview(new Dashboard(0, List.of(),
                Map.of(), List.of(), List.of(sheet), List.of(), Set.of(), List.of(), List.of(tomorrow), List.of()), TODAY);
        var visible = day.openTasks.get(0).detail.steps;
        var all = day.execution(day.openTasks.get(0).key(), TaskListScope.ALL).detail.steps;
        assertEquals(1, visible.size());
        assertEquals(2, all.size());
        assertSame(visible.get(0), all.get(0));
        assertEquals("Morgen", all.get(1).title);

        String key = day.openTasks.get(0).key();
        var catalog = TaskListCatalog.empty();
        var todayHeader = TaskListProjection.header(day, catalog, key);
        var allHeader = TaskListProjection.header(day.select(null, TaskListScope.ALL), catalog, key);
        assertSame(visible.get(0).activeAction, todayHeader.singleFlowAction);
        assertEquals("Jetzt", todayHeader.singleFlowAction.stepId);
        assertNull(allHeader.singleFlowAction);
        assertEquals(key, ((TodayAction.SelectTask) allHeader.swipeRight(false)).item.key());
        assertNull(allHeader.swipeRight(true));
    }

    @Test public void soleCollectionIsOneHeaderActionWithoutAnExtraStep() {
        var ready = FlowChainFixtures.run("finished", "Wäsche", FlowChainUiModel.Mode.READY, 4000);
        var waiting = FlowChainFixtures.run("waiting", "Wäsche", FlowChainUiModel.Mode.COUNTDOWN, 4000);
        Task task = Task.restore(ready.taskId, "Wäsche", Recurrence.DAILY, 1, 0,
                false, "", false, false, TODAY, null, null, TODAY, 0, false,
                null, TaskBoundKind.FOREVER, null, null, null, null, "");
        var placement = new FlowTaskSheetPlacement("sheet", task.id, TaskSlot.MORNING, TODAY, 0);
        var runs = List.of(waiting, ready);
        var sheet = new FlowTaskSheet(placement, task, List.of(FlowTaskSheet.Entry.collection(ready)), runs);
        var day = DashboardTexts.projection(new ResourceNames()).mapOverview(new Dashboard(0, List.of(),
                Map.of(), runs, List.of(sheet), List.of()), TODAY);
        var card = day.openTasks.get(0);
        assertTrue(card.detail.steps.isEmpty());
        assertEquals(1, card.row.total);
        assertEquals(0, card.row.done);
        assertEquals(StepExecutionUiAction.Kind.COLLECT_FLOW, card.row.singleFlowAction.kind);
        assertEquals("finished", card.row.singleFlowAction.stepId);
        assertEquals("sheet", ((TodayAction.SelectTask) card.row.vesselTap()).item.id);
    }

    private static final class ResourceNames implements UiTextProvider {
        @Override public String text(int resourceId, Object... arguments) {
            return String.valueOf(resourceId);
        }
    }
}

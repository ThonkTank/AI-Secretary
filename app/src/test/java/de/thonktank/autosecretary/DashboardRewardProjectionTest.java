package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;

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
                java.util.Arrays.asList(done, open), false, earned.display(), TaskSlot.MORNING, 0, false);
        Map<String, ComboProgress> combos = new HashMap<>();
        combos.put(done.comboOwnerId, new ComboProgress(done.comboOwnerId, taskId,
                ComboProgress.Kind.STEP, 1, TODAY));
        combos.put(open.comboOwnerId, new ComboProgress(open.comboOwnerId, taskId,
                ComboProgress.Kind.STEP, 1, TODAY));
        combos.put(ComboProgress.taskOwner(taskId), new ComboProgress(
                ComboProgress.taskOwner(taskId), taskId, ComboProgress.Kind.TASK, 1, TODAY));
        Occurrence completedOccurrence = new Occurrence("completed", taskId, TODAY,
                TaskSlot.MORNING, OccurrenceState.COMPLETED, 0, TODAY);
        DashboardTask completed = new DashboardTask(task, completedOccurrence,
                Collections.emptyList(), true, new ReferenceLedger(List.of(new RewardBooking("head",
                        "tx-head", completedOccurrence.id, null, ComboProgress.taskOwner(taskId),
                        RewardBooking.Kind.SINGLE_COMPLETION, RewardBooking.Target.HEAD, 23, 0,
                        TODAY, null))).display(), TaskSlot.MORNING, 0, false);
        DashboardTask sameOccurrenceDifferentObject = new DashboardTask(task, occurrence,
                java.util.Arrays.asList(done, open), false, earned.display(), TaskSlot.MORNING, 0, false);

        TodayUiModel model = DashboardTexts.projection(new ResourceNames()).map(
                new Dashboard(0, java.util.Arrays.asList(
                        completed, item, sameOccurrenceDifferentObject), combos), TODAY);

        FocusTaskUiModel focus = model.focus;
        assertEquals(15, focus.reward.baseXp);
        assertEquals(23, focus.reward.resultXp);
        assertEquals(1.5d, focus.reward.multiplier, 0d);
        assertEquals(15, focus.steps.get(1).reward.resultXp);
        assertEquals("today", focus.itemId());
        assertEquals(1, model.completedToday.size());
        assertEquals("completed", model.completedToday.get(0).occurrenceId);
        org.junit.Assert.assertFalse(model.completedToday.get(0).undoAvailable);
        assertEquals(0, model.timeline.size());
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
            items.add(new DashboardTask(task, occurrence, steps, false));
        }
        var formatted = new AtomicInteger();
        var mapper = DashboardTexts.projection((resource, arguments) -> {
            if (resource == R.string.step_amount_reps_summary) formatted.incrementAndGet();
            return Integer.toString(resource);
        });
        var day = mapper.mapOverview(new Dashboard(0, items, Map.of(), List.of(),
                List.of(), List.of(), Set.of(), List.of(), resumptions), TODAY);
        assertEquals(128, day.openTasks.size());
        for (var entry : day.openTasks) {
            assertEquals(7, entry.detail.steps.size());
            assertEquals(7, entry.row.steps.size());
            org.junit.Assert.assertSame(entry.row.actionTarget, entry.detail.actionTarget);
            org.junit.Assert.assertSame(entry.row.reward, entry.detail.reward);
        }
        assertEquals(128, day.otherTasks.size());
        for (var entry : day.otherTasks) {
            assertEquals(8, entry.detail.steps.size());
            assertEquals(8, entry.row.steps.size());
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
                Map.of(), List.of(), List.of(sheet), List.of(), Set.of(), List.of(), List.of(tomorrow)), TODAY);
        var visible = day.openTasks.get(0).detail.steps;
        var all = day.otherTasks.get(0).detail.steps;
        assertEquals(1, visible.size());
        assertEquals(2, all.size());
        org.junit.Assert.assertSame(visible.get(0), all.get(0));
        assertEquals("Morgen", all.get(1).title);
    }

    private static final class ResourceNames implements UiTextProvider {
        @Override public String text(int resourceId, Object... arguments) {
            return String.valueOf(resourceId);
        }
    }
}

package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.Test;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;

public final class DashboardProjectionTest {
    private static final LocalDate DATE = LocalDate.of(2026, 12, 16);
    private static final TodayPlacement.Kind OCCURRENCE = TodayPlacement.Kind.OCCURRENCE;
    private final DashboardProjection projection = new DashboardProjection(new DashboardProjection.Labels() {
        @Override public String markDone() { return "Abschließen"; }
        @Override public String allDone() { return "Fertig"; }
        @Override public String tomorrow() { return "Morgen"; }
        @Override public String compactAmount(StepAmount amount) { return ""; }
        @Override public String tau(int xp) { return xp + " Tau"; }
        @Override public String placement(TaskSlot slot) { return "→ " + slot.name(); }
        @Override public String softTime(TaskSlot slot, boolean ongoing) { return slot.name(); }
    });

    @Test public void visibleAndHiddenKeepDisplayOrderAndOriginalActionSlots() {
        var hidden = new TodayPlacement(OCCURRENCE, "hidden", DATE, TaskSlot.MIDDAY, 0);
        var moved = new TodayPlacement(OCCURRENCE, "moved", DATE, TaskSlot.EVENING, 1);
        var dashboard = new Dashboard(0, List.of(task("base", 0), task("moved", 1), task("hidden", 2)),
                Map.of(), List.of(), List.of(), List.of(moved, hidden), Set.of(hidden.key()));
        var overview = projection.mapOverview(dashboard, DATE);
        assertEquals(2, overview.openTasks.size());
        var first = overview.openTasks.get(0);
        assertEquals("moved", first.row.itemId);
        assertSame(first.row, overview.timeline.get(0).task);
        assertSame(first.row.actionTarget, first.detail.actionTarget);
        assertSame(first.row.reward, first.detail.reward);
        assertEquals(TaskSlot.EVENING, first.row.slot);
        assertEquals(TaskSlot.MORNING, first.detail.actionTarget.slot);
        assertEquals("→ EVENING", first.detail.placementLabel);
        assertEquals("EVENING", first.row.softTime);
        assertEquals(1, overview.hiddenTasks.size());
        assertEquals(TaskSlot.MIDDAY, overview.hiddenTasks.get(0).slot);
        assertEquals("hidden", overview.otherTasks.get(0).row.itemId);
        var focused = projection.map(dashboard, DATE);
        assertEquals("moved", focused.focus.itemId());
        assertEquals("base", focused.timeline.get(0).task.itemId);
    }

    @Test public void nextDayReleasesBothPlacementAndResumptionWithoutMovingTheDeadline() {
        var placement = new TodayPlacement(OCCURRENCE, "placed", DATE.plusDays(1), TaskSlot.LATER, 0);
        var held = TaskResumption.deferUntil(OCCURRENCE, "held", null, DATE.plusDays(1));
        var dashboard = new Dashboard(0, List.of(task("held", 0), task("placed", 1)), Map.of(),
                List.of(), List.of(), List.of(placement), Set.of(), List.of(), List.of(held), List.of());
        var before = projection.mapOverview(dashboard, DATE);
        assertTrue(before.openTasks.isEmpty());
        assertEquals(2, before.otherTasks.size());
        for (var entry : before.otherTasks) {
            assertTrue(entry.tomorrow);
            assertFalse(entry.row.overdue);
            assertFalse(entry.detail.overdue);
        }
        var after = projection.mapOverview(dashboard, DATE.plusDays(1));
        assertEquals(2, after.openTasks.size());
        assertTrue(after.otherTasks.isEmpty());
        assertEquals("placed", after.openTasks.get(0).row.itemId);
        for (var entry : after.openTasks) {
            assertTrue(entry.row.overdue);
            assertTrue(entry.detail.overdue);
            assertEquals("Abschließen", entry.detail.nextAction);
        }
    }

    private static DashboardTask task(String name, int order) {
        TaskId id = TaskId.of("task-" + name);
        var task = Task.restore(id, name, Recurrence.ONCE, 1, 0, false, "", false, false,
                DATE.minusDays(2), null, null, DATE.minusDays(2), order, false, null,
                TaskBoundKind.FOREVER, null, null, null, DATE, "");
        var occurrence = new Occurrence(name, id, DATE.minusDays(2), TaskSlot.MORNING,
                OccurrenceState.OPEN, order, null);
        return new DashboardTask(task, occurrence, List.of());
    }
}

package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;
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
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;
import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;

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
        assertNull(overview.focus);
        assertSame(first.row.actionTarget, first.detail.actionTarget);
        assertSame(first.row.reward, first.detail.reward);
        assertEquals(TaskSlot.EVENING, first.row.slot);
        assertEquals(TaskSlot.MORNING, first.detail.actionTarget.slot);
        assertEquals("→ EVENING", first.detail.placementLabel);
        assertEquals("EVENING", first.row.softTime);
        assertEquals(1, overview.hiddenTasks.size());
        assertEquals(TaskSlot.MIDDAY, overview.hiddenTasks.get(0).slot);
        assertEquals("hidden", overview.execution(hidden.key(), TaskListScope.ALL).row.itemId);
        var focused = overview.select(first.key());
        assertSame(overview.openTasks, focused.openTasks);
        assertEquals("moved", focused.focus.itemId());
        assertEquals("base", focused.openTasks.get(1).row.itemId);
    }

    @Test public void allKeepsManualOrderAndAppendsHiddenThenAccumulatedExecutionsOnlyOnce() {
        var routine = task("routine", 0);
        var extra = new DashboardTask(routine.task, new Occurrence("extra", routine.task.id, DATE,
                TaskSlot.MORNING, OccurrenceState.OPEN, 3, null), List.of());
        var moved = new TodayPlacement(OCCURRENCE, "moved", DATE, TaskSlot.EVENING, 0);
        var hidden = TodayPlacement.key(OCCURRENCE, "hidden");
        var dashboard = new Dashboard(0, List.of(routine, task("hidden", 1), task("moved", 2)),
                Map.of(), List.of(), List.of(), List.of(moved), Set.of(hidden),
                List.of(extra), List.of(), List.of());
        var day = projection.mapOverview(dashboard, DATE);
        var todayRows = TaskListProjection.rows(day, null, false);
        assertEquals(2, todayRows.size());
        assertFalse(((TaskListProjection.Execution) todayRows.get(1)).multiple);

        var all = day.select(hidden, TaskListScope.ALL);
        assertEquals(List.of("moved", "routine", "hidden", "extra"),
                all.executions.stream().map(task -> task.row.itemId).toList());
        assertSame(all.executions.get(2).detail, all.focus);
        assertNull(all.select(hidden, TaskListScope.TODAY).focus);
        assertSame(all.executions, all.select(null).executions);
        assertThrows(UnsupportedOperationException.class, all.executions::clear);
        var rows = TaskListProjection.rows(all, null, false);
        assertEquals(4, rows.size());
        for (int i = 0; i < rows.size(); i++) {
            var row = (TaskListProjection.Execution) rows.get(i);
            assertEquals(i < 2, row.inToday);
            assertEquals(i == 1 || i == 3, row.multiple);
            assertSame(all.executions.get(i), row.task);
            assertSame(row.task.row, TaskListProjection.header(all, null, row.key));
        }
    }

    @Test public void calendarRespectsManualOrderAndOnlyInvalidatesTheUnfilteredDay() {
        var moved = new TodayPlacement(OCCURRENCE, "late", DATE, TaskSlot.EVENING, 0);
        var dashboard = new Dashboard(0, List.of(task("early", 0), task("late", 1)),
                Map.of(), List.of(), List.of(), List.of(moved));
        var day = projection.mapOverview(dashboard, DATE);
        var tie = DATE.atTime(18, 0).atZone(java.time.ZoneOffset.UTC);
        var first = new CalendarEventSnapshot("18:00", "A", tie);
        var second = new CalendarEventSnapshot("18:00", "B", tie);
        var last = new CalendarEventSnapshot("18:01", "C", tie.plusMinutes(1));
        var agenda = day.withCalendar(List.of(last, first, second));
        var catalog = TaskListCatalog.empty();
        var list = new TaskListProjection(agenda, catalog, false);
        assertEquals(2, list.taskCount);
        assertEquals(5, list.rows.size());
        assertSame(first, ((TaskListProjection.Calendar) list.rows.get(0)).event);
        assertSame(second, ((TaskListProjection.Calendar) list.rows.get(1)).event);
        assertEquals("late", ((TaskListProjection.Execution) list.rows.get(2)).task.row.itemId);
        assertEquals("early", ((TaskListProjection.Execution) list.rows.get(3)).task.row.itemId);
        assertSame(last, ((TaskListProjection.Calendar) list.rows.get(4)).event);
        assertThrows(UnsupportedOperationException.class, list.rows::clear);
        assertFalse(list.matches(day, catalog, false));
        assertTrue(list.matches(agenda.select(day.openTasks.get(1).key()), catalog, false));
        var all = new TaskListProjection(agenda.select(null, TaskListScope.ALL), catalog, false);
        assertEquals(2, all.rows.size());
        assertTrue(all.matches(day.select(null, TaskListScope.ALL), catalog, false));
        assertEquals(2, TaskListProjection.rows(agenda, catalog, true).size());
        var filtered = new TaskListCatalog(catalog.source, TaskListFilter.defaults().withQuery("other"));
        assertTrue(TaskListProjection.rows(agenda, filtered, false).isEmpty());
        assertFalse(all.matches(projection.mapOverview(dashboard, DATE).select(null, TaskListScope.ALL), catalog, false));
        assertSame(day.openTasks.get(0).row, TaskListProjection.header(day, catalog, day.openTasks.get(0).key()));
        assertNull(TaskListProjection.header(day, filtered, day.openTasks.get(0).key()));
    }

    @Test public void nextDayReleasesBothPlacementAndResumptionWithoutMovingTheDeadline() {
        var placement = new TodayPlacement(OCCURRENCE, "placed", DATE.plusDays(1), TaskSlot.LATER, 0);
        var held = TaskResumption.deferUntil(OCCURRENCE, "held", null, DATE.plusDays(1));
        var dashboard = new Dashboard(0, List.of(task("held", 0), task("placed", 1)), Map.of(),
                List.of(), List.of(), List.of(placement), Set.of(), List.of(), List.of(held), List.of());
        var before = projection.mapOverview(dashboard, DATE);
        assertTrue(before.openTasks.isEmpty());
        var all = before.select(null, TaskListScope.ALL);
        assertEquals(2, all.executions.size());
        for (var entry : all.executions) {
            assertTrue(entry.tomorrow);
            assertFalse(entry.row.overdue);
            assertFalse(entry.detail.overdue);
        }
        var after = projection.mapOverview(dashboard, DATE.plusDays(1));
        assertEquals(2, after.openTasks.size());
        assertSame(after.openTasks, after.select(null, TaskListScope.ALL).executions);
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

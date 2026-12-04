package de.thonktank.autosecretary.presentation.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public final class TaskListProjectionTest {
    @Test public void filterModelIsAndroidFreeAndImmutable() {
        TaskListFilter filter = TaskListFilter.defaults()
                .withQuery("  Gym  ").withSlots(EnumSet.of(TaskSlot.MORNING));

        assertEquals("  Gym  ", filter.query);
        assertEquals(EnumSet.of(TaskSlot.MORNING), filter.slots);
        assertTrue(Arrays.stream(TaskListFilter.class.getDeclaredFields())
                .noneMatch(field -> field.getType().getName().startsWith("android.")));
        assertEquals(EnumSet.of(FilterField.QUERY, FilterField.STATUS, FilterField.SLOTS,
                        FilterField.RECURRENCES, FilterField.WEEKDAY),
                Arrays.stream(TaskListFilter.class.getDeclaredFields())
                        .map(field -> FilterField.valueOf(field.getName().toUpperCase()))
                        .collect(java.util.stream.Collectors.toCollection(
                                () -> EnumSet.noneOf(FilterField.class))));
    }

    private enum FilterField { QUERY, STATUS, SLOTS, RECURRENCES, WEEKDAY }

    @Test public void allIncludesFutureTemplatesAndSortsByPriorityBeforeCatalogOrder() {
        var definition = TaskDefinition.basic("Später", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var due = LocalDate.of(2026, 12, 12);
        var normal = Task.create(TaskId.of("normal"), definition, due, 1);
        var high = Task.create(TaskId.of("high"), definition, due, 2).withPriority(TaskPriority.HIGH);
        var catalog = new TaskListCatalog(TaskListFilter.defaults(), null, List.of(
                new TaskListCatalog.Placement(normal, TaskSlot.MORNING),
                new TaskListCatalog.Placement(normal, TaskSlot.EVENING),
                new TaskListCatalog.Placement(high, TaskSlot.MORNING)));
        assertTrue(TaskListProjection.rows(TodayUiModel.empty(), catalog, false, false).isEmpty());
        var all = TaskListProjection.rows(TodayUiModel.empty(), catalog, true, true);
        assertEquals(3, all.size());
        assertEquals(high.id, all.get(0).definition().task.id);
        assertTrue(all.stream().allMatch(row -> row.entry() == null));
        assertEquals(TaskListDrop.group(all.get(1), true), TaskListDrop.group(all.get(2), true));
        assertFalse(TaskListDrop.rowKey(all.get(1)).equals(TaskListDrop.rowKey(all.get(2))));
        assertFalse(TaskListDrop.movable(all.get(0), Set.of(), false));
        assertTrue(TaskListDrop.movable(all.get(0), Set.of(), true));
        assertFalse(TaskListDrop.compatible(all.get(0), all.get(1), true));
    }
}

package de.thonktank.autosecretary.presentation.tasklist;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskCatalog;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.presentation.today.TaskListScope;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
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
                        FilterField.RECURRENCES),
                Arrays.stream(TaskListFilter.class.getDeclaredFields())
                        .map(field -> FilterField.valueOf(field.getName().toUpperCase()))
                        .collect(java.util.stream.Collectors.toCollection(
                                () -> EnumSet.noneOf(FilterField.class))));
    }

    private enum FilterField { QUERY, STATUS, SLOTS, RECURRENCES }

    @Test public void allIncludesFutureTemplatesAndSortsByPriorityBeforeCatalogOrder() {
        var definition = TaskDefinition.basic("Später", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of());
        var due = LocalDate.of(2026, 12, 12);
        var normal = Task.create(TaskId.of("normal"), definition, due, 1);
        var high = Task.create(TaskId.of("high"), definition, due, 2).withPriority(TaskPriority.HIGH);
        var catalog = new TaskListCatalog(new TaskCatalog(List.of(
                new TaskCatalog.Item(normal, List.of(), List.of(
                        new TaskScheduleEntry("nm", normal.id, TaskSlot.MORNING, 1),
                        new TaskScheduleEntry("ne", normal.id, TaskSlot.EVENING, 1))),
                new TaskCatalog.Item(high, List.of(), List.of(
                        new TaskScheduleEntry("hm", high.id, TaskSlot.MORNING, 2))))), TaskListFilter.defaults());
        assertTrue(TaskListProjection.rows(TodayUiModel.empty(), catalog, false).isEmpty());
        var all = TaskListProjection.rows(TodayUiModel.empty().select(null, TaskListScope.ALL), catalog, true);
        assertEquals(3, all.size());
        assertEquals(high.id, ((TaskListProjection.Template) all.get(0)).definition.task.id);
        assertTrue(all.stream().allMatch(TaskListProjection.Template.class::isInstance));
        assertEquals(TaskListDrop.group(all.get(1), true), TaskListDrop.group(all.get(2), true));
        assertFalse(all.get(1).key.equals(all.get(2).key));
        assertFalse(TaskListDrop.movable(all.get(0), false));
        assertTrue(TaskListDrop.movable(all.get(0), true));
        assertFalse(TaskListDrop.compatible(all.get(0), all.get(1), true));
    }
}

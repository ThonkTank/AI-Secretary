package de.thonktank.autosecretary.presentation.today

import de.thonktank.autosecretary.domain.model.TaskScheduleEntry
import de.thonktank.autosecretary.domain.model.TaskCatalog
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.Task
import de.thonktank.autosecretary.domain.model.TaskDefinition
import de.thonktank.autosecretary.domain.model.TaskId
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TaskDragGroupBoundsTest {
    private fun catalogItem(task: Task, vararg slots: TaskSlot) =
        TaskCatalog.Item(task, emptyList(), slots.mapIndexed { index, slot ->
            TaskScheduleEntry(task.id.value + slot.name, task.id, slot, index.toLong())
        })

    @Test fun clippedUnequalPriorityGroupsStillChooseTheActualSide() {
        val definition = TaskDefinition.basic("Task", TaskSlot.MORNING, Recurrence.DAILY,
            1, 0, emptyList())
        val due = LocalDate.of(2026, 12, 16)
        val source = Task.create(TaskId.of("source"), definition, due, 1L)
        val middle = Task.create(TaskId.of("middle"), definition, due, 2L)
        val anchor = Task.create(TaskId.of("anchor"), definition, due, 3L)
        val catalog = TaskListCatalog(TaskCatalog(listOf(
            catalogItem(source, TaskSlot.MORNING),
            catalogItem(middle, TaskSlot.MORNING),
            catalogItem(anchor, TaskSlot.MORNING, TaskSlot.EVENING),
        )), TaskListFilter.defaults())
        val rows = TaskListProjection.rows(TodayUiModel.empty().select(null, TaskListScope.ALL), catalog, true)
        val order = TaskListDrop.Order(rows, true)
        val equivalent = TaskListDrop.Order(TaskListProjection.rows(TodayUiModel.empty().select(null, TaskListScope.ALL), catalog, true), true)
        assertTrue(sameTaskDragRows(order, equivalent))
        val inserted = Task.create(TaskId.of("inserted"), definition, due, 0L)
        val changedCatalog = TaskListCatalog(TaskCatalog(listOf(catalogItem(inserted, TaskSlot.MORNING)) + catalog.source.items), TaskListFilter.defaults())
        val changed = TaskListDrop.Order(TaskListProjection.rows(TodayUiModel.empty().select(null, TaskListScope.ALL), changedCatalog, true), true)
        assertFalse(sameTaskDragRows(order, changed))
        val sourceKey = "template:source|MORNING"
        val anchorKey = "template:anchor|MORNING"
        val group = requireNotNull(order.group(anchorKey))
        val indices = group.first() + 1..group.last() + 1
        assertEquals(2, indices.count())
        val actions = mutableListOf<TaskManagementAction>()
        fun commit(bounds: TaskDragGroupBounds, pointer: Float, expectedAfter: Boolean) {
            val pending = requireNotNull(order.drop(sourceKey, anchorKey, bounds.after(pointer)))
            order.commit(pending, TodayActionSink { fail("Unexpected day-order write") },
                TaskManagementActionSink { actions.add(it) })
            val action = actions.single() as TaskManagementAction.ReorderPriority
            assertEquals(source.id, action.source)
            assertEquals(anchor.id, action.target)
            assertEquals(expectedAfter, action.after)
            actions.clear()
        }
        // Viewport 0..500. The long visible placement spans both edges.
        // Old clipping rule forced AFTER when the first placement was absent,
        // and BEFORE when the last was absent. Neither matches the group centre.
        val clippedTop = taskDragGroupBounds(indices, indices.last..indices.last,
            -100, 800) { 80 }
        assertEquals(TaskDragGroupBounds(-180, 800), clippedTop)
        commit(clippedTop, 100f, false)
        val clippedBottom = taskDragGroupBounds(indices, indices.first..indices.first,
            -300, 600) { 80 }
        assertEquals(TaskDragGroupBounds(-300, 680), clippedBottom)
        commit(clippedBottom, 400f, true)
    }

    @Test fun gapIncludesMissingPlacementsUsingMeasuredHeightBeforeFallback() {
        val group = 3..5
        val bounds = taskDragGroupBounds(group, 4..4, -100, 800) { index ->
            if (index == 3) 120 else 80
        }
        assertEquals(TaskDragGroupBounds(-220, 880), bounds)
        assertEquals(1100, bounds.height)
        assertFalse(bounds.after(329f))
        assertTrue(bounds.after(330f))
        val fullyMeasured = taskDragGroupBounds(group, group, -220, 880) {
            error("A visible row must not need an estimate")
        }
        assertEquals(bounds, fullyMeasured)
    }
}

package de.thonktank.autosecretary.presentation.management

import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskManagementComposeDispatcherTest {
    @Test
    fun stableKeysMapStepAndScheduleDropsToTheExistingCommands() {
        val recorder = Recorder()
        val list = TaskManagementComposeFixture.state().toggleExpanded(
            TaskListCatalog.cardKey("morning", TaskSlot.MORNING),
        ).toggleExpanded(
            TaskListCatalog.cardKey("bed", TaskSlot.MORNING),
        )
        val dispatcher = TaskManagementComposeDispatcher(list, recorder.callbacks)

        assertTrue(dispatcher.drop(
            "step:morning|MORNING:morning-step-0",
            "STEP_TARGET:bed|MORNING:end",
        ))
        assertEquals("step:morning-step-0:bed:null", recorder.last)
        assertTrue(dispatcher.drop(
            "step:morning|MORNING:morning-step-0",
            "step:morning|MORNING:morning-step-1",
        ))
        assertEquals("swap:morning-step-0:morning-step-1", recorder.last)

        val sort = TaskManagementComposeDispatcher(
            TaskManagementComposeFixture.state().withMode(TaskManagementUiState.Mode.SORT),
            recorder.callbacks,
        )
        assertTrue(sort.drop("schedule:morning-MORNING", "SCHEDULE_TARGET:EVENING:end"))
        assertEquals("schedule:morning-MORNING:EVENING:null", recorder.last)
        assertFalse(sort.drop("slot:MORNING", "slot:MIDDAY"))
    }

    @Test
    fun accessibilityMappingsKeepTheEstablishedBeforeIdRules() {
        val recorder = Recorder()
        val state = TaskManagementComposeFixture.state().toggleExpanded(
            TaskListCatalog.cardKey("morning", TaskSlot.MORNING),
        )
        val rows = TaskManagementRow.project(state)
        val dispatcher = TaskManagementComposeDispatcher(state, recorder.callbacks)
        val first = rows.first { it.kind == TaskManagementRow.Kind.STEP &&
            it.step.id == "morning-step-0" }
        assertFalse(dispatcher.canMoveStepBy(first, -1))
        assertTrue(dispatcher.canMoveStepBy(first, 1))
        assertTrue(dispatcher.canMoveStepToTask(first, 1))
        val second = rows.first { it.kind == TaskManagementRow.Kind.STEP &&
            it.step.id == "morning-step-1" }
        assertTrue(dispatcher.moveStepBy(second, -1))
        assertEquals("step:morning-step-1:morning:morning-step-0", recorder.last)
        assertTrue(dispatcher.moveStepToTask(second, 1))
        assertEquals("step:morning-step-1:bed:null", recorder.last)

        val sortState = TaskManagementComposeFixture.state().withMode(TaskManagementUiState.Mode.SORT)
        val schedule = TaskManagementRow.project(sortState).first {
            it.kind == TaskManagementRow.Kind.SCHEDULE && it.schedule.id == "morning-MORNING"
        }
        val sort = TaskManagementComposeDispatcher(sortState, recorder.callbacks)
        assertTrue(sort.moveScheduleToSlot(schedule, 1))
        assertEquals("schedule:morning-MORNING:MIDDAY:null", recorder.last)
    }

    @Test
    fun listProjectionGroupsVisiblePlacementCardsBySlot() {
        val headers = TaskManagementRow.project(TaskManagementComposeFixture.state())
            .filter { it.kind == TaskManagementRow.Kind.SLOT_HEADER }

        assertEquals(
            listOf("task-slot:MORNING", "task-slot:MIDDAY", "task-slot:EVENING"),
            headers.map { it.key },
        )
    }

    private class Recorder {
        var last: String? = null
        val callbacks = TaskManagementComposeCallbacks(
            onQuery = {}, onStatus = {}, onSlots = {}, onRecurrences = {}, onWeekday = {},
            onMode = {}, onResetFilters = {}, onToggleTask = {},
            onEditTask = {}, onEditStep = { _, _ -> }, onAddStep = {},
            onDeleteTask = { _, _ -> },
            onMoveSchedule = { entry, slot, before ->
                last = "schedule:$entry:${slot.name}:$before"
            },
            onMoveStep = { step, task, before -> last = "step:$step:$task:$before" },
            onSwapSteps = { first, second -> last = "swap:$first:$second" },
        )
    }
}
